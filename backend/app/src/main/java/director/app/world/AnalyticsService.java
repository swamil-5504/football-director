package director.app.world;

import director.analytics.*;
import director.app.ApiException;
import director.app.Json;
import director.app.model.Career;
import director.domain.*;
import director.match.PlayerTrack;
import director.tactics.understanding.RoleSuitability;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import tools.jackson.core.type.TypeReference;

import java.time.LocalDate;
import java.time.Period;
import java.util.*;

/** The analysis department: everything here is counted from stored matches, across competitions and seasons. */
@Service
public class AnalyticsService {
    private static final TypeReference<List<PlayerTrack>> TRACKS = new TypeReference<>() {};
    private final JdbcTemplate db;
    private final Json json;

    private final StaffService staff;

    public AnalyticsService(JdbcTemplate db, Json json, StaffService staff) { this.db = db; this.json = json; this.staff = staff; }

    // ------------------------------------------------------------------ teams

    /** @param form one entry per match, oldest first */
    public record TeamView(long club, int season, Integer competition, TeamProfile profile, List<Form> form) {}

    public record Form(long fixture, LocalDate date, String competition, String opponent, boolean home, int goals, int conceded, double xg, double xga, double possession, double ppda) {}

    public TeamView team(Career c, long club, int year) {
        // Ranks only make sense inside one league; cups are shown in the match list.
        var league = db.queryForList("select s.id, s.competition_id from competition_season s join competition k on k.id = s.competition_id join competition_registration r on r.season_id = s.id where s.career_id = ? and s.season_year = ? and k.type = 'LEAGUE' and r.club_id = ?", c.id, year, club);
        if (league.isEmpty()) throw ApiException.notFound("A league season for that club");
        long season = ((Number) league.getFirst().get("id")).longValue();
        Map<Long, Map<String, Double>> own = new HashMap<>(), against = new HashMap<>();
        int[] matches = {0};
        db.query("""
                with sides as (select f.home_id club, d.home_stats mine, d.away_stats theirs from match_detail d join fixture f on f.id = d.fixture_id where f.season_id = ?
                    union all select f.away_id, d.away_stats, d.home_stats from match_detail d join fixture f on f.id = d.fixture_id where f.season_id = ?)
                select club, 0 opp, k.key, avg(k.value::numeric) v, count(*) n from sides, jsonb_each_text(mine) k group by 1, 3
                union all select club, 1, k.key, avg(k.value::numeric), count(*) from sides, jsonb_each_text(theirs) k group by 1, 3""", rs -> {
            (rs.getInt(2) == 0 ? own : against).computeIfAbsent(rs.getLong(1), x -> new HashMap<>()).put(rs.getString(3), rs.getDouble(4));
            if (rs.getLong(1) == club) matches[0] = rs.getInt(5);
        }, season, season);
        List<Form> form = db.query("""
                select f.id, f.match_date, k.name comp, f.home_id = ? home, case when f.home_id = ? then a.name else h.name end opp, r.home_goals, r.away_goals, d.home_stats::text hs, d.away_stats::text aws
                from fixture f join match_result r on r.fixture_id = f.id join match_detail d on d.fixture_id = f.id join competition_season s on s.id = f.season_id join competition k on k.id = s.competition_id join club h on h.id = f.home_id join club a on a.id = f.away_id
                where s.career_id = ? and s.season_year = ? and (f.home_id = ? or f.away_id = ?) order by f.match_date""", (rs, i) -> {
            boolean home = rs.getBoolean("home");
            TeamStats h = json.read(rs.getString("hs"), TeamStats.class), a = json.read(rs.getString("aws"), TeamStats.class), me = home ? h : a, them = home ? a : h;
            return new Form(rs.getLong("id"), rs.getObject("match_date", LocalDate.class), rs.getString("comp"), rs.getString("opp"), home, home ? rs.getInt("home_goals") : rs.getInt("away_goals"), home ? rs.getInt("away_goals") : rs.getInt("home_goals"), me.xg(), them.xg(), me.possession(), me.ppda());
        }, club, club, c.id, year, club, club);
        return new TeamView(club, year, (Integer) league.getFirst().get("competition_id"), TeamProfile.of(club, matches[0], own, against), form);
    }

    // ------------------------------------------------------------------ players

    public record Filter(PlayerProfile.Group group, Integer competition, Integer minAge, Integer maxAge, Double minPotential, Role role, Long similarTo, int from, int to, int minutes, String sort, int limit) {}

