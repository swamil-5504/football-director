package director.analytics.scouting;

import static director.analytics.scouting.Move.*;

import director.domain.*;
import director.domain.TeamInstructions.*;

import java.util.List;

/**
 * How to deal with one finding, and whether the user's tactic already does it.
 *
 * @param advice what to do about it, in plain words
 * @param move   the match plan change that does it, or null if it is set elsewhere
 * @param doing  whether the tactic does it now, or null if there is nothing in the tactic to check
 * @param now    the setting in the tactic that decides {@code doing}, or null
 */
public record Answer(String advice, Move move, Boolean doing, String now) {

    /** One answer per finding, in the same order. Advice never contradicts the suggested plan. {@code mine} is the user's normal tactic, before the match plan. */
    public static List<Answer> to(Scout.Report r, Tactic mine) {
        List<Move> best = r.suggestions().stream().map(Scout.Suggestion::move).toList();
        return r.findings().stream().map(f -> to(f, r.formation(), mine)).map(a -> best.contains(a.move) ? a : best.stream().filter(m -> a.move != null && m.clashes(a.move)).findFirst()
                .map(m -> info("Keep an eye on this, but do not change for it. \"" + m.label + "\" matters more in this match and asks for the opposite.")).orElse(a)).toList();
    }

    private static Answer to(Scout.Finding f, String formation, Tactic t) {
        if (f.measure() == null) return f.topic().equals("Formation") && f.text().startsWith("They normally") ? midfield(formation, t) : info("Be ready to adjust during the match if they line up this way.");
        TeamInstructions i = t.instructions();
        boolean high = f.high();
        return switch (f.measure()) {
            case "possession" -> high ? plan("Press them so they cannot settle on the ball.", PRESS_BUILD_UP, t)
                    : set("They will let you have the ball. Be patient and work it into the box.", i.workBallIntoBox(), "Work ball into box is " + onOff(i.workBallIntoBox()));
            case "longPasses" -> high ? set("Do not hold a high line, so long balls do not drop behind your defence.", i.line() != DefensiveLine.HIGH, line(i))
                    : plan("Press high to break up their short passing.", PRESS_BUILD_UP, t);
            case "pressing" -> high ? plan("Play longer passes over their press instead of risking short ones at the back.", GO_LONGER, t)
                    : set("You will have time on the ball, so play out from the back.", i.playOutFromBack(), "Play out from the back is " + onOff(i.playOutFromBack()));
            case "defensiveHeight", "lineHeight" -> high ? plan("Play passes into the space behind their defence.", RUN_BEHIND, t)
                    : set("There is little space behind them. Attack with more width to pull them apart.", i.width() >= 4, "Attacking width is " + i.width() + " of 5");
            case "keeperShort" -> high ? plan("Press high and block the goalkeeper's short passes.", PRESS_BUILD_UP, t)
                    : set("Pressing their goalkeeper gains little. Wait in a mid or low block for the long kick.", i.block() != Block.HIGH, "You press from: " + word(i.block()));
            case "buildLeft", "buildRight" -> set("Steer them towards the touchline and win the ball there.", i.trap() == Trap.OUTSIDE, "Pressing trap is " + word(i.trap()));
            // Their left attacks our right.
            case "attackLeft" -> stayHome(t, true);
            case "attackRight" -> stayHome(t, false);
            case "attackCentre" -> high ? plan("Defend narrow to crowd out the centre.", STAY_NARROW, t) : plan("Defend wide so your full-backs get help on the wings.", DEFEND_WIDE, t);
            case "halfSpaces" -> plan("Defend narrow to close the gaps between your full-backs and centre-backs.", STAY_NARROW, t);
            case "crosses" -> high ? plan("Defend wide to stop crosses before they are hit.", DEFEND_WIDE, t) : info("No special change needed. Crosses are not their main threat.");
            case "counterXg" -> plan("Drop back into shape as soon as you lose the ball, and avoid a high line.", GUARD_COUNTERS, t);
            case "leftBackHeight" -> high ? plan("Attack down your right, into the space their left-back leaves.", ATTACK_RIGHT, t) : elsewhere("right", Focus.RIGHT, i);
            case "rightBackHeight" -> high ? plan("Attack down your left, into the space their right-back leaves.", ATTACK_LEFT, t) : elsewhere("left", Focus.LEFT, i);
            case "leftBackInside" -> plan("Attack down your right, where the wing is left open.", ATTACK_RIGHT, t);
            case "rightBackInside" -> plan("Attack down your left, where the wing is left open.", ATTACK_LEFT, t);
            case "concededLeft" -> plan("Attack down your right, which is their weak left side.", ATTACK_RIGHT, t);
            case "concededRight" -> plan("Attack down your left, which is their weak right side.", ATTACK_LEFT, t);
            case "concededCentre" -> set("Attack through the centre.", i.focus() == Focus.CENTRE, focus(i));
            case "throughAgainst" -> plan("Play passes behind their defence for your forwards to run onto.", RUN_BEHIND, t);
            case "lossesAtBack" -> plan("Press high to win the ball close to their goal.", PRESS_BUILD_UP, t);
            case "counterXgAgainst" -> set("Counter-attack as soon as you win the ball.", i.onWin() == OnWin.COUNTER, "When the ball is won: " + word(i.onWin()));
            case "crossesAgainst" -> plan("Cross early, before their box is full.", CROSS_EARLY, t);
            case "setPieceXg" -> info("Avoid fouls near your box, and check your marking on the set pieces page.");
            case "setPieceXgAgainst" -> info("Corners and free kicks are a real chance here. Check your routines on the set pieces page.");
            default -> info("No special change needed.");
        };
    }

