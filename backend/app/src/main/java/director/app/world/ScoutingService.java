package director.app.world;

import director.analytics.PlayerProfile;
import director.analytics.scouting.*;
import director.app.ApiException;
import director.app.Json;
import director.app.model.*;
import director.app.model.Rows.FixtureRow;
import director.domain.*;
import director.world.squad.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

/** The analysis staff's work around a match: report, plan and review. Uses only what was observed in played matches. */
@Service
public class ScoutingService {
    private final JdbcTemplate db;
    private final Json json;
    private final ResultService results;
    private final SquadService squads;
    private final AnalyticsService analytics;
    private final StaffService staff;

    public ScoutingService(JdbcTemplate db, Json json, ResultService results, SquadService squads, AnalyticsService analytics, StaffService staff) { this.db = db; this.json = json; this.results = results; this.squads = squads; this.analytics = analytics; this.staff = staff; }

    private record Stored(long home, long away, LocalDate date, Pattern homePattern, Pattern awayPattern) {
        Pattern of(long club) { return club == home ? homePattern : awayPattern; }
    }

    private List<Stored> matches(Career c, LocalDate before, String more, Object... args) {
        List<Object> a = new ArrayList<>(List.of(c.id, before));
        a.addAll(List.of(args));
        return db.query("select f.home_id, f.away_id, f.match_date, d.home_pattern, d.away_pattern from match_detail d join fixture f on f.id = d.fixture_id join competition_season s on s.id = f.season_id where s.career_id = ? and f.match_date < ? and d.home_pattern is not null and " + more + " order by f.match_date desc",
                (rs, i) -> new Stored(rs.getLong(1), rs.getLong(2), rs.getObject(3, LocalDate.class), json.read(rs.getString(4), Pattern.class), json.read(rs.getString(5), Pattern.class)), a.toArray());
    }

    private Scout.Norms norms(Career c, LocalDate before) {
        // A year of the user's own league is the yardstick.
        var l = matches(c, before, "f.match_date > ? and s.competition_id = (select e.competition_id from competition_season e join competition k on k.id = e.competition_id join competition_registration r on r.season_id = e.id where e.career_id = ? and k.type = 'LEAGUE' and r.club_id = ? order by e.season_year desc limit 1)", before.minusDays(365), c.id, c.clubId);
        return Scout.Norms.from(l.stream().flatMap(m -> java.util.stream.Stream.of(m.homePattern, m.awayPattern)).toList());
    }

    private double reputation(long club) { return db.queryForObject("select reputation from club where id = ?", Double.class, club); }

    private double quality(Career c) { return staff.staff(c).analysis(); }

    private long opponent(Career c, FixtureRow f) {
        if (f.homeId() != c.clubId && f.awayId() != c.clubId) throw ApiException.invalid("That is not one of your matches");
        return f.homeId() == c.clubId ? f.awayId() : f.homeId();
    }

    private Scout.Report write(Career c, FixtureRow f) {
        long them = opponent(c, f);
        double level = reputation(them);
        Map<Long, Double> all = new HashMap<>();
        db.query("select id, reputation from club", rs -> { all.put(rs.getLong(1), rs.getDouble(2)); });
        LocalDate now = f.matchDate().isBefore(c.today) ? f.matchDate() : c.today;
        var seen = matches(c, now, "f.match_date > ? and (f.home_id = ? or f.away_id = ?)", now.minusDays(300), them, them).stream().map(m -> new Scout.Seen(m.date, m.of(them), all.get(m.home == them ? m.away : m.home) - level)).toList();
        return Scout.write(seen, norms(c, now), quality(c), reputation(c.clubId) > level + 2, now, c.seed * 17 + f.id());
    }

    /** What a rival's staff can tell about the user's team before a match, with the quality of their own analysts. */
    Scout.Report seenByRivals(Career c, FixtureRow f, long rival) {
        long me = c.clubId;
        double level = reputation(me);
        Map<Long, Double> all = new HashMap<>();
        db.query("select id, reputation from club", rs -> { all.put(rs.getLong(1), rs.getDouble(2)); });
        LocalDate day = f.matchDate();
        var seen = matches(c, day, "f.match_date > ? and (f.home_id = ? or f.away_id = ?)", day.minusDays(200), me, me).stream().map(m -> new Scout.Seen(m.date, m.of(me), all.get(m.home == me ? m.away : m.home) - level)).toList();
        if (seen.size() < 4) return new Scout.Report(seen.size(), null, null, List.of(), List.of(), List.of());
        return Scout.write(seen, norms(c, day), TrainingService.staff(reputation(rival)).getFirst().tactical(), reputation(rival) > level + 2, day, c.seed * 19 + f.id());
    }

