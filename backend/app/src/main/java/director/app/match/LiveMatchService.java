package director.app.match;

import director.app.ApiException;
import director.app.Json;
import director.app.model.Career;
import director.app.model.Rows.FixtureRow;
import director.app.world.*;
import director.match.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Matches in progress. Their inputs, decisions and position are stored after every call, so closing the game
 * mid-match loses nothing: the engine rebuilds the same match from them. Two friends who meet share one match.
 */
@Service
public class LiveMatchService {
    private final JdbcTemplate db;
    private final Json json;
    private final Seats seats;
    private final MatchdayService matchday;
    private final ResultService results;
    private final Map<Long, Live> running = new ConcurrentHashMap<>();

    public LiveMatchService(JdbcTemplate db, Json json, Seats seats, MatchdayService matchday, ResultService results) { this.db = db; this.json = json; this.seats = seats; this.matchday = matchday; this.results = results; }

    /** @param present seats that have opened the match, @param paused the seat that stopped the clock */
    public record Live(MatchdayService.Prepared match, MatchSimulation sim, Set<Long> present, long[] paused) {
        Live(MatchdayService.Prepared match, MatchSimulation sim) { this(match, sim, ConcurrentHashMap.newKeySet(), new long[1]); }
    }

    @Transactional
    public Live start(long careerId, long fixtureId, boolean assistant) {
        employed(careerId);
        Career c = seats.lock(careerId);
        Optional<Live> existing = find(c);
        if (existing.isPresent()) return existing.get();
        FixtureRow f = due(c, fixtureId);
        if (both(c, f)) {
            var friend = c.at(f.homeId() == c.clubId ? f.awayId() : f.homeId()).orElseThrow();
            if (friend.today().isBefore(f.matchDate())) throw ApiException.conflict(friend.managerName() + " has not reached this matchday yet");
        }
        // Whoever opens a match wants to play it themselves.
        db.update("update seat set ready = null where id = ?", c.seat);
        c.clock = c.today;
        var p = c.from(null, () -> matchday.prepare(c, List.of(f), assistant && !both(c, f)).getFirst());
        c.clock = null;
        Live l = new Live(p, new MatchSimulation(p.home(), p.away(), p.context()));
        db.update("insert into live_match (career_id, fixture_id, seed, context, home_sheet, away_sheet, commands, step) values (?,?,?,?::jsonb,?::jsonb,?::jsonb,'[]',0)", careerId, fixtureId, p.context().seed(), json.write(p.context()), json.write(p.home()), json.write(p.away()));
        running.put(fixtureId, l);
        l.present.add(c.seat);
        return l;
    }

    /** Two humans, both there. */
    private void employed(long careerId) { if (db.queryForObject("select dismissed is not null from seat where id = ?", Boolean.class, seats.get(careerId).seat)) throw ApiException.conflict("Choose your next club first"); }

    public static boolean both(Career c, FixtureRow f) { return c.at(f.homeId()).filter(s -> !s.away()).isPresent() && c.at(f.awayId()).filter(s -> !s.away()).isPresent(); }

    /** Plays the whole match at once with the assistant on the touchline. */
    @Transactional
    public void instant(long careerId, long fixtureId) {
        employed(careerId);
        Career c = seats.lock(careerId);
        if (find(c).isPresent()) throw ApiException.conflict("A match is already in progress");
        FixtureRow f = due(c, fixtureId);
        if (both(c, f)) throw ApiException.conflict("You play a friend: open the match together");
        c.on(c.today, () -> matchday.complete(c, matchday.play(matchday.prepare(c, List.of(f), true))));
    }

    private FixtureRow due(Career c, long fixtureId) {
        FixtureRow f = results.fixture(fixtureId);
        long owner = db.queryForObject("select career_id from competition_season where id = ?", Long.class, f.seasonId());
        if (owner != c.id || f.homeId() != c.clubId && f.awayId() != c.clubId) throw ApiException.invalid("That is not one of your matches");
        if (f.status().equals("COMPLETED")) throw ApiException.conflict("That match has already been played");
        if (f.matchDate().isAfter(c.today)) throw ApiException.conflict("That match is on " + f.matchDate());
        return f;
    }