    /** Ability and potential are the game's estimates, as shown in the squad list. */
    public record Row(long id, String name, int age, long clubId, String club, String positions, double ability, double potential, Integer roleSuitability, Integer similarity, PlayerProfile profile) {}

    private record Known(long id, String name, LocalDate dob, long club, String clubName, String positions, double ability, double potential, Attributes attributes) {}

    public static PlayerProfile.Group group(Position p) {
        return switch (p) {
            case GK -> PlayerProfile.Group.GOALKEEPER; case CB -> PlayerProfile.Group.CENTRE_BACK; case LB, RB, LWB, RWB -> PlayerProfile.Group.FULL_BACK;
            case DM, CM, AM -> PlayerProfile.Group.MIDFIELDER; case LM, RM, LW, RW -> PlayerProfile.Group.WINGER; case ST -> PlayerProfile.Group.FORWARD;
        };
    }

    private static final String SUMS = "goals,assists,xg,xa,shots,key_passes,passes,passes_completed,progressive_passes,progressive_carries,dribbles,dribbles_completed,tackles,interceptions,clearances,aerials,aerials_won,saves,conceded,goals_prevented,recoveries,errors,threat,pressed_passes,pressed_completed";

    private Map<Long, PlayerProfile.Totals> totals(Career c, int from, int to, Integer competition) {
        StringBuilder q = new StringBuilder("select m.player_id, p.positions, sum(m.minutes) minutes, sum(m.rating * m.minutes) rating_minutes");
        for (String k : SUMS.split(",")) q.append(", sum(m.").append(k).append(") ").append(k);
        q.append(" from player_match m join competition_season s on s.id = m.season_id join player p on p.id = m.player_id where s.career_id = ? and s.season_year between ? and ? and (?::int is null or s.competition_id = ?::int) group by 1, 2");
        Map<Long, PlayerProfile.Totals> out = new HashMap<>();
        db.query(q.toString(), rs -> {
            Map<String, Double> s = new HashMap<>();
            for (String k : SUMS.split(",")) s.put(camel(k), rs.getDouble(k));
            s.put("ratingMinutes", rs.getDouble("rating_minutes"));
            out.put(rs.getLong(1), new PlayerProfile.Totals(rs.getLong(1), group(SquadService.positions(rs.getString(2)).getFirst()), rs.getInt("minutes"), s));
        }, c.id, from, to, competition, competition);
        return out;
    }

    private static String camel(String s) {
        var b = new StringBuilder();
        for (String p : s.split("_")) b.append(b.isEmpty() ? p : Character.toUpperCase(p.charAt(0)) + p.substring(1));
        return b.toString();
    }

    private Map<Long, Known> known(Career c, Collection<Long> ids) {
        Map<Long, Known> m = new HashMap<>();
        var judge = staff.judge(c);
        db.query("select p.id, p.name, p.dob, cp.club_id, k.name club, p.positions, cp.ability, cp.potential, cp.attributes, cp.parent_id from career_player cp join player p on p.id = cp.player_id join club k on k.id = cp.club_id where cp.career_id = ? and p.id = any(?)", rs -> {
            var seen = judge.of(rs.getLong(1), rs.getLong(4), rs.getObject(10, Long.class), rs.getDouble(7), rs.getDouble(8), Period.between(rs.getObject(3, LocalDate.class), c.today).getYears()); m.put(rs.getLong(1), new Known(rs.getLong(1), rs.getString(2), rs.getObject(3, LocalDate.class), rs.getLong(4), rs.getString(5), rs.getString(6), seen.ability().middle(), seen.potential().middle(), json.read(rs.getString(9), Attributes.class)));
        }, c.id, ids.toArray(new Long[0]));
        return m;
    }

