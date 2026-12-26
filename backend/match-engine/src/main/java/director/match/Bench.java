package director.match;

import director.domain.Attr;
import director.domain.Position;

/** Touchline choices for teams the engine manages, and forced replacements for everyone. */
final class Bench {
    private Bench() {}

    /** Simple overall suitability of a bench player for a position, used only to choose replacements. */
    static double value(MatchPlayer p, Position pos) {
        var a = p.attributes();
        double v = switch (pos) {
            case GK -> a.get(Attr.REFLEXES) + a.get(Attr.GK_POSITIONING) + a.get(Attr.HANDLING);
            case CB, LB, RB, LWB, RWB -> a.get(Attr.TACKLING) + a.get(Attr.MARKING) + a.get(Attr.POSITIONING);
            case DM, CM -> a.get(Attr.PASSING) + a.get(Attr.DECISIONS) + (a.get(Attr.TACKLING) + a.get(Attr.VISION)) / 2.0;
            case ST -> a.get(Attr.FINISHING) + a.get(Attr.OFF_THE_BALL) + a.get(Attr.COMPOSURE);
            default -> a.get(Attr.DRIBBLING) + a.get(Attr.TECHNIQUE) + a.get(Attr.OFF_THE_BALL);
        };
        return v / 3.0 * p.position().familiarityWith(pos) * (.7 + .3 * p.condition());
    }
}