    /** The match the manager looking at the career is in. */
    public Optional<Live> find(long careerId) { return find(seats.get(careerId)); }

    private Optional<Live> find(Career c) {
        Long id = db.queryForList("select l.fixture_id from live_match l join fixture f on f.id = l.fixture_id where l.career_id = ? and (f.home_id = ? or f.away_id = ?)", Long.class, c.id, c.clubId, c.clubId).stream().findFirst().orElse(null);
        if (id == null) return Optional.empty();
        Live l = running.computeIfAbsent(id, this::rebuild);
        l.present.add(c.seat);
        return Optional.of(l);
    }

    private Live rebuild(long fixture) {
        return db.query("select * from live_match where fixture_id = ?", (rs, i) -> {
            TeamSheet h = json.read(rs.getString("home_sheet"), TeamSheet.class), a = json.read(rs.getString("away_sheet"), TeamSheet.class);
            MatchContext ctx = json.read(rs.getString("context"), MatchContext.class);
            List<Command.Timed> commands = json.read(rs.getString("commands"), new TypeReference<>() {});
            return new Live(new MatchdayService.Prepared(results.fixture(rs.getLong("fixture_id")), h, a, ctx), MatchSimulation.resume(h, a, ctx, commands, rs.getInt("step")));
        }, fixture).getFirst();
    }

    private Live get(Career c) { return find(c).orElseThrow(() -> ApiException.notFound("A match in progress")); }

    public Live get(long careerId) { return get(seats.get(careerId)); }

    /** When friends meet, the home side's screen drives the clock; the other one follows it. */
    public boolean drives(Career c, Live l) { return !both(c, l.match.fixture()) || l.match.fixture().homeId() == c.clubId; }

    /** Whether the clock may run: both friends have to be there and nobody has stopped it. */
    public static boolean runs(Career c, Live l) { return !both(c, l.match.fixture()) || l.paused[0] == 0 && l.present.size() > 1; }

    /** Reading a match while it moves on would show half a moment. */
    public <T> T still(Live l, java.util.function.Supplier<T> look) { synchronized (l) { return look.get(); } }

    @Transactional
    public Live advance(long careerId, double seconds) {
        Career c = seats.lock(careerId);
        Live l = get(c);
        if (!drives(c, l) || !runs(c, l)) return l;
        try {
            synchronized (l) { l.sim.advance(Math.clamp(seconds, .5, 7200)); }
            save(l);
        } catch (RuntimeException e) { running.remove(l.match.fixture().id()); throw e; } // rebuilt from the stored position next time
        return l;
    }

    /** Either friend may stop the clock; only the one who did starts it again. */
    @Transactional
    public Live pause(long careerId, boolean stop) {
        Career c = seats.lock(careerId);
        Live l = get(c);
        if (stop && l.paused[0] == 0) l.paused[0] = c.seat; else if (!stop && l.paused[0] == c.seat) l.paused[0] = 0;
        return l;
    }

    @Transactional
    public Live command(long careerId, Command cmd) {
        Live l = get(seats.lock(careerId));
        try { synchronized (l) { l.sim.apply(cmd); } } catch (IllegalArgumentException e) { throw ApiException.invalid(e.getMessage()); }
        save(l);
        return l;
    }

    private void save(Live l) { db.update("update live_match set commands = ?::jsonb, step = ? where fixture_id = ?", json.write(l.sim.commands()), l.sim.steps(), l.match.fixture().id()); }

    /** Turns a finished live match into an official result. */
    @Transactional
    public long finish(long careerId) {
        Career c = seats.lock(careerId);
        Live l = get(c);
        if (!l.sim.finished()) throw ApiException.conflict("The match is still being played");
        long id = l.match.fixture().id();
        c.on(c.today, () -> matchday.complete(c, List.of(MatchdayService.played(l.match, l.sim.result()))));
        db.update("delete from live_match where fixture_id = ?", id);
        running.remove(id);
        return id;
    }

    public void forget(long careerId) { running.values().removeIf(l -> db.queryForObject("select count(*) from fixture where id = ?", Integer.class, l.match.fixture().id()) == 0); }
}
