package director.app.match;

import director.app.ApiException;
import director.app.Json;
import director.app.model.Career;
import director.app.model.Repositories.Careers;
import director.app.model.Rows.FixtureRow;
import director.app.world.ResultService;
import director.match.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The user's match in progress. Its inputs, decisions and position are stored after every call, so closing the game
 * mid-match loses nothing: the engine rebuilds the same match from them.
 */
@Service
public class LiveMatchService {
    private final JdbcTemplate db;
    private final Json json;
    private final Careers careers;
    private final MatchdayService matchday;
    private final ResultService results;
    private final Map<Long, Live> running = new ConcurrentHashMap<>();

    public LiveMatchService(JdbcTemplate db, Json json, Careers careers, MatchdayService matchday, ResultService results) { this.db = db; this.json = json; this.careers = careers; this.matchday = matchday; this.results = results; }

    public record Live(MatchdayService.Prepared match, MatchSimulation sim) {}

    @Transactional
    public Live start(long careerId, long fixtureId, boolean assistant) {
        Career c = careers.lock(careerId).orElseThrow(() -> ApiException.notFound("Career"));
        Optional<Live> existing = find(careerId);
        if (existing.isPresent()) return existing.get();
        FixtureRow f = due(c, fixtureId);
        var p = matchday.prepare(c, List.of(f), assistant).getFirst();
        Live l = new Live(p, new MatchSimulation(p.home(), p.away(), p.context()));
        db.update("insert into live_match (career_id, fixture_id, seed, context, home_sheet, away_sheet, commands, step) values (?,?,?,?::jsonb,?::jsonb,?::jsonb,'[]',0)", careerId, fixtureId, p.context().seed(), json.write(p.context()), json.write(p.home()), json.write(p.away()));
        running.put(careerId, l);
        return l;
    }

    /** Plays the whole match at once with the assistant on the touchline. */
    @Transactional
    public void instant(long careerId, long fixtureId) {
        Career c = careers.lock(careerId).orElseThrow(() -> ApiException.notFound("Career"));
        if (find(careerId).isPresent()) throw ApiException.conflict("A match is already in progress");
        matchday.complete(c, matchday.play(matchday.prepare(c, List.of(due(c, fixtureId)), true)));
    }

    private FixtureRow due(Career c, long fixtureId) {
        FixtureRow f = results.fixture(fixtureId);
        long owner = db.queryForObject("select career_id from competition_season where id = ?", Long.class, f.seasonId());
        if (owner != c.id || f.homeId() != c.clubId && f.awayId() != c.clubId) throw ApiException.invalid("That is not one of your matches");
        if (f.status().equals("COMPLETED")) throw ApiException.conflict("That match has already been played");
        if (f.matchDate().isAfter(c.today)) throw ApiException.conflict("That match is on " + f.matchDate());
        return f;
    }

    public Optional<Live> find(long careerId) {
        Live l = running.get(careerId);
        if (l != null) return Optional.of(l);
        return db.query("select * from live_match where career_id = ?", (rs, i) -> {
            TeamSheet h = json.read(rs.getString("home_sheet"), TeamSheet.class), a = json.read(rs.getString("away_sheet"), TeamSheet.class);
            MatchContext ctx = json.read(rs.getString("context"), MatchContext.class);
            List<Command.Timed> commands = json.read(rs.getString("commands"), new TypeReference<>() {});
            return new Live(new MatchdayService.Prepared(results.fixture(rs.getLong("fixture_id")), h, a, ctx), MatchSimulation.resume(h, a, ctx, commands, rs.getInt("step")));
        }, careerId).stream().findFirst().map(x -> { running.put(careerId, x); return x; });
    }

    public Live get(long careerId) { return find(careerId).orElseThrow(() -> ApiException.notFound("A match in progress")); }

    @Transactional
    public Live advance(long careerId, double seconds) {
        careers.lock(careerId);
        Live l = get(careerId);
        try {
            l.sim.advance(Math.clamp(seconds, .5, 7200));
            save(careerId, l);
        } catch (RuntimeException e) { running.remove(careerId); throw e; } // rebuilt from the stored position next time
        return l;
    }

    @Transactional
    public Live command(long careerId, Command cmd) {
        careers.lock(careerId);
        Live l = get(careerId);
        try { l.sim.apply(cmd); } catch (IllegalArgumentException e) { throw ApiException.invalid(e.getMessage()); }
        save(careerId, l);
        return l;
    }

    private void save(long careerId, Live l) { db.update("update live_match set commands = ?::jsonb, step = ? where career_id = ?", json.write(l.sim.commands()), l.sim.steps(), careerId); }

    /** Turns a finished live match into an official result. */
    @Transactional
    public long finish(long careerId) {
        Career c = careers.lock(careerId).orElseThrow(() -> ApiException.notFound("Career"));
        Live l = get(careerId);
        if (!l.sim.finished()) throw ApiException.conflict("The match is still being played");
        matchday.complete(c, List.of(MatchdayService.played(l.match, l.sim.result())));
        db.update("delete from live_match where career_id = ?", careerId);
        running.remove(careerId);
        return l.match.fixture().id();
    }

    public void forget(long careerId) { running.remove(careerId); }
}
