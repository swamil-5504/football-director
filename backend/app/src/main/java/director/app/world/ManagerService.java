package director.app.world;

import director.analytics.scouting.*;
import director.app.*;
import director.app.data.Names;
import director.app.model.Career;
import director.app.model.Rows.FixtureRow;
import director.domain.Tactic;
import director.world.manager.*;
import director.world.squad.*;
import director.world.squad.ManagerBrain.Philosophy;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/** AI managers: their teams, their careers, and the boards above them. Humans are judged by the same rules, but always get a warning first. */
@Service
public class ManagerService {
    private final JdbcTemplate db;
    private final Json json;
    private final Sql sql;
    private final NewsService news;
    private final ScoutingService scouting;
    private final Appointments appointments;
    private final Seats seats;
    private final MediaDesk media;

    public ManagerService(JdbcTemplate db, Json json, Sql sql, NewsService news, ScoutingService scouting, Appointments appointments, Seats seats, MediaDesk media) { this.db = db; this.json = json; this.sql = sql; this.news = news; this.scouting = scouting; this.appointments = appointments; this.seats = seats; this.media = media; }

    /** @param club null while without a job */
    public record Boss(long id, Long club, Manager who, LocalDate since, LocalDate until, double pressure) {}

    private List<Boss> bosses(Career c, String where, Object... args) {
        List<Object> a = new ArrayList<>(List.of(c.id));
        a.addAll(List.of(args));
        return db.query("select * from manager where career_id = ? and not retired and " + where + " order by id", (rs, i) -> new Boss(rs.getLong("id"), rs.getObject("club_id", Long.class), json.read(rs.getString("convictions"), Manager.class), rs.getObject("since", LocalDate.class), rs.getObject("contract_until", LocalDate.class), rs.getDouble("pressure")), a.toArray());
    }

    @Transactional
    public void begin(Career c) {
        if (db.queryForObject("select count(*) from manager where career_id = ?", Integer.class, c.id) > 0) return;
        var r = new SplittableRandom(c.seed * 877 + 3);
        Set<String> used = c.seats.stream().map(Career.Seat::managerName).collect(Collectors.toCollection(HashSet::new));
db.update("update seat set manager_reputation = (select reputation - 4 from club where id = seat.club_id), club_since = ? where career_id = ? and manager_reputation is null", c.today, c.id);
        record Row(long id, String country, double rep, String philosophy, double rank, double wealth) {}
        for (Row k : db.query("select k.id, k.country, k.reputation, s.philosophy, percent_rank() over (partition by e.competition_id order by k.reputation) rank, percent_rank() over (order by coalesce(f.balance, 0)) wealth from club k join club_state s on s.club_id = k.id and s.career_id = ? join initial_entry e on e.club_id = k.id join competition q on q.id = e.competition_id and q.type = 'LEAGUE' left join club_finance f on f.career_id = s.career_id and f.club_id = k.id order by k.id",
                (rs, i) -> new Row(rs.getLong(1), rs.getString(2), rs.getDouble(3), rs.getString(4), rs.getDouble(5), rs.getDouble(6)), c.id)) {
            db.update("update club_state set identity = ?::jsonb where career_id = ? and club_id = ?", json.write(Board.identity(k.rank, k.wealth, r)), c.id, k.id);
            if (c.human(k.id)) continue;
            Manager m = Manager.create(Names.next(k.country, r, used), k.country, Philosophy.valueOf(k.philosophy), k.rep + 2.5 * r.nextGaussian(), r);
            add(c, m, k.id, c.today.minusDays(60 + r.nextInt(1400)), LocalDate.of(c.seasonYear + 1 + r.nextInt(3), 6, 30));
        }
        for (int i = 0; i < 36; i++) add(c, Manager.create(Names.next(Names.country(i), r, used), Names.country(i), Philosophy.values()[r.nextInt(6)], 60 + 18 * r.nextDouble(), r), null, c.today, null);
    }

    private void add(Career c, Manager m, Long club, LocalDate since, LocalDate until) { db.update("insert into manager (career_id, club_id, name, convictions, since, contract_until) values (?,?,?,?::jsonb,?,?)", c.id, club, m.name(), json.write(m), since, until); }

    // ------------------------------------------------------------------ matchday

    /** Everything the AI managers of these clubs need to pick their teams. */
    public final class Bench {
        private final Career c;
        private final Map<Long, Boss> bosses = new HashMap<>();
        private final Set<Long> young;

        private Bench(Career c, Set<Long> clubs) {
            this.c = c;
            bosses(c, "club_id = any(?)", (Object) clubs.toArray(new Long[0])).forEach(b -> bosses.put(b.club, b));
            young = new HashSet<>(db.queryForList("select x.player_id from career_player x join player p on p.id = x.player_id where x.career_id = ? and x.club_id = any(?) and p.dob > ?", Long.class, c.id, clubs.toArray(new Long[0]), c.today.minusYears(22)));
        }

        /** The manager in charge. A caretaker plays simple football. */
        Manager who(long club) {
            Boss b = bosses.get(club);
            return b != null ? b.who : new Manager("Caretaker", 45, "England", Philosophy.BALANCED, "4-2-3-1", 0, 0, .4, .3, .5, Manager.Transfers.BALANCED, .7, .2, 60, .4);
        }

