package director.app.world;

import director.app.*;
import director.app.data.Names;
import director.app.model.Career;
import director.app.model.Rows.FixtureRow;
import director.world.manager.Board;
import director.world.media.*;
import director.world.media.Press.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

/** Supporters, journalists and press conferences. Everything said or written here refers to something that happened. */
@Service
public class MediaService {
    private final JdbcTemplate db;
    private final Json json;
    private final Sql sql;
    private final MediaDesk desk;
    private final ManagerService managers;
    private final PeopleService people;

    public MediaService(JdbcTemplate db, Json json, Sql sql, MediaDesk desk, ManagerService managers, PeopleService people) { this.db = db; this.json = json; this.sql = sql; this.desk = desk; this.managers = managers; this.people = people; }

    private static final Map<String, List<String>> PAPERS = papers(Map.of("England", List.of("The Touchline", "Matchday Post", "The Terrace", "Saturday Football", "The Dugout Review", "Final Whistle", "Northern Sports Mail", "The Back Page"), "Germany", List.of("Anpfiff am Morgen", "Die Kurve", "Spieltag Kurier", "Strafraum", "Das Flutlicht", "Fussball Rundschau", "Der Steilpass", "Tribüne"),
            "Spain", List.of("El Vestuario", "La Grada", "Pase Largo", "Diario del Área", "El Córner", "Noche de Fútbol", "La Pizarra", "Minuto Noventa"), "Italy", List.of("La Curva Sud-Est", "Il Contropiede", "Calcio d'Angolo", "La Lavagna", "Il Trequartista", "Domenica Sport", "Terzo Tempo", "Il Dischetto"),
            "France", List.of("Le Vestiaire", "La Tribune du Foot", "Coup Franc", "Le Onze de Départ", "Plein Axe", "La Surface", "Temps Additionnel", "Le Ballon du Matin")));

    private static Map<String, List<String>> papers(Map<String, List<String>> first) {
        var m = new HashMap<>(first);
        m.put("Netherlands", List.of("De Middenstip", "Langs de Lijn", "Voetbalochtend"));
        m.put("Portugal", List.of("A Grande Área", "Diário do Relvado", "Apito Final"));
        m.put("Belgium", List.of("De Aftrap", "Le Coup d'Envoi", "Sportzaterdag"));
        m.put("Turkey", List.of("Orta Saha", "Son Düdük", "Tribün Günlüğü"));
        m.put("Scotland", List.of("The Touchline North", "Saturday Terrace", "The Final Whistle Scotland"));
        m.put("Austria", List.of("Das Strafraumblatt", "Abpfiff", "Rot-Weiß-Ball"));
        m.put("Switzerland", List.of("Anstoss Schweiz", "Le Rond Central", "Matchtag"));
        m.put("Greece", List.of("I Kerkida", "To Teleftaio Sfyrigma", "Mikri Periochi"));
        m.put("Denmark", List.of("Midterlinjen", "Sidste Fløjt", "Tribunen"));
        m.put("Norway", List.of("Midtbanen", "Sluttsignal", "Tribunenytt"));
        m.put("Sweden", List.of("Mittcirkeln", "Slutsignalen", "Läktarbladet"));
        m.put("Poland", List.of("Pole Karne", "Ostatni Gwizdek", "Trybuna Kibica"));
        m.put("Czech Republic", List.of("Střed Hřiště", "Poslední Hvizd", "Tribuna Dnes"));
        m.put("Croatia", List.of("Kazneni Prostor", "Zadnji Zvižduk", "Sjeverna Tribina"));
        return Map.copyOf(m);
    }

    @Transactional
    public void begin(Career c) {
        if (db.queryForObject("select count(*) from journalist where career_id = ?", Integer.class, c.id) > 0) return;
        var r = new SplittableRandom(c.seed * 431 + 11);
        Set<String> used = new HashSet<>(db.queryForList("select name from manager where career_id = ?", String.class, c.id));
        var mine = c.seats.stream().filter(x -> !c.shared()).findFirst().map(Career.Seat::clubId);
        for (String country : Names.COUNTRIES) {
            var papers = PAPERS.get(country);
            for (int i = 0; i < Math.min(12, 2 * papers.size()); i++)
                db.update("insert into journalist (career_id, country, name, publication, reputation, favourite, manner, club_id) values (?,?,?,?,?,?,?,?)", c.id, country, Names.next(country, r, used), papers.get(i % papers.size()), Math.clamp(.55 + .2 * r.nextGaussian(), .1, .95), Topic.values()[i % Topic.values().length].name(), Manner.values()[r.nextInt(3)].name(), i < 2 && mine.isPresent() && country.equals(db.queryForObject("select country from club where id = ?", String.class, mine.get())) ? mine.get() : null);
        }
    }

    // ------------------------------------------------------------------ supporters

    private record Fans(Supporters s, double reputation, String name) {}

    private Map<Long, Fans> fans(Career c) {
        Map<Long, Fans> out = new HashMap<>();
        db.query("select w.club_id, w.mood, w.manager_standing, w.ticket, k.reputation, k.name from club_state w join club k on k.id = w.club_id where w.career_id = ?", rs -> { out.put(rs.getLong(1), new Fans(new Supporters(rs.getDouble(2), rs.getDouble(3), rs.getDouble(4)), rs.getDouble(5), rs.getString(6))); }, c.id);
        return out;
    }

    private void save(Career c, Map<Long, Supporters> changed) { db.batchUpdate("update club_state set mood = ?, manager_standing = ? where career_id = ? and club_id = ?", changed.entrySet().stream().map(e -> new Object[]{e.getValue().mood(), e.getValue().manager(), c.id, e.getKey()}).toList()); }

