package director.app.world;

import director.app.*;
import director.app.data.Names;
import director.app.model.Career;
import director.domain.*;
import director.tactics.understanding.*;
import director.world.manager.Board;
import director.world.market.Talks;
import director.world.squad.Ability;
import director.world.staff.Staff;
import director.world.training.*;
import director.world.youth.Academy;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

import java.time.*;
import java.util.*;

/** Youth academies of all clubs, the way into the first team, and the end of careers. */
@Service
public class AcademyService {
    private static final TypeReference<Map<Attr, Double>> PROGRESS = new TypeReference<>() {};
    private static final MonthDay INTAKE = MonthDay.of(3, 15), FAREWELL = MonthDay.of(2, 1);
    private final JdbcTemplate db;
    private final Json json;
    private final NewsService news;
    private final FinanceService finance;
    private final StaffService staff;
    private final TrainingService training;

    public AcademyService(JdbcTemplate db, Json json, NewsService news, FinanceService finance, StaffService staff, TrainingService training) { this.db = db; this.json = json; this.news = news; this.finance = finance; this.staff = staff; this.training = training; }

    private record Club(long id, String name, String country, double standing, double facilities, LocalDate ready, double coaching, Board.Identity identity) {
        double quality() { return Academy.quality(facilities, coaching, standing); }
    }

    private record Young(long id, long club, String name, String nationality, LocalDate dob, Position position, String foot, int height, Attributes attributes, double ability, double potential, Map<Attr, Double> progress, LocalDate since, int wage, LocalDate until) {
        int age(LocalDate day) { return Period.between(dob, day).getYears(); }
    }

    private Map<Long, Club> clubs(Career c) {
        Map<Long, Double> mine = new HashMap<>();
        c.each(() -> mine.put(c.clubId, staff.staff(c).coaches().stream().mapToDouble(Coach::youth).max().orElse(.1)));
        Map<Long, Club> m = new LinkedHashMap<>();
        db.query("select k.id, k.name, k.country, k.reputation, w.academy, w.academy_ready, w.identity::text identity from club_state w join club k on k.id = w.club_id where w.career_id = ? order by k.id", rs -> {
            double standing = Staff.usual(rs.getDouble("reputation"));
            var id = rs.getString("identity") == null ? null : json.read(rs.getString("identity"), Board.Identity.class);
            // The first look at an academy: the club's standing and how much it cares.
            double built = rs.getObject("academy") != null ? rs.getDouble("academy") : Math.clamp(.10 + .45 * standing + .40 * (id == null ? .5 : id.youth()), .1, .95);
            m.put(rs.getLong("id"), new Club(rs.getLong("id"), rs.getString("name"), rs.getString("country"), standing, built, rs.getObject("academy_ready", LocalDate.class), mine.getOrDefault(rs.getLong("id"), standing), id));
        }, c.id);
        return m;
    }

    private List<Young> young(Career c, String where, Object... args) {
        List<Object> a = new ArrayList<>(List.of(c.id));
        a.addAll(List.of(args));
        return db.query("select * from prospect where career_id = ? and " + where + " order by id", (rs, i) -> new Young(rs.getLong("id"), rs.getLong("club_id"), rs.getString("name"), rs.getString("nationality"), rs.getObject("dob", LocalDate.class), Position.valueOf(rs.getString("position")), rs.getString("foot"), rs.getInt("height"),
                json.attributes(rs.getString("attributes")), rs.getDouble("ability"), rs.getDouble("potential"), json.read(rs.getString("progress"), PROGRESS), rs.getObject("since", LocalDate.class), rs.getInt("wage"), rs.getObject("contract_until", LocalDate.class)), a.toArray());
    }

    // ------------------------------------------------------------------ calendar

    /** Also gives careers from before academies existed their first groups. */
    @Transactional
    public void begin(Career c) {
        if (db.queryForObject("select count(*) from club_state where career_id = ? and academy is null", Integer.class, c.id) == 0) return;
        var clubs = clubs(c);
        db.batchUpdate("update club_state set academy = ? where career_id = ? and club_id = ?", clubs.values().stream().map(k -> new Object[]{k.facilities, c.id, k.id}).toList());
        var r = new SplittableRandom(c.seed * 1_213 + 5);
        List<Object[]> rows = new ArrayList<>();
        Set<String> used = names(c);
        for (Club k : clubs.values()) for (int age = 16; age <= 18; age++) group(c, k, age, c.human(k.id) ? 4 : 1, r, used, rows);
        insert(rows);
    }

