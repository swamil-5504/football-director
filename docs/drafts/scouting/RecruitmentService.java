package director.app.world;

import director.app.*;
import director.app.model.Career;
import director.domain.Position;
import director.world.scout.*;
import director.world.scout.Brief.Seen;
import director.world.staff.Employee.Role;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

/** Scouts at work: whom they watch, what the club learns about them and whom they recommend. */
@Service
public class RecruitmentService {
    private final JdbcTemplate db;
    private final Json json;
    private final NewsService news;
    private final StaffService staff;

    public RecruitmentService(JdbcTemplate db, Json json, NewsService news, StaffService staff) { this.db = db; this.json = json; this.news = news; this.staff = staff; }

    private record Job(long scout, String name, String country, double judging, Long player, Brief brief, LocalDate since) {}

    private List<Job> jobs(Career c) {
        Map<Long, Object[]> given = new HashMap<>();
        db.query("select staff_id, player_id, brief, since from scout_assignment where career_id = ? and club_id = ?", rs -> {
            given.put(rs.getLong(1), new Object[]{rs.getObject(2, Long.class), rs.getString(3) == null ? null : json.read(rs.getString(3), Brief.class), rs.getObject(4, LocalDate.class)});
        }, c.id, c.clubId);
        return staff.view(c).people().stream().filter(p -> p.role() == Role.SCOUT).map(p -> {
            Object[] g = given.getOrDefault(p.id(), new Object[3]);
            return new Job(p.id(), p.name(), p.country(), p.level() / 100.0, (Long) g[0], (Brief) g[1], (LocalDate) g[2]);
        }).toList();
    }

    private record Market(Map<Long, Seen> players, Map<String, String> countries, double level) {}

    /** Everyone at another club or without one, as far as the user's club knows them. */
    private Market market(Career c, StaffService.Judge j) {
        Map<Long, Seen> m = new LinkedHashMap<>();
        Map<String, String> countries = new HashMap<>();
        db.query("select code, country from competition where type = 'LEAGUE'", rs -> { countries.put(rs.getString(1), rs.getString(2)); });
        db.query("""
                select x.player_id, x.club_id, q.code, p.positions, extract(year from age(?::date, p.dob))::int age, x.value, x.ability, x.potential
                from career_player x join player p on p.id = x.player_id
                left join (select r.club_id, k.code from competition_registration r join competition_season s on s.id = r.season_id join competition k on k.id = s.competition_id where s.career_id = ? and s.season_year = ? and k.type = 'LEAGUE') q on q.club_id = x.club_id
                where x.career_id = ? and not x.retired and x.club_id is distinct from ? and x.parent_id is distinct from ? order by x.player_id""", rs -> {
            long id = rs.getLong(1);
            Long club = rs.getObject(2, Long.class);
            double ability = rs.getDouble(7);
            m.put(id, new Seen(id, rs.getString(3) == null ? "" : rs.getString(3), SquadService.positions(rs.getString(4)), rs.getInt(5), rs.getLong(6), ability, rs.getDouble(8), j.knowledge(id, club, ability)));
        }, c.today, c.id, c.seasonYear, c.id, c.clubId, c.clubId);
        double level = db.queryForObject("select coalesce(avg(ability), 65) from (select ability from career_player where career_id = ? and club_id = ? order by ability desc limit 11) x", Double.class, c.id, c.clubId);
        return new Market(m, countries, level);
    }