        public Tactic tactic(long club, List<SquadPlayer> squad) { return who(club).tactic(squad); }

        public SquadSelector.Selection pick(long club, Tactic t, List<SquadPlayer> squad, double importance) { return who(club).pick(t, squad, importance, young); }

        /** How well the squad knows the manager's ideas: .8 once settled, less in the first months. */
        public double settled(long club) {
            Boss b = bosses.get(club);
            return b == null ? .62 : .8 - .28 * Math.exp(-Math.max(0, ChronoUnit.DAYS.between(b.since, c.today)) / 60.0);
        }

        /** Changes made for the user's team, if enough evidence supports them. */
        public Tactic prepare(FixtureRow f, long club, Tactic t) {
            for (Move m : against(c, f, who(club), club)) t = m.apply(t);
            return t;
        }
    }

    public Bench bench(Career c, Set<Long> clubs) { return new Bench(c, clubs); }

    private List<Move> against(Career c, FixtureRow f, Manager m, long club) {
        if (!c.human(f.homeId()) && !c.human(f.awayId()) || m.adaptability() < .3) return List.of();
        // They watch the human team they are about to meet.
        var them = c.at(f.homeId() == club ? f.awayId() : f.homeId());
        if (them.isEmpty()) return List.of();
        return ideas(c.from(them.get(), () -> scouting.seenByRivals(c, f, club)), m).stream().map(Scout.Suggestion::move).toList();
    }

    private static List<Scout.Suggestion> ideas(Scout.Report r, Manager m) {
        // One match proves nothing. Less thorough managers need clearer signs and change less.
        if (r.matches() < 4) return List.of();
        return r.suggestions().stream().filter(s -> s.confidence() == Scout.Confidence.HIGH || s.confidence() == Scout.Confidence.MEDIUM && m.adaptability() > .5).limit(m.adaptability() > .65 ? 2 : 1).toList();
    }

    public record RivalPlan(String manager, List<Scout.Suggestion> changes, int matchesWatched) {}

    /** What the opposing manager had prepared. Only after the match: before it, the user cannot know. */
    public RivalPlan rivalPlan(Career c, FixtureRow f) {
        if (f.homeId() != c.clubId && f.awayId() != c.clubId) throw ApiException.invalid("That is not one of your matches");
        if (!f.status().equals("COMPLETED")) throw ApiException.conflict("You can see this after the match");
        long them = f.homeId() == c.clubId ? f.awayId() : f.homeId();
        // The one who was in charge that day.
        Boss b = bosses(c, "(club_id = ? and since <= ? or id in (select manager_id from manager_history where club_id = ? and since <= ? and until > ?))", them, f.matchDate(), them, f.matchDate(), f.matchDate()).stream().findFirst().orElse(null);
        if (b == null) return new RivalPlan("Caretaker", List.of(), 0);
        var r = scouting.seenByRivals(c, f, them);
        return new RivalPlan(b.who.name(), b.who.adaptability() < .3 ? List.of() : ideas(r, b.who), r.matches());
    }

    // ------------------------------------------------------------------ boards

    record Place(long club, String name, double rep, int position, int clubs, int played, double recent, boolean danger, Board.Identity id, int expected, double standing, String form) {}

    List<Place> table(Career c) {
        Map<Integer, Map<Long, Double>> strength = new HashMap<>();
        Plans.hashed(db, () -> db.query("select s.competition_id, x.club_id, avg(x.ability) from (select club_id, ability, row_number() over (partition by club_id order by ability desc) n from career_player where career_id = ? and club_id is not null) x join competition_registration r on r.club_id = x.club_id join competition_season s on s.id = r.season_id and s.career_id = ? and s.season_year = ? join competition k on k.id = s.competition_id and k.type = 'LEAGUE' where x.n <= 16 group by 1, 2",
                rs -> { strength.computeIfAbsent(rs.getInt(1), k -> new HashMap<>()).put(rs.getLong(2), rs.getDouble(3)); }, c.id, c.id, c.seasonYear));
        Map<Long, Integer> rank = new HashMap<>();
        strength.values().forEach(m -> rank.putAll(Board.ranks(m)));
        return db.query("select l.*, k.name, k.reputation, b.identity::text identity, b.manager_standing, count(*) over (partition by l.season_id) n, q.lower_id is not null and l.position > count(*) over (partition by l.season_id) - 3 danger from league_standing l join competition_season s on s.id = l.season_id join competition q on q.id = s.competition_id and q.type = 'LEAGUE' join club k on k.id = l.club_id join club_state b on b.career_id = s.career_id and b.club_id = k.id where s.career_id = ? and s.season_year = ? order by l.season_id, l.position", (rs, i) -> {
            String form = rs.getString("form");
            form = form.substring(Math.max(0, form.length() - 5));
            double recent = form.isEmpty() ? .42 : form.chars().mapToDouble(x -> x == 'W' ? 1 : x == 'D' ? 1 / 3.0 : 0).average().orElse(.42);
            var id = rs.getString("identity") == null ? new Board.Identity(.5, .5, .5, Board.Recruitment.VALUE, Board.Money.SOLID) : json.read(rs.getString("identity"), Board.Identity.class);
            int n = rs.getInt("n");
            return new Place(rs.getLong("club_id"), rs.getString("name"), rs.getDouble("reputation"), rs.getInt("position"), n, rs.getInt("played"), recent, rs.getBoolean("danger"), id, Board.expected(rank.getOrDefault(rs.getLong("club_id"), n / 2), n, id.ambition()), rs.getDouble("manager_standing"), form);
        }, c.id, c.seasonYear);
    }