    /** A club that gets a human manager follows more of its young players by name. */
    void widen(Career c) {
        begin(c);
        if (young(c, "club_id = ?", c.clubId).size() >= 9) return;
        List<Object[]> rows = new ArrayList<>();
        var r = new SplittableRandom(c.seed * 1_213 + c.clubId);
        Set<String> used = names(c);
        Club k = clubs(c).get(c.clubId);
        for (int age = 16; age <= 18; age++) group(c, k, age, 3, r, used, rows);
        insert(rows);
    }

    private Set<String> names(Career c) { return new HashSet<>(db.queryForList("select name from prospect where career_id = ? union select name from player where source = 'GENERATED' and (only_career is null or only_career = ?)", String.class, c.id, c.id)); }

    /** At other clubs only the most promising of a group are followed by name. */
    private void group(Career c, Club k, int age, int keep, SplittableRandom r, Set<String> used, List<Object[]> rows) {
        List<Academy.Talent> l = new ArrayList<>();
        for (int i = 0; i < (c.human(k.id) ? keep : keep * 3 + 1); i++) l.add(Academy.talent(k.quality(), age, r));
        l.stream().sorted(Comparator.comparingDouble(t -> -t.potential())).limit(keep).forEach(t -> rows.add(new Object[]{c.id, k.id, Names.next(k.country, r, used), k.country, c.today.minusYears(age).minusDays(r.nextInt(300)), t.position().name(), t.foot(), t.height(), json.write(t.attributes()), t.ability(), t.potential(), c.today}));
    }

    private void insert(List<Object[]> rows) { db.batchUpdate("insert into prospect (career_id, club_id, name, nationality, dob, position, foot, height, attributes, ability, potential, since) values (?,?,?,?,?,?,?,?,?::jsonb,?,?,?)", rows); }

    /** Called every night. */
    void day(Career c) {
        begin(c);
        MonthDay now = MonthDay.from(c.today);
        if (c.today.getDayOfMonth() == 1) develop(c);
        db.query("select club_id from club_state where career_id = ? and academy_ready <= ?", (rs, i) -> rs.getLong(1), c.id, c.today).forEach(k -> {
            db.update("update club_state set academy = least(0.98, academy + 0.12), academy_ready = null where career_id = ? and club_id = ?", c.id, k);
            news.to(c, k, "ACADEMY", "The new academy buildings are open", "Future groups will be stronger and young players learn faster.", null, "academy:" + k + ":" + c.today);
        });
        if (now.equals(FAREWELL)) farewell(c);
        if (now.equals(INTAKE)) intake(c);
        // Whoever turns eighteen without a contract leaves in summer. Say so in time.
        if (now.equals(MonthDay.of(4, 20))) {
            c.each(() -> {
                if (db.queryForObject("select academy_assistant from seat where id = ?", Boolean.class, c.seat)) assist(c);
                for (Young y : young(c, "club_id = ? and contract_until is null", c.clubId)) if (y.age(summer(c)) >= 18) news.add(c, "ACADEMY", y.name + " has no contract", "The young player leaves on 30 June unless you offer one.", null, "prospect:" + y.id);
            });
        }
    }

    private static LocalDate summer(Career c) { return LocalDate.of(c.today.getYear() + (c.today.getMonthValue() > 6 ? 1 : 0), 7, 1); }

    private void intake(Career c) {
        var r = new SplittableRandom(c.seed * 2_203 + c.today.toEpochDay());
        List<Object[]> rows = new ArrayList<>();
        Set<String> used = names(c);
        var clubs = clubs(c);
        for (Club k : clubs.values()) for (int i = 0, n = c.human(k.id) ? 6 + r.nextInt(3) : 2; i < n; i++) group(c, k, 15 + r.nextInt(2), 1, r, used, rows);
        insert(rows);
        c.each(() -> {
            Club mine = clubs.get(c.clubId);
            var mineNow = young(c, "club_id = ? and since = ?", c.clubId, c.today);
            mineNow.stream().max(Comparator.comparingDouble(y -> judged(c, y, mine))).ifPresent(best -> news.add(c, "ACADEMY", mineNow.size() + " young players join your academy", "The coaches like " + best.name + " (" + best.position + ") most.", null, "prospect:" + best.id));
        });
    }

