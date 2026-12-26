package director.analytics;

import director.match.*;

/** Expected threat: how likely a team is to score soon with the ball at a point. A fixed surface, falling with distance and narrow angles. */
public final class Threat {
    private Threat() {}

    public static double at(double x, double y) {
        double dx = Math.max(.5, 105 - x), dy = y - 34, d = Math.hypot(dx, dy);
        double open = Math.atan2(7.32 * dx, dx * dx + dy * dy - 13.4);
        if (open < 0) open += Math.PI;
        return .35 * Math.exp(-d / 11) * Math.min(1, .45 + open);
    }

    /** What a completed pass or a carry added; moving the ball backwards costs nothing. */
    public static double added(MatchEvent e) {
        boolean pass = e.type() == EventType.PASS || e.type() == EventType.THROUGH_BALL || e.type() == EventType.CROSS;
        if (!(pass && e.outcome() == Outcome.SUCCESS || e.type() == EventType.CARRY)) return 0;
        return Math.max(0, at(e.endX(), e.endY()) - at(e.x(), e.y()));
    }
}