    /** Called every night. */
    void day(Career c) {
        begin(c);
        var r = new SplittableRandom(c.seed * 6_151 + c.today.toEpochDay());
        for (long club : db.queryForList("select club_id from vacancy where career_id = ? and fill_on <= ? order by club_id", Long.class, c.id, c.today)) hire(c, club, r);
        // Every board meets once in four weeks, not all of them on the same day.
        if (c.today.getDayOfWeek() != DayOfWeek.MONDAY || c.today.getMonthValue() == 7 || c.today.getMonthValue() == 8) return;
        long turn = Math.floorMod(c.today.toEpochDay() / 7, 4L);
        Map<Long, Boss> all = bosses(c, "club_id is not null").stream().collect(Collectors.toMap(Boss::club, b -> b));
        for (Place p : table(c)) {
            if (p.club % 4 != turn) continue;
            boolean danger = p.danger && p.expected < p.clubs - 3;
            if (c.human(p.club)) { if (behind(c, p.club)) continue; c.as(p.club, () -> judge(c, p, danger, r)); continue; }
            Boss b = all.get(p.club);
            if (b == null) continue;
            boolean terrible = Board.unacceptable(p.position, p.expected, p.clubs, p.played, p.recent, danger);
            double now = Math.clamp(Board.pressure(b.pressure, p.position, p.expected, p.clubs, p.played, p.recent, p.id.patience(), danger) + .12 * (.55 - p.standing), terrible ? .66 : 0, 1);
            if (now > .62 && b.pressure <= .62) media.tell(c, "SPECULATION", p.club, "manager:" + b.id + ":" + c.today, club(p.club) + " consider the future of " + b.who.name(), "They are " + SeasonService.ordinal(p.position) + ". The board expected around " + SeasonService.ordinal(p.expected) + " place.", null);
            db.update("update manager set pressure = ? where id = ?", now, b.id);
            int weeks = (int) ChronoUnit.WEEKS.between(b.since, c.today);
            // The second terrible review in a row leaves no room for patience.
            if (c.today.getMonthValue() != 6 && (terrible && b.pressure > .62 && weeks >= 14 || r.nextDouble() < Board.dismissal(now, p.played, weeks, p.id.patience()))) leave(c, b, "DISMISSED", "They were " + SeasonService.ordinal(p.position) + "; the club expected around " + SeasonService.ordinal(p.expected) + " place.", r, 1.2);
        }
    }

    /** With matches in hand the table says nothing yet about a manager who is behind the world. */
    private boolean behind(Career c, long club) { return db.queryForObject("select count(*) from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.match_date < ? and f.status in ('SCHEDULED', 'POSTPONED') and (f.home_id = ? or f.away_id = ?)", Integer.class, c.id, c.world, club, club) > 0; }

    private void judge(Career c, Place p, boolean danger, SplittableRandom r) {
        // Nobody is judged by results they had no hand in: not while the assistant runs the team. In June the review of the whole season is still to come.
        boolean inCharge = !c.assisted && c.today.getMonthValue() != 6 && c.at(p.club).filter(s -> !s.away()).isPresent(), terrible = Board.unacceptable(p.position, p.expected, p.clubs, p.played, p.recent, danger);
        double before = db.queryForObject("select board_pressure from seat where id = ?", Double.class, c.seat), now = Math.clamp(Board.pressure(before, p.position, p.expected, p.clubs, p.played, p.recent, p.id.patience(), danger) + .12 * (.55 - p.standing), terrible ? .66 : 0, 1);
        db.update("update seat set board_pressure = ?, season_target = ? where id = ?", now, p.expected, c.seat);
        // The board warns first. It never judges someone whose assistant is running the team.
        int weeks = (int) ChronoUnit.WEEKS.between(db.queryForObject("select coalesce(club_since, date '2000-01-01') from seat where id = ?", LocalDate.class, c.seat), c.today);
        LocalDate warned = db.queryForObject("select final_warning from seat where id = ?", LocalDate.class, c.seat);
        if (inCharge && (terrible && warned != null || before > .62 && r.nextDouble() < Board.dismissal(now, p.played, weeks, p.id.patience()))) {
            review(c, Board.Verdict.DISMISSED, p.position, p.expected, p.form);
            dismiss(c, p.position, p.expected, r);
            return;
        }
        if (inCharge && terrible && weeks >= 14) {
            db.update("update seat set final_warning = ? where id = ?", c.today, c.seat);
            review(c, Board.Verdict.FINAL_WARNING, p.position, p.expected, p.form);
            news.add(c, "BOARD", "Final warning from the board", "You are " + SeasonService.ordinal(p.position) + " and the last five matches brought " + points(p.form) + ". If that has not improved at the next review in four weeks, you will lose your job.", null, "board:" + c.today);
            return;
        }
        if (warned != null && !terrible) {
            db.update("update seat set final_warning = null where id = ?", c.seat);
            news.add(c, "BOARD", "The board withdraws its final warning", "Results have improved enough for you to carry on.", null, "board:" + c.today + ":relief");
        }
        review(c, Board.verdict(now), p.position, p.expected, p.form);
        if (now > .7 && before <= .7) news.add(c, "BOARD", "The board is losing patience", "They expected " + SeasonService.ordinal(p.expected) + " place. You are " + SeasonService.ordinal(p.position) + ".", null, "board:" + c.today);
        else if (now > .55 && before <= .55) news.add(c, "BOARD", "The board is concerned", "Results are below what they expect: around " + SeasonService.ordinal(p.expected) + " place.", null, "board:" + c.today);
        else if (now < .25 && before >= .25) news.add(c, "BOARD", "The board is delighted", "You are ahead of expectations.", null, "board:" + c.today);
    }

