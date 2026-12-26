package director.app.world;

import director.app.ApiException;
import director.app.Json;
import director.app.model.Career;
import director.match.TeamSheet;
import director.tactics.setpieces.*;
import director.tactics.setpieces.Routine.*;
import director.world.squad.SetPiecePlanner;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/** The user's rehearsed set pieces. Other clubs use a competent standard plan. */
@Service
public class SetPieceService {
    /** How well a professional side knows ordinary routines. */
    private static final double USUAL = .5, NEW = .2;
    private final JdbcTemplate db;
    private final Json json;

    public SetPieceService(JdbcTemplate db, Json json) { this.db = db; this.json = json; }

    public SetPiecePlan plan(Career c) {
        return db.query("select plan::text from set_piece_plan where seat_id = ?", (rs, i) -> json.read(rs.getString(1), SetPiecePlan.class), c.seat).stream().findFirst().orElseGet(() -> SetPiecePlanner.basic(USUAL));
    }

    private void store(Career c, SetPiecePlan p) { db.update("insert into set_piece_plan (seat_id, plan) values (?, ?::jsonb) on conflict (seat_id) do update set plan = excluded.plan", c.seat, json.write(p)); }

    public TeamSheet ready(Career c, TeamSheet sheet, boolean user) { return SetPiecePlanner.ready(sheet, user ? plan(c) : SetPiecePlanner.basic(USUAL)); }

    /** @param sessions full set-piece sessions held today, shared between all saved routines */
    void dayEnded(Career c, double sessions, double coaching) {
        SetPiecePlan p = plan(c);
        int n = Math.max(1, p.corners().size() + p.freeKicks().size());
        java.util.function.UnaryOperator<Routine> day = r -> (sessions > 0 ? r.rehearsed(3 * sessions / n, coaching) : r).faded(1 / 7.0);
        store(c, new SetPiecePlan(p.corners().stream().map(day).toList(), p.freeKicks().stream().map(day).toList(), p.defence(), p.takers(), p.penaltyTakers(), p.keeperHabit()));
    }

    /** @param jobs by tactic slot 1-10; empty lets the coaches decide on matchday */
    public record Draft(String name, Play play, Swing swing, Map<Integer, Job> jobs) {}

    public record Change(List<Draft> corners, List<Draft> freeKicks, SetPiecePlan.Defence defence, List<Long> takers, List<Long> penaltyTakers, SetPiecePlan.KeeperHabit keeperHabit) {}

    @Transactional
    public SetPiecePlan change(Career c, Change x) {
        SetPiecePlan old = plan(c);
        List<Long> takers = x.takers == null ? List.of() : x.takers, penalties = x.penaltyTakers == null ? List.of() : x.penaltyTakers;
        Set<Long> all = new HashSet<>(takers);
        all.addAll(penalties);
        if (!all.isEmpty() && db.queryForObject("select count(*) from career_player where career_id = ? and club_id = ? and player_id = any(?)", Integer.class, c.id, c.clubId, all.toArray(new Long[0])) != all.size()) throw ApiException.invalid("A chosen taker is not in your squad");
        var p = new SetPiecePlan(merge(x.corners, old.corners()), merge(x.freeKicks, old.freeKicks()), x.defence == null ? old.defence() : x.defence, takers, penalties, x.keeperHabit == null ? old.keeperHabit() : x.keeperHabit);
        store(c, p);
        return p;
    }

    /** Players keep what they know of a routine; a new one starts almost from nothing and changed jobs cost a little. */
    private static List<Routine> merge(List<Draft> l, List<Routine> old) {
        if (l == null) return old;
        if (l.size() > 5) throw ApiException.invalid("Keep up to five routines of each kind; more cannot be rehearsed properly");
        return l.stream().map(d -> {
            if (d.name == null || d.name.isBlank() || d.name.length() > 40 || d.play == null || d.swing == null) throw ApiException.invalid("A routine needs a name, a type and a delivery");
            Map<Integer, Job> jobs = d.jobs == null ? Map.of() : d.jobs;
            if (jobs.keySet().stream().anyMatch(i -> i < 1 || i > 10)) throw ApiException.invalid("Jobs belong to the ten outfield places");
            double known = old.stream().filter(r -> r.play() == d.play).mapToDouble(r -> r.familiarity() * (r.swing() == d.swing ? 1 : .8) * (r.jobs().equals(jobs) ? 1 : .85)).max().orElse(NEW);
            return new Routine(d.name.trim(), d.play, d.swing, jobs, known);
        }).toList();
    }
}