    /** The same training as everyone else's, with coaching that depends on the academy. */
    private void develop(Career c) {
        var clubs = clubs(c);
        var all = young(c, "true");
        Map<Long, Young> before = new HashMap<>();
        Map<Trainee, List<Coach>> groups = new LinkedHashMap<>();
        Map<Long, List<Coach>> coaches = new HashMap<>();
        for (Young y : all) {
            before.put(y.id, y);
            double q = .5 * clubs.get(y.club).facilities + .5 * clubs.get(y.club).coaching;
            groups.put(new Trainee(y.id, y.age(c.today), y.position, y.attributes, y.potential, Learner.of(y.attributes).application(), Workload.settled(), Understanding.uniform(.5), y.progress, Map.of(), 0, 0, false), coaches.computeIfAbsent(y.club, k -> List.of(new Coach(0, "Academy", q, q, q, q, q, q))));
        }
        db.batchUpdate("update prospect set attributes = ?::jsonb, ability = least(potential, ability + ?), progress = ?::jsonb where id = ?", training.academyMonth(c, groups).stream().map(t -> new Object[]{json.write(t.attributes()), Ability.in(t.attributes(), t.position()) - Ability.in(before.get(t.id()).attributes, t.position()), json.write(t.progress()), t.id()}).toList());
    }

    // ------------------------------------------------------------------ into the first team

    private Map<Long, Double> levels(Career c) {
        Map<Long, Double> m = new HashMap<>();
        db.query("select club_id, avg(ability) from (select club_id, ability, row_number() over (partition by club_id order by ability desc) n from career_player where career_id = ? and club_id is not null) x where n <= 14 group by club_id", rs -> { m.put(rs.getLong(1), rs.getDouble(2)); }, c.id);
        return m;
    }

    private long promote(Career c, Young y, int wage, LocalDate until) {
        long id = db.queryForObject("insert into player (name, dob, dob_source, nationality, height, foot, foot_source, positions, positions_source, source, ability, potential, attributes, attributes_source, only_career) values (?,?,'GENERATED',?,?,?,'GENERATED',?,'GENERATED','GENERATED',?,?,?::jsonb,'ESTIMATED',?) returning id", Long.class,
                y.name, y.dob, y.nationality, y.height, y.foot, y.position.name(), y.ability, y.potential, json.write(y.attributes), c.id);
        Integer shirt = db.queryForObject("select min(n) from generate_series(30, 99) n where n not in (select shirt from career_player where career_id = ? and club_id = ? and shirt is not null)", Integer.class, c.id, y.club);
        db.update("insert into career_player (career_id, player_id, club_id, shirt, attributes, ability, potential, contract_until, wage, value, joined, registered, agent_id) values (?,?,?,?,?::jsonb,?,?,?,?,(round((250000 * exp((?::numeric * 0.7 + ?::numeric * 0.3 - 55) * 0.20))::numeric / 50000) * 50000)::bigint,?,true,(select id from agent where career_id = ? order by md5(id::text || ?) limit 1))",
                c.id, id, y.club, shirt, json.write(y.attributes), y.ability, y.potential, until, wage, y.ability, y.potential, c.today, c.id, y.name);
        db.update("delete from prospect where id = ?", y.id);
        return id;
    }

    private static int wants(Young y) { return Academy.wage((int) Talks.fairWage(y.ability), y.ability, y.potential); }