    private static String points(String form) {
        int n = form.chars().map(x -> x == 'W' ? 3 : x == 'D' ? 1 : 0).sum();
        return n == 0 ? "no points" : n == 1 ? "one point" : n + " points";
    }

    private void review(Career c, Board.Verdict v, int position, int expected, String form) { db.update("insert into board_review (seat_id, club_id, day, verdict, position, expected, form) values (?,?,?,?,?,?,?)", c.seat, c.clubId, c.today, v.name(), position, expected, form); }

    /** The board ends the user's job. Time stops until they choose one of the clubs that want them. */
    @Transactional
    public void dismiss(Career c, int position, int expected, SplittableRandom r) { dismiss(c, "You were " + SeasonService.ordinal(position) + "; the board expected around " + SeasonService.ordinal(expected) + " place.", r); }

    private void dismiss(Career c, String why, SplittableRandom r) {
        db.update("update seat set dismissed = ?, dismissal = ?, manager_reputation = greatest(45, coalesce(manager_reputation, 65) - 1.5) where id = ?", c.today, why, c.seat);
        news.add(c, "BOARD", club(c.clubId) + " dismiss " + c.managerName, why, null, "board:" + c.today + ":dismissed");
        double mine = db.queryForObject("select manager_reputation from seat where id = ?", Double.class, c.seat);
        // Clubs of the right size: those without a manager first, then those least happy with theirs.
        List<Long> open = db.queryForList("select v.club_id from vacancy v join club k on k.id = v.club_id where v.career_id = ? and k.id <> ? and k.reputation between ? - 12 and ? + 2 order by k.reputation desc limit 4", Long.class, c.id, c.clubId, mine, mine);
        List<Long> offers = new ArrayList<>(open);
        for (Boss b : bosses(c, "club_id is not null").stream().filter(b -> !c.human(b.club)).sorted(Comparator.comparingDouble((Boss b) -> Math.abs(reputation(b.club) - mine + 4) - 14 * b.pressure).thenComparing(Boss::id)).toList()) {
            if (offers.size() >= 3) break;
            leave(c, b, "DISMISSED", "The club wants a new start.", r, 1.2);
            offers.add(b.club);
        }
        for (long k : offers) db.update("update vacancy set asked = true, offered = true, seat_id = ?, fill_on = ? where career_id = ? and club_id = ?", c.seat, c.today.plusDays(7), c.id, k);
    }

    private String club(long id) { return db.queryForObject("select name from club where id = ?", String.class, id); }

    private void leave(Career c, Boss b, String reason, String note, SplittableRandom r, double lost) {
        db.update("insert into manager_history (career_id, manager_id, club_id, since, until, reason, note) values (?,?,?,?,?,?,?)", c.id, b.id, b.club, b.since, c.today, reason, note);
        boolean retires = reason.equals("RETIRED");
        db.update("update manager set club_id = null, contract_until = null, since = ?, pressure = 0.35, retired = ?, convictions = ?::jsonb where id = ?", c.today, retires, json.write(b.who.with(b.who.philosophy(), b.who.reputation() - lost, b.who.tactical())), b.id);
        vacant(c, b.club, r);
        news.add(c, "MANAGER", switch (reason) { case "DISMISSED" -> club(b.club) + " dismiss " + b.who.name(); case "RETIRED" -> b.who.name() + " retires"; case "MOVED" -> b.who.name() + " leaves " + club(b.club); default -> club(b.club) + " and " + b.who.name() + " part ways"; }, note, null, "manager:" + b.id);
    }

    private void vacant(Career c, long club, SplittableRandom r) { db.update("insert into vacancy (career_id, club_id, since, fill_on) values (?,?,?,?) on conflict do nothing", c.id, club, c.today, c.today.plusDays(8 + r.nextInt(12))); }

    private Board.Identity identity(Career c, long club) {
        String s = db.queryForObject("select identity::text from club_state where career_id = ? and club_id = ?", String.class, c.id, club);
        return s == null ? new Board.Identity(.5, .5, .5, Board.Recruitment.VALUE, Board.Money.SOLID) : json.read(s, Board.Identity.class);
    }