    // ------------------------------------------------------------------ before the match

    /** @param strengths and weaknesses come from this season's matches, compared with players in the same position */
    public record Man(long id, String name, String positions, int minutes, double rating, List<String> strengths, List<String> weaknesses, boolean key) {}

    /** @param answers how to deal with each finding of the report, in the same order */
    public record View(long fixture, long club, String name, Scout.Report report, List<Answer> answers, List<Man> players, List<String> form, Plan plan, double preparation) {}

    public record Plan(List<Move> moves, Long markPlayer) {}

    private static final Map<String, String[]> WORDS = new LinkedHashMap<>();
    static {
        WORDS.put("xg", new String[]{"Gets into scoring positions", null}); WORDS.put("xa", new String[]{"Creates chances for others", null}); WORDS.put("progressivePasses", new String[]{"Moves the ball forward with passes", "Contributes little to build-up"});
        WORDS.put("progressiveCarries", new String[]{"Drives forward with the ball", null}); WORDS.put("dribblesCompleted", new String[]{"Beats opponents", null}); WORDS.put("aerialSuccess", new String[]{"Strong in the air", "Weak in the air"});
        WORDS.put("completionUnderPressure", new String[]{"Calm under pressure", "Loses the ball under pressure"}); WORDS.put("tackles", new String[]{"Wins many tackles", null}); WORDS.put("interceptions", new String[]{"Reads the game well", null});
        WORDS.put("errors", new String[]{null, "Makes costly mistakes"}); WORDS.put("goalsPrevented", new String[]{"Saves more than expected", "Concedes shots that should be saved"});
    }

    private List<Man> men(Career c, long club) {
        var rows = analytics.club(c, club);
        long key = rows.stream().filter(r -> r.profile().minutes() >= 270).max(Comparator.comparingDouble(r -> r.profile().values().get("rating"))).map(AnalyticsService.Row::id).orElse(0L);
        return rows.stream().limit(16).map(r -> {
            List<String> good = new ArrayList<>(), bad = new ArrayList<>();
            if (r.profile().minutes() >= 270) WORDS.forEach((k, w) -> {
                Integer p = r.profile().percentiles().get(k);
                if (p != null && p >= 82 && w[0] != null) good.add(w[0]);
                if (p != null && p <= 18 && w[1] != null) bad.add(w[1]);
            });
            return new Man(r.id(), r.name(), r.positions(), r.profile().minutes(), r.profile().values().get("rating"), good, bad, r.id() == key);
        }).toList();
    }

    public View view(Career c, long fixture) {
        FixtureRow f = results.fixture(fixture);
        long them = opponent(c, f);
        var saved = db.query("select report::text from match_plan where seat_id = ? and fixture_id = ?", (rs, i) -> json.read(rs.getString(1), Scout.Report.class), c.seat, fixture);
        List<String> form = db.query("select f.home_id, r.home_goals, r.away_goals, h.name hn, a.name an from match_result r join fixture f on f.id = r.fixture_id join competition_season s on s.id = f.season_id join club h on h.id = f.home_id join club a on a.id = f.away_id where s.career_id = ? and (f.home_id = ? or f.away_id = ?) and f.match_date < ? order by f.match_date desc limit 5",
                (rs, i) -> rs.getString("hn") + " " + rs.getInt(2) + "-" + rs.getInt(3) + " " + rs.getString("an"), c.id, them, them, f.matchDate());
        Scout.Report r = saved.isEmpty() || f.status().equals("SCHEDULED") ? write(c, f) : saved.getFirst();
        return new View(fixture, them, db.queryForObject("select name from club where id = ?", String.class, them), r, Answer.to(r, squads.read(squads.active(c))), men(c, them), form, plan(c, fixture).orElse(null), preparation(c));
    }

    private double preparation(Career c) { return db.queryForObject("select preparation from seat where id = ?", Double.class, c.seat); }