    public record Finished(FixtureRow fixture, int home, int away, double homeXg, double awayXg, double rivalry, double importance) {}

    /** Call once results and player statistics are stored. */
    public void afterMatches(Career c, List<Finished> matches) {
        begin(c);
        var all = fans(c);
        Map<Long, Supporters> changed = new HashMap<>();
        for (Finished m : matches) {
            FixtureRow f = m.fixture;
            Fans h = all.get(f.homeId()), a = all.get(f.awayId());
            if (h == null || a == null) continue;
            double expected = 1 / (1 + Math.exp(-(h.reputation - a.reputation + (f.neutral() ? 0 : 2.5)) / 6.5)), points = m.home > m.away ? 1 : m.home == m.away ? 1 / 3.0 : 0, other = m.home < m.away ? 1 : m.home == m.away ? 1 / 3.0 : 0;
            // A draw counts a third, so expectations lie a little lower too.
            changed.put(f.homeId(), h.s.after(new Supporters.Match(expected * .92, points, m.home - m.away, m.homeXg, m.rivalry, m.importance)));
            changed.put(f.awayId(), a.s.after(new Supporters.Match((1 - expected) * .92, other, m.away - m.home, m.awayXg, m.rivalry, m.importance)));
            if (c.human(f.homeId()) || c.human(f.awayId())) for (long k : new long[]{f.homeId(), f.awayId()}) c.as(k, () -> report(c, m, h, a));
            else if (m.rivalry >= .9) rivalry(c, m, h.name, a.name);
        }
        save(c, changed);
        milestones(c, matches.stream().map(m -> m.fixture.id()).toArray(Long[]::new));
    }

    /** Once a month: the table, transfers, prices and the club's own talents. */
    private void month(Career c) {
        LocalDate from = c.today.minusMonths(1);
        Map<Long, Double> bought = new HashMap<>(), young = new HashMap<>();
        db.query("select club, sum(q) from (select d.buyer club, (x.ability - k.reputation + 2) / 12.0 q from deal d join career_player x on x.career_id = d.career_id and x.player_id = d.player_id join club k on k.id = d.buyer where d.career_id = ? and d.stage = 'COMPLETED' and d.kind <> 'RENEWAL' and d.changed >= ? union all select d.seller, -(x.ability - k.reputation + 2) / 12.0 from deal d join career_player x on x.career_id = d.career_id and x.player_id = d.player_id join club k on k.id = d.seller where d.career_id = ? and d.stage = 'COMPLETED' and d.kind = 'TRANSFER' and d.changed >= ?) q group by club",
                rs -> { bought.put(rs.getLong(1), Math.clamp(rs.getDouble(2), -1, 1)); }, c.id, from, c.id, from);
        db.query("select m.club_id, sum(m.minutes) filter (where p.dob > f.match_date - interval '22 years')::float / greatest(1, sum(m.minutes)) from player_match m join fixture f on f.id = m.fixture_id join competition_season s on s.id = m.season_id join player p on p.id = m.player_id where s.career_id = ? and f.match_date >= ? group by m.club_id", rs -> { young.put(rs.getLong(1), rs.getDouble(2)); }, c.id, from);
        var all = fans(c);
        Map<Long, Supporters> changed = new HashMap<>();
        for (var p : managers.table(c)) {
            if (p.played() < 4) continue;
            changed.put(p.club(), all.get(p.club()).s.month((p.expected() - p.position()) / (double) p.clubs(), bought.getOrDefault(p.club(), 0.0), young.getOrDefault(p.club(), 0.0), p.id().youth()));
        }
        save(c, changed);
        c.each(() -> feeling(c, all.get(c.clubId).s, changed.get(c.clubId)));
    }

    private void feeling(Career c, Supporters before, Supporters now) {
        // Only a change since the last story is news.
        String title = now == null ? null : "Supporters are " + now.words().toLowerCase(), told = db.queryForList("select title from news where seat_id = ? and kind = 'SUPPORTERS' and club_id = ? order by id desc limit 1", String.class, c.seat, c.clubId).stream().findFirst().orElse(null);
        if (now != null && !title.equals(told) && (told != null || !before.words().equals(now.words()))) desk.tell(c, "SUPPORTERS", c.clubId, "supporters:" + c.today, title, now.onManager() + ". " + reasons(c, now).stream().findFirst().map(x -> x + ".").orElse(""), null);
    }