    private double reputation(long club) { return db.queryForObject("select reputation from club where id = ?", Double.class, club); }

    private void hire(Career c, long club, SplittableRandom r) {
        // The user has been offered the job and gets until the end of the week.
        if (db.update("update vacancy set offered = false, fill_on = ? where career_id = ? and club_id = ? and offered", c.today.plusDays(1), c.id, club) > 0) return;
        double rep = reputation(club);
        var id = identity(c, club);
        String country = db.queryForObject("select country from club where id = ?", String.class, club);
        Map<Long, Double> clubs = new HashMap<>();
        db.query("select id, reputation from club", rs -> { clubs.put(rs.getLong(1), rs.getDouble(2)); });
        long last = db.queryForList("select manager_id from manager_history where career_id = ? and club_id = ? order by id desc limit 1", Long.class, c.id, club).stream().filter(Objects::nonNull).findFirst().orElse(0L);
        Boss best = null;
        double top = 0;
        for (Boss b : bosses(c, "id <> ?", last)) {
            // Clubs do not poach someone who has only just started.
            if (b.club != null && ChronoUnit.DAYS.between(b.since, c.today) < 270) continue;
            double v = Board.suits(b.who, rep, id, b.club != null, b.club == null ? 0 : clubs.get(b.club));
            if (v < 0) continue;
            v += (b.who.country().equals(country) ? .25 : 0) + .35 * r.nextDouble();
            if (v > top) { top = v; best = b; }
        }
        if (best == null) {
            Set<String> used = new HashSet<>(db.queryForList("select name from manager where career_id = ?", String.class, c.id));
            add(c, Manager.create(Names.next(country, r, used), country, Philosophy.values()[r.nextInt(6)], rep - 2, r), null, c.today, null);
            best = bosses(c, "club_id is null").getLast();
        }
        if (best.club != null) leave(c, best, "MOVED", "The new club is " + club(club) + ".", r, 0);
        db.update("update manager set club_id = ?, since = ?, contract_until = ?, pressure = 0.35 where id = ?", club, c.today, LocalDate.of(c.today.getYear() + (c.today.getMonthValue() > 6 ? 2 : 1) + r.nextInt(2), 6, 30), best.id);
        db.update("update club_state set philosophy = ?, manager_standing = 0.55 where career_id = ? and club_id = ?", best.who.philosophy().name(), c.id, club);
        db.update("delete from vacancy where career_id = ? and club_id = ?", c.id, club);
        news.add(c, "MANAGER", club(club) + " appoint " + best.who.name(), String.join(". ", best.who.description().subList(0, 2)) + ".", null, "manager:" + best.id);
    }

