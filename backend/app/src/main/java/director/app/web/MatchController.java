package director.app.web;

import director.analytics.*;
import director.app.*;
import director.app.match.*;
import director.app.model.Career;
import director.app.world.CareerService;
import director.domain.Tactic;
import director.match.*;
import director.tactics.*;

import jakarta.validation.constraints.NotNull;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import tools.jackson.core.type.TypeReference;

import java.util.*;

@RestController
@RequestMapping("/api")
public class MatchController {
    private final LiveMatchService live;
    private final CareerService careers;
    private final Sql sql;
    private final JdbcTemplate db;
    private final Json json;

    public MatchController(LiveMatchService live, CareerService careers, Sql sql, JdbcTemplate db, Json json) { this.live = live; this.careers = careers; this.sql = sql; this.db = db; this.json = json; }

    // ------------------------------------------------------------------ live

    public record Person(long id, String name, int shirt, int slot, double condition, int yellows, double x, double y, double rating, int goals, String role) {}

    public record BenchMan(long id, String name, int shirt, String position, double condition) {}

    public record LiveSide(long clubId, String name, Tactic tactic, List<Person> players, List<BenchMan> bench, int subsUsed, TeamStats stats) {}

    public record Shot(int seq, int side, int minute, long player, double x, double y, double xg, Outcome outcome) {}

    /** @param drives this screen moves the clock, @param stoppedByMe whether this manager paused it */
    public record Together(boolean drives, boolean running, boolean bothHere, boolean stoppedByMe) {}

    public record LiveView(long fixtureId, int mySide, boolean finished, double clock, int period, int homeGoals, int awayGoals, int possessionSide, double ballX, double ballY, List<LiveSide> sides,
                           List<Commentary.Line> commentary, List<Double> momentum, List<Shot> shots, String weather, Together together) {}

    @GetMapping("/careers/{id}/live")
    public LiveView view(@PathVariable long id) { return view(id, live.get(id)); }

    private LiveView view(long careerId, LiveMatchService.Live l) { return live.still(l, () -> look(careerId, l)); }

    private LiveView look(long careerId, LiveMatchService.Live l) {
        Career c = careers.get(careerId);
        MatchSimulation sim = l.sim();
        var p = l.match();
        MatchAnalysis a = MatchAnalysis.of(sim.soFar());
        Map<Long, String> names = names(p.home(), p.away());
        List<LiveSide> sides = new ArrayList<>();
        for (int s = 0; s < 2; s++) {
            TeamSheet sheet = s == 0 ? p.home() : p.away();
            Tactic t = sim.tactic(s);
            List<Person> on = sim.onPitch(s).stream().map(o -> {
                PlayerStats ps = a.players.get(o.id());
                return new Person(o.id(), o.name(), o.shirt(), o.slot(), o.condition(), o.yellows(), o.x(), o.y(), ps == null ? 6.4 : ps.rating(), ps == null ? 0 : ps.goals(), t.slots().get(o.slot()).role().code);
            }).toList();
            sides.add(new LiveSide(sheet.id(), sheet.name(), t, on, sim.bench(s).stream().map(b -> new BenchMan(b.id(), b.name(), b.shirt(), b.position().name(), b.condition())).toList(), sim.substitutionsUsed(s), a.teams[s]));
        }
        return new LiveView(p.fixture().id(), p.fixture().homeId() == c.clubId ? 0 : 1, sim.finished(), sim.clock(), sim.period(), sim.goals(0), sim.goals(1), sim.possessionSide(), sim.ballX(), sim.ballY(), sides,
                new Commentary(names, p.home().name(), p.away().name()).write(sim.events()), a.momentum(5), shots(sim.events()), p.context().weather().name(), LiveMatchService.both(c, p.fixture()) ? new Together(live.drives(c, l), LiveMatchService.runs(c, l), l.present().size() > 1, l.paused()[0] == c.seat) : null);
    }

    public record Start(@NotNull Long fixtureId, Boolean assistant) {}

    @PostMapping("/careers/{id}/live/start")
    public LiveView start(@PathVariable long id, @RequestBody Start s) { return view(id, live.start(id, s.fixtureId, Boolean.TRUE.equals(s.assistant))); }

    public record AdvanceBy(double seconds) {}

    @PostMapping("/careers/{id}/live/advance")
    public LiveView advance(@PathVariable long id, @RequestBody AdvanceBy a) { return view(id, live.advance(id, a.seconds)); }

    @PostMapping("/careers/{id}/live/tactic")
    public LiveView tactic(@PathVariable long id, @RequestBody Tactic t) { return view(id, live.command(id, new Command.ChangeTactic(side(id), t))); }

    public record Sub(@NotNull Long off, @NotNull Long on) {}

    @PostMapping("/careers/{id}/live/substitution")
    public LiveView sub(@PathVariable long id, @RequestBody Sub s) { return view(id, live.command(id, new Command.Substitute(side(id), s.off, s.on))); }

    public record Pause(boolean stop) {}

    @PostMapping("/careers/{id}/live/pause")
    public LiveView pause(@PathVariable long id, @RequestBody Pause p) { return view(id, live.pause(id, p.stop)); }

    @PostMapping("/careers/{id}/live/finish")
    public Map<String, Object> finish(@PathVariable long id) { return Map.of("fixtureId", live.finish(id)); }

