package director.app.world;

import director.app.*;
import director.app.data.Names;
import director.app.model.Career;
import director.world.scout.*;
import director.world.staff.*;
import director.world.staff.Employee.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** The user's staff: who works there, what they cost and what they are worth. */
@Service
public class StaffService {
    private static final TypeReference<Map<Skill, Double>> SKILLS = new TypeReference<>() {};
    private static final int LOOKING = 32;
    private final JdbcTemplate db;
    private final Json json;
    private final NewsService news;
    private final FinanceService finance;

    public StaffService(JdbcTemplate db, Json json, NewsService news, FinanceService finance) { this.db = db; this.json = json; this.news = news; this.finance = finance; }

    private record Row(Employee who, String country, Long club, int wage, LocalDate since, LocalDate until) {}

    private List<Row> rows(Career c, String where, Object... args) {
        List<Object> a = new ArrayList<>(List.of(c.id));
        a.addAll(List.of(args));
        return db.query("select * from staff where career_id = ? and " + where + " order by id", (rs, i) -> new Row(new Employee(rs.getLong("id"), rs.getString("name"), c.today.getYear() - rs.getInt("born"), Role.valueOf(rs.getString("role")), json.read(rs.getString("skills"), SKILLS), rs.getDouble("ambition")),
                rs.getString("country"), rs.getObject("club_id", Long.class), rs.getInt("wage"), rs.getObject("since", LocalDate.class), rs.getObject("contract_until", LocalDate.class)), a.toArray());
    }

    private double usual(Career c) { return Staff.usual(db.queryForObject("select reputation from club where id = ?", Double.class, c.clubId)); }

    /** Also covers careers from before staff had names, and a move to another club. */
    @Transactional
    public Staff staff(Career c) {
        if (db.queryForObject("select count(*) from staff where career_id = ? and since <= ? and (club_id = ? or club_id is null)", Integer.class, c.id, c.today, c.clubId) == 0 || db.queryForObject("select count(*) from staff where career_id = ? and club_id <> all(?)", Integer.class, c.id, c.humans()) > 0) begin(c);
        return new Staff(rows(c, "club_id = ?", c.clubId).stream().map(Row::who).toList());
    }

    /** A friend who joins finds a full staff at the club. */
    void welcome(Career c) { if (rows(c, "club_id = ?", c.clubId).isEmpty()) begin(c); }

    private void begin(Career c) {
        // The people at the user's previous club stay there and leave the picture.
        db.update("delete from staff where career_id = ? and club_id <> all(?)", c.id, c.humans());
        var r = new SplittableRandom(c.seed * 613 + c.clubId);
        String country = db.queryForObject("select country from club where id = ?", String.class, c.clubId);
        double level = usual(c);
        for (Role role : Role.values()) for (int i = 0; i < role.places; i++) {
            Employee e = Employee.create(0, name(c, country, r), role, level, r);
            add(c, e, c.clubId, country, e.fairWage(), LocalDate.of(c.seasonYear + 1 + r.nextInt(3), 6, 30));
        }
        fill(c, r);
    }

    private String name(Career c, String country, SplittableRandom r) { return Names.next(country, r, new HashSet<>(db.queryForList("select name from staff where career_id = ? union select name from manager where career_id = ?", String.class, c.id, c.id))); }

    private void add(Career c, Employee e, Long club, String country, int wage, LocalDate until) {
        db.update("insert into staff (career_id, club_id, name, country, born, role, skills, ambition, wage, since, contract_until) values (?,?,?,?,?,?,?::jsonb,?,?,?,?)", c.id, club, e.name(), country, c.today.getYear() - e.age(), e.role().name(), json.write(e.skills()), e.ambition(), wage, c.today, until);
    }

    private void fill(Career c, SplittableRandom r) {
        int have = db.queryForObject("select count(*) from staff where career_id = ? and club_id is null", Integer.class, c.id);
        double level = usual(c);
        for (int i = have; i < LOOKING; i++) {
            String country = Names.country(i);
            add(c, Employee.create(0, name(c, country, r), Role.values()[r.nextInt(Role.values().length)], Math.clamp(level - .06 + .16 * r.nextGaussian(), .1, .92), r), null, country, 0, null);
        }
    }

