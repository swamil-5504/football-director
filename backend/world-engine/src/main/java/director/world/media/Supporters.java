package director.world.media;

import java.util.*;

/**
 * How the supporters of a club feel. Everything runs 0-1 with .5 as neutral.
 *
 * @param mood    with the club as a whole; slow to change
 * @param manager with the manager
 * @param ticket  ticket prices compared with the usual level, 1 = normal
 */
public record Supporters(double mood, double manager, double ticket) {
    public Supporters { mood = Math.clamp(mood, 0, 1); manager = Math.clamp(manager, 0, 1); ticket = Math.clamp(ticket, .6, 1.6); }

    public static final Supporters NEUTRAL = new Supporters(.55, .55, 1);

    /**
     * @param expected points share supporters expected, 0-1
     * @param points   1 win, 1/3 draw, 0 defeat
     * @param margin   goals for minus against
     * @param xg       chances created; attacking football is enjoyed whatever the result
     * @param rivalry  0-1
     */
    public record Match(double expected, double points, int margin, double xg, double rivalry, double importance) {}

    /** A single result moves opinion a little: more in a derby, hardly at all if it was to be expected. */
    public Supporters after(Match m) {
        double surprise = m.points - m.expected, weight = .5 + .35 * m.importance + .9 * m.rivalry;
        double heavy = m.margin <= -3 ? -.25 : m.margin >= 3 ? .15 : 0, style = .06 * Math.clamp((m.xg - 1.4) / 1.2, -1, 1);
        double change = .040 * weight * (surprise + heavy + style);
        // Strong feelings wear off: opinion is pulled gently towards the middle.
        return new Supporters(mood + change + .012 * (.55 - mood), manager + 1.15 * change + .010 * (.55 - manager), ticket);
    }

    /**
     * Once a month, things other than single results.
     *
     * @param places   places above (+) or below (-) expectation, as a share of the league
     * @param signings net quality gained in transfers, about -1 to 1
     * @param youth    share of minutes for players of 21 or younger
     * @param values   0-1 how much this club's supporters care about its own talents
     */
    public Supporters month(double places, double signings, double youth, double values) {
        double price = -.05 * Math.max(0, ticket - 1) + .02 * Math.max(0, 1 - ticket), kids = .06 * values * (Math.min(.3, youth) - .08);
        return new Supporters(mood + .10 * places + .015 * signings + price + kids, manager + .12 * places + .5 * kids, ticket);
    }

    /** Part of the ground that will be filled, compared with a neutral mood and normal prices. */
    public double demand() { return Math.clamp(1 + .16 * (mood - .55) - .22 * (ticket - 1), .55, 1.15); }

    public String words() { return mood > .75 ? "Delighted" : mood > .62 ? "Happy" : mood > .45 ? "Content" : mood > .32 ? "Restless" : mood > .2 ? "Angry" : "Furious"; }

    public String onManager() { return manager > .75 ? "They sing your name" : manager > .6 ? "They back you" : manager > .42 ? "They are waiting to be convinced" : manager > .28 ? "They have doubts about you" : "They want you gone"; }
}
