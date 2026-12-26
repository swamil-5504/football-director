package director.app.world;

import director.app.ApiException;
import director.app.Json;
import director.app.Sql;
import director.app.model.Career;
import director.app.model.UserTactic;
import director.domain.*;
import director.tactics.understanding.Understanding;
import director.world.people.*;
import director.world.people.Squad.Person;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** The user's dressing room: feelings after matches, weekly life in the squad, promises and conversations. */
@Service
public class PeopleService {
    private final JdbcTemplate db;
    private final Sql sql;
    private final Json json;
    private final SquadService squads;
    private final TrainingService training;
    private final NewsService news;
    private final SetPieceService setPieces;

    public PeopleService(JdbcTemplate db, Sql sql, Json json, SquadService squads, TrainingService training, NewsService news, SetPieceService setPieces) { this.setPieces = setPieces; this.db = db; this.sql = sql; this.json = json; this.squads = squads; this.training = training; this.news = news; }

    /** What the armband adds to a player's influence. */
    private static final double ARMBAND = .12;

    /** @param fit could have played today; injured, suspended and exhausted players could not */
    private record Member(Person person, boolean fit, int yellows) {}

    private record Room(List<Member> members, Map<Long, Double> influence, Map<Long, Map<Long, Double>> adjust) {
        List<Person> people() { return members.stream().map(Member::person).toList(); }
        double affinity(Person a, Person b) { return Squad.affinity(a, b, adjust.getOrDefault(Math.min(a.id(), b.id()), Map.of()).getOrDefault(Math.max(a.id(), b.id()), 0.0)); }
        Member get(long id) { return members.stream().filter(m -> m.person.id() == id).findFirst().orElseThrow(() -> ApiException.notFound("Player")); }
    }

    private static Personality personality(Career c, long player, Attributes a) { return Personality.of(a, c.seed * 31 + player); }

    private Room room(Career c) {
        UserTactic t = squads.active(c);
        Map<Long, Understanding> known = training.understanding(t.id);
        record Raw(long id, String name, LocalDate dob, String nation, Position pos, Attributes a, double ability, double condition, double morale, LocalDate injured, int banned, int yellows, LocalDate joined, LocalDate contract, String mind, int matches, double rating) {}
        List<Raw> raw = db.query("""
                select cp.*, p.name, p.dob, p.nationality, p.positions, coalesce(cp.joined, p.joined) joined, (select count(*) from player_match m join competition_season s on s.id = m.season_id where s.career_id = cp.career_id and m.player_id = cp.player_id and m.club_id = cp.club_id) matches,
                    (select avg(r.rating) from (select m.rating from player_match m join competition_season s on s.id = m.season_id join fixture f on f.id = m.fixture_id where s.career_id = cp.career_id and m.player_id = cp.player_id and m.minutes >= 20 order by f.match_date desc limit 5) r) recent
                from career_player cp join player p on p.id = cp.player_id where cp.career_id = ? and cp.club_id = ? order by cp.ability desc, cp.player_id""", (rs, i) -> new Raw(rs.getLong("player_id"), rs.getString("name"), rs.getObject("dob", LocalDate.class), rs.getString("nationality"),
                SquadService.positions(rs.getString("positions")).getFirst(), json.attributes(rs.getString("attributes")), rs.getDouble("ability"), rs.getDouble("condition"), rs.getDouble("morale"), rs.getObject("injured_until", LocalDate.class), rs.getInt("suspended_matches"),
                rs.getInt("season_yellows"), rs.getObject("joined", LocalDate.class), rs.getObject("contract_until", LocalDate.class), rs.getString("mind"), rs.getInt("matches"), rs.getObject("recent") == null ? 6.7 : rs.getDouble("recent")), c.id, c.clubId);
        double eleventh = raw.size() > 10 ? raw.get(10).ability : 0;
        List<Raw> keepers = raw.stream().filter(r -> r.pos == Position.GK).toList(), others = raw.stream().filter(r -> r.pos != Position.GK).toList();
        List<Member> out = new ArrayList<>();
        for (Raw r : raw) {
            Personality q = personality(c, r.id, r.a);
            int age = Period.between(r.dob, c.today).getYears();
            // Only one goalkeeper plays, so they compare themselves with each other.
            Status s = r.pos == Position.GK ? keepers.indexOf(r) == 0 ? Status.IMPORTANT : age <= 21 ? Status.PROSPECT : Status.BACKUP : Status.expected(others.indexOf(r) + 1, r.ability - eleventh, age, q);
            Mind mind = r.mind.equals("{}") ? Mind.fresh(s) : json.read(r.mind, Mind.class);
            int line = switch (r.pos) { case GK -> 0; case CB, LB, RB, LWB, RWB -> 1; case ST, LW, RW -> 3; default -> 2; };
            // An unknown joining date says nothing about the player, so assume an ordinary stay.
            double months = r.joined == null ? 18 : Math.max(0, ChronoUnit.DAYS.between(r.joined, c.today) / 30.4);
            var u = known.get(r.id);
            out.add(new Member(new Person(r.id, r.name, age, r.nation, line, r.ability, q, mind, r.morale, s, r.matches, months, u == null ? .3 : u.average(), r.rating, ChronoUnit.DAYS.between(c.today, r.contract) / 365.0),
                    (r.injured == null || !r.injured.isAfter(c.today)) && r.banned == 0 && r.condition > .7, r.yellows));
        }
        Map<Long, Map<Long, Double>> adjust = new HashMap<>();
        db.query("select a, b, adjust from bond where career_id = ?", rs -> { adjust.computeIfAbsent(rs.getLong(1), k -> new HashMap<>()).put(rs.getLong(2), rs.getDouble(3)); }, c.id);
        Room plain = new Room(out, Map.of(), adjust);
        Map<Long, Double> influence = new HashMap<>();
        Long captain = setPieces.captain(c);
        for (Member m : out) influence.put(m.person.id(), Math.min(1, (captain != null && captain == m.person.id() ? ARMBAND : 0) + Squad.influence(m.person, out.stream().filter(x -> x != m).mapToDouble(x -> plain.affinity(m.person, x.person)).average().orElse(0))));
        return new Room(out, influence, adjust);
    }

