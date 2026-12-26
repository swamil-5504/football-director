package director.app.web;

import director.app.ApiException;
import director.app.Json;
import director.app.model.Career;
import director.app.model.Repositories.Tactics;
import director.app.model.UserTactic;
import director.app.world.*;
import director.domain.*;
import director.tactics.*;
import director.world.squad.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.*;

@RestController
@RequestMapping("/api/careers/{careerId}/tactics")
public class TacticController {
    private final Tactics tactics;
    private final CareerService careers;
    private final SquadService squads;
    private final TrainingService training;
    private final Json json;

    public TacticController(Tactics tactics, CareerService careers, SquadService squads, TrainingService training, Json json) { this.tactics = tactics; this.careers = careers; this.squads = squads; this.training = training; this.json = json; }

    public record View(long id, String name, boolean active, double familiarity, Tactic tactic, Long[] starters, Long[] bench) {}

    /** @param starters player ids in slot order; null marks an empty place */
    public record Save(@NotBlank @Size(max = 40) String name, @NotNull Tactic tactic, List<Long> starters, List<Long> bench) {}

    public record Fit(long player, double rating, double familiarity) {}

    /** @param ratings expected level of every squad player in every slot, best first */
    public record Preview(Map<Phase, Shape> shapes, List<String> slotPositions, List<List<Fit>> ratings, List<String> warnings) {}

    private View view(UserTactic t) { return new View(t.id, t.name, t.active, t.familiarity.doubleValue(), squads.read(t), t.starters, t.bench); }

    private UserTactic owned(long careerId, long id) { return tactics.findById(id).filter(t -> t.seatId.equals(careers.get(careerId).seat)).orElseThrow(() -> ApiException.notFound("Tactic")); }

    @GetMapping
    public List<View> list(@PathVariable long careerId) { return tactics.findBySeatIdOrderById(careers.get(careerId).seat).stream().map(this::view).toList(); }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public View create(@PathVariable long careerId, @Valid @RequestBody Save s) {
        Career c = careers.get(careerId);
        if (tactics.findBySeatIdOrderById(c.seat).size() >= 8) throw ApiException.conflict("You can keep up to eight tactics. Delete one first");
        UserTactic t = new UserTactic();
        t.careerId = careerId;
        t.seatId = c.seat;
        t.familiarity = new BigDecimal("0.6");
        apply(c, t, s);
        tactics.saveAndFlush(t);
        // The squad starts from what it already knows of the current tactic.
        UserTactic now = squads.active(c);
        training.changed(c, now.id, squads.read(now), now.starters, t);
        return view(tactics.save(t));
    }

    @PutMapping("/{id}")
    @Transactional
    public View update(@PathVariable long careerId, @PathVariable long id, @Valid @RequestBody Save s) {
        UserTactic t = owned(careerId, id);
        // Learning is lost in proportion to how much of the system changes.
        Tactic old = squads.read(t);
        Long[] before = t.starters;
        Career c = careers.get(careerId);
        apply(c, t, s);
        training.changed(c, t.id, old, before, t);
        return view(tactics.save(t));
    }

    private void apply(Career c, UserTactic t, Save s) {
        for (int i = 0; i < 11; i++) for (int j = i + 1; j < 11; j++) {
            var a = s.tactic.slots().get(i);
            var b = s.tactic.slots().get(j);
            if (Math.hypot(a.x() - b.x(), a.y() - b.y()) < 4) throw ApiException.invalid("Two players share the same place on the pitch");
        }
        Set<Long> mine = new HashSet<>();
        squads.squad(c.id, c.clubId, c.today).forEach(p -> mine.add(p.id()));
        Long[] xi = s.starters == null || s.starters.isEmpty() ? new Long[0] : s.starters.toArray(Long[]::new), bench = s.bench == null ? new Long[0] : s.bench.toArray(Long[]::new);
        if (xi.length != 0 && xi.length != 11) throw ApiException.invalid("Pick a player or leave a gap for each of the 11 places");
        if (bench.length > SquadSelector.BENCH) throw ApiException.invalid("The bench holds " + SquadSelector.BENCH + " players");
        Set<Long> seen = new HashSet<>();
        for (Long[] l : new Long[][]{xi, bench}) for (Long id : l) if (id != null) {
            if (!mine.contains(id)) throw ApiException.invalid("A selected player is not in your squad");
            if (!seen.add(id)) throw ApiException.invalid("A player is selected twice");
        }
        t.name = s.name.trim();
        t.tactic = json.write(new Tactic(s.name.trim(), s.tactic.formation(), s.tactic.slots(), s.tactic.instructions()));
        t.starters = xi;
        t.bench = bench;
    }