    private List<String> reasons(Career c, Supporters s) {
        List<String> l = new ArrayList<>();
        managers.table(c).stream().filter(x -> x.club() == c.clubId && x.played() >= 4).findFirst().ifPresent(p -> {
            int d = p.expected() - p.position();
            l.add(d >= 3 ? "The team is higher than anyone expected" : d <= -3 ? "The team is lower than expected" : "The league position is about what they expected");
        });
        // Early in a season the last one is still what people talk about.
        if (l.isEmpty()) db.queryForList("select h.final_position, me.season_target from career c join seat me on me.career_id = c.id join competition_season s on s.career_id = c.id and s.season_year = c.season_year - 1 join competition q on q.id = s.competition_id and q.type = 'LEAGUE' join season_history h on h.season_id = s.id and h.club_id = me.club_id where me.id = ? and me.season_target is not null", c.seat).forEach(x -> {
            int place = ((Number) x.get("final_position")).intValue(), target = ((Number) x.get("season_target")).intValue();
            l.add("Last season ended in " + SeasonService.ordinal(place) + " place" + (place - target >= 3 ? ", far from the " + SeasonService.ordinal(target) + " place they hoped for" : target - place >= 3 ? ", better than the " + SeasonService.ordinal(target) + " place they expected" : ", about what they expected"));
        });
        var last = db.queryForList("select sign(case when f.home_id = ? then r.home_goals - r.away_goals else r.away_goals - r.home_goals end)::int from fixture f join match_result r on r.fixture_id = f.id join competition_season s on s.id = f.season_id where s.career_id = ? and (f.home_id = ? or f.away_id = ?) and f.match_date > ? order by f.match_date desc limit 6", Integer.class, c.clubId, c.id, c.clubId, c.clubId, c.today.minusDays(60));
        long lost = last.stream().filter(x -> x < 0).count(), won = last.stream().filter(x -> x > 0).count();
        if (last.size() >= 5 && lost >= 4) l.add("The team lost " + lost + " of the last " + last.size() + " matches"); else if (last.size() >= 5 && won >= 4) l.add("The team won " + won + " of the last " + last.size() + " matches");
        if (s.ticket() > 1.1) l.add("Many find the tickets too expensive"); else if (s.ticket() < .92) l.add("They like the low ticket prices");
        for (var row : db.queryForList("select h.name home, a.name away, h.code hc, a.code ac, h.id home_id, r.home_goals hg, r.away_goals ag from fixture f join match_result r on r.fixture_id = f.id join competition_season s on s.id = f.season_id join club h on h.id = f.home_id join club a on a.id = f.away_id where s.career_id = ? and (f.home_id = ? or f.away_id = ?) and f.match_date > ? order by f.match_date desc", c.id, c.clubId, c.clubId, c.today.minusDays(60))) {
            var k = Rivalries.between((String) row.get("hc"), (String) row.get("ac"));
            if (k.isEmpty() || k.get().strength() < .6) continue;
            boolean home = ((Number) row.get("home_id")).longValue() == c.clubId;
            int margin = (((Number) row.get("hg")).intValue() - ((Number) row.get("ag")).intValue()) * (home ? 1 : -1);
            if (margin != 0) { l.add((margin > 0 ? "They still enjoy the win against " : "The defeat by ") + row.get(home ? "away" : "home") + (margin > 0 ? "" : " still hurts")); break; }
        }
        return l;
    }

    public record SupportersView(String mood, String manager, double ticket, List<String> reasons, List<Map<String, Object>> rivals) {}

    public SupportersView supporters(Career c) {
        Supporters s = fans(c).get(c.clubId).s;
        String code = db.queryForObject("select code from club where id = ?", String.class, c.clubId);
        List<Map<String, Object>> rivals = new ArrayList<>();
        for (var r : Rivalries.KNOWN) if (r.a().equals(code) || r.b().equals(code)) {
            Map<String, Object> m = new LinkedHashMap<>(sql.one("Club", "select id club_id, name club from club where code = ?", r.a().equals(code) ? r.b() : r.a()));
            m.put("strength", r.strength());
            m.put("name", r.name());
            rivals.add(m);
        }
        rivals.sort(Comparator.comparingDouble(m -> -(double) m.get("strength")));
        return new SupportersView(s.words(), s.onManager(), s.ticket(), reasons(c, s), rivals);
    }

    /** @param level compared with the usual price */
    @Transactional
    public SupportersView price(Career c, double level) {
        if (!(level >= .7 && level <= 1.5)) throw ApiException.invalid("Ticket prices can be between 70% and 150% of the usual level");
        // The stored match must show the crowd it was played in front of.
        if (db.queryForObject("select count(*) from live_match l join fixture f on f.id = l.fixture_id where l.career_id = ? and (f.home_id = ? or f.away_id = ?)", Integer.class, c.id, c.clubId, c.clubId) > 0) throw ApiException.conflict("Finish the match in progress first");
        db.update("update club_state set ticket = ? where career_id = ? and club_id = ?", level, c.id, c.clubId);
        return supporters(c);
    }

    // ------------------------------------------------------------------ stories

    private String line(Finished m, Fans h, Fans a) { return h.name + " " + m.home + "-" + m.away + " " + a.name; }

    private void report(Career c, Finished m, Fans h, Fans a) {
        FixtureRow f = m.fixture;
        boolean home = f.homeId() == c.clubId;
        List<String> s = new ArrayList<>();
        var goals = db.queryForList("select p.name || case when count(*) > 1 then ' (' || count(*) || ')' else '' end from match_event e join player p on p.id = e.player_id where e.fixture_id = ? and e.type in ('SHOT', 'PENALTY', 'HEADER') and e.outcome = 'GOAL' group by p.name order by min(e.period), min(e.second)", String.class, f.id());
        if (goals.isEmpty()) goals = db.queryForList("select p.name || case when m.goals > 1 then ' (' || m.goals || ')' else '' end from player_match m join player p on p.id = m.player_id where m.fixture_id = ? and m.goals > 0 order by m.goals desc", String.class, f.id());
        if (!goals.isEmpty()) s.add("Scorers: " + String.join(", ", goals) + ".");
        var best = db.queryForMap("select p.name, m.rating from player_match m join player p on p.id = m.player_id where m.fixture_id = ? order by m.rating desc, p.id limit 1", f.id());
        s.add(best.get("name") + " was the best player on the pitch.");
        double mine = home ? m.homeXg : m.awayXg, theirs = home ? m.awayXg : m.homeXg;
        int gd = (home ? 1 : -1) * (m.home - m.away);
        if (gd > 0 && mine < theirs - .4) s.add("The other side had the better chances."); else if (gd < 0 && mine > theirs + .4) s.add("They created enough to win it."); else if (gd == 0 && Math.abs(mine - theirs) > .8) s.add((mine > theirs) == home ? h.name + " will feel they should have won." : a.name + " will feel they should have won.");
        String derby = Rivalries.between(code(f.homeId()), code(f.awayId())).map(Rivalries.Rivalry::name).orElse(null);
        String us = home ? h.name : a.name, them = home ? a.name : h.name;
        String title = gd >= 3 ? us + " overwhelm " + them : gd > 0 ? derby != null ? us + " win the " + derby : m.rivalry > .5 ? us + " beat their rivals" : us + " beat " + them : gd == 0 ? "Honours even between " + h.name + " and " + a.name : gd <= -3 ? us + " taken apart by " + them : derby != null ? us + " lose the " + derby : us + " beaten by " + them;
        desk.tell(c, "REPORT", c.clubId, "fixture:" + f.id(), title, line(m, h, a) + ". " + String.join(" ", s), f.id());
    }