    private void feel(Career c, List<Object[]> rows) { db.batchUpdate("update career_player set mind = ?::jsonb, morale = least(1, greatest(0, morale + ?)) where career_id = ? and player_id = ?", rows); }

    private void refresh(Career c) {
        Room r = room(c);
        db.update("update seat set cohesion = ? where id = ?", Squad.cohesion(r.people(), r.influence, r::affinity).value(), c.seat);
    }

    // ------------------------------------------------------------------ time passing

    void begin(Career c) { refresh(c); }

    /**
     * Call after the match's player statistics are stored but before its bans and injuries, so that availability means before kick-off.
     *
     * @param won 1 win, 0 draw, -1 defeat
     */
    @Transactional
    public void afterMatch(Career c, long fixture, boolean league, int won) {
        Map<Long, Integer> minutes = new HashMap<>();
        db.query("select player_id, minutes from player_match where fixture_id = ? and club_id = ?", rs -> { minutes.put(rs.getLong(1), rs.getInt(2)); }, fixture, c.clubId);
        Room r = room(c);
        feel(c, r.members.stream().map(m -> {
            Person p = m.person;
            return new Object[]{json.write(p.mind().match(Math.min(1, minutes.getOrDefault(p.id(), 0) / 90.0), m.fit, league ? .8 : .5, p.rating(), won, p.status(), p.personality())), 0.0, c.id, p.id()};
        }).toList());
    }

    /** Once a week: promises fall due, moods settle, and things happen between people. */
    void week(Career c) {
        Room r = room(c);
        List<Object[]> minds = new ArrayList<>();
        Map<Long, Double> morale = new HashMap<>();
        for (Member m : r.members) {
            Person p = m.person;
            var s = p.mind().settle(c.today, p.personality());
            if (s.result() != 0) event(c, s.result() > 0 ? "PROMISE_KEPT" : "PROMISE_BROKEN", p.id(), null, s.result() > 0 ? p.name() + " has seen you keep your word" : p.name() + " feels let down",
                    s.result() > 0 ? "You promised more playing time and delivered it." : "You promised " + Math.round(p.mind().promise().share() * 100) + "% of the minutes. It was " + Math.round(p.mind().playing() * 100) + "%.");
            // Everyone's morale drifts to .7 daily; this pulls it towards how the player really feels.
            morale.put(p.id(), .13 * (s.mind().contentment() - .7));
            minds.add(new Object[]{json.write(s.mind()), 0.0, c.id, p.id()});
        }
        Set<String> recent = new HashSet<>();
        db.query("select kind, player_id from dressing_event where seat_id = ? and day > ?", rs -> { recent.add(rs.getString(1) + ":" + rs.getLong(2)); }, c.seat, c.today.minusDays(42));
        double upheaval = db.queryForObject("select upheaval from seat where id = ?", Double.class, c.seat);
        for (var e : Squad.week(r.people(), r.influence, r::affinity, upheaval, recent, new SplittableRandom(c.seed * 131 + c.today.toEpochDay()))) {
            event(c, e.kind().name(), e.player(), e.other(), e.title(), e.body());
            morale.merge(e.player(), e.morale(), Double::sum);
            if (e.other() != null) db.update("insert into bond values (?,?,?,?) on conflict (career_id, a, b) do update set adjust = least(0.6, greatest(-0.6, bond.adjust + excluded.adjust))", c.id, Math.min(e.player(), e.other()), Math.max(e.player(), e.other()), e.bondChange());
        }
        for (Object[] m : minds) m[1] = morale.getOrDefault((Long) m[3], 0.0);
        feel(c, minds);
        if (c.first()) db.update("update bond set adjust = adjust * 0.97 where career_id = ?", c.id);
        db.update("update seat set upheaval = upheaval * 0.7 where id = ?", c.seat);
        refresh(c);
    }

