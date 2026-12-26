package director.tactics.understanding;

import director.domain.Attr;
import director.domain.Attributes;

/** What makes a player quick or slow to learn and apply tactics. All values 0-1. */
public record Learner(double intelligence, double application) {
    public static Learner of(Attributes a) {
        double iq = .32 * a.get(Attr.DECISIONS) + .22 * a.get(Attr.ANTICIPATION) + .18 * a.get(Attr.CONCENTRATION) + .14 * a.get(Attr.TEAMWORK) + .14 * a.get(Attr.POSITIONING);
        double work = .4 * a.get(Attr.WORK_RATE) + .3 * a.get(Attr.TEAMWORK) + .3 * a.get(Attr.DETERMINATION);
        return new Learner(scale(iq), scale(work));
    }

    /** 35 and below is poor, 90 and above is elite. */
    static double scale(double attribute) { return Math.clamp((attribute - 35) / 55, 0, 1); }
}
