package director.tactics.understanding;

import director.domain.Duty;
import director.domain.PlayerInstruction;
import director.domain.Role;
import director.domain.Tactic;
import director.domain.TacticSlot;
import director.domain.TeamInstructions;
import director.domain.TeamInstructions.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** How much a tactic asks of the players' heads, 0-1 per area, with the reasons. High is demanding, not bad. */
public final class Complexity {
    private final double[] demand = new double[Area.values().length];
    private final List<String> drivers = new ArrayList<>();

    private Complexity() { Arrays.fill(demand, .15); }

    public double of(Area a) { return demand[a.ordinal()]; }

    public double overall() { return Arrays.stream(demand).average().orElse(0); }

    public List<String> drivers() { return List.copyOf(drivers); }

    /** @param recentChanges role or shape changes made in the last few weeks */
    public static Complexity of(Tactic t, int recentChanges) {
        var c = new Complexity();
        TeamInstructions ti = t.instructions();
        double rotation = 0;
        int orders = 0;
        for (TacticSlot s : t.slots()) {
            rotation += movement(s.role());
            if (s.instructions().contains(PlayerInstruction.ROAM)) rotation += .5;
            orders += s.instructions().size();
        }
        c.scale(rotation >= 2, "Positional rotations", Math.min(.6, .10 * rotation), Area.ROTATIONS);
        c.scale(false, null, Math.min(.35, .06 * rotation), Area.ATTACKING_SHAPE, Area.BUILD_UP);
        c.scale(orders >= 4, "Many individual instructions", Math.min(.35, .025 * orders), Area.ROTATIONS, Area.ATTACKING_SHAPE);
        c.add(ti.pressing() >= 4, "Intense pressing", .10 * Math.max(0, ti.pressing() - 3), Area.PRESSING_TRIGGERS, Area.DEFENSIVE_SHAPE);
        c.add(ti.triggerPress(), "Pressing triggers", .22, Area.PRESSING_TRIGGERS);
        c.add(ti.preventShortGk(), "Blocking short goal kicks", .10, Area.PRESSING_TRIGGERS);
        c.add(ti.trap() != Trap.NONE, "Pressing trap", .15, Area.PRESSING_TRIGGERS, Area.DEFENSIVE_SHAPE);
        c.add(ti.playOutFromBack(), "Playing out from the back", .22, Area.BUILD_UP);
        c.add(ti.passing() == Passing.SHORT, "Short passing build-up", .10, Area.BUILD_UP);
        c.add(ti.overlap() && ti.underlap(), "Overlaps and underlaps together", .15, Area.ROTATIONS, Area.ATTACKING_SHAPE);
        c.add(ti.line() == DefensiveLine.HIGH, "High defensive line", .20, Area.DEFENSIVE_LINE);
        c.add(ti.lineBehaviour() == LineBehaviour.STEP_UP, "Line that steps up together", .22, Area.DEFENSIVE_LINE);
        c.add(ti.marking() == Marking.MAN, "Man-marking across the pitch", .22, Area.DEFENSIVE_SHAPE);
        c.add(ti.onLoss() == OnLoss.COUNTER_PRESS, "Counter-pressing", .22, Area.TRANSITIONS);
        c.add(ti.onWin() == OnWin.COUNTER, "Organised counters", .15, Area.TRANSITIONS, Area.COUNTER_ATTACK);
        c.scale(recentChanges >= 3, "Frequent changes", Math.min(.3, .05 * recentChanges), Area.values());
        for (int i = 0; i < c.demand.length; i++) c.demand[i] = Math.clamp(c.demand[i], 0, 1);
        return c;
    }

    /** A single instruction: counts only when it is used. */
    private void add(boolean used, String reason, double by, Area... areas) { if (used) scale(true, reason, by, areas); }

    /** Something gradual: always counts, but is only named once it is noticeable. */
    private void scale(boolean notable, String reason, double by, Area... areas) {
        for (Area a : areas) demand[a.ordinal()] += by;
        if (notable) drivers.add(reason);
    }

    /** 0-1: how far the role leaves its starting zone or changes job between phases. */
    static double movement(Role r) {
        return switch (r) {
            case INVERTED_WING_BACK, FALSE_NINE, HALF_BACK, TREQUARTISTA -> 1;
            case INVERTED_FULL_BACK, REGISTA, SEGUNDO_VOLANTE, MEZZALA, WIDE_PLAYMAKER, WIDE_CENTRE_BACK -> .8;
            case SWEEPER_KEEPER, BALL_PLAYING_GK, INSIDE_FORWARD, SHADOW_STRIKER, DEEP_LYING_FORWARD, ADVANCED_PLAYMAKER, DEEP_LYING_PLAYMAKER -> .4;
            case INVERTED_WINGER, WING_BACK, BOX_TO_BOX, CARRILERO, COMPLETE_FORWARD, PRESSING_FORWARD, BALL_PLAYING_DEFENDER, COVER, STOPPER -> .25;
            default -> 0;
        };
    }
}