    public List<Row> players(Career c, Filter f) {
        if (f.from > f.to) throw ApiException.invalid("The first season must not be after the last");
        var all = totals(c, f.from, f.to, f.competition);
        PlayerProfile target = null;
        if (f.similarTo != null) {
            var t = all.get(f.similarTo);
            if (t == null) throw ApiException.invalid("That player has no matches in this selection");
            target = PlayerProfile.of(t, all.values(), f.minutes);
        }
        var wanted = target != null ? target.group() : f.group;
        var in = all.values().stream().filter(t -> t.minutes() >= f.minutes && (wanted == null || t.group() == wanted)).toList();
        var people = known(c, in.stream().map(PlayerProfile.Totals::player).toList());
        List<Row> rows = new ArrayList<>();
        for (var t : in) {
            Known k = people.get(t.player());
            if (k == null) continue;
            int age = Period.between(k.dob, c.today).getYears();
            if (f.minAge != null && age < f.minAge || f.maxAge != null && age > f.maxAge || f.minPotential != null && k.potential < f.minPotential) continue;
            var profile = PlayerProfile.of(t, all.values(), f.minutes);
            rows.add(row(c, k, age, profile, f.role, target));
        }
        String key = f.similarTo != null ? "similarity" : f.role != null && f.sort == null ? "role" : f.sort == null ? "rating" : f.sort;
        if (!Set.of("similarity", "role").contains(key) && !rows.isEmpty() && rows.stream().noneMatch(r -> r.profile.values().containsKey(key))) throw ApiException.invalid("Cannot sort by " + key);
        rows.sort(Comparator.comparingDouble(r -> -(key.equals("similarity") ? r.similarity == null ? 0 : r.similarity : key.equals("role") ? r.roleSuitability == null ? 0 : r.roleSuitability : r.profile.percentiles().containsKey(key) ? r.profile.percentiles().get(key) + r.profile.values().get(key) / 1e4 : r.profile.values().getOrDefault(key, 0.0))));
        if (f.similarTo != null) rows.removeIf(r -> r.id == f.similarTo);
        return rows.subList(0, Math.min(rows.size(), Math.clamp(f.limit, 1, 200)));
    }

    private static Row row(Career c, Known k, int age, PlayerProfile p, Role role, PlayerProfile target) {
        Integer suits = null;
        if (role != null) {
            Position natural = SquadService.positions(k.positions).getFirst();
            suits = (int) Math.round(100 * RoleSuitability.of(k.attributes, natural, place(role, natural), 70).score());
        }
        return new Row(k.id, k.name, age, k.club, k.clubName, k.positions, k.ability, k.potential, suits, target == null ? null : PlayerProfile.similarity(target, p), p);
    }

    /** Everyone who has played for a club this season, most used first, compared with their own position in all competitions. */
    public List<Row> club(Career c, long club) {
        var all = totals(c, c.seasonYear, c.seasonYear, null);
        return known(c, all.keySet()).values().stream().filter(k -> k.club == club).map(k -> row(c, k, Period.between(k.dob, c.today).getYears(), PlayerProfile.of(all.get(k.id), all.values(), 270), null, null))
                .sorted(Comparator.comparingInt(r -> -r.profile.minutes())).toList();
    }

    /** Where the role is normally played: the formation place with that role, or else the same line, closest to the player's position. */
    private static TacticSlot place(Role role, Position natural) {
        var all = Formations.names().stream().flatMap(f -> Formations.slots(f).stream()).toList();
        TacticSlot s = all.stream().filter(x -> x.role() == role || x.role().line == role.line).max(Comparator.comparingDouble(x -> (x.role() == role ? 2 : 0) + natural.familiarityWith(x.position()))).orElse(all.getLast());
        return new TacticSlot(s.x(), s.y(), role, Duty.SUPPORT, Set.of());
    }

    public record Season(int season, PlayerProfile profile) {}

    public record Compared(Row overall, List<Season> seasons) {}

    /** Two to four players side by side over several seasons, each against their own position. */
    public List<Compared> compare(Career c, List<Long> ids, int from, int to) {
        if (ids.size() < 2 || ids.size() > 4) throw ApiException.invalid("Compare two to four players");
        if (from > to || to - from > 9) throw ApiException.invalid("Choose up to ten seasons");
        var all = totals(c, from, to, null);
        Map<Integer, Map<Long, PlayerProfile.Totals>> years = new TreeMap<>();
        for (int y = from; y <= to; y++) years.put(y, totals(c, y, y, null));
        var people = known(c, ids);
        return ids.stream().distinct().map(id -> {
            Known k = people.get(id);
            if (k == null) throw ApiException.notFound("Player " + id);
            var t = all.getOrDefault(id, new PlayerProfile.Totals(id, group(SquadService.positions(k.positions).getFirst()), 0, Map.of()));
            List<Season> s = new ArrayList<>();
            years.forEach((y, m) -> { if (m.containsKey(id)) s.add(new Season(y, PlayerProfile.of(m.get(id), m.values(), 270))); });
            return new Compared(row(c, k, Period.between(k.dob, c.today).getYears(), PlayerProfile.of(t, all.values(), 270), null, null), s);
        }).toList();
    }

    // ------------------------------------------------------------------ maps

    public record Point(double x, double y, String kind, String outcome, double xg, long player, long fixture) {}

    public record Spot(long player, String name, double x, double y, double minutes) {}