    /** Every Monday, once for each human manager. */
    @Transactional
    public void week(Career c) {
        var jobs = jobs(c).stream().filter(x -> x.player != null || x.brief != null).toList();
        if (jobs.isEmpty()) return;
        var j = staff.judge(c);
        Market m = market(c, j);
        for (Job w : jobs) {
            List<Scouting.Sighting> seen;
            if (w.player != null) {
                Seen p = m.players.get(w.player);
                if (p == null) { stop(c, w, "The player is no longer available to watch."); continue; }
                // One player gets the whole week.
                double k = Knowledge.after(p.knowledge(), 14, w.judging, familiar(w, p.league(), m));
                seen = List.of(new Scouting.Sighting(w.player, k));
                if (k >= .9) stop(c, w, "The report is as complete as it can be.");
            } else {
                double known = w.brief.leagues().isEmpty() ? .5 : w.brief.leagues().stream().mapToDouble(l -> familiar(w, l, m)).average().orElse(.5);
                seen = Scouting.week(w.brief, List.copyOf(m.players.values()), w.judging, known, m.level, m.countries.size(), c.seed * 31 + c.today.toEpochDay() * 101 + w.scout);
            }
            for (var s : seen) {
                Seen p = m.players.get(s.player());
                db.update("insert into player_knowledge values (?,?,?,?,?) on conflict (career_id, club_id, player_id) do update set level = greatest(player_knowledge.level, excluded.level), seen = excluded.seen", c.id, c.clubId, p.id(), s.knowledge(), c.today);
                db.update("insert into scout_report (career_id, club_id, player_id, scout, brief, first_seen, last_seen) values (?,?,?,?,?::jsonb,?,?) on conflict (career_id, club_id, player_id) do update set scout = excluded.scout, brief = coalesce(excluded.brief, scout_report.brief), last_seen = excluded.last_seen",
                        c.id, c.clubId, p.id(), w.name, w.brief == null ? null : json.write(w.brief), c.today, c.today);
                Seen now = new Seen(p.id(), p.league(), p.positions(), p.age(), p.value(), p.ability(), p.potential(), s.knowledge());
                m.players.put(p.id(), now);
                Brief b = w.brief == null ? new Brief(null, null, null, null, null, null) : w.brief;
                boolean before = verdict(b, p, m.level, j) == Scouting.Verdict.SIGN;
                if (!before && verdict(b, now, m.level, j) == Scouting.Verdict.SIGN) {
                    String name = db.queryForObject("select name from player where id = ?", String.class, p.id());
                    Estimate a = j.ability(p.id(), now.knowledge(), p.ability());
                    news.add(c, "SCOUTING", w.name + " recommends " + name, "Ability " + range(a) + ", " + p.age() + " years old. The full report is in Scouting.", null, "scout:" + p.id());
                }
            }
        }
    }

    private void stop(Career c, Job w, String why) {
        db.update("delete from scout_assignment where staff_id = ?", w.scout);
        String name = db.queryForObject("select name from player where id = ?", String.class, w.player);
        news.add(c, "SCOUTING", w.name + " has finished watching " + name, why + " Give " + w.name + " a new assignment.", null, "scout:" + w.player);
    }

    private static double familiar(Job w, String league, Market m) { return w.country.equals(m.countries.get(league)) ? .95 : .4; }

    private static String range(Estimate e) { return e.low() == e.high() ? "" + Math.round(e.low()) : Math.round(e.low()) + "–" + Math.round(e.high()); }

    private static Scouting.Verdict verdict(Brief b, Seen p, double level, StaffService.Judge j) { return Scouting.verdict(score(b, p, level, j), p.knowledge()); }

    private static double score(Brief b, Seen p, double level, StaffService.Judge j) { return Scouting.score(b, p, j.judging(), level, j.seed(p.id())); }

    // ------------------------------------------------------------------ what the user does and sees

    public record Scout(long id, String name, String country, int judging, Brief brief, Long playerId, String player, LocalDate since) {}

    public record League(String code, String name, String country) {}

    public record Report(long id, String name, int age, String positions, String nationality, Long clubId, String club, String league, long value, int wage, LocalDate contractUntil, Estimate ability, Estimate potential, double knowledge, Estimate.Confidence confidence, Scouting.Verdict verdict, int match,
                         String scout, LocalDate lastSeen) {}

    public record View(List<Scout> scouts, List<League> leagues, List<Report> reports, double level) {}