    /** 1 July: careers end, and every club decides about its young players. Call after contracts have been settled. */
    @Transactional
    public void newSeason(Career c) {
        begin(c);
        retire(c);
        var clubs = clubs(c);
        var levels = levels(c);
        Map<Long, Integer> sizes = new HashMap<>();
        db.query("select club_id, count(*) from career_player where career_id = ? and club_id is not null group by 1", rs -> { sizes.put(rs.getLong(1), rs.getInt(2)); }, c.id);
        var r = new SplittableRandom(c.seed * 3_301 + c.seasonYear);
        for (Young y : young(c, "club_id <> all(?)", (Object) c.humans()).stream().sorted(Comparator.comparingDouble((Young y) -> -y.potential).thenComparingLong(Young::id)).toList()) {
            int age = y.age(c.today);
            if (age < 17) continue;
            if (sizes.getOrDefault(y.club, 0) < 29 && Academy.readyForFirstTeam(y.ability, y.potential, age, levels.getOrDefault(y.club, 70.0))) {
                long id = promote(c, y, wants(y), LocalDate.of(c.today.getYear() + 2 + r.nextInt(3), 6, 30));
                sizes.merge(y.club, 1, Integer::sum);
                if (y.potential >= 84) news.add(c, "YOUTH", y.name + " joins the first team of " + clubs.get(y.club).name, "The " + age + "-year-old comes from their own academy.", null, "player:" + id);
            } else if (age >= 20) db.update("delete from prospect where id = ?", y.id);
        }
        c.each(() -> {
            for (Young y : young(c, "club_id = ?", c.clubId)) {
                boolean signed = y.until != null && y.until.isAfter(c.today);
                if (signed || y.until == null && y.age(c.today) < 18) continue;
                // Good young players do not stay without a club for long.
                var next = y.potential < 66 ? Optional.<Club>empty() : clubs.values().stream().filter(k -> !c.human(k.id) && k.country.equals(clubs.get(c.clubId).country) && levels.getOrDefault(k.id, 70.0) < y.potential + 4).max(Comparator.comparingDouble(k -> k.standing + .2 * k.facilities));
                next.ifPresentOrElse(k -> db.update("update prospect set club_id = ?, wage = 0, contract_until = null, since = ? where id = ?", k.id, c.today, y.id), () -> db.update("delete from prospect where id = ?", y.id));
                news.add(c, "ACADEMY", y.name + " leaves your academy", next.map(k -> "The young player joins " + k.name + ".").orElse("There was no contract for the coming season."), null, "prospect:" + y.id);
            }
        });
        // Clubs with money and a taste for youth extend their academies now and then.
        for (Club k : clubs.values()) if (!c.human(k.id) && k.ready == null && k.facilities < .9 && k.identity != null && r.nextDouble() < .25 * k.identity.youth()) {
            long cost = cost(c, k);
            if (balance(c, k.id) > 4 * cost) build(c, k.id, cost);
        }
    }

    // ------------------------------------------------------------------ the end of a career

    /** Players who will stop tell their clubs in winter. */
    private void farewell(Career c) {
        LocalDate summer = summer(c);
        Map<Long, int[]> left = new HashMap<>();
        db.query("select x.club_id, count(*), count(*) filter (where p.positions like 'GK%') from career_player x join player p on p.id = x.player_id where x.career_id = ? and x.club_id is not null group by 1", rs -> { left.put(rs.getLong(1), new int[]{rs.getInt(2), rs.getInt(3)}); }, c.id);
        db.query("select x.player_id, x.club_id, x.ability, p.name, p.dob, p.positions, k.name club from career_player x join player p on p.id = x.player_id join club k on k.id = x.club_id where x.career_id = ? and p.dob < ? order by x.player_id", rs -> {
            long id = rs.getLong("player_id"), club = rs.getLong("club_id");
            boolean keeper = rs.getString("positions").startsWith("GK");
            int age = Period.between(rs.getObject("dob", LocalDate.class), summer).getYears();
            if (new SplittableRandom(c.seed * 911 + id * 31 + c.seasonYear).nextDouble() >= Academy.retires(age, keeper, rs.getDouble("ability"), false)) return;
            int[] n = left.get(club);
            // Clubs talk someone into another year rather than run out of players.
            if (n[0] <= 20 || keeper && n[1] <= 2) return;
            n[0]--;
            if (keeper) n[1]--;
            db.update("update career_player set retiring = true where career_id = ? and player_id = ?", c.id, id);
            if (rs.getDouble("ability") >= 82) news.add(c, "RETIREMENT", rs.getString("name") + " will retire in the summer", "The " + Period.between(rs.getObject("dob", LocalDate.class), c.today).getYears() + "-year-old of " + rs.getString("club") + " has announced it.", null, "player:" + id);
            else news.to(c, club, "RETIREMENT", rs.getString("name") + " will retire in the summer", "The " + Period.between(rs.getObject("dob", LocalDate.class), c.today).getYears() + "-year-old of " + rs.getString("club") + " has announced it.", null, "player:" + id);
        }, c.id, summer.minusYears(33));
    }

