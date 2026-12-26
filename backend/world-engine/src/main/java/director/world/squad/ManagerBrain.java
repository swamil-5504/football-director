package director.world.squad;

import director.domain.*;
import director.domain.TeamInstructions.*;

import java.util.*;

/** AI managers: a stable footballing identity per club, a formation that suits the squad, and adjustments by opponent. */
public final class ManagerBrain {
    private ManagerBrain() {}

    public enum Philosophy {
        POSSESSION("Positional possession"), GEGENPRESS("Aggressive counter-pressing"), COUNTER("Deep block and counter"), DIRECT("Direct and physical"), BALANCED("Balanced"), WING_PLAY("Wing play");

        public final String label;

        Philosophy(String label) { this.label = label; }
    }

    /** Stronger squads lean towards the ball and the press; weaker ones towards the counter. */
    public static Philosophy philosophy(long clubSeed, double strengthInLeague) {
        var r = new SplittableRandom(clubSeed * 31 + 7);
        double x = r.nextDouble() * .65 + strengthInLeague * .45;
        if (x > .80) return Philosophy.POSSESSION;
        if (x > .64) return Philosophy.GEGENPRESS;
        if (x > .46) return r.nextBoolean() ? Philosophy.BALANCED : Philosophy.WING_PLAY;
        if (x > .30) return r.nextBoolean() ? Philosophy.DIRECT : Philosophy.BALANCED;
        return Philosophy.COUNTER;
    }

    static List<String> formations(Philosophy p) {
        return switch (p) {
            case POSSESSION -> List.of("4-3-3", "4-2-3-1", "3-4-2-1");
            case GEGENPRESS -> List.of("4-2-3-1", "4-3-3", "4-2-2-2", "3-4-3");
            case COUNTER -> List.of("5-3-2", "4-4-2", "4-1-4-1", "3-4-2-1");
            case DIRECT -> List.of("4-4-2", "3-5-2", "4-2-3-1");
            case BALANCED -> List.of("4-2-3-1", "4-3-3", "4-4-2", "3-5-2");
            case WING_PLAY -> List.of("4-3-3", "4-4-2", "3-4-3", "4-1-4-1");
        };
    }

    public static TeamInstructions instructions(Philosophy p) {
        TeamInstructions b = TeamInstructions.balanced();
        return switch (p) {
            case POSSESSION -> b.inPossession(Passing.SHORT, 3, 4, true, false).finalThird(true, false, false, false, Focus.BALANCED).transition(OnLoss.COUNTER_PRESS, OnWin.BALANCED, Distribution.CENTRE_BACKS, false)
                    .outOfPossession(Block.MID, DefensiveLine.HIGH, 4, 3, false, false, Trap.NONE, Marking.MIXED, LineBehaviour.HOLD);
            case GEGENPRESS -> b.inPossession(Passing.MIXED, 4, 3, false, true).transition(OnLoss.COUNTER_PRESS, OnWin.COUNTER, Distribution.MIXED, true)
                    .outOfPossession(Block.HIGH, DefensiveLine.HIGH, 4, 3, true, false, Trap.OUTSIDE, Marking.MIXED, LineBehaviour.HOLD);
            case COUNTER -> b.withMentality(-1).inPossession(Passing.MIXED, 4, 3, false, true).transition(OnLoss.REGROUP, OnWin.COUNTER, Distribution.MIXED, true)
                    .outOfPossession(Block.LOW, DefensiveLine.DEEP, 2, 2, false, false, Trap.NONE, Marking.MIXED, LineBehaviour.HOLD);
            case DIRECT -> b.inPossession(Passing.DIRECT, 4, 3, false, false).finalThird(false, true, false, false, Focus.BALANCED).transition(OnLoss.BALANCED, OnWin.COUNTER, Distribution.TARGET_FORWARD, false)
                    .outOfPossession(Block.MID, DefensiveLine.STANDARD, 3, 3, false, false, Trap.NONE, Marking.MIXED, LineBehaviour.HOLD);
            case WING_PLAY -> b.inPossession(Passing.MIXED, 3, 5, false, false).finalThird(false, true, true, false, Focus.BALANCED);
            case BALANCED -> b;
        };
    }

    /** Chooses, among the formations the philosophy likes, the one the available players fill best. */
    public static Tactic baseTactic(Philosophy p, List<SquadPlayer> squad) {
        Tactic best = null;
        double top = -1;
        int preference = 0;
        for (String f : formations(p)) {
            Tactic t = Formations.tactic(f, instructions(p));
            var xi = SquadSelector.select(t, squad).starters();
            double v = -.35 * preference++;
            for (int i = 0; i < 11; i++) v += xi.get(i).ratingIn(t.slots().get(i).position()) / 11;
            if (v > top) { top = v; best = t; }
        }
        return best;
    }

    /** Caution against clearly stronger opponents (more so away) and ambition against weaker ones. */
    public static Tactic forOpponent(Tactic base, double strengthGap, boolean home) {
        double edge = strengthGap + (home ? 1.2 : -1.2);
        int shift = edge > 5 ? 1 : edge < -5 ? -1 : 0;
        TeamInstructions ti = base.instructions().withMentality(base.instructions().mentality() + shift);
        if (edge < -8 && ti.block() != Block.LOW) ti = ti.outOfPossession(Block.LOW, DefensiveLine.DEEP, Math.min(ti.pressing(), 3), 2, ti.triggerPress(), false, ti.trap(), ti.marking(), ti.lineBehaviour());
        return base.with(ti);
    }

    /** Mean rating of the best eleven. */
    public static double strength(List<SquadPlayer> xi, Tactic t) {
        double v = 0;
        for (int i = 0; i < 11; i++) v += Ability.in(xi.get(i).attributes(), t.slots().get(i).position()) / 11;
        return v;
    }
}