    /** Every move is the manager's choice; suggestions are never applied on their own. An empty plan withdraws it. */
    @Transactional
    public void prepare(Career c, long fixture, List<Move> moves, Long mark) {
        FixtureRow f = results.fixture(fixture);
        long them = opponent(c, f);
        if (f.status().equals("COMPLETED")) throw ApiException.conflict("That match has already been played");
        if (db.queryForObject("select count(*) from live_match where fixture_id = ?", Integer.class, fixture) > 0) throw ApiException.conflict("Finish the match in progress first");
        var chosen = moves.stream().distinct().toList();
        if (chosen.size() > 4) throw ApiException.invalid("Choose up to four changes; players cannot absorb more for one match");
        for (Move a : chosen) for (Move b : chosen) if (a.clashes(b)) throw ApiException.invalid(a.label + " and " + b.label.toLowerCase(Locale.ROOT) + " contradict each other");
        if (mark != null && db.queryForObject("select count(*) from career_player where career_id = ? and club_id = ? and player_id = ?", Integer.class, c.id, them, mark) == 0) throw ApiException.invalid("That player is not at the opposing club");
        db.update("insert into match_plan (seat_id, fixture_id, moves, mark_player, report, made) values (?,?,?,?,?::jsonb,?) on conflict (seat_id, fixture_id) do update set moves = excluded.moves, mark_player = excluded.mark_player, report = excluded.report, made = excluded.made",
                c.seat, fixture, chosen.stream().map(Move::name).toArray(String[]::new), mark, json.write(write(c, f)), c.today);
    }

    private Optional<Plan> plan(Career c, long fixture) {
        return db.query("select moves, mark_player from match_plan where seat_id = ? and fixture_id = ?", (rs, i) -> new Plan(Arrays.stream((String[]) rs.getArray(1).getArray()).map(Move::valueOf).toList(), rs.getObject(2, Long.class)), c.seat, fixture).stream().findFirst();
    }

    /** The user's tactic for this match. Without a plan it is the normal one. */
    public Tactic tactic(Career c, long fixture, Tactic normal) {
        var p = plan(c, fixture);
        if (p.isEmpty()) return normal;
        Tactic t = normal;
        for (Move m : p.get().moves) t = m.apply(t);
        if (p.get().markPlayer != null) t = mark(c, t, p.get().markPlayer);
        return t;
    }

    /** The defensive player who normally meets the marked opponent is told to stay tighter. */
    private Tactic mark(Career c, Tactic t, long player) {
        Position theirs = SquadService.positions(db.queryForObject("select positions from player where id = ?", String.class, player)).getFirst();
        double x, y;
        switch (theirs) {
            case ST -> { x = 25; y = 34; } case LW, LM -> { x = 30; y = 60; } case RW, RM -> { x = 30; y = 8; } case AM -> { x = 38; y = 34; }
            case CM, DM -> { x = 52; y = 34; } case LB, LWB -> { x = 68; y = 60; } case RB, RWB -> { x = 68; y = 8; } default -> { x = 80; y = 34; }
        }
        int best = 1;
        for (int i = 2; i < 11; i++) if (away(t.slots().get(i), x, y) < away(t.slots().get(best), x, y)) best = i;
        TacticSlot s = t.slots().get(best);
        Set<PlayerInstruction> orders = EnumSet.of(PlayerInstruction.MARK_TIGHTER);
        orders.addAll(s.instructions());
        return t.withSlot(best, new TacticSlot(s.x(), s.y(), s.role(), s.duty(), orders));
    }

    private static double away(TacticSlot s, double x, double y) { return Math.hypot(s.x() - x, s.y() - y); }

    // ------------------------------------------------------------------ after the match

    public record Reviewed(long fixture, Scout.Report report, Plan plan, Scout.Review review) {}

    public Reviewed review(Career c, long fixture) {
        FixtureRow f = results.fixture(fixture);
        long them = opponent(c, f);
        var played = matches(c, f.matchDate().plusDays(1), "f.id = ?", fixture);
        if (played.isEmpty()) throw ApiException.conflict("That match has not been played");
        var saved = db.query("select report::text from match_plan where seat_id = ? and fixture_id = ?", (rs, i) -> json.read(rs.getString(1), Scout.Report.class), c.seat, fixture);
        // Without a stored plan, rebuild what the staff knew on the day.
        Scout.Report r = saved.isEmpty() ? write(c, f) : saved.getFirst();
        Map<String, double[]> sum = new HashMap<>();
        matches(c, f.matchDate(), "f.match_date > ? and (f.home_id = ? or f.away_id = ?)", f.matchDate().minusDays(200), c.clubId, c.clubId).forEach(m -> m.of(c.clubId).measures().forEach((k, v) -> { double[] s = sum.computeIfAbsent(k, x -> new double[2]); s[0] += v; s[1]++; }));
        Map<String, Double> usual = new HashMap<>();
        sum.forEach((k, s) -> usual.put(k, s[0] / s[1]));
        Plan p = plan(c, fixture).orElse(new Plan(List.of(), null));
        return new Reviewed(fixture, r, p, Scout.review(r, played.getFirst().of(them), played.getFirst().of(c.clubId), usual, norms(c, f.matchDate().plusDays(1)), p.moves));
    }
}