    @PostMapping("/careers/{id}/fixtures/{fixtureId}/instant")
    public Map<String, Object> instant(@PathVariable long id, @PathVariable long fixtureId) { live.instant(id, fixtureId); return Map.of("fixtureId", fixtureId); }

    private int side(long id) { return live.get(id).match().fixture().homeId() == careers.get(id).clubId ? 0 : 1; }

    // ------------------------------------------------------------------ report

    /** Any finished match. The user's own matches keep every event, so they come with maps, networks and an explanation. */
    @GetMapping("/matches/{fixtureId}")
    public Map<String, Object> report(@PathVariable long fixtureId) {
        Map<String, Object> m = sql.one("Match", CareerController.FIXTURES + " where f.id = ? and f.status = 'COMPLETED'", fixtureId);
        m.put("corrections", sql.rows("select old_home, old_away, new_home, new_away, reason, decided from result_correction where fixture_id = ? order by id", fixtureId));
        var detail = sql.rows("select home_stats, away_stats, occasion, home_sheet is not null as full_record from match_detail where fixture_id = ?", fixtureId);
        if (detail.isEmpty()) { m.put("fullRecord", false); return m; } // an administrative result has no match behind it
        m.putAll(detail.getFirst());
        m.put("players", sql.rows("select x.*, p.name, c.shirt, p.positions from player_match x join player p on p.id = x.player_id join competition_season s on s.id = x.season_id left join career_player c on c.player_id = p.id and c.career_id = s.career_id where x.fixture_id = ? order by x.started desc, x.rating desc", fixtureId));
        if (!Boolean.TRUE.equals(m.get("fullRecord"))) return m;

        var raw = db.queryForMap("select home_sheet::text h, away_sheet::text a, tracks::text t, commands::text k from match_detail where fixture_id = ?", fixtureId);
        TeamSheet h = json.read((String) raw.get("h"), TeamSheet.class), a = json.read((String) raw.get("a"), TeamSheet.class);
        List<PlayerTrack> tracks = json.read((String) raw.get("t"), new TypeReference<>() {});
        List<Command.Timed> commands = json.read((String) raw.get("k"), new TypeReference<>() {});
        List<MatchEvent> events = db.query("select * from match_event where fixture_id = ? order by seq", (rs, i) -> new MatchEvent(rs.getInt("seq"), rs.getInt("period"), rs.getDouble("second"), rs.getInt("side"), EventType.valueOf(rs.getString("type")), Outcome.valueOf(rs.getString("outcome")),
                rs.getLong("player_id"), rs.getLong("other_id"), rs.getDouble("x"), rs.getDouble("y"), rs.getDouble("end_x"), rs.getDouble("end_y"), rs.getDouble("xg"), rs.getDouble("pressure"), rs.getString("detail")), fixtureId);
        TeamStats hs = json.read(db.queryForObject("select home_stats::text from match_detail where fixture_id = ?", String.class, fixtureId), TeamStats.class);
        MatchAnalysis an = new MatchAnalysis(events, new double[]{hs.possession(), 100 - hs.possession()}, tracks);
        Map<Long, String> names = names(h, a);
        long user = careers.get(db.queryForObject("select s.career_id from competition_season s join fixture f on f.season_id = s.id where f.id = ?", Long.class, fixtureId)).clubId;
        int mine = h.id() == user ? 0 : 1;
        m.put("mySide", mine);
        m.put("commentary", new Commentary(names, h.name(), a.name()).write(events));
        m.put("timeline", an.xgTimeline());
        m.put("momentum", an.momentum(5));
        m.put("shots", shots(events));
        m.put("networks", List.of(an.network(0, 3), an.network(1, 3)));
        m.put("tracks", tracks);
        m.put("tactics", List.of(h.tactic(), a.tactic()));
        m.put("shapes", List.of(shape(h), shape(a)));
        m.put("tacticalChanges", commands.size());
        m.put("defensive", events.stream().filter(e -> (e.type() == EventType.TACKLE && e.outcome() == Outcome.SUCCESS) || e.type() == EventType.INTERCEPTION || e.type() == EventType.CLEARANCE)
                .map(e -> Map.of("side", e.side(), "x", e.x(), "y", e.y(), "type", e.type().name(), "player", e.player())).toList());
        m.put("insights", Insights.explain(an, events, mine, (mine == 0 ? h : a).tactic(), (mine == 0 ? h : a).name(), (mine == 0 ? a : h).name(), names));
        return m;
    }

    private static Map<String, String> shape(TeamSheet s) {
        TeamPlan p = new TeamPlan(s.tactic());
        Map<String, String> m = new LinkedHashMap<>();
        for (Phase ph : Phase.values()) m.put(ph.name(), p.shape(ph).label());
        return m;
    }

    private static List<Shot> shots(List<MatchEvent> ev) { return ev.stream().filter(e -> e.type() == EventType.SHOT).map(e -> new Shot(e.seq(), e.side(), e.minute(), e.player(), e.x(), e.y(), e.xg(), e.outcome())).toList(); }

    private static Map<Long, String> names(TeamSheet... sheets) {
        Map<Long, String> m = new HashMap<>();
        for (TeamSheet s : sheets) { s.starters().forEach(p -> m.put(p.id(), p.name())); s.bench().forEach(p -> m.put(p.id(), p.name())); }
        return m;
    }
}