    private String code(long club) { return db.queryForObject("select code from club where id = ?", String.class, club); }

    private void rivalry(Career c, Finished m, String home, String away) {
        String name = Rivalries.between(code(m.fixture.homeId()), code(m.fixture.awayId())).map(Rivalries.Rivalry::name).orElse(null);
        String winner = m.home > m.away ? home : m.away > m.home ? away : null;
        desk.tell(c, "RIVALRY", m.fixture.homeId(), "fixture:" + m.fixture.id(), winner == null ? "No winner " + (name == null ? "between old rivals" : "in the " + name) : winner + (name == null ? " win against their old rivals" : " win the " + name), home + " " + m.home + "-" + m.away + " " + away + ".", m.fixture.id());
    }

    private void milestones(Career c, Long[] fixtures) {
        db.query("""
                select p.id, p.name, k.name club, k.id club_id, sum(m.goals) goals, sum(m.goals) filter (where m.fixture_id = any(?)) today, max(m.fixture_id) filter (where m.fixture_id = any(?)) fixture
                from player_match m join player p on p.id = m.player_id join competition_season s on s.id = m.season_id join club k on k.id = m.club_id
                where s.career_id = ? and s.season_year = ? and p.id in (select player_id from player_match where fixture_id = any(?) and goals > 0) group by p.id, k.id""", rs -> {
            int goals = rs.getInt("goals"), today = rs.getInt("today"), mark = goals / 10 * 10;
            if (mark >= 10 && goals - today < mark && (mark >= 20 || c.human(rs.getLong("club_id")))) desk.tell(c, "MILESTONE", rs.getLong("club_id"), "player:" + rs.getLong("id") + ":goals:" + c.seasonYear + ":" + mark, rs.getString("name") + " reaches " + mark + " goals", "The " + rs.getString("club") + " player has " + goals + " this season.", null);
        }, fixtures, fixtures, c.id, c.seasonYear, fixtures);
        db.query("""
                select p.id, p.name, k.name club, k.id club_id, extract(year from age(f.match_date, p.dob))::int age, m.fixture_id, m.goals from player_match m join player p on p.id = m.player_id join fixture f on f.id = m.fixture_id join club k on k.id = m.club_id join career_player x on x.career_id = ? and x.player_id = p.id
                where m.fixture_id = any(?) and p.dob > f.match_date - interval '20 years' and (m.goals > 0 or m.club_id = any(?) and m.started) and (m.club_id = any(?) or x.potential >= 82)""", rs -> {
            boolean goal = rs.getInt("goals") > 0;
            if (db.queryForObject("select count(*) from player_match m join competition_season s on s.id = m.season_id where s.career_id = ? and m.player_id = ? and m.fixture_id <> ? and (? and m.goals > 0 or not ? and m.started)", Integer.class, c.id, rs.getLong("id"), rs.getLong("fixture_id"), goal, goal) == 0)
                desk.tell(c, "YOUTH", rs.getLong("club_id"), "player:" + rs.getLong("id") + (goal ? ":firstgoal" : ":firststart"), rs.getString("name") + (goal ? " scores a first goal at " : " starts at ") + rs.getInt("age"), goal ? "The young " + rs.getString("club") + " player announces himself.".replace("himself", "their arrival") : "A first start for the " + rs.getString("club") + " talent.", rs.getLong("fixture_id"));
        }, c.id, fixtures, c.humans(), c.humans());
    }

    /** Called every night, after the market and the managers. */
    void day(Career c) {
        begin(c);
        if (c.today.getDayOfMonth() == 1) {
            month(c);
            if (c.today.getMonthValue() == 1 || c.today.getMonthValue() == 7) c.each(() -> finances(c));
        }
        // Two of the day's rumours at most: about the user's club first, then the biggest names.
        Plans.hashed(db, () -> db.query("select r.id, r.title, r.body, d.buyer from rumour r join deal d on d.id = r.deal_id join career_player x on x.career_id = r.career_id and x.player_id = r.player_id where r.career_id = ? and r.day >= ? and (x.club_id = any(?) or d.buyer = any(?) or x.value > 25000000) order by (x.club_id = any(?) or d.buyer = any(?)) desc, x.value desc, r.id limit 2",
                rs -> { desk.tell(c, "RUMOUR", rs.getLong(4), "rumour:" + rs.getLong(1), rs.getString(2), rs.getString(3), null); }, c.id, c.today.minusDays(1), c.humans(), c.humans(), c.humans(), c.humans()));
        db.query("select d.id, p.name, d.buyer, b.name buyer_name, s.name seller_name, (d.offer->>'fee')::bigint fee from deal d join player p on p.id = d.player_id join club b on b.id = d.buyer join club s on s.id = d.seller where d.career_id = ? and d.stage = 'COMPLETED' and d.kind = 'TRANSFER' and d.changed >= ? and d.buyer <> all(?) and d.seller <> all(?) and (d.offer->>'fee')::bigint >= 20000000 order by d.id",
                rs -> { desk.tell(c, "TRANSFER", rs.getLong("buyer"), "deal:" + rs.getLong("id"), rs.getString("name") + " joins " + rs.getString("buyer_name"), String.format(Locale.ROOT, "%s receive about €%.0fm.", rs.getString("seller_name"), rs.getLong("fee") / 1e6), null); }, c.id, c.today.minusDays(1), c.humans(), c.humans());
    }