    private void event(Career c, String kind, long player, Long other, String title, String body) {
        db.update("insert into dressing_event (career_id, seat_id, day, kind, player_id, other_id, title, body) values (?,?,?,?,?,?,?,?)", c.id, c.seat, c.today, kind, player, other, title, body);
        news.add(c, "DRESSING_ROOM", title, body, null, "player:" + player);
    }

    // ------------------------------------------------------------------ conversations

    public record Answer(String response, List<String> reasons, String mood, String trust) {}

    @Transactional
    public Answer talk(Career c, long player, Talk.Topic topic, Talk.Tone tone) {
        Member m = room(c).get(player);
        Person p = m.person;
        Double attended = db.queryForObject("select avg(attended) from training_log where career_id = ? and player_id = ? and day > ? and load > 0", Double.class, c.id, player, c.today.minusDays(28));
        var facts = new Talk.Facts(p.status(), p.rating(), attended == null ? 1 : attended, p.matches() == 0 ? 0 : 10.0 * m.yellows / p.matches(), training.roleFit(c, player), p.years());
        var r = Talk.hold(topic, tone, p.mind(), p.personality(), facts, c.today);
        feel(c, List.<Object[]>of(new Object[]{json.write(r.mind()), r.morale(), c.id, player}));
        return new Answer(r.response(), r.reasons(), mood(r.mind()), trust(r.mind()));
    }

    /** Something the manager said in public. @param player the one it was about, or null */
    void heard(Career c, Long player, double trust, double squad) {
        if (squad != 0) db.update("update career_player set morale = least(1, greatest(0, morale + ?)) where career_id = ? and club_id = ?", squad, c.id, c.clubId);
        if (player == null || trust == 0) return;
        room(c).members.stream().filter(m -> m.person.id() == player).findFirst().ifPresent(m -> {
            Mind x = m.person.mind();
            feel(c, List.<Object[]>of(new Object[]{json.write(new Mind(x.trust() + trust, x.frustration(), x.playing(), x.promise(), x.lastTalk())), trust * .5, c.id, player}));
        });
    }

    /** For questions about them; null if the player is not in the squad. */
    Personality character(Career c, long player) { return room(c).members.stream().filter(m -> m.person.id() == player).map(m -> m.person.personality()).findFirst().orElse(null); }

    // ------------------------------------------------------------------ what the user sees

    private static String mood(Mind m) { return m.frustration() > .6 ? "Unhappy" : m.frustration() > .3 ? "Frustrated" : m.frustration() > .12 ? "Slightly concerned" : "Content"; }

    private static String trust(Mind m) { return m.trust() > .75 ? "Trusts you fully" : m.trust() > .5 ? "Trusts you" : m.trust() > .3 ? "Has doubts about you" : "Has lost trust in you"; }

    /** @param assessment what the staff have noticed; it can be incomplete or wrong early on */
    public record PlayerView(long id, String name, int age, Squad.Rank rank, Status expects, double expectedShare, double actualShare, String mood, String trust, double morale, List<String> assessment, LocalDate promisedBy, Double promisedShare, boolean captain) {}

    public record BondView(long a, String nameA, long b, String nameB, Squad.Bond kind) {}

    public record View(Squad.Cohesion cohesion, List<PlayerView> players, List<BondView> bonds, List<Map<String, Object>> events) {}

    public View view(Career c) {
        Room r = room(c);
        Long captain = setPieces.captain(c);
        List<Person> people = r.people();
        var ranks = Squad.hierarchy(people, r.influence);
        List<BondView> bonds = new ArrayList<>();
        for (int i = 0; i < people.size(); i++) for (int j = i + 1; j < people.size(); j++) {
            Person a = people.get(i), b = people.get(j);
            var k = Squad.bond(a, b, r.affinity(a, b));
            if (k != Squad.Bond.NEUTRAL && k != Squad.Bond.RESPECT) bonds.add(new BondView(a.id(), a.name(), b.id(), b.name(), k));
        }
        LocalDate started = db.queryForObject("select min(day) from training_log where career_id = ?", LocalDate.class, c.id);
        double weeks = started == null ? 0 : ChronoUnit.DAYS.between(started, c.today) / 7.0;
        return new View(Squad.cohesion(people, r.influence, r::affinity), people.stream().sorted(Comparator.comparingDouble(p -> -r.influence.get(p.id()))).map(p -> new PlayerView(p.id(), p.name(), p.age(), ranks.get(p.id()), p.status(), p.status().share, p.mind().playing(), mood(p.mind()), trust(p.mind()), p.morale(),
                p.personality().assess(Math.clamp(.25 + weeks / 30, 0, 1), c.seed + p.id()), p.mind().promise() == null ? null : p.mind().promise().until(), p.mind().promise() == null ? null : p.mind().promise().share(), captain != null && captain == p.id())).toList(),
                bonds, sql.rows("select id, day, kind, player_id, other_id, title, body from dressing_event where seat_id = ? order by id desc limit 30", c.seat));
    }
}
