package director.analytics.scouting;

import director.domain.*;
import director.domain.TeamInstructions.*;

/** A change for one match. Each one alters instructions the match engine really uses. */
public enum Move {
    ATTACK_LEFT("Attack down your left", "attackLeft"), ATTACK_RIGHT("Attack down your right", "attackRight"), RUN_BEHIND("Play balls behind their defence", "xg"),
    PRESS_BUILD_UP("Press their build-up", "pressing"), GO_LONGER("Go longer from the back", "longPasses"), GUARD_COUNTERS("Protect yourself against counters", "counterXgAgainst"),
    STAY_NARROW("Defend narrow", "concededCentre"), DEFEND_WIDE("Defend wide", "crossesAgainst"), CROSS_EARLY("Cross early", "crosses");

    public final String label;
    /** What to look at in your own play afterwards. */
    public final String measure;

    Move(String label, String measure) { this.label = label; this.measure = measure; }

    public Tactic apply(Tactic t) {
        TeamInstructions i = t.instructions();
        return t.with(switch (this) {
            case ATTACK_LEFT -> i.finalThird(i.workBallIntoBox(), i.earlyCrosses(), i.overlap(), i.underlap(), Focus.LEFT);
            case ATTACK_RIGHT -> i.finalThird(i.workBallIntoBox(), i.earlyCrosses(), i.overlap(), i.underlap(), Focus.RIGHT);
            case RUN_BEHIND -> i.inPossession(i.passing(), i.tempo(), i.width(), i.playOutFromBack(), true);
            case PRESS_BUILD_UP -> defend(i, i.block() == Block.LOW ? Block.MID : Block.HIGH, i.line(), i.pressing() + 1, i.defensiveWidth(), true);
            case GO_LONGER -> i.inPossession(i.passing() == Passing.SHORT ? Passing.MIXED : Passing.DIRECT, i.tempo(), i.width(), false, i.passIntoSpace());
            case GUARD_COUNTERS -> defend(i.transition(OnLoss.REGROUP, i.onWin(), i.distribution(), i.distributeQuickly()), i.block(), i.line() == DefensiveLine.HIGH ? DefensiveLine.STANDARD : DefensiveLine.DEEP, i.pressing(), i.defensiveWidth(), i.preventShortGk());
            case STAY_NARROW -> defend(i, i.block(), i.line(), i.pressing(), i.defensiveWidth() - 1, i.preventShortGk());
            case DEFEND_WIDE -> defend(i, i.block(), i.line(), i.pressing(), i.defensiveWidth() + 1, i.preventShortGk());
            case CROSS_EARLY -> i.finalThird(false, true, i.overlap(), i.underlap(), i.focus());
        });
    }

    /** Whether these instructions already ask for it, without any match plan. */
    public boolean doneBy(TeamInstructions i) {
        return switch (this) {
            case ATTACK_LEFT -> i.focus() == Focus.LEFT;
            case ATTACK_RIGHT -> i.focus() == Focus.RIGHT;
            case RUN_BEHIND -> i.passIntoSpace();
            case PRESS_BUILD_UP -> i.block() != Block.LOW && i.pressing() >= 4 && i.preventShortGk();
            case GO_LONGER -> i.passing() == Passing.DIRECT && !i.playOutFromBack();
            case GUARD_COUNTERS -> i.onLoss() == OnLoss.REGROUP && i.line() != DefensiveLine.HIGH;
            case STAY_NARROW -> i.defensiveWidth() <= 2;
            case DEFEND_WIDE -> i.defensiveWidth() >= 4;
            case CROSS_EARLY -> i.earlyCrosses() && !i.workBallIntoBox();
        };
    }

    private static TeamInstructions defend(TeamInstructions i, Block b, DefensiveLine l, int pressing, int width, boolean shortGk) { return i.outOfPossession(b, l, pressing, width, i.triggerPress(), shortGk, i.trap(), i.marking(), i.lineBehaviour()); }

    /** Two moves that ask for opposite things. */
    public boolean clashes(Move o) { return this != o && (pair(o, ATTACK_LEFT, ATTACK_RIGHT) || pair(o, STAY_NARROW, DEFEND_WIDE) || pair(o, PRESS_BUILD_UP, GUARD_COUNTERS)); }

    private boolean pair(Move o, Move a, Move b) { return this == a && o == b || this == b && o == a; }
}
