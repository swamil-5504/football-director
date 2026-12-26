package director.app.data;

import director.app.Json;
import director.domain.Position;
import director.world.competition.*;
import director.world.competition.Zone.Kind;
import director.world.squad.Ability;
import director.world.squad.AttributeEstimator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

/** Loads the open reference data into an empty database: validates it, applies corrections and labels estimates. */
@Component
public class ReferenceImport implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(ReferenceImport.class);
    /** Reference date for ages when the season starts. */
    private static final LocalDate AS_OF = LocalDate.of(2026, 7, 1);

    /** Raise when the files in data/imports gain leagues or clubs. */
    private static final int EDITION = 4;

    /** Reserve sides in the second divisions, with their first teams: Celta Fortuna and Real Sociedad B. */
    private static final Map<String, String> RESERVES = Map.of("Q2311865", "Q8749", "Q1067750", "Q10315");

    private final JdbcTemplate db;
    private final Json json;

    public ReferenceImport(JdbcTemplate db, Json json) { this.db = db; this.json = json; }

    private static final class P {
        String ext, name, nat, nat2, foot, footSource, dobSource = "WIKIDATA", posSource = "WIKIDATA", source = "WIKIDATA";
        LocalDate dob, joined;
        Integer height, weight, shirt;
        int links, caps;
        List<Position> positions = new ArrayList<>();
        List<String> raw;
        double ability;
    }

    @Override @Transactional
    public void run(ApplicationArguments args) throws IOException {
        if (db.queryForObject("select count(*) from club", Integer.class) > 0) {
            Integer edition = db.queryForObject("select coalesce(max(edition), 1) from reference_edition", Integer.class);
            if (edition >= EDITION) return;
            // Clubs and players in existing careers must not change under them. Without careers, the newer data replaces the old.
            if (db.queryForObject("select count(*) from career", Integer.class) > 0) { log.info("Existing careers keep their world. Newer reference data (edition {}) needs a new database", EDITION); return; }
            db.execute("truncate club, player, competition, data_source, media, initial_entry, initial_fixture restart identity cascade");
        }
        db.update("delete from reference_edition");
        db.update("insert into reference_edition values (?)", EDITION);
        Map<String, Map<String, String>> clubFix = corrections("clubs.csv"), playerFix = corrections("players.csv");
        Map<String, Map<String, String>> identity = new HashMap<>();
        for (var r : Csv.read("data/corrections/club-identity.csv")) identity.put(r.get("id"), r);
        var source = json.read(new ClassPathResource("data/imports/SOURCE.json").getContentAsString(StandardCharsets.UTF_8), new TypeReference<Map<String, Object>>() {});
        for (Object o : (List<?>) source.get("sources")) {
            Map<?, ?> s = (Map<?, ?>) o;
            db.update("insert into data_source (name, url, licence, files, fetched) values (?, ?, ?, ?, ?)", s.get("name"), s.get("url"), s.get("licence"), String.join(", ", ((List<?>) s.get("files")).stream().map(Object::toString).toList()), Date.valueOf((String) source.get("fetched")));
        }
        competitions();

        Map<String, Long> clubIds = new HashMap<>();
        Map<String, List<P>> squads = new LinkedHashMap<>();
        Map<String, Map<String, String>> clubs = new LinkedHashMap<>();
        for (var c : Csv.read("data/imports/clubs.csv")) {
            c.putAll(clubFix.getOrDefault(c.get("id"), Map.of()));
            var i = identity.get(c.get("id"));
            if (i == null) throw new IllegalStateException("No colours or code for " + c.get("name"));
            long id = db.queryForObject("insert into club (external_id, name, code, country, stadium, capacity, founded, primary_color, secondary_color) values (?,?,?,?,?,?,?,?,?) returning id", Long.class,
                    c.get("id"), c.get("name"), i.get("code"), c.get("country"), blank(c.get("stadium")), integer(c.get("capacity")), integer(c.get("founded")), i.get("primary"), i.get("secondary"));
            clubIds.put(c.get("id"), id);
            clubs.put(c.get("id"), c);
            squads.put(c.get("id"), new ArrayList<>());
            db.update("insert into initial_entry select id, ? from competition where code = ? or (type = 'CUP' and country = ? and not ?)", id, c.get("league"), c.get("country"), RESERVES.containsKey(c.get("id")));
        }
        RESERVES.forEach((side, first) -> db.update("update club set parent_club_id = ? where id = ?", Objects.requireNonNull(clubIds.get(first)), Objects.requireNonNull(clubIds.get(side))));
        for (var r : Csv.read("data/imports/players.csv")) {
            r.putAll(playerFix.getOrDefault(r.get("id"), Map.of()));
            P p = valid(r);
            if (p != null && squads.containsKey(r.get("club"))) squads.get(r.get("club")).add(p);
        }

        Map<String, Double> leagueLevel = new HashMap<>();
        Map<String, List<Double>> levels = new HashMap<>();
        for (var e : squads.entrySet()) {
            var club = clubs.get(e.getKey());
            for (P p : e.getValue()) p.ability = AttributeEstimator.ability(p.links, p.caps, age(p.dob), club.get("league").endsWith("1") ? 1 : 2, club.get("country"));
            levels.computeIfAbsent(club.get("league"), k -> new ArrayList<>()).add(level(e.getValue()));
        }
        levels.forEach((k, v) -> leagueLevel.put(k, v.stream().mapToDouble(x -> x).average().orElseThrow()));
        int real = 0, made = 0;
        Set<String> usedNames = new HashSet<>();
        for (var e : squads.entrySet()) {
            var club = clubs.get(e.getKey());
            int tier = club.get("league").endsWith("1") ? 1 : 2;
            List<P> squad = e.getValue();
            long clubSeed = e.getKey().hashCode();
            // Public signals exaggerate the distance between famous and lesser-known squads, so clubs move part of the way to their league's average.
            double typical = leagueLevel.get(club.get("league")), here = level(squad);
            for (P p : squad) p.ability += (typical - here) * .20;
            // Nobody plays far below their level for long: an outlier is mostly fame, not ability.
            double top = level(squad) + 4;
            for (P p : squad) if (p.ability > top) p.ability = top + (p.ability - top) * .55;
            resolvePositions(squad);
            squad.sort(Comparator.comparingDouble(p -> -p.ability));
            real += squad.size();
            double level = squad.stream().limit(14).mapToDouble(p -> p.ability).average().orElse(62);
            made += fill(squad, club.get("country"), tier == 1 ? Math.min(level - 5, 70) : Math.clamp(level - 3, 58, 66), clubSeed, usedNames);
            shirts(squad);
            double reputation = squad.stream().mapToDouble(p -> p.ability).sorted().skip(Math.max(0, squad.size() - 14)).average().orElseThrow();
            long id = clubIds.get(e.getKey());
            db.update("update club set reputation = ? where id = ?", reputation, id);
            List<Object[]> rows = new ArrayList<>();
            for (P p : squad) {
                long seed = (p.ext == null ? p.name + clubSeed : p.ext).hashCode();
                int age = age(p.dob);
                double pot = AttributeEstimator.potential(p.ability, age, seed);
                var attrs = AttributeEstimator.estimate(p.ability, p.positions.getFirst(), age, p.height, seed);
                rows.add(new Object[]{p.ext, p.name, Date.valueOf(p.dob), p.dobSource, p.nat, p.nat2, p.height, p.weight, p.foot, p.footSource, String.join(",", p.positions.stream().map(Enum::name).toList()), p.posSource, p.shirt,
                        p.joined == null ? null : Date.valueOf(p.joined), p.caps, p.source, id, Ability.in(attrs, p.positions.getFirst()), pot, json.write(attrs), "ESTIMATED"});
            }
            db.batchUpdate("""
                    insert into player (external_id, name, dob, dob_source, nationality, nationality2, height, weight, foot, foot_source, positions, positions_source, shirt, joined, caps, source, club_id, ability, potential, attributes, attributes_source)
                    values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?::jsonb,?)""", rows);
        }
        for (var r : Csv.read("data/corrections/europe-2026.csv")) db.update("insert into initial_entry (club_id, competition_id) select ?, id from competition where code = ?", Objects.requireNonNull(clubIds.get(r.get("club")), r.get("name")), r.get("competition"));
        int fixtures = fixtures(clubIds);
        List<Object[]> media = new ArrayList<>();
        for (var m : Csv.read("data/imports/media.csv")) media.add(new Object[]{m.get("kind"), m.get("owner"), m.get("kind").toLowerCase() + "/" + m.get("owner") + (m.get("url").matches("(?i).*\\.(png($|\\?.*)|svg.*)") ? ".png" : ".jpg"), m.get("page"), m.get("author"), m.get("licence"), m.get("licence_url")});
        db.batchUpdate("insert into media (kind, owner, file, page, author, licence, licence_url) values (?,?,?,?,?,?,?) on conflict do nothing", media);
        log.info("Imported {} clubs, {} sourced players, {} generated squad players and {} real fixtures", clubs.size(), real, made, fixtures);
    }

    // ------------------------------------------------------------------ competitions

    private void competitions() {
        var english = List.of(TieBreaker.GOAL_DIFFERENCE, TieBreaker.GOALS_SCORED, TieBreaker.HEAD_TO_HEAD_POINTS, TieBreaker.HEAD_TO_HEAD_AWAY_GOALS, TieBreaker.LOTS);
        var german = List.of(TieBreaker.GOAL_DIFFERENCE, TieBreaker.GOALS_SCORED, TieBreaker.HEAD_TO_HEAD_POINTS, TieBreaker.HEAD_TO_HEAD_GOAL_DIFFERENCE, TieBreaker.HEAD_TO_HEAD_AWAY_GOALS, TieBreaker.AWAY_GOALS, TieBreaker.LOTS);
        var europe = List.of(new Zone(1, 4, Kind.CHAMPIONS_LEAGUE), new Zone(5, 5, Kind.EUROPA_LEAGUE), new Zone(6, 6, Kind.CONFERENCE_LEAGUE));
        var extra = List.of(new Zone(1, 5, Kind.CHAMPIONS_LEAGUE), new Zone(6, 6, Kind.EUROPA_LEAGUE), new Zone(7, 7, Kind.CONFERENCE_LEAGUE)); // the two countries with an additional Champions League place in 2026/27
        var spanish = List.of(TieBreaker.HEAD_TO_HEAD_POINTS, TieBreaker.HEAD_TO_HEAD_GOAL_DIFFERENCE, TieBreaker.GOAL_DIFFERENCE, TieBreaker.GOALS_SCORED, TieBreaker.FAIR_PLAY, TieBreaker.LOTS);
        var italian = List.of(TieBreaker.HEAD_TO_HEAD_POINTS, TieBreaker.HEAD_TO_HEAD_GOAL_DIFFERENCE, TieBreaker.GOAL_DIFFERENCE, TieBreaker.GOALS_SCORED, TieBreaker.LOTS);
        var french = List.of(TieBreaker.GOAL_DIFFERENCE, TieBreaker.HEAD_TO_HEAD_POINTS, TieBreaker.HEAD_TO_HEAD_GOAL_DIFFERENCE, TieBreaker.HEAD_TO_HEAD_GOALS, TieBreaker.HEAD_TO_HEAD_AWAY_GOALS, TieBreaker.GOALS_SCORED, TieBreaker.FAIR_PLAY, TieBreaker.LOTS);
        var wins = List.of(TieBreaker.WINS, TieBreaker.GOAL_DIFFERENCE, TieBreaker.GOALS_SCORED, TieBreaker.LOTS);
        var uefa = List.of(TieBreaker.GOAL_DIFFERENCE, TieBreaker.GOALS_SCORED, TieBreaker.AWAY_GOALS, TieBreaker.WINS, TieBreaker.AWAY_WINS, TieBreaker.FAIR_PLAY, TieBreaker.LOTS);
        int e1 = competition("ENG1", "Premier League", "England", "LEAGUE", 1, CompetitionRules.league(english, plus(extra, new Zone(18, 20, Kind.RELEGATION))));
        int e2 = competition("ENG2", "Championship", "England", "LEAGUE", 2, CompetitionRules.league(english, List.of(new Zone(1, 2, Kind.PROMOTION), new Zone(3, 6, Kind.PROMOTION_PLAYOFF))));
        int g1 = competition("GER1", "Bundesliga", "Germany", "LEAGUE", 1, CompetitionRules.league(german, plus(europe, new Zone(16, 16, Kind.RELEGATION_PLAYOFF), new Zone(17, 18, Kind.RELEGATION))));
        int g2 = competition("GER2", "2. Bundesliga", "Germany", "LEAGUE", 2, CompetitionRules.league(german, List.of(new Zone(1, 2, Kind.PROMOTION), new Zone(3, 3, Kind.PROMOTION_PLAYOFF))));
        competition("ENGCUP", "FA Cup", "England", "CUP", null, CompetitionRules.knockout(1, 1, Kind.EUROPA_LEAGUE));
        competition("GERCUP", "DFB-Pokal", "Germany", "CUP", null, CompetitionRules.knockout(1, 1, Kind.EUROPA_LEAGUE));
        // Simplified: the real Italian play-offs admit up to eight clubs, and the French ones let the fourth and fifth challenge the third.
        int s1 = competition("ESP1", "La Liga", "Spain", "LEAGUE", 1, CompetitionRules.league(spanish, plus(extra, new Zone(18, 20, Kind.RELEGATION))));
        int s2 = competition("ESP2", "Segunda División", "Spain", "LEAGUE", 2, CompetitionRules.league(spanish, List.of(new Zone(1, 2, Kind.PROMOTION), new Zone(3, 6, Kind.PROMOTION_PLAYOFF))));
        int i1 = competition("ITA1", "Serie A", "Italy", "LEAGUE", 1, CompetitionRules.league(italian, plus(europe, new Zone(18, 20, Kind.RELEGATION))));
        int i2 = competition("ITA2", "Serie B", "Italy", "LEAGUE", 2, CompetitionRules.league(italian, List.of(new Zone(1, 2, Kind.PROMOTION), new Zone(3, 6, Kind.PROMOTION_PLAYOFF))));
        int f1 = competition("FRA1", "Ligue 1", "France", "LEAGUE", 1, CompetitionRules.league(french, plus(europe, new Zone(16, 16, Kind.RELEGATION_PLAYOFF), new Zone(17, 18, Kind.RELEGATION))));
        int f2 = competition("FRA2", "Ligue 2", "France", "LEAGUE", 2, CompetitionRules.league(french, List.of(new Zone(1, 2, Kind.PROMOTION), new Zone(3, 3, Kind.PROMOTION_PLAYOFF))));
        competition("ESPCUP", "Copa del Rey", "Spain", "CUP", null, CompetitionRules.knockout(1, 1, Kind.EUROPA_LEAGUE));
        competition("ITACUP", "Coppa Italia", "Italy", "CUP", null, CompetitionRules.knockout(1, 1, Kind.EUROPA_LEAGUE));
        competition("FRACUP", "Coupe de France", "France", "CUP", null, CompetitionRules.knockout(1, 1, Kind.EUROPA_LEAGUE));
        // Further top divisions. Their second divisions are not in the game, so nobody goes down, and seasons that end in groups are played as whole rounds.
        record Top(String code, String name, String country, int meetings, List<TieBreaker> order, int ucl, int uel, int uecl) {}
        for (Top t : List.of(
                new Top("NED1", "Eredivisie", "Netherlands", 2, german, 2, 2, 2), new Top("POR1", "Primeira Liga", "Portugal", 2, spanish, 2, 2, 2),
                new Top("BEL1", "Belgian Pro League", "Belgium", 2, wins, 1, 2, 2), new Top("TUR1", "Süper Lig", "Turkey", 2, spanish, 1, 2, 2),
                new Top("CZE1", "Czech First League", "Czech Republic", 2, spanish, 1, 2, 2), new Top("GRE1", "Super League Greece", "Greece", 2, spanish, 1, 2, 2),
                new Top("SCO1", "Scottish Premiership", "Scotland", 3, english, 1, 2, 1), new Top("AUT1", "Austrian Bundesliga", "Austria", 3, english, 1, 2, 1),
                new Top("NOR1", "Eliteserien", "Norway", 2, english, 1, 1, 2), new Top("POL1", "Ekstraklasa", "Poland", 2, spanish, 1, 1, 2),
                new Top("DEN1", "Danish Superliga", "Denmark", 3, english, 0, 1, 2), new Top("SUI1", "Swiss Super League", "Switzerland", 3, english, 0, 1, 2),
                new Top("SWE1", "Allsvenskan", "Sweden", 2, english, 0, 1, 2), new Top("CRO1", "Croatian Football League", "Croatia", 4, spanish, 0, 1, 2))) {
            List<Zone> places = new ArrayList<>();
            if (t.ucl > 0) places.add(new Zone(1, t.ucl, Kind.CHAMPIONS_LEAGUE));
            places.add(new Zone(t.ucl + 1, t.ucl + t.uel, Kind.EUROPA_LEAGUE));
            places.add(new Zone(t.ucl + t.uel + 1, t.ucl + t.uel + t.uecl, Kind.CONFERENCE_LEAGUE));
            competition(t.code, t.name, t.country, "LEAGUE", 1, CompetitionRules.league(t.order, places).withMeetings(t.meetings));
        }
        competition("UCL", "Champions League", "Europe", "EUROPE", null, CompetitionRules.phase(8, 24, uefa));
        competition("UEL", "Europa League", "Europe", "EUROPE", null, CompetitionRules.phase(8, 24, uefa));
        competition("UECL", "Conference League", "Europe", "EUROPE", null, CompetitionRules.phase(6, 24, uefa));
        for (int[] pair : new int[][]{{e1, e2}, {g1, g2}, {s1, s2}, {i1, i2}, {f1, f2}}) {
            db.update("update competition set lower_id = ? where id = ?", pair[1], pair[0]);
            db.update("update competition set upper_id = ? where id = ?", pair[0], pair[1]);
        }
    }

    private static List<Zone> plus(List<Zone> a, Zone... b) { var l = new ArrayList<>(a); l.addAll(List.of(b)); return l; }

    private int competition(String code, String name, String country, String type, Integer tier, CompetitionRules rules) {
        return db.queryForObject("insert into competition (code, name, country, type, tier, rules) values (?,?,?,?,?,?::jsonb) returning id", Integer.class, code, name, country, type, tier, json.write(rules));
    }

    private int fixtures(Map<String, Long> clubIds) throws IOException {
        Map<String, Integer> comp = new HashMap<>();
        db.query("select code, id from competition", rs -> { comp.put(rs.getString(1), rs.getInt(2)); });
        List<Object[]> rows = new ArrayList<>();
        for (var f : Csv.read("data/imports/fixtures.csv")) {
            Long h = clubIds.get(f.get("home")), a = clubIds.get(f.get("away"));
            if (h == null || a == null || h.equals(a)) throw new IllegalStateException("Bad fixture row " + f);
            rows.add(new Object[]{comp.get(f.get("league")), Integer.parseInt(f.get("round")), Date.valueOf(f.get("date")), LocalTime.parse(f.get("time")), h, a});
        }
        db.batchUpdate("insert into initial_fixture (competition_id, round, match_date, match_time, home_id, away_id) values (?,?,?,?,?,?)", rows);
        return rows.size();
    }

    // ------------------------------------------------------------------ players

    private static P valid(Map<String, String> r) {
        P p = new P();
        p.ext = r.get("id");
        p.name = r.get("name").trim();
        var rnd = new SplittableRandom(p.ext.hashCode());
        if (r.get("dob").isBlank()) { p.dob = AS_OF.minusDays(365L * 18 + rnd.nextInt(365 * 4)); p.dobSource = "ESTIMATED"; } // listed without a date of birth: almost always a young squad player
        else p.dob = LocalDate.parse(r.get("dob"));
        int age = age(p.dob);
        if (p.name.isEmpty() || age < 15 || age > 45) return null;
        p.joined = r.get("joined").isBlank() ? null : LocalDate.parse(r.get("joined"));
        p.nat = r.get("nationality").isBlank() ? "Unknown" : r.get("nationality");
        p.nat2 = blank(r.get("nationality2"));
        p.height = integer(r.get("height"));
        p.weight = integer(r.get("weight"));
        p.shirt = integer(r.get("number"));
        p.links = Integer.parseInt(r.get("links"));
        p.caps = Integer.parseInt(r.get("caps"));
        p.raw = List.of(r.get("positions").split("\\|"));
        p.footSource = r.get("foot").isBlank() ? "ESTIMATED" : "WIKIDATA";
        p.foot = r.get("foot").isBlank() ? rnd.nextDouble() < (p.raw.contains("LB") || p.raw.contains("LW") ? .75 : .2) ? "LEFT" : "RIGHT" : r.get("foot");
        return p;
    }

    /** Level of a squad's leading players. */
    private static double level(List<P> squad) { return squad.stream().mapToDouble(p -> -p.ability).sorted().limit(12).average().orElse(-60) * -1; }

    /** Sources often say only "defender" or "midfielder". Such players take the role the squad is shortest of, and are marked as estimated. */
    private static void resolvePositions(List<P> squad) {
        Map<Position, Integer> have = new EnumMap<>(Position.class);
        List<P> vague = new ArrayList<>();
        for (P p : squad) {
            for (String c : p.raw) switch (c) {
                case "GK", "CB", "LB", "RB", "DM", "CM", "AM", "LW", "RW", "ST" -> add(p, Position.valueOf(c));
                case "W" -> { add(p, p.foot.equals("LEFT") ? Position.RW : Position.LW); add(p, p.foot.equals("LEFT") ? Position.LW : Position.RW); }
                default -> { }
            }
            if (p.positions.isEmpty()) vague.add(p); else have.merge(p.positions.getFirst(), 1, Integer::sum);
        }
        vague.sort(Comparator.comparingInt(p -> -p.links));
        for (P p : vague) {
            String c = p.raw.getFirst();
            int h = p.height == null ? 182 : p.height;
            List<Position> options = switch (c) {
                case "FB", "WB" -> p.foot.equals("LEFT") ? List.of(Position.LB, Position.RB) : List.of(Position.RB, Position.LB);
                case "D" -> h >= 187 ? List.of(Position.CB) : p.foot.equals("LEFT") ? List.of(Position.LB, Position.CB) : h < 181 ? List.of(Position.RB, Position.LB, Position.CB) : List.of(Position.CB, Position.RB);
                case "M" -> List.of(Position.CM, Position.DM, Position.AM);
                default -> h < 180 ? List.of(Position.LW, Position.RW, Position.ST) : List.of(Position.ST, Position.LW);
            };
            Position pick = options.stream().min(Comparator.comparingDouble(o -> have.getOrDefault(o, 0) / (double) TARGET.get(o))).orElseThrow();
            add(p, pick);
            if (options.size() > 1) add(p, options.stream().filter(o -> o != pick).findFirst().orElseThrow());
            p.posSource = "ESTIMATED";
            have.merge(pick, 1, Integer::sum);
        }
    }

    private static void add(P p, Position x) { if (!p.positions.contains(x)) p.positions.add(x); }

    private static final Map<Position, Integer> TARGET = new EnumMap<>(Map.of(Position.GK, 3, Position.CB, 4, Position.LB, 2, Position.RB, 2, Position.DM, 2, Position.CM, 3, Position.AM, 2, Position.LW, 2, Position.RW, 2, Position.ST, 3));

    /** Only fills places without which a team could not be picked. Invented players are stored with source GENERATED. */
    private static int fill(List<P> squad, String country, double level, long seed, Set<String> used) {
        var r = new SplittableRandom(seed);
        Map<Position, Integer> have = new EnumMap<>(Position.class);
        for (P p : squad) have.merge(p.positions.getFirst(), 1, Integer::sum);
        int made = 0;
        for (Position pos : TARGET.keySet()) for (int i = have.getOrDefault(pos, 0); i < (pos == Position.GK ? 2 : squad.size() < 18 ? TARGET.get(pos) : 0); i++) {
            P p = new P();
            p.name = Names.next(country, r, used);
            p.source = "GENERATED";
            p.posSource = "GENERATED";
            p.dobSource = "GENERATED";
            p.dob = AS_OF.minusDays(365L * 18 + r.nextInt(365 * 13));
            p.nat = country;
            p.height = (pos == Position.GK || pos == Position.CB ? 188 : pos == Position.ST ? 184 : 178) + r.nextInt(-5, 6);
            p.foot = pos == Position.LB || pos == Position.LW ? "LEFT" : r.nextDouble() < .8 ? "RIGHT" : "LEFT";
            p.footSource = "GENERATED";
            p.positions.add(pos);
            // First-choice gaps get a player near the squad's level; depth is weaker.
            p.ability = level - (i == 0 ? 0 : 2.5) + r.nextGaussian() * 1.8;
            squad.add(p);
            made++;
        }
        return made;
    }

    private static void shirts(List<P> squad) {
        Set<Integer> taken = new HashSet<>();
        for (P p : squad) if (p.shirt != null && (p.shirt < 1 || p.shirt > 99 || !taken.add(p.shirt))) p.shirt = null;
        for (P p : squad) if (p.shirt == null) {
            int[] prefer = switch (p.positions.getFirst()) { case GK -> new int[]{1, 13}; case RB, RWB -> new int[]{2, 12}; case LB, LWB -> new int[]{3, 23}; case CB -> new int[]{4, 5, 15}; case DM -> new int[]{6, 16}; case CM -> new int[]{8, 18, 14}; case AM -> new int[]{10, 20}; case RW, RM -> new int[]{7, 17}; case LW, LM -> new int[]{11, 21}; case ST -> new int[]{9, 19}; };
            int n = Arrays.stream(prefer).filter(x -> !taken.contains(x)).findFirst().orElse(22);
            while (!taken.add(n)) n++;
            p.shirt = n;
        }
    }

    // ------------------------------------------------------------------ helpers

    private static Map<String, Map<String, String>> corrections(String file) throws IOException {
        Map<String, Map<String, String>> m = new HashMap<>();
        for (var r : Csv.read("data/corrections/" + file)) m.computeIfAbsent(r.get("id"), k -> new HashMap<>()).put(r.get("field"), r.get("value"));
        return m;
    }

    private static int age(LocalDate dob) { return java.time.Period.between(dob, AS_OF).getYears(); }
    private static Integer integer(String s) { return s == null || s.isBlank() ? null : Integer.valueOf(s); }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s; }
}