    /** After the season's archive exists: reputations, trends, contracts and retirements. */
    void newSeason(Career c) {
        begin(c);
        var r = new SplittableRandom(c.seed * 9_377 + c.seasonYear);
        record End(long club, int position, int clubs, boolean trophy, boolean up, boolean down) {}
        Map<Long, End> ends = new HashMap<>();
        db.query("select h.club_id, h.final_position, count(*) over (partition by h.season_id) n, h.champion, h.promoted, h.relegated from season_history h join competition_season s on s.id = h.season_id join competition k on k.id = s.competition_id where s.career_id = ? and s.season_year = ? and k.type = 'LEAGUE'",
                rs -> { ends.put(rs.getLong(1), new End(rs.getLong(1), rs.getInt(2), rs.getInt(3), rs.getBoolean(4), rs.getBoolean(5), rs.getBoolean(6))); }, c.id, c.seasonYear - 1);
        Map<Long, Integer> rank = new HashMap<>();
        // Expectation: strength among the clubs that shared the league last season.
        Map<Long, Map<Long, Double>> leagues = new HashMap<>();
        db.query("select h.season_id, h.club_id, k.reputation from season_history h join competition_season s on s.id = h.season_id join competition q on q.id = s.competition_id join club k on k.id = h.club_id where s.career_id = ? and s.season_year = ? and q.type = 'LEAGUE'", rs -> { leagues.computeIfAbsent(rs.getLong(1), x -> new HashMap<>()).put(rs.getLong(2), rs.getDouble(3)); }, c.id, c.seasonYear - 1);
        leagues.values().forEach(m -> rank.putAll(Board.ranks(m)));

        List<Trends.Season> seasons = new ArrayList<>();
        Map<Long, Double> verdicts = new HashMap<>();
        Map<Long, String> failed = new HashMap<>();
        for (Boss b : bosses(c, "club_id is not null")) {
            End e = ends.get(b.club);
            if (e == null) continue;
            int expected = Board.expected(rank.get(b.club), e.clubs, identity(c, b.club).ambition());
            double change = Board.season(e.position, expected, e.clubs, e.trophy, e.up, e.down);
            // Someone who arrived late gets only part of the credit or blame.
            double part = Math.clamp(ChronoUnit.DAYS.between(b.since, c.today) / 300.0, .1, 1);
            Manager m = b.who.with(b.who.philosophy(), b.who.reputation() + change * part, b.who.tactical() + .02 * change * part);
            Manager older = new Manager(m.name(), m.age() + 1, m.country(), m.philosophy(), m.formation(), m.pressing(), m.line(), m.risk(), m.rotation(), m.youth(), m.transfers(), m.flexibility(), m.adaptability(), m.reputation(), m.tactical());
            db.update("update manager set convictions = ?::jsonb where id = ?", json.write(older), b.id);
            if (part > .6) verdicts.put(b.id, Board.verdict(e.position, expected, e.clubs, identity(c, b.club).patience()));
            if (part > .6 && Board.disaster(e.position, expected, e.clubs, e.down) && r.nextDouble() > .4 * identity(c, b.club).patience()) failed.put(b.id, (e.down ? "They were relegated" : "They finished " + SeasonService.ordinal(e.position)) + "; the club expected around " + SeasonService.ordinal(expected) + " place.");
            if (part > .6) seasons.add(new Trends.Season(b.id, m.philosophy(), m.flexibility(), m.reputation(), (expected - e.position) / (double) e.clubs));
        }
        for (var t : Trends.table(seasons)) db.update("insert into tactical_trend values (?,?,?,?,?) on conflict do nothing", c.id, c.seasonYear - 1, t.philosophy().name(), t.managers(), t.success());
        var converts = Trends.converts(seasons, r);
        Map<Philosophy, Long> to = converts.values().stream().collect(Collectors.groupingBy(p -> p, Collectors.counting()));
        for (Boss b : bosses(c, "club_id is not null")) {
            if (converts.containsKey(b.id)) {
                Philosophy p = converts.get(b.id);
                // The squad has to learn the new ideas, so the clock of getting used to them starts again.
                db.update("update manager set convictions = ?::jsonb where id = ?", json.write(b.who.with(p, b.who.reputation(), b.who.tactical())), b.id);
                db.update("update club_state set philosophy = ? where career_id = ? and club_id = ?", p.name(), c.id, b.club);
            }
            if (b.who.age() >= 66 && r.nextDouble() < .25 * (b.who.age() - 65)) leave(c, b, "RETIRED", "After a long career, at the age of " + b.who.age() + ".", r, 0);
            else if (failed.containsKey(b.id)) leave(c, b, "DISMISSED", failed.get(b.id), r, 1.2);
            else if (b.until != null && !b.until.isAfter(c.today)) {
                if (b.pressure > .52) leave(c, b, "CONTRACT_ENDED", "The contract is not renewed.", r, .5);
                else db.update("update manager set contract_until = ? where id = ?", c.today.plusYears(2 + r.nextInt(2)).minusDays(1), b.id);
            }
        }
        to.entrySet().stream().max(Map.Entry.comparingByValue()).filter(e -> e.getValue() >= 3).ifPresent(e -> news.add(c, "TREND", e.getKey().label + " is spreading", e.getValue() + " more managers want to play this way after its success last season.", null, "trend:" + (c.seasonYear - 1)));
        db.update("update manager set pressure = 0.35 where career_id = ?", c.id);
        db.batchUpdate("update manager set pressure = ? where id = ? and club_id is not null and since < ?", verdicts.entrySet().stream().map(e -> new Object[]{e.getValue(), e.getKey(), c.today}).toList());
        c.each(() -> {
            End mine = ends.get(c.clubId);
            if (mine != null) {
                var me = db.queryForMap("select season_target, coalesce(club_since, date '2000-01-01') since from seat where id = ?", c.seat);
                var id = identity(c, c.clubId);
                // Judged by the target the board named during the season.
                int target = me.get("season_target") == null ? Board.expected(rank.get(c.clubId), mine.clubs, id.ambition()) : ((Number) me.get("season_target")).intValue();
                boolean longEnough = ((java.sql.Date) me.get("since")).toLocalDate().isBefore(c.today.minusDays(180));
                // Nobody is satisfied with a relegation, even one they feared.
                double verdict = longEnough ? Math.max(mine.down ? .6 : 0, Board.verdict(mine.position, target, mine.clubs, id.patience())) : .35;
                news.add(c, "BOARD", verdict > .52 ? "The board is disappointed with the season" : verdict < .25 ? "The board praises the season" : "The board has reviewed the season", "They expected around " + SeasonService.ordinal(target) + " place. The team finished " + SeasonService.ordinal(mine.position) + "." + (verdict > .52 ? " They expect a better start next season." : ""), null, "board:" + c.today);
                db.update("update seat set manager_reputation = greatest(45, least(92, coalesce(manager_reputation, 65) + ?)), board_pressure = ? where id = ?", Board.season(mine.position, target, mine.clubs, mine.trophy, mine.up, mine.down), verdict, c.seat);
                boolean out = longEnough && c.at(c.clubId).filter(s -> !s.away()).isPresent() && Board.disaster(mine.position, target, mine.clubs, mine.down);
                review(c, out ? Board.Verdict.DISMISSED : Board.verdict(verdict), mine.position, target, "");
                if (out) dismiss(c, (mine.down ? "The club was relegated" : "The team finished " + SeasonService.ordinal(mine.position)) + "; the board expected around " + SeasonService.ordinal(target) + " place.", r);
            }
            db.update("update seat set final_warning = null where id = ?", c.seat);
        });
    }

    // ------------------------------------------------------------------ screens