    /** What the user may know about a player's future. */
    public final class Judge {
        private final long club, seed;
        private final Staff staff;
        private final Map<Long, String[]> leagues = new HashMap<>(); // code and country
        private final Map<Long, Double> watched = new HashMap<>();

        private Judge(Career c) {
            club = c.clubId;
            seed = c.seed * 131;
            staff = staff(c);
            db.query("select r.club_id, k.code, k.country from competition_registration r join competition_season s on s.id = r.season_id join competition k on k.id = s.competition_id where s.career_id = ? and s.season_year = ? and k.type = 'LEAGUE'",
                    rs -> { leagues.put(rs.getLong(1), new String[]{rs.getString(2), rs.getString(3)}); }, c.id, c.seasonYear);
            db.query("select player_id, level from player_knowledge where career_id = ? and club_id = ?", rs -> { watched.put(rs.getLong(1), rs.getDouble(2)); }, c.id, club);
        }

        public double judging() { return staff.judging(); }

        /** The same club always errs in the same direction about the same player. */
        public long seed(long player) { return seed + player * 7_919 + club; }

        /** How well the club knows another club's player, 0-1. */
        public double knowledge(long player, Long at, double ability) {
            String[] mine = leagues.get(club), his = at == null ? null : leagues.get(at);
            boolean known = mine != null && his != null;
            return Math.max(watched.getOrDefault(player, 0.0), Knowledge.common(known && mine[0].equals(his[0]), known && mine[1].equals(his[1]), ability));
        }

        public Estimate ability(long player, double knowledge, double ability) { return Estimate.of(ability, knowledge, judging(), 9, seed(player)); }

        public Estimate potential(long player, double knowledge, double ability, double potential, int age) {
            return Estimate.of(potential, knowledge, judging(), age <= 19 ? 14 : age <= 23 ? 12 : 9.5, seed(player) ^ 0x5BD1E995L).atLeast(ability(player, knowledge, ability).low());
        }

        /** Own players are seen every day, so they are known exactly. Everyone else is judged by the scouts. */
        public Judged of(long player, Long at, Long parent, double ability, double potential, int age) {
            if (at != null && at == club || parent != null && parent == club) return new Judged(Estimate.exactly(ability), Estimate.exactly(potential), 1);
            double k = knowledge(player, at, ability);
            return new Judged(ability(player, k, ability), potential(player, k, ability, potential, age), k);
        }

        /** One attribute as the scouts see it. */
        public int attribute(long player, double knowledge, Enum<?> which, int value) { return knowledge >= 1 ? value : (int) Math.round(Estimate.of(value, knowledge, judging(), 9, seed(player) * 31 + which.ordinal()).middle()); }
    }

    public record Judged(Estimate ability, Estimate potential, double knowledge) {}

    @Transactional
    public Judge judge(Career c) { return new Judge(c); }

    /** Called every night. */
    void day(Career c) {
        Staff s = staff(c);
        var r = new SplittableRandom(c.seed * 7_561 + c.today.toEpochDay() + (c.first() ? 0 : c.clubId * 97));
        // Good treatment wins days, poor treatment loses some. Never on the last day, so nobody is surprised overnight.
        double help = s.treatment();
        for (long p : db.queryForList("select player_id from career_player where career_id = ? and club_id = ? and injured_until > ? order by player_id", Long.class, c.id, c.clubId, c.today.plusDays(2)))
            if (r.nextDouble() < Math.abs(help)) db.update("update career_player set injured_until = injured_until + ? where career_id = ? and player_id = ?", help > 0 ? -1 : 1, c.id, p);
        for (Row x : rows(c, "club_id = ? and contract_until <= ?", c.clubId, c.today)) {
            db.update("update staff set club_id = null, wage = 0, contract_until = null, since = ? where id = ?", c.today, x.who.id());
            news.add(c, "STAFF", x.who.name() + " leaves the club", "The contract of the " + x.who.role().label.toLowerCase() + " ran out.", null, "staff:" + x.who.id());
        }
        for (Row x : rows(c, "club_id = ? and contract_until = ?", c.clubId, c.today.plusDays(60))) news.add(c, "STAFF", x.who.name() + "'s contract is running out", "The " + x.who.role().label.toLowerCase() + " leaves in 60 days unless you agree a new one.", null, "staff:" + x.who.id());
        if (c.today.getDayOfMonth() == 1 && c.first()) {
            // Some of those looking for work find it elsewhere.
            for (Row x : rows(c, "club_id is null")) if (r.nextDouble() < .2) db.update("delete from staff where id = ?", x.who.id());
            fill(c, r);
        }
    }