    private void retire(Career c) {
        List<Long> done = new ArrayList<>(db.queryForList("select player_id from career_player where career_id = ? and retiring and not retired", Long.class, c.id));
        db.query("select x.player_id, x.ability, p.dob, p.positions from career_player x join player p on p.id = x.player_id where x.career_id = ? and x.club_id is null and not x.retired and x.contract_until < ? order by 1", rs -> {
            if (new SplittableRandom(c.seed * 911 + rs.getLong(1) * 31 + c.seasonYear).nextDouble() < Academy.retires(Period.between(rs.getObject(3, LocalDate.class), c.today).getYears(), rs.getString(4).startsWith("GK"), rs.getDouble(2), true)) done.add(rs.getLong(1));
        }, c.id, c.today.minusDays(20));
        Long[] ids = done.toArray(new Long[0]);
        db.update("update deal set stage = 'COLLAPSED', reason = 'The player has retired.', changed = ? where career_id = ? and player_id = any(?) and stage not in ('COMPLETED', 'COLLAPSED')", c.today, c.id, ids);
        c.each(() -> {
            for (var row : db.queryForList("select x.player_id, p.name, (select count(*) from player_match m join competition_season s on s.id = m.season_id where s.career_id = x.career_id and m.player_id = x.player_id and m.club_id = x.club_id) apps from career_player x join player p on p.id = x.player_id where x.career_id = ? and x.club_id = ? and x.player_id = any(?)", c.id, c.clubId, ids))
                news.add(c, "RETIREMENT", row.get("name") + " ends the career", "There were " + row.get("apps") + " matches for your club under you.", null, "player:" + row.get("player_id"));
        });
        db.update("update career_player set retired = true, club_id = null, parent_id = null, shirt = null, listed = 'NO', registered = false, mind = '{}', terms = '{}', sell_on = 0, sell_on_club = null where career_id = ? and player_id = any(?)", c.id, ids);
    }

    // ------------------------------------------------------------------ the user's desk

    private double judged(Career c, Young y, Club k) { return Math.round(10 * Academy.judged(y.ability, y.potential, k.coaching, (c.today.toEpochDay() - y.since.toEpochDay()) / 365.0, c.seed * 17 + y.id)) / 10.0; }

    private long cost(Career c, Club k) { return Math.round(db.queryForObject("select income from club_finance where career_id = ? and club_id = ?", Double.class, c.id, k.id) * (4 + 10 * k.facilities) / 50_000) * 50_000; }

    private long balance(Career c, long club) { return db.queryForObject("select balance from club_finance where career_id = ? and club_id = ?", Long.class, c.id, club); }

    private void build(Career c, long club, long cost) {
        finance.pay(c, club, "ACADEMY", -cost, null, "Extension of the academy");
        db.update("update club_state set academy_ready = ? where career_id = ? and club_id = ?", c.today.plusMonths(9), c.id, club);
    }

    /** @param potential the coaches' expectation, @param wage what the player earns, or would ask for */
    public record Prospect(long id, String name, int age, String nationality, Position position, String foot, int height, double ability, double potential, Map<Attr, Integer> attributes, LocalDate since, int wage, LocalDate contractUntil, LocalDate leavesOn, String advice) {}

    /** @param usual level of academies of similar clubs; all levels 0-1 */
    public record View(double level, double usual, double coaching, Long extensionCost, LocalDate extensionReady, LocalDate nextIntake, boolean assistant, List<Prospect> prospects) {}

    @Transactional
    public View view(Career c) {
        begin(c);
        Club k = clubs(c).get(c.clubId);
        double level = levels(c).getOrDefault(c.clubId, 70.0);
        LocalDate next = c.today.withMonth(3).withDayOfMonth(15);
        return new View(k.facilities, Math.clamp(.30 + .45 * k.standing, .1, .95), k.coaching, k.facilities >= .95 || k.ready != null ? null : cost(c, k), k.ready, next.isAfter(c.today) ? next : next.plusYears(1), db.queryForObject("select academy_assistant from seat where id = ?", Boolean.class, c.seat),
                young(c, "club_id = ?", c.clubId).stream().map(y -> {
                    double judged = judged(c, y, k);
                    LocalDate free = y.dob.plusYears(18).minusDays(1), latest = summer(c).minusDays(1), end = LocalDate.of(free.getYear() + (free.getMonthValue() > 6 ? 1 : 0), 6, 30);
                    if (end.isBefore(latest)) end = latest;
                    String advice = y.ability >= level - 9 ? "Ready for the first team" : Academy.readyForFirstTeam(y.ability, judged, y.age(c.today), level) ? "Promote, then find a loan" : judged >= level - 2 ? "Keep: could become a regular player here" : judged >= level - 8 ? "Worth another year" : "Unlikely to make it here";
                    return new Prospect(y.id, y.name, y.age(c.today), y.nationality, y.position, y.foot, y.height, y.ability, judged, useful(y), y.since, y.until == null ? wants(y) : y.wage, y.until, y.until == null ? end : y.until, advice);
                }).sorted(Comparator.comparingDouble(p -> -p.potential)).toList());
    }