    /**
     * @param heat    21 x 14 cells, seconds, attacking upwards in x
     * @param pressing tackles, interceptions, fouls and recoveries in the opponent's half
     * @param average mean position of each player with at least an hour in total
     */
    public record Maps(int matches, int[] heat, List<Point> shots, List<Point> defending, List<Point> pressing, List<Point> entries, List<Spot> average) {}

    /** Season maps for the user's own matches, the only ones whose every event is kept. */
    public Maps maps(Career c, int year, Long player) {
        List<Point> shots = new ArrayList<>(), defending = new ArrayList<>(), pressing = new ArrayList<>(), entries = new ArrayList<>();
        db.query("""
                select e.* from match_event e join fixture f on f.id = e.fixture_id join competition_season s on s.id = f.season_id where s.career_id = ? and s.season_year = ? and (f.home_id = ? or f.away_id = ?) and e.side = case when f.home_id = ? then 0 else 1 end
                    and (?::bigint is null or e.player_id = ?::bigint) and e.type in ('SHOT', 'TACKLE', 'INTERCEPTION', 'CLEARANCE', 'RECOVERY', 'FOUL', 'PASS', 'THROUGH_BALL', 'CROSS', 'CARRY') order by e.fixture_id, e.seq""", rs -> {
            String type = rs.getString("type"), outcome = rs.getString("outcome");
            double x = rs.getDouble("x"), y = rs.getDouble("y"), ex = rs.getDouble("end_x"), ey = rs.getDouble("end_y");
            switch (type) {
                case "SHOT" -> shots.add(new Point(x, y, type, outcome, rs.getDouble("xg"), rs.getLong("player_id"), rs.getLong("fixture_id")));
                case "PASS", "THROUGH_BALL", "CROSS", "CARRY" -> {
                    boolean moved = type.equals("CARRY") || outcome.equals("SUCCESS"), box = in(ex, ey) && !in(x, y);
                    if (moved && (box || x < 70 && ex >= 70)) entries.add(new Point(ex, ey, box ? "BOX" : "FINAL_THIRD", type, 0, rs.getLong("player_id"), rs.getLong("fixture_id")));
                }
                default -> {
                    if (type.equals("TACKLE") && !outcome.equals("SUCCESS")) return;
                    var p = new Point(x, y, type, outcome, 0, rs.getLong("player_id"), rs.getLong("fixture_id"));
                    if (!type.equals("FOUL") && !type.equals("RECOVERY")) defending.add(p);
                    if (x > 52.5 && !type.equals("CLEARANCE")) pressing.add(p);
                }
            }
        }, c.id, year, c.clubId, c.clubId, c.clubId, player, player);
        int[] heat = new int[PlayerTrack.COLS * PlayerTrack.ROWS], matches = {0};
        Map<Long, double[]> at = new HashMap<>();
        db.query("select d.tracks::text, f.home_id = ? home from match_detail d join fixture f on f.id = d.fixture_id join competition_season s on s.id = f.season_id where s.career_id = ? and s.season_year = ? and (f.home_id = ? or f.away_id = ?) and d.tracks is not null", rs -> {
            boolean took = false;
            for (PlayerTrack t : json.read(rs.getString(1), TRACKS)) {
                if ((t.side() == 0) != rs.getBoolean(2) || player != null && t.player() != player) continue;
                took = true;
                for (int i = 0; i < heat.length; i++) heat[i] += t.heat()[i];
                double[] a = at.computeIfAbsent(t.player(), x -> new double[3]);
                a[0] += t.avgX() * t.minutes(); a[1] += t.avgY() * t.minutes(); a[2] += t.minutes();
            }
            if (took) matches[0]++;
        }, c.clubId, c.id, year, c.clubId, c.clubId);
        Map<Long, String> names = new HashMap<>();
        db.query("select id, name from player where id = any(?)", rs -> { names.put(rs.getLong(1), rs.getString(2)); }, (Object) at.keySet().toArray(new Long[0]));
        return new Maps(matches[0], heat, shots, defending, pressing, entries, at.entrySet().stream().filter(e -> e.getValue()[2] >= 60).map(e -> new Spot(e.getKey(), names.get(e.getKey()), r(e.getValue()[0] / e.getValue()[2]), r(e.getValue()[1] / e.getValue()[2]), Math.round(e.getValue()[2])))
                .sorted(Comparator.comparingDouble(s -> -s.minutes)).toList());
    }

    private static boolean in(double x, double y) { return x >= 88.5 && Math.abs(y - 34) <= 20.2; }

    private static double r(double v) { return Math.round(v * 10) / 10.0; }
}