    /** The papers on the eve of the match of the manager who is looking. */
    void eve(Career c) { next(c).filter(f -> f.matchDate().equals(c.today.plusDays(1))).ifPresent(f -> preview(c, f)); }

    private void finances(Career c) {
        var m = db.queryForMap("select coalesce(sum(amount) filter (where amount > 0), 0) earned, coalesce(-sum(amount) filter (where amount < 0), 0) spent from ledger where career_id = ? and club_id = ? and kind <> 'OPENING' and day > ?", c.id, c.clubId, c.today.minusMonths(6));
        long in = ((Number) m.get("earned")).longValue(), out = ((Number) m.get("spent")).longValue();
        if (in + out == 0) return;
        desk.tell(c, "FINANCE", c.clubId, "ledger:" + c.clubId + ":" + c.today, in >= out ? "Your club makes a profit" : "Your club spends more than it earns", String.format(Locale.ROOT, "In six months it earned €%.1fm and spent €%.1fm.", in / 1e6, out / 1e6), null);
    }

    private Optional<FixtureRow> next(Career c) { return db.query("select f.* from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.status in ('SCHEDULED', 'POSTPONED') and (f.home_id = ? or f.away_id = ?) and f.match_date >= ? order by f.match_date limit 1", ResultService.FIXTURE, c.id, c.clubId, c.clubId, c.today).stream().findFirst(); }

    private Optional<FixtureRow> last(Career c, LocalDate before) { return db.query("select f.* from fixture f join competition_season s on s.id = f.season_id join match_result r on r.fixture_id = f.id where s.career_id = ? and (f.home_id = ? or f.away_id = ?) and f.match_date < ? order by f.match_date desc limit 1", ResultService.FIXTURE, c.id, c.clubId, c.clubId, before).stream().findFirst(); }

    private String standing(FixtureRow f, long club) {
        return db.queryForList("select l.position from league_standing l join competition_season s on s.id = l.season_id join competition q on q.id = s.competition_id and q.type = 'LEAGUE' join fixture f on f.id = ? join competition_season t on t.id = f.season_id where l.club_id = ? and s.career_id = t.career_id and s.season_year = t.season_year and l.played >= 3", Integer.class, f.id(), club).stream().findFirst().map(p -> SeasonService.ordinal(p) + " in the league").orElse(null);
    }

    private void preview(Career c, FixtureRow f) {
        long them = f.homeId() == c.clubId ? f.awayId() : f.homeId();
        String us = name(c.clubId), other = name(them);
        List<String> s = new ArrayList<>();
        String a = standing(f, c.clubId), b = standing(f, them);
        if (a != null && b != null) s.add(us + " are " + a + ", " + other + " are " + b + ".");
        var met = db.queryForList("select f.home_id, r.home_goals, r.away_goals from fixture f join match_result r on r.fixture_id = f.id join competition_season s on s.id = f.season_id where s.career_id = ? and ((f.home_id = ? and f.away_id = ?) or (f.home_id = ? and f.away_id = ?)) order by f.match_date desc limit 1", c.id, c.clubId, them, them, c.clubId);
        if (!met.isEmpty()) { var r = met.getFirst(); s.add("The last meeting ended " + r.get("home_goals") + "-" + r.get("away_goals") + " at " + name(((Number) r.get("home_id")).longValue()) + "."); }
        db.queryForList("select p.name, sum(m.goals) goals from player_match m join player p on p.id = m.player_id join competition_season s on s.id = m.season_id join career_player x on x.career_id = s.career_id and x.player_id = p.id and x.club_id = m.club_id where s.career_id = ? and s.season_year = ? and m.club_id = ? group by p.id having sum(m.goals) >= 3 order by sum(m.goals) desc, p.id limit 1", c.id, c.seasonYear, them)
                .forEach(r -> s.add(r.get("name") + " has " + r.get("goals") + " goals for them this season."));
        var k = Rivalries.between(code(f.homeId()), code(f.awayId()));
        String title = k.filter(x -> x.strength() >= .5).map(x -> x.name() != null ? "Tomorrow: the " + x.name() : "Old rivals meet: " + us + " against " + other).orElse(us + (f.homeId() == c.clubId ? " receive " : " travel to ") + other);
        desk.tell(c, "PREVIEW", c.clubId, "fixture:" + f.id(), title, s.isEmpty() ? "The season is young and neither side has shown much yet." : String.join(" ", s), f.id());
    }

    private String name(long club) { return db.queryForObject("select name from club where id = ?", String.class, club); }

