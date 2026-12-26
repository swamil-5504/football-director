package director.tactics.setpieces;

import director.tactics.setpieces.Routine.Play;
import director.tactics.setpieces.Routine.Swing;
import director.tactics.setpieces.SetPiecePlan.Defence;
import director.tactics.setpieces.SetPiecePlan.KeeperHabit;
import director.tactics.setpieces.SetPiecePlan.Marking;

import java.util.List;

/** Probabilities for rehearsed set pieces. Pure functions; skills are z values (0 = solid professional). */
public final class SetPieceModel {
    private SetPieceModel() {}

    private static double sigmoid(double v) { return 1 / (1 + Math.exp(-v)); }

    /**
     * Chance that the attacking player gets to the ball first, once it has beaten the goalkeeper.
     *
     * @param duel     attacker minus marker, in the air (or on the ground at the edge of the box)
     * @param runners  players attacking the same area
     * @param blockers players freeing them with blocks
     */
    public static double contact(Play play, Swing swing, Defence d, double delivery, double duel, double familiarity, int runners, int blockers) {
        double l = -.55 + .35 * delivery + .5 * duel + 1.0 * (familiarity - .5);
        l += .08 * Math.clamp(runners - 2, -2, 3);
        // Blocks free a runner from a personal marker; a zone does not care who is blocked.
        l += Math.min(3, blockers) * switch (d.marking()) { case MAN -> .16; case MIXED -> .09; case ZONAL -> .03; };
        l += switch (d.marking()) {
            case ZONAL -> switch (play) { case NEAR_POST -> -.20; case CENTRAL -> -.02; case FAR_POST -> .20; case EDGE_OF_BOX -> .30; default -> 0; };
            case MAN -> switch (play) { case NEAR_POST -> .16; case CENTRAL -> 0; case FAR_POST -> -.05; case EDGE_OF_BOX -> -.20; default -> 0; };
            case MIXED -> 0;
        };
        l += .08 * d.onPosts() + .09 * d.outlets();
        l += switch (swing) { case OUT -> .10; case IN -> -.02; case MIXED -> .04; };
        return sigmoid(l);
    }

    /** Chance that the goalkeeper comes and takes the cross. */
    public static double claim(Play play, Swing swing, double command) {
        double p = switch (play) { case NEAR_POST -> .10; case CENTRAL -> .17; case FAR_POST -> .13; case EDGE_OF_BOX -> .02; default -> 0; };
        p += switch (swing) { case IN -> .03; case OUT -> -.04; case MIXED -> 0; };
        return Math.clamp(p + .06 * command * (play == Play.EDGE_OF_BOX ? .1 : 1), .01, .32);
    }

    /** Change to the chance quality from the kind of delivery and the players on the posts. */
    public static double shotFactor(Play play, Swing swing, int onPosts) {
        double f = switch (swing) { case IN -> 1.10; case OUT -> .95; case MIXED -> 1; };
        return f * (1 - (play == Play.EDGE_OF_BOX ? .04 : .09) * onPosts);
    }

    /** What the team on the ball can see before choosing. Strengths are z values. */
    public record Situation(double attackAerial, double defenceAerial, double delivery, double shooting, double keeperCommand, Defence defence, double directXg) {}

    /** Rough worth of a routine here, in goals. Used to choose, never to decide the outcome. */
    public static double worth(Routine r, Situation s) {
        int runners = (int) r.jobs().values().stream().filter(j -> j == r.mainRun()).count(), blockers = (int) r.jobs().values().stream().filter(j -> j == Routine.Job.BLOCK).count();
        double xg = switch (r.play()) { case NEAR_POST -> .085; case CENTRAL -> .100; case FAR_POST -> .085; case EDGE_OF_BOX -> .050; default -> 0; };
        return switch (r.play()) {
            case SHORT -> .014 + .012 * r.familiarity();
            case DIRECT -> s.directXg();
            case DUMMY -> s.directXg() * dummy(r.familiarity());
            case EDGE_OF_BOX -> contact(r.play(), r.swing(), s.defence(), s.delivery(), s.shooting(), r.familiarity(), runners, blockers) * xg;
            default -> (1 - claim(r.play(), r.swing(), s.keeperCommand())) * contact(r.play(), r.swing(), s.defence(), s.delivery(), s.attackAerial() - s.defenceAerial(), r.familiarity(), runners, blockers)
                    * xg * shotFactor(r.play(), r.swing(), s.defence().onPosts());
        };
    }

    /** A dummy fools the wall when rehearsed and only wastes the kick when not. */
    public static double dummy(double familiarity) { return .75 + .5 * familiarity; }

    /** Picks a routine: better ones far more often, but with enough variety to stay unpredictable. {@code roll} is 0-1. */
    public static Routine choose(List<Routine> usable, Situation s, double roll) {
        double[] w = new double[usable.size()];
        double sum = 0;
        for (int i = 0; i < w.length; i++) sum += w[i] = Math.exp(worth(usable.get(i), s) / .008);
        for (int i = 0; i < w.length; i++) if ((roll -= w[i] / sum) < 0) return usable.get(i);
        return usable.getLast();
    }

    /**
     * Penalty conversion.
     *
     * @param base     chance from the ordinary duel of taker and goalkeeper
     * @param pressure 0-1 weight of the moment
     */
    public static double penalty(double base, double technique, double composure, double pressure, KeeperHabit habit) {
        double p = base - .07 * pressure * (1 - .7 * Math.clamp(composure, -1.5, 1.4));
        p += switch (habit) {
            // Calm takers wait for an early dive; a goalkeeper who waits is beaten by a well-struck ball.
            case DIVES_EARLY -> .03 * Math.clamp(composure, -1.5, 1.5);
            case WAITS -> .03 * Math.clamp(technique, -1.5, 1.5);
            case BALANCED -> 0;
        };
        return Math.clamp(p, .45, .95);
    }

    /** A captain who leads well takes some of the pressure off the player at the spot. @param leadership 1-100 */
    public static double calmed(double pressure, int leadership) { return pressure * (1 - .25 * Math.clamp((leadership - 50) / 40.0, 0, 1)); }

    /** 0-1 from the importance of the match, the minute and how close the score is. */
    public static double pressure(double importance, double minute, int lead) {
        double close = Math.abs(lead) <= 1 ? 1 : Math.abs(lead) == 2 ? .4 : 0;
        return Math.clamp(.4 * importance + .6 * close * Math.clamp((minute - 55) / 35, 0, 1), 0, 1);
    }
}