    private static String mood(double pressure) { return pressure > .7 ? "In danger" : pressure > .52 ? "Under pressure" : pressure < .25 ? "Very secure" : "Secure"; }

    public record Profile(long id, String name, int age, String country, Long clubId, String club, LocalDate since, String position, double reputation, List<String> style) {}

    public List<Profile> managers(Career c) {
        Map<Long, String> names = new HashMap<>();
        db.query("select id, name from club", rs -> { names.put(rs.getLong(1), rs.getString(2)); });
        return bosses(c, "true").stream().map(b -> new Profile(b.id, b.who.name(), b.who.age(), b.who.country(), b.club, b.club == null ? null : names.get(b.club), b.since, b.club == null ? "Without a club" : mood(b.pressure), b.who.reputation(), b.who.description())).toList();
    }

    public List<Map<String, Object>> history(Career c, long manager) { return sql.rows("select h.club_id, k.name club, h.since, h.until, h.reason, h.note from manager_history h join club k on k.id = h.club_id where h.career_id = ? and h.manager_id = ? order by h.id desc", c.id, manager); }

    /** @param rivals managers the user has met at least twice since both took their jobs, closest contests first */
    public record MyJob(double reputation, String board, int expected, int position, Board.Identity club, LocalDate since, List<Map<String, Object>> rivals, LocalDate finalWarning, List<Map<String, Object>> reviews) {}

    public MyJob job(Career c) {
        begin(c);
        var m = db.queryForMap("select manager_reputation, board_pressure, final_warning, coalesce(club_since, date '2000-01-01') since from seat where id = ?", c.seat);
        Place p = table(c).stream().filter(x -> x.club == c.clubId).findFirst().orElseThrow();
        return new MyJob(((Number) m.get("manager_reputation")).doubleValue(), mood(((Number) m.get("board_pressure")).doubleValue()), p.expected, p.position, p.id, ((java.sql.Date) m.get("since")).toLocalDate(), sql.rows("""
                select g.id manager_id, g.name manager, k.name club, count(*) matches, sum((x.mine > x.theirs)::int) wins, sum((x.mine = x.theirs)::int) draws, sum((x.mine < x.theirs)::int) losses
                from manager g join club k on k.id = g.club_id join lateral (
                    select case when f.home_id = ? then r.home_goals else r.away_goals end mine, case when f.home_id = ? then r.away_goals else r.home_goals end theirs from fixture f join match_result r on r.fixture_id = f.id join competition_season s on s.id = f.season_id
                    where s.career_id = g.career_id and f.match_date >= g.since and f.match_date >= ? and ((f.home_id = ? and f.away_id = g.club_id) or (f.away_id = ? and f.home_id = g.club_id))) x on true
                where g.career_id = ? group by g.id, k.name having count(*) >= 2 order by count(*) desc, abs(sum((x.mine > x.theirs)::int) - sum((x.mine < x.theirs)::int)) limit 5""", c.clubId, c.clubId, m.get("since"), c.clubId, c.clubId, c.id), m.get("final_warning") == null ? null : ((java.sql.Date) m.get("final_warning")).toLocalDate(),
                sql.rows("select v.day, v.verdict, v.position, v.expected, v.form, k.name club from board_review v join club k on k.id = v.club_id where v.seat_id = ? order by v.id desc limit 12", c.seat));
    }

    /** Everything this human has won, at every club: whoever is in charge on the day a competition is decided wins it. */
    public List<Map<String, Object>> trophies(Career c) {
        return sql.rows("""
                select s.id season_id, s.season_year, k.id competition_id, k.code, k.name competition, k.type, k.tier, k.country, w.id club_id, w.name club, d.won_on, h.points
                from competition_season s join competition k on k.id = s.competition_id join club w on w.id = s.winner_id left join season_history h on h.season_id = s.id and h.club_id = w.id
                    cross join lateral (select max(f.match_date) won_on from fixture f where f.season_id = s.id and f.status = 'COMPLETED') d
                where s.career_id = ? and exists (select 1 from (
                    select club_id, since, until from manager_history where seat_id = ? union all
                    select club_id, coalesce(club_since, date '2000-01-01'), coalesce(dismissed, date 'infinity') from seat where id = ?) t where t.club_id = w.id and d.won_on between t.since and t.until)
                order by d.won_on desc, k.type, k.id""", c.id, c.seat, c.seat);
    }

    /** The AI manager makes room for a human who joins the career. */
    void makeRoom(Career c, long club) {
        db.update("delete from vacancy where career_id = ? and club_id = ?", c.id, club);
        for (Boss b : bosses(c, "club_id = ?", club)) {
            db.update("insert into manager_history (career_id, manager_id, club_id, since, until, reason, note) values (?,?,?,?,?,'MOVED','Made room for a new manager.')", c.id, b.id, club, b.since, c.today);
            db.update("update manager set club_id = null, contract_until = null, since = ?, pressure = 0.35 where id = ?", c.today, b.id);
        }
        db.update("update deal set stage = 'COLLAPSED', reason = 'The manager left.', changed = ? where career_id = ? and (buyer = ? or seller = ?) and stage not in ('COMPLETED', 'COLLAPSED')", c.today, c.id, club, club);
        db.update("update seat set manager_reputation = (select reputation - 4 from club where id = seat.club_id), club_since = ? where id = ?", c.today, c.seat);
        db.update("update club_state set philosophy = ?, manager_standing = 0.55 where career_id = ? and club_id = ?", c.style, c.id, club);
    }