    // ------------------------------------------------------------------ what the user does and sees

    /** Skills on the 1-100 scale of player attributes. */
    public record PersonView(long id, String name, int age, String country, Role role, String job, Map<Skill, Integer> skills, int level, int wage, LocalDate since, LocalDate contractUntil) {}

    public record Place(Role role, String job, int taken, int places) {}

    public record View(List<PersonView> people, List<Place> places, List<Staff.Area> areas, String advice, long weeklyWages, List<PersonView> available) {}

    private static int points(double x) { return (int) Math.round(x * 100); }

    private static PersonView view(Row r) {
        Map<Skill, Integer> m = new EnumMap<>(Skill.class);
        r.who.skills().forEach((k, v) -> m.put(k, points(v)));
        return new PersonView(r.who.id(), r.who.name(), r.who.age(), r.country, r.who.role(), r.who.role().label, m, points(r.who.level()), r.club == null ? r.who.fairWage() : r.wage, r.since, r.until);
    }

    @Transactional
    public View view(Career c) {
        Staff s = staff(c);
        var mine = rows(c, "club_id = ?", c.clubId);
        return new View(mine.stream().map(StaffService::view).toList(), Arrays.stream(Role.values()).map(x -> new Place(x, x.label, (int) mine.stream().filter(p -> p.who.role() == x).count(), x.places)).toList(), s.areas(usual(c)), s.advice(usual(c)).orElse(null),
                mine.stream().mapToLong(Row::wage).sum(), rows(c, "club_id is null").stream().sorted(Comparator.comparingDouble(x -> -x.who.level())).map(StaffService::view).toList());
    }

    private Row one(Career c, long id) { staff(c); return rows(c, "id = ? and (club_id = ? or club_id is null)", id, c.clubId).stream().findFirst().orElseThrow(() -> ApiException.notFound("Staff member")); }

    /** Hires someone who is available, or renews the contract of someone who works here. */
    @Transactional
    public Answer offer(Career c, long id, int wage, int years) {
        Row x = one(c, id);
        if (years < 1 || years > 4) throw ApiException.invalid("Contracts run for one to four years");
        if (wage < 0 || wage > 1_000_000) throw ApiException.invalid("That is not a sensible wage");
        boolean mine = x.club != null;
        if (!mine && db.queryForObject("select count(*) from staff where career_id = ? and club_id = ? and role = ?", Integer.class, c.id, c.clubId, x.who.role().name()) >= x.who.role().places) throw ApiException.conflict("There is no free place for a " + x.who.role().label.toLowerCase());
        Answer a = x.who.consider(wage, years, usual(c), mine);
        if (a.verdict() != Verdict.ACCEPT) return a;
        db.update("update staff set club_id = ?, wage = ?, since = case when club_id is null then ? else since end, contract_until = ? where id = ?", c.clubId, wage, c.today, LocalDate.of(c.today.getYear() + years, 6, 30), id);
        news.add(c, "STAFF", x.who.name() + (mine ? " signs a new contract" : " joins your staff"), x.who.role().label + " for " + years + (years == 1 ? " year." : " years."), null, "staff:" + id);
        return a;
    }

    /** Ending a contract early costs what is left of it, at most half a year. */
    @Transactional
    public long dismiss(Career c, long id) {
        Row x = one(c, id);
        if (x.club == null) throw ApiException.conflict("They do not work for you");
        long pay = x.wage * Math.clamp(ChronoUnit.WEEKS.between(c.today, x.until), 0L, 26L);
        finance.pay(c, c.clubId, "STAFF", -pay, null, "Settlement with " + x.who.name());
        db.update("update staff set club_id = null, wage = 0, contract_until = null, since = ? where id = ?", c.today, id);
        news.add(c, "STAFF", x.who.name() + " leaves the club", "You ended the contract of the " + x.who.role().label.toLowerCase() + ".", null, "staff:" + id);
        return pay;
    }
}