    /** Looks back at the season that has just ended, from its permanent record. */
    void newSeason(Career c) {
        int year = c.seasonYear - 1;
        for (var row : db.queryForList("select s.id, s.name, k.name champion, h.points, (select p.name || ' (' || a.total || ')' from season_award a join player p on p.id = a.player_id where a.season_id = s.id and a.kind = 'GOALS' and a.rank = 1) scorer, (select string_agg(x.name, ', ' order by x.name) from season_history y join club x on x.id = y.club_id where y.season_id = s.id and y.relegated) down, h.club_id from season_history h join competition_season s on s.id = h.season_id join competition q on q.id = s.competition_id and q.type = 'LEAGUE' join club k on k.id = h.club_id where s.career_id = ? and s.season_year = ? and h.champion", c.id, year))
            desk.tell(c, "SEASON_REVIEW", ((Number) row.get("club_id")).longValue(), "season:" + row.get("id"), row.get("name") + ": the season in review", row.get("champion") + " finished first with " + row.get("points") + " points." + (row.get("scorer") == null ? "" : " Top scorer: " + row.get("scorer") + ".") + (row.get("down") == null ? "" : " Relegated: " + row.get("down") + "."), null);
        // Summer takes the edge off strong feelings.
        db.update("update club_state set mood = mood + (0.55 - mood) * 0.35, manager_standing = manager_standing + (0.55 - manager_standing) * 0.25 where career_id = ?", c.id);
    }

    // ------------------------------------------------------------------ press conferences

    public record Asked(int number, String journalist, String publication, String topic, String text, Long player) {}

    public record Answered(int number, Tone tone, String reaction) {}

    public record Conference(long id, String stage, long fixtureId, LocalDate day, List<Asked> questions, List<Answered> answers) {}

    /** The conference that is due: before the next match, or after the last one until the next day. Null if there is none. */
    @Transactional
    public Conference conference(Career c) {
        begin(c);
        var after = db.query("select f.* from fixture f join competition_season s on s.id = f.season_id join match_result r on r.fixture_id = f.id where s.career_id = ? and (f.home_id = ? or f.away_id = ?) and f.match_date between ? and ? order by f.match_date desc limit 1", ResultService.FIXTURE, c.id, c.clubId, c.clubId, c.today.minusDays(1), c.today).stream().findFirst();
        if (after.isPresent()) return open(c, after.get(), "AFTER");
        return next(c).filter(f -> !f.matchDate().isAfter(c.today.plusDays(2))).map(f -> open(c, f, "BEFORE")).orElse(null);
    }

    private Conference open(Career c, FixtureRow f, String stage) {
        if (db.queryForObject("select count(*) from press_conference where seat_id = ? and fixture_id = ? and stage = ?", Integer.class, c.seat, f.id(), stage) == 0) {
            var r = new SplittableRandom(c.seed * 17 + f.id() * 2 + (stage.equals("AFTER") ? 1 : 0));
            List<Fact> facts = facts(c, f, stage.equals("AFTER"));
            db.update("insert into press_conference (career_id, seat_id, fixture_id, stage, day, questions) values (?,?,?,?,?,?::jsonb)", c.id, c.seat, f.id(), stage, c.today, json.write(Press.questions(facts, room(c), 4, r).toArray(Question[]::new)));
        }
        return view(c, f.id(), stage);
    }

    private List<Journalist> room(Career c) {
        return db.query("select * from journalist where career_id = ? and country = (select country from club where id = ?) order by id", (rs, i) -> new Journalist(rs.getLong("id"), rs.getString("name"), rs.getString("publication"), rs.getDouble("reputation"), Topic.valueOf(rs.getString("favourite")), Manner.valueOf(rs.getString("manner")), rs.getDouble("relation")), c.id, c.clubId);
    }

    private Conference view(Career c, long fixture, String stage) {
        Map<Long, Journalist> who = new HashMap<>();
        // Including those of another country, in case the user has moved since.
        db.query("select * from journalist where career_id = ?", rs -> { who.put(rs.getLong("id"), new Journalist(rs.getLong("id"), rs.getString("name"), rs.getString("publication"), 0, Topic.MATCH, Manner.SOBER, 0)); }, c.id);
        return db.query("select * from press_conference where seat_id = ? and fixture_id = ? and stage = ?", (rs, i) -> new Conference(rs.getLong("id"), stage, fixture, rs.getObject("day", LocalDate.class),
                Arrays.stream(json.read(rs.getString("questions"), Question[].class)).map(q -> new Asked(q.number(), who.get(q.journalist()).name(), who.get(q.journalist()).publication(), q.topic().name(), q.text(), q.player())).toList(),
                rs.getString("answers") == null ? null : List.of(json.read(rs.getString("answers"), Answered[].class))), c.seat, fixture, stage).getFirst();
    }