    private static Answer info(String advice) { return new Answer(advice, null, null, null); }

    private static Answer set(String advice, boolean doing, String now) { return new Answer(advice, null, doing, now); }

    private static Answer plan(String advice, Move m, Tactic t) {
        TeamInstructions i = t.instructions();
        return new Answer(advice, m, m.doneBy(i), switch (m) {
            case ATTACK_LEFT, ATTACK_RIGHT -> focus(i);
            case RUN_BEHIND -> "Pass into space is " + onOff(i.passIntoSpace());
            case PRESS_BUILD_UP -> "Pressing intensity is " + i.pressing() + " of 5, prevent short goal kicks is " + onOff(i.preventShortGk());
            case GO_LONGER -> "Passing is " + word(i.passing()) + ", play out from the back is " + onOff(i.playOutFromBack());
            case GUARD_COUNTERS -> "When the ball is lost: " + word(i.onLoss()) + ". " + line(i);
            case STAY_NARROW, DEFEND_WIDE -> "Defensive width is " + i.defensiveWidth() + " of 5";
            case CROSS_EARLY -> "Early crosses is " + onOff(i.earlyCrosses()) + ", work ball into box is " + onOff(i.workBallIntoBox());
        });
    }

    private static Answer elsewhere(String side, Focus avoid, TeamInstructions i) { return set("There will be little space down your " + side + ". Attack elsewhere.", i.focus() != avoid, focus(i)); }

    /** The widest defender on that side should hold his position. */
    private static Answer stayHome(Tactic t, boolean right) {
        String side = right ? "right" : "left";
        String advice = "Give your " + side + "-back a defend duty so that side stays covered.";
        return t.slots().stream().filter(s -> switch (s.position()) { case RB, RWB -> right; case LB, LWB -> !right; default -> false; }).findFirst()
                .map(s -> set(advice, s.duty() == Duty.DEFEND, "Your " + side + "-back has a " + word(s.duty()) + " duty"))
                .orElseGet(() -> set("Keep a full-back or wing-back on your " + side + " to cover that side.", false, "You have no " + side + "-back"));
    }

    private static Answer midfield(String formation, Tactic t) {
        if (!Formations.names().contains(formation)) return info("No special change needed.");
        long theirs = central(Formations.slots(formation)), ours = central(t.slots());
        return set("They have " + theirs + " central midfielders. Use at least as many so you are not outnumbered.", ours >= theirs, "You have " + ours + " in your " + t.formation());
    }

    private static long central(List<TacticSlot> l) { return l.stream().filter(s -> switch (s.position()) { case DM, CM, AM -> true; default -> false; }).count(); }

    private static String focus(TeamInstructions i) { return "Focus play is " + word(i.focus()); }
    private static String line(TeamInstructions i) { return "Defensive line is " + word(i.line()); }
    private static String onOff(boolean b) { return b ? "on" : "off"; }
    private static String word(Enum<?> e) { return e.name().toLowerCase(java.util.Locale.ROOT).replace('_', ' '); }
}