    public Board.Identity identityOf(Career c, long club) { return identity(c, club); }

    public List<Map<String, Object>> trends(Career c) { return sql.rows("select season_year, philosophy, managers, success from tactical_trend where career_id = ? order by season_year desc, success desc", c.id); }

    public List<Map<String, Object>> vacancies(Career c) { return sql.rows("select v.club_id, k.name club, k.reputation, v.since, v.fill_on, v.offered and v.seat_id = ? offered, v.asked from vacancy v join club k on k.id = v.club_id where v.career_id = ? order by k.reputation desc", c.seat, c.id); }

    /** Clubs that want the user, best first, with where they stand. */
    public List<Map<String, Object>> offers(Career c) {
        return sql.rows("""
                select v.club_id, k.name club, k.primary_color, k.reputation, q.name league, q.country, l.position, (select count(*) from league_standing x where x.season_id = l.season_id) clubs
                from vacancy v join club k on k.id = v.club_id join league_standing l on l.club_id = k.id join competition_season s on s.id = l.season_id and s.career_id = v.career_id and s.season_year = ? join competition q on q.id = s.competition_id and q.type = 'LEAGUE'
                where v.career_id = ? and v.offered and v.seat_id = ? order by k.reputation desc""", c.seasonYear, c.id, c.seat);
    }

    public record Reply(boolean offered, String reason) {}

    @Transactional
    public Reply apply(Career c, long club) {
        var v = db.queryForList("select asked from vacancy where career_id = ? and club_id = ?", Boolean.class, c.id, club).stream().findFirst().orElseThrow(() -> ApiException.notFound("Vacancy"));
        if (v) throw ApiException.conflict("You have already applied there");
        db.update("update vacancy set asked = true, seat_id = ? where career_id = ? and club_id = ?", c.seat, c.id, club);
        double mine = db.queryForObject("select manager_reputation from seat where id = ?", Double.class, c.seat), rep = reputation(club);
        if (mine < rep - 6) return new Reply(false, "The club is looking for a more experienced manager.");
        if (db.queryForObject("select board_pressure from seat where id = ?", Double.class, c.seat) > .7) return new Reply(false, "Your recent results have put them off.");
        db.update("update vacancy set offered = true, fill_on = ? where career_id = ? and club_id = ?", c.today.plusDays(7), c.id, club);
        return new Reply(true, "The job is yours if you want it. They expect an answer within a week.");
    }

    /** The user moves to another club. The old one looks for a successor like any other. */
    @Transactional
    public void accept(Career c, long club) {
        if (db.queryForObject("select count(*) from vacancy where career_id = ? and club_id = ? and offered and seat_id = ?", Integer.class, c.id, club, c.seat) == 0) throw ApiException.conflict("This club has not offered you the job");
        long old = c.clubId;
        if (db.queryForObject("select count(*) from live_match l join fixture f on f.id = l.fixture_id where l.career_id = ? and (f.home_id in (?, ?) or f.away_id in (?, ?))", Integer.class, c.id, old, club, old, club) > 0) throw ApiException.conflict("Finish the match in progress first");
        db.update("insert into manager_history (career_id, seat_id, club_id, since, until, reason) values (?,?,?,(select coalesce(club_since, ?) from seat where id = ?),?,(select case when dismissed is null then 'MOVED' else 'DISMISSED' end from seat where id = ?))", c.id, c.seat, old, c.today, c.seat, c.today, c.seat);
        // Talks led by the user end with the job.
        db.update("update deal set stage = 'COLLAPSED', reason = 'The manager left.', changed = ? where career_id = ? and (buyer = ? or seller = ?) and stage not in ('COMPLETED', 'COLLAPSED')", c.today, c.id, old, old);
        db.update("delete from set_piece_plan where seat_id = ?", c.seat);
        db.update("delete from training_choice where seat_id = ? and day >= ?", c.seat, c.today);
        db.update("delete from match_plan where seat_id = ? and fixture_id in (select id from fixture where status = 'SCHEDULED')", c.seat);
        db.update("update career_player set mind = '{}' where career_id = ? and club_id in (?, ?)", c.id, old, club);
        db.update("delete from vacancy where career_id = ? and club_id = ?", c.id, club);
        db.update("update seat set club_id = ?, dismissed = null, dismissal = null, final_warning = null, club_since = ?, board_pressure = 0.35, season_target = null, own_registration = false, upheaval = 0, bonding = 0, preparation = 0 where id = ?", club, c.today, c.seat);
        seats.look(c);
        db.update("update club_state set philosophy = ?, manager_standing = 0.55 where career_id = ? and club_id = ?", c.style, c.id, club);
        vacant(c, old, new SplittableRandom(c.seed + c.today.toEpochDay()));
        Tactic t = appointments.install(c, .5);
        news.add(c, "MANAGER", club(club) + " appoint " + c.managerName, "Your assistant suggests a " + t.formation() + ". The squad needs time to learn your ideas.", null, "club:" + club);
    }
}
