package director.domain;

/**
 * Team-wide instructions. Integer dials run 1-5 with 3 as neutral; mentality runs -2 (very cautious) to 2 (very bold).
 */
public record TeamInstructions(
        int mentality,
        // in possession
        Passing passing, int tempo, int width, boolean playOutFromBack, boolean passIntoSpace, boolean workBallIntoBox,
        boolean earlyCrosses, boolean overlap, boolean underlap, Focus focus,
        // in transition
        OnLoss onLoss, OnWin onWin, Distribution distribution, boolean distributeQuickly,
        // out of possession
        Block block, DefensiveLine line, int pressing, int defensiveWidth, boolean triggerPress, boolean preventShortGk,
        Trap trap, Marking marking, LineBehaviour lineBehaviour) {

    public enum Passing { SHORT, MIXED, DIRECT }
    public enum Focus { BALANCED, CENTRE, LEFT, RIGHT }
    public enum OnLoss { BALANCED, COUNTER_PRESS, REGROUP }
    public enum OnWin { BALANCED, COUNTER, HOLD_SHAPE }
    public enum Distribution { MIXED, CENTRE_BACKS, FULL_BACKS, TARGET_FORWARD }
    public enum Block { LOW, MID, HIGH }
    public enum DefensiveLine { DEEP, STANDARD, HIGH }
    public enum Trap { NONE, OUTSIDE, INSIDE }
    public enum Marking { ZONAL, MIXED, MAN }
    public enum LineBehaviour { HOLD, STEP_UP, DROP_OFF }

    public TeamInstructions {
        mentality = Math.clamp(mentality, -2, 2);
        tempo = Math.clamp(tempo, 1, 5);
        width = Math.clamp(width, 1, 5);
        pressing = Math.clamp(pressing, 1, 5);
        defensiveWidth = Math.clamp(defensiveWidth, 1, 5);
    }

    public static TeamInstructions balanced() {
        return new TeamInstructions(0, Passing.MIXED, 3, 3, false, false, false, false, false, false, Focus.BALANCED,
                OnLoss.BALANCED, OnWin.BALANCED, Distribution.MIXED, false,
                Block.MID, DefensiveLine.STANDARD, 3, 3, false, false, Trap.NONE, Marking.MIXED, LineBehaviour.HOLD);
    }

    public TeamInstructions withMentality(int m) {
        return new TeamInstructions(m, passing, tempo, width, playOutFromBack, passIntoSpace, workBallIntoBox, earlyCrosses, overlap, underlap, focus,
                onLoss, onWin, distribution, distributeQuickly, block, line, pressing, defensiveWidth, triggerPress, preventShortGk, trap, marking, lineBehaviour);
    }

    public TeamInstructions inPossession(Passing p, int tempo, int width, boolean outFromBack, boolean intoSpace) {
        return new TeamInstructions(mentality, p, tempo, width, outFromBack, intoSpace, workBallIntoBox, earlyCrosses, overlap, underlap, focus,
                onLoss, onWin, distribution, distributeQuickly, block, line, pressing, defensiveWidth, triggerPress, preventShortGk, trap, marking, lineBehaviour);
    }

    public TeamInstructions finalThird(boolean workBox, boolean early, boolean overlap, boolean underlap, Focus focus) {
        return new TeamInstructions(mentality, passing, tempo, width, playOutFromBack, passIntoSpace, workBox, early, overlap, underlap, focus,
                onLoss, onWin, distribution, distributeQuickly, block, line, pressing, defensiveWidth, triggerPress, preventShortGk, trap, marking, lineBehaviour);
    }

    public TeamInstructions transition(OnLoss loss, OnWin win, Distribution d, boolean quick) {
        return new TeamInstructions(mentality, passing, tempo, width, playOutFromBack, passIntoSpace, workBallIntoBox, earlyCrosses, overlap, underlap, focus,
                loss, win, d, quick, block, line, pressing, defensiveWidth, triggerPress, preventShortGk, trap, marking, lineBehaviour);
    }

    public TeamInstructions outOfPossession(Block b, DefensiveLine l, int pressing, int defWidth, boolean trigger, boolean preventShort, Trap trap, Marking m, LineBehaviour lb) {
        return new TeamInstructions(mentality, passing, tempo, width, playOutFromBack, passIntoSpace, workBallIntoBox, earlyCrosses, overlap, underlap, focus,
                onLoss, onWin, distribution, distributeQuickly, b, l, pressing, defWidth, trigger, preventShort, trap, m, lb);
    }
}