    /** Goalkeeping says nothing about outfield players. */
    private static Map<Attr, Integer> useful(Young y) {
        Map<Attr, Integer> m = y.attributes.asMap();
        if (y.position != Position.GK) m.keySet().removeIf(a -> a.group == Attr.Group.GOALKEEPING);
        return m;
    }

    private Young mine(Career c, long id) { return young(c, "id = ? and club_id = ?", id, c.clubId).stream().findFirst().orElseThrow(() -> ApiException.notFound("Young player")); }

    public record Answer(boolean accepted, int wage, String reason) {}

    /** A first professional contract, or a longer one. */
    @Transactional
    public Answer sign(Career c, long id, int wage, int years) {
        Young y = mine(c, id);
        if (years < 1 || years > 3) throw ApiException.invalid("Contracts for young players run for one to three years");
        if (wage < 0 || wage > 1_000_000) throw ApiException.invalid("That is not a sensible wage");
        if (y.age(c.today) < 16) throw ApiException.conflict("Contracts are possible from the age of 16");
        int want = wants(y);
        if (wage < want) return new Answer(false, want, "The family expects a better offer.");
        db.update("update prospect set wage = ?, contract_until = ? where id = ?", wage, LocalDate.of(c.today.getYear() + (c.today.getMonthValue() > 6 ? 1 : 0) + years, 6, 30), id);
        return new Answer(true, wage, "The player signs until " + (c.today.getYear() + (c.today.getMonthValue() > 6 ? 1 : 0) + years) + ".");
    }

    /** The youth coach signs those worth keeping, so that nobody good leaves by oversight. */
    private void assist(Career c) {
        Club k = clubs(c).get(c.clubId);
        double level = levels(c).getOrDefault(c.clubId, 70.0);
        for (Young y : young(c, "club_id = ? and (contract_until is null or contract_until <= ?)", c.clubId, summer(c))) if (y.age(summer(c)) >= 18 && y.age(c.today) < 21 && judged(c, y, k) >= level - 6) {
            sign(c, y.id, wants(y), 2);
            news.add(c, "ACADEMY", y.name + " signs a first contract", "Your youth coach believes in the player.", null, "prospect:" + y.id);
        }
    }

    /** @return the id as a first-team player */
    @Transactional
    public long promote(Career c, long id) {
        Young y = mine(c, id);
        if (y.until == null) throw ApiException.conflict("Offer a professional contract first");
        long player = promote(c, y, y.wage, y.until);
        news.add(c, "YOUTH", y.name + " joins the first team", "The " + y.age(c.today) + "-year-old comes from your own academy.", null, "player:" + player);
        return player;
    }

    @Transactional
    public void release(Career c, long id) {
        Young y = mine(c, id);
        if (y.until != null) finance.pay(c, c.clubId, "WAGES", -y.wage * Math.clamp(java.time.temporal.ChronoUnit.WEEKS.between(c.today, y.until), 0L, 26L), null, "Settlement with " + y.name);
        db.update("delete from prospect where id = ?", id);
    }

    @Transactional
    public View extend(Career c) {
        begin(c);
        Club k = clubs(c).get(c.clubId);
        if (k.ready != null) throw ApiException.conflict("The academy is already being extended");
        if (k.facilities >= .95) throw ApiException.conflict("The academy cannot be improved further");
        long cost = cost(c, k);
        if (balance(c, k.id) < cost) throw ApiException.conflict("The club cannot afford this");
        build(c, k.id, cost);
        return view(c);
    }

    @Transactional
    public View assistant(Career c, boolean on) { db.update("update seat set academy_assistant = ? where id = ?", on, c.seat); return view(c); }
}