    private List<Fact> facts(Career c, FixtureRow f, boolean after) {
        List<Fact> l = new ArrayList<>();
        long them = f.homeId() == c.clubId ? f.awayId() : f.homeId();
        String src = "fixture:" + f.id(), other = name(them);
        var rival = Rivalries.between(code(c.clubId), code(them)).filter(x -> x.strength() >= .5);
        LocalDate until = after ? f.matchDate().plusDays(1) : f.matchDate();
        var recent = db.queryForList("select f.id, case when f.home_id = ? then r.home_goals - r.away_goals else r.away_goals - r.home_goals end margin from fixture f join match_result r on r.fixture_id = f.id join competition_season s on s.id = f.season_id where s.career_id = ? and (f.home_id = ? or f.away_id = ?) and f.match_date < ? and f.match_date > ? order by f.match_date desc limit 8", c.clubId, c.id, c.clubId, c.clubId, until, until.minusDays(60));
        if (after) {
            var r = db.queryForMap("select home_goals h, away_goals a from match_result where fixture_id = ?", f.id());
            int h = ((Number) r.get("h")).intValue(), a = ((Number) r.get("a")).intValue(), margin = f.homeId() == c.clubId ? h - a : a - h;
            String score = Math.max(h, a) + "-" + Math.min(h, a);
            l.add(new Fact(rival.isPresent() ? Topic.RIVALRY : Topic.RESULT, .7 + Math.min(.25, .08 * Math.abs(margin)), Integer.signum(margin), null, null, (margin > 0 ? "You won " : margin < 0 ? "You lost " : "You drew ") + score + " against " + (rival.isPresent() ? "your rivals " : "") + other + ".", src));
            db.queryForList("select p.id, p.name, m.rating, m.goals from player_match m join player p on p.id = m.player_id where m.fixture_id = ? and m.club_id = ? and m.minutes >= 45 order by m.rating limit 1", f.id(), c.clubId).stream().filter(x -> ((Number) x.get("rating")).doubleValue() < 6).forEach(x -> l.add(new Fact(Topic.CRITICISM, .6, -1, ((Number) x.get("id")).longValue(), (String) x.get("name"), x.get("name") + " had a poor match against " + other + ".", src)));
            db.queryForList("select p.id, p.name from player_match m join player p on p.id = m.player_id where m.fixture_id = ? and m.club_id = ? and m.reds > 0 limit 1", f.id(), c.clubId).forEach(x -> l.add(new Fact(Topic.SELECTION, .75, -1, ((Number) x.get("id")).longValue(), (String) x.get("name"), x.get("name") + " was sent off against " + other + ".", src)));
        } else {
            String a = standing(f, c.clubId), b = standing(f, them);
            String form = a != null && b != null ? " They are " + b + ", you are " + a + "." : "";
            l.add(rival.isPresent() ? new Fact(Topic.RIVALRY, .8, 0, null, null, "You play " + other + rival.map(x -> x.name() == null ? ", your old rivals." : " in the " + x.name() + ".").orElse(".") + form, src) : new Fact(Topic.MATCH, .4, 0, null, null, "You play " + other + "." + form, src));
            // Someone important sat out the last match although available then and now.
            last(c, f.matchDate()).ifPresent(p -> db.queryForList("select q.id, q.name from (select p.id, p.name, x.ability, row_number() over (order by x.ability desc) n from career_player x join player p on p.id = x.player_id where x.career_id = ? and x.club_id = ? and x.registered and x.suspended_matches = 0 and (x.injured_until is null or x.injured_until <= ?) and x.condition > 0.75 and not 'GK' = any(string_to_array(p.positions, ','))) q where q.n <= 7 and not exists (select 1 from player_match m where m.fixture_id = ? and m.player_id = q.id) order by q.n limit 1", c.id, c.clubId, c.today, p.id())
                    .forEach(x -> l.add(new Fact(Topic.SELECTION, .6, -1, ((Number) x.get("id")).longValue(), (String) x.get("name"), x.get("name") + " did not play against " + name(p.homeId() == c.clubId ? p.awayId() : p.homeId()) + ".", "fixture:" + p.id()))));
            var shapes = db.queryForList("select case when f.home_id = ? then d.home_sheet else d.away_sheet end->'tactic'->>'formation' from match_detail d join fixture f on f.id = d.fixture_id join competition_season s on s.id = f.season_id where s.career_id = ? and (f.home_id = ? or f.away_id = ?) order by f.match_date desc limit 2", String.class, c.clubId, c.id, c.clubId, c.clubId);
            var last = last(c, f.matchDate());
            if (last.isPresent() && shapes.size() == 2 && shapes.get(0) != null && shapes.get(1) != null && !shapes.get(0).equals(shapes.get(1))) l.add(new Fact(Topic.TACTICS, .55, 0, null, null, "You changed from " + shapes.get(1) + " to " + shapes.get(0) + " last time.", "fixture:" + last.get().id()));
        }
        int run = 0;
        if (!recent.isEmpty()) {
            int sign = Integer.signum(((Number) recent.getFirst().get("margin")).intValue());
            for (var x : recent) if (sign != 0 && Integer.signum(((Number) x.get("margin")).intValue()) == sign) run++; else break;
            if (run >= 3) l.add(new Fact(Topic.FORM, .5 + .06 * run, sign, null, null, "You have " + (sign > 0 ? "won " : "lost ") + (run == 8 ? "at least " : "") + run + " in a row.", "fixture:" + recent.getFirst().get("id")));
        }
        // Only what has become public.
        db.queryForList("select r.id, r.title, p.id player, p.name from rumour r join player p on p.id = r.player_id join career_player x on x.career_id = r.career_id and x.player_id = p.id where r.career_id = ? and r.day > ? and x.club_id = ? order by r.certainty desc, r.id desc limit 1", c.id, c.today.minusDays(14), c.clubId)
                .forEach(x -> l.add(new Fact(Topic.TRANSFER, .72, -1, ((Number) x.get("player")).longValue(), (String) x.get("name"), "There are reports: \"" + x.get("title") + "\".", "rumour:" + x.get("id"))));
        db.queryForList("select p.id, p.name, x.contract_until from (select *, row_number() over (order by ability desc) n from career_player where career_id = ? and club_id = ?) x join player p on p.id = x.player_id where x.n <= 14 and x.contract_until < ? order by x.n limit 1", c.id, c.clubId, c.today.plusMonths(9))
                .forEach(x -> l.add(new Fact(Topic.CONTRACT, .45, -1, ((Number) x.get("id")).longValue(), (String) x.get("name"), "The contract of " + x.get("name") + " runs out in " + ((java.sql.Date) x.get("contract_until")).toLocalDate().getMonth().getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH) + ".", "player:" + x.get("id"))));
        double pressure = db.queryForObject("select board_pressure from seat where id = ?", Double.class, c.seat);
        if (pressure > .55) l.add(new Fact(Topic.SPECULATION, .4 + .5 * pressure, -1, null, null, "People say your job is at risk.", "board:" + c.today));
        else db.queryForList("select k.name, v.club_id from vacancy v join club k on k.id = v.club_id where v.career_id = ? and v.asked limit 1", c.id).forEach(x -> l.add(new Fact(Topic.SPECULATION, .8, -1, null, null, "You are linked with the job at " + x.get("name") + ".", "vacancy:" + x.get("club_id"))));
        // Subjects from the last conference are old news unless they weigh heavily.
        Set<String> old = new HashSet<>();
        db.queryForList("select questions::text from press_conference where seat_id = ? order by id desc limit 2", String.class, c.seat).forEach(q -> { for (Question x : json.read(q, Question[].class)) old.add(x.topic() + ":" + (x.player() == null ? x.source() : x.player())); });
        // The match itself always comes up, before and after.
        l.removeIf(x -> !x.source().equals(src) && old.contains(x.topic() + ":" + (x.player() == null ? x.source() : x.player())));
        return l;
    }

    public record Reply(int number, Tone tone) {}

    /** Unanswered questions are left to the assistant: nothing gained, a little goodwill lost. */
    @Transactional
    public Conference answer(Career c, long id, List<Reply> replies) {
        var row = db.queryForList("select fixture_id, stage, questions::text q, answers::text a from press_conference where id = ? and seat_id = ?", id, c.seat).stream().findFirst().orElseThrow(() -> ApiException.notFound("Press conference"));
        if (row.get("a") != null) throw ApiException.conflict("This press conference is over");
        Question[] questions = json.read((String) row.get("q"), Question[].class);
        Map<Integer, Tone> tones = new HashMap<>();
        for (Reply r : replies) if (r.tone == null || r.number < 0 || r.number >= questions.length || tones.put(r.number, r.tone) != null) throw ApiException.invalid("Answer each question once");
        List<Tone> before = new ArrayList<>();
        db.queryForList("select answers::text from press_conference where seat_id = ? and answers is not null order by id desc limit 3", String.class, c.seat).forEach(a -> { for (Answered x : json.read(a, Answered[].class)) before.add(x.tone); });
        double standing = fans(c).get(c.clubId).s.manager();
        List<Answered> out = new ArrayList<>();
        double squad = 0, supporters = 0, board = 0;
        for (Question q : questions) {
            Tone tone = tones.get(q.number());
            if (tone == null) { relation(q.journalist(), -.02); continue; }
            Effect e = Press.answer(q, tone, q.player() == null ? null : people.character(c, q.player()), standing, Collections.frequency(before, tone) / 2);
            before.add(tone);
            squad += e.squad(); supporters += e.supporters(); board += e.board();
            if (q.player() != null) people.heard(c, q.player(), e.trust(), 0);
            relation(q.journalist(), e.press());
            out.add(new Answered(q.number(), tone, e.reason()));
            // Only pointed answers make a story, told in the journalist's own way.
            if (tone == Tone.CRITICAL || tone == Tone.DEFENSIVE && q.mood() < 0) headline(c, id, q, tone);
        }
        people.heard(c, null, 0, Math.clamp(squad, -.02, .02));
        db.update("update club_state set manager_standing = least(1, greatest(0, manager_standing + ?)) where career_id = ? and club_id = ?", Math.clamp(supporters, -.02, .02), c.id, c.clubId);
        db.update("update seat set board_pressure = least(1, greatest(0, board_pressure + ?)) where id = ?", Math.clamp(board, -.015, .015), c.seat);
        db.update("update press_conference set answers = ?::jsonb where id = ?", json.write(out.toArray(Answered[]::new)), id);
        return view(c, ((Number) row.get("fixture_id")).longValue(), (String) row.get("stage"));
    }

    private void relation(long journalist, double change) { db.update("update journalist set relation = least(1, greatest(-1, relation + ?)) where id = ?", change, journalist); }

    private void headline(Career c, long conference, Question q, Tone tone) {
        var j = db.queryForMap("select manner, relation from journalist where id = ?", q.journalist());
        boolean loud = j.get("manner").equals("SENSATIONAL") || ((Number) j.get("relation")).doubleValue() < -.3;
        String about = q.player() == null ? "the team" : db.queryForObject("select name from player where id = ?", String.class, q.player());
        String title = tone == Tone.CRITICAL ? c.managerName + (loud ? " turns on " : " critical of ") + about : c.managerName + (loud ? " loses patience with reporters" : " defends " + about);
        db.update("insert into news (career_id, seat_id, news_date, kind, title, body, source, club_id, journalist_id) values (?,?,?,'PRESS',?,?,?,?,?) on conflict do nothing", c.id, c.seat, c.today, title, "Asked at the press conference: \"" + q.text() + "\"", "press:" + conference + ":" + q.number(), c.clubId, q.journalist());
    }

    public List<Map<String, Object>> journalists(Career c) { return sql.rows("select j.id, j.name, j.publication, j.reputation, j.favourite, j.manner, k.name follows, case when j.relation > 0.2 then 'Friendly' when j.relation < -0.2 then 'Hostile' else 'Neutral' end relation from journalist j left join club k on k.id = j.club_id where j.career_id = ? and j.country = (select country from club where id = ?) order by j.reputation desc", c.id, c.clubId); }
}