    @PostMapping("/{id}/activate")
    @Transactional
    public View activate(@PathVariable long careerId, @PathVariable long id) {
        UserTactic t = owned(careerId, id);
        for (UserTactic o : tactics.findBySeatIdOrderById(t.seatId)) if (o.active && !o.id.equals(id)) {
            training.upheaval(careers.get(careerId), o.familiarity.subtract(t.familiarity).doubleValue());
            o.active = false;
            tactics.saveAndFlush(o);
        }
        t.active = true;
        return view(tactics.save(t));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable long careerId, @PathVariable long id) {
        UserTactic t = owned(careerId, id);
        if (t.active) throw ApiException.conflict("Make another tactic active before deleting this one");
        tactics.delete(t);
    }

    /** The shapes a tactic really produces: these are the positions the match engine aims for in each phase. */
    @PostMapping("/preview")
    public Preview preview(@PathVariable long careerId, @RequestBody Tactic t) {
        Career c = careers.get(careerId);
        TeamPlan plan = new TeamPlan(t);
        Map<Phase, Shape> shapes = new EnumMap<>(Phase.class);
        for (Phase p : Phase.values()) shapes.put(p, plan.shape(p));
        List<SquadPlayer> squad = squads.squad(careerId, c.clubId, c.today);
        List<List<Fit>> fits = new ArrayList<>();
        for (TacticSlot s : t.slots()) fits.add(squad.stream().map(p -> new Fit(p.id(), Math.round(p.ratingIn(s.position()) * 10) / 10.0, Ability.familiarity(p.positions(), s.position()))).sorted(Comparator.comparingDouble(x -> -x.rating)).toList());
        return new Preview(shapes, t.slots().stream().map(s -> s.position().name()).toList(), fits, warnings(t));
    }

    private static List<String> warnings(Tactic t) {
        List<String> w = new ArrayList<>();
        TeamInstructions ti = t.instructions();
        var out = t.slots().subList(1, 11);
        long holding = out.stream().filter(s -> s.duty() == Duty.DEFEND).count(), attacking = out.stream().filter(s -> s.duty() == Duty.ATTACK).count();
        if (holding < 3) w.add("Only " + holding + " outfield players have a defend duty, so few will be behind the ball when you lose it.");
        if (attacking == 0) w.add("Nobody has an attack duty. There may be few runs beyond the defence.");
        if (attacking > 5) w.add(attacking + " attack duties will leave large gaps in transition.");
        if (ti.block() == TeamInstructions.Block.HIGH && ti.line() == TeamInstructions.DefensiveLine.DEEP) w.add("A high press with a deep line stretches the team and opens space in midfield.");
        if (ti.playOutFromBack() && ti.passing() == TeamInstructions.Passing.DIRECT) w.add("Playing out from the back and direct passing pull in opposite directions.");
        if (ti.passIntoSpace() && ti.workBallIntoBox()) w.add("Passing into space favours early balls, working it into the box favours patience.");
        if (ti.onLoss() == TeamInstructions.OnLoss.COUNTER_PRESS && ti.block() == TeamInstructions.Block.LOW) w.add("Counter-pressing draws players out of your low block.");
        for (String side : List.of("left", "right")) if (out.stream().noneMatch(s -> side.equals("left") ? s.y() < 17 : s.y() > 51)) w.add("Nobody starts wide on the " + side + ".");
        return w;
    }

    public record Pick(List<Long> starters, List<Long> bench) {}

    @PostMapping("/auto-pick")
    public Pick autoPick(@PathVariable long careerId, @RequestBody Tactic t) {
        Career c = careers.get(careerId);
        var s = SquadSelector.select(t, squads.squad(careerId, c.clubId, c.today));
        return new Pick(s.starters().stream().map(SquadPlayer::id).toList(), s.bench().stream().map(SquadPlayer::id).toList());
    }

    /** The team that would take the field today, with any forced changes explained. */
    @GetMapping("/lineup")
    public Map<String, Object> lineup(@PathVariable long careerId) {
        var l = squads.lineup(careers.get(careerId), squads.active(careers.get(careerId)));
        return Map.of("starters", l.starters().stream().map(SquadPlayer::id).toList(), "bench", l.bench().stream().map(SquadPlayer::id).toList(), "notes", l.notes());
    }
}
