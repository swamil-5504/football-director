package director.match;

/**
 * The probability models. Pure functions of their inputs so that each can be tested alone. Skill inputs are z values
 * (0 = solid professional, +1 = clearly better).
 */
public final class Models {
    private Models() {}

    public static double sigmoid(double v) { return 1 / (1 + Math.exp(-v)); }

    /** Plain distance. Math.hypot guards against overflow, which costs a lot and cannot happen on a pitch. */
    public static double dist(double dx, double dy) { return Math.sqrt(dx * dx + dy * dy); }

    /** Angle in radians subtended by the goal mouth, in the attacking frame. */
    public static double goalAngle(double x, double y) {
        double dx = Math.max(.3, 105 - x);
        double a = Math.atan2(34 + 3.66 - y, dx) - Math.atan2(34 - 3.66 - y, dx);
        return Math.abs(a);
    }

    public static double goalDistance(double x, double y) { return dist(105 - x, 34 - y); }

    /**
     * Possession value of having the ball at a point: the chance of scoring soon from there for a typical attack.
     * Grows slowly through midfield and steeply near the goal, less so from wide.
     */
    public static double threat(double x, double y) {
        double d = goalDistance(x, y);
        double central = Math.exp(-Math.pow((y - 34) / 21, 2));
        double t = x / 105;
        return .001 + .030 * Math.pow(t, 1.6) * (.65 + .35 * central) + .125 * Math.exp(-Math.max(0, d - 5) / 7.5) * (.3 + .7 * central);
    }

    /** Technical quality of striking the ball: does the pass go where it was meant to? */
    public static double passExecution(double skill, double distance, double pressure, double awkwardAngle, boolean lofted, boolean cross) {
        double l = 4.15 + .75 * skill - .040 * distance - Math.max(0, distance - 30) * .03 - 1.25 * pressure - .5 * awkwardAngle;
        if (lofted) l -= .75;
        if (cross) l -= .95;
        return sigmoid(l);
    }

    /** Chance of weighting a ball into space correctly, on top of striking it cleanly. */
    public static double throughWeight(double skill, double pressure) { return sigmoid(1.6 + .45 * skill - 1.6 * pressure); }

    /**
     * Chance that one defender cuts out a ball at a point on its path.
     *
     * @param margin defender arrival time minus ball arrival time, in seconds (negative = there first)
     */
    public static double interception(double margin, double skill) {
        return .66 * sigmoid(-4.2 * (margin - .02)) * (.60 + .16 * Math.clamp(skill, -2, 2));
    }

    /** Chance of bringing a ball under control. */
    public static double control(double skill, double pressure, boolean lofted) {
        return sigmoid(3.9 + .8 * skill - 1.7 * pressure - (lofted ? .8 : 0));
    }

    /** Which kind of chance a shot is. */
    public enum Chance { OPEN_PLAY, THROUGH_BALL, CROSS, CUT_BACK, REBOUND, DIRECT_FREE_KICK, SET_PIECE, PENALTY }

    /**
     * Expected goals: quality of the chance for an average finisher against an average goalkeeper.
     *
     * @param blockers effective number of defenders between ball and goal
     * @param keeperOut 0-1 how far the goalkeeper is out of position
     */
    public static double xg(double x, double y, boolean header, double pressure, double blockers, double keeperOut, Chance chance) {
        if (chance == Chance.PENALTY) return .77;
        double l = -.20 + .727 * goalAngle(x, y) - .154 * goalDistance(x, y);
        if (header) l -= .95;
        l -= .55 * pressure + .30 * Math.min(4, blockers);
        l += .9 * keeperOut;
        l += switch (chance) {
            case THROUGH_BALL -> .30; case CUT_BACK -> .20; case REBOUND -> .30; case CROSS -> -.15; case DIRECT_FREE_KICK -> .25; case SET_PIECE -> -.10; default -> 0;
        };
        return Math.clamp(sigmoid(l), .004, .92);
    }

    /** Turns chance quality into this player's scoring chance against this goalkeeper. */
    public static double goalChance(double xg, double finishing, double goalkeeping) {
        double l = Math.log(xg / (1 - xg)) + .20 * finishing - .20 * goalkeeping;
        return sigmoid(l);
    }

    /** Chance that a tackle attempt wins the ball. */
    public static double tackle(double defender, double carrier) { return sigmoid(-.35 + .62 * (defender - carrier)); }

    /** Chance that the attacking player wins a header. */
    public static double aerial(double attacker, double defender) { return sigmoid(-.35 + .7 * (attacker - defender)); }

    /** Energy used per second at a share of top speed (0-1). */
    public static double energyCost(double effort, double staminaZ, boolean hot) {
        double cost = .000045 + .00085 * effort * effort * effort;
        return cost * (1 - .16 * Math.clamp(staminaZ, -2.5, 2)) * (hot ? 1.15 : 1);
    }

    /** Conversion chance of a penalty kick. */
    public static double penalty(double taker, double keeper) { return Math.clamp(.77 + .05 * taker - .04 * keeper, .5, .94); }
}