    @Transactional
    public View view(Career c) {
        var j = staff.judge(c);
        Market m = market(c, j);
        List<Report> reports = new ArrayList<>();
        db.query("""
                select r.player_id, p.name, p.positions, p.nationality, x.club_id, coalesce(k.name, 'Free agent') club, x.wage, x.contract_until, r.scout, r.last_seen, r.brief
                from scout_report r join player p on p.id = r.player_id join career_player x on x.career_id = r.career_id and x.player_id = r.player_id left join club k on k.id = x.club_id
                where r.career_id = ? and r.club_id = ? and not r.dismissed""", rs -> {
            Seen p = m.players.get(rs.getLong(1));
            if (p == null) return; // signed or retired since
            Brief b = rs.getString("brief") == null ? new Brief(null, null, null, null, null, null) : json.read(rs.getString("brief"), Brief.class);
            double score = score(b, p, m.level, j);
            reports.add(new Report(p.id(), rs.getString("name"), p.age(), rs.getString("positions"), rs.getString("nationality"), rs.getObject("club_id", Long.class), rs.getString("club"), p.league(), p.value(), rs.getInt("wage"), rs.getObject("contract_until", LocalDate.class),
                    j.ability(p.id(), p.knowledge(), p.ability()), j.potential(p.id(), p.knowledge(), p.ability(), p.potential(), p.age()), p.knowledge(), Estimate.confidence(p.knowledge()), Scouting.verdict(score, p.knowledge()), (int) Math.round(score), rs.getString("scout"), rs.getObject("last_seen", LocalDate.class)));
        }, c.id, c.clubId);
        reports.sort(Comparator.comparing(Report::verdict).thenComparing(r -> -r.match));
        var scouts = jobs(c).stream().map(w -> new Scout(w.scout, w.name, w.country, (int) Math.round(100 * w.judging), w.brief, w.player, w.player == null ? null : db.queryForObject("select name from player where id = ?", String.class, w.player), w.since)).toList();
        return new View(scouts, db.query("select code, name, country from competition where type = 'LEAGUE' order by country, tier", (rs, i) -> new League(rs.getString(1), rs.getString(2), rs.getString(3))), reports.stream().limit(200).toList(), m.level);
    }

    private void scout(Career c, long id) { if (jobs(c).stream().noneMatch(w -> w.scout == id)) throw ApiException.notFound("Scout"); }

    @Transactional
    public void search(Career c, long scout, Brief b) {
        scout(c, scout);
        if (b.minAge() != null && b.maxAge() != null && b.minAge() > b.maxAge()) throw ApiException.invalid("The lowest age is above the highest");
        var known = new HashSet<>(db.queryForList("select code from competition where type = 'LEAGUE'", String.class));
        if (!known.containsAll(b.leagues())) throw ApiException.invalid("Unknown league");
        assign(c, scout, null, b);
    }

    @Transactional
    public void watch(Career c, long scout, long player) {
        scout(c, scout);
        if (db.queryForObject("select count(*) from career_player where career_id = ? and player_id = ? and not retired and club_id is distinct from ? and parent_id is distinct from ?", Integer.class, c.id, player, c.clubId, c.clubId) == 0) throw ApiException.invalid("Scouts watch players of other clubs");
        assign(c, scout, player, null);
    }

    private void assign(Career c, long scout, Long player, Brief b) {
        db.update("insert into scout_assignment (staff_id, career_id, club_id, player_id, brief, since) values (?,?,?,?,?::jsonb,?) on conflict (staff_id) do update set club_id = excluded.club_id, player_id = excluded.player_id, brief = excluded.brief, since = excluded.since",
                scout, c.id, c.clubId, player, b == null ? null : json.write(b), c.today);
    }

    @Transactional
    public void rest(Career c, long scout) { scout(c, scout); db.update("delete from scout_assignment where staff_id = ?", scout); }

    @Transactional
    public void dismiss(Career c, long player) { if (db.update("update scout_report set dismissed = true where career_id = ? and club_id = ? and player_id = ?", c.id, c.clubId, player) == 0) throw ApiException.notFound("Report"); }
}
