package director.tactics.understanding;

/**
 * How reliably one player carries out the plan in a match, 0-1 per kind of behaviour. {@link #BASELINE} is a normal,
 * settled professional; the match engine treats it as neutral.
 */
public record Execution(double buildUp, double attack, double defence, double pressing, double transition) {
    public static final double BASELINE = .8;

    public static final Execution NORMAL = new Execution(BASELINE, BASELINE, BASELINE, BASELINE, BASELINE);

    public Execution {
        buildUp = Math.clamp(buildUp, 0, 1);
        attack = Math.clamp(attack, 0, 1);
        defence = Math.clamp(defence, 0, 1);
        pressing = Math.clamp(pressing, 0, 1);
        transition = Math.clamp(transition, 0, 1);
    }

    /** The same player after a change of plan during the match. */
    public Execution unsettled(double share) {
        double k = 1 - share;
        return new Execution(buildUp * k, attack * k, defence * k, pressing * k, transition * k);
    }

    public static Execution of(Understanding u, Learner who, BuyIn buyIn, Complexity c) {
        double effort = .82 + .22 * buyIn.commitment();
        return new Execution(
                reliability(u, who, c, Area.BUILD_UP, Area.FORMATION),
                reliability(u, who, c, Area.ATTACKING_SHAPE, Area.ROTATIONS),
                reliability(u, who, c, Area.DEFENSIVE_SHAPE, Area.DEFENSIVE_LINE) * (.5 + .5 * effort),
                reliability(u, who, c, Area.PRESSING_TRIGGERS) * effort,
                reliability(u, who, c, Area.TRANSITIONS, Area.COUNTER_ATTACK) * effort);
    }

    static double reliability(Understanding u, Learner who, Complexity c, Area... areas) {
        double sum = 0;
        for (Area a : areas) {
            double demand = c.of(a), missing = 1 - u.level(a);
            // Not knowing the plan matters more the more it asks; clever players improvise part of the gap.
            double unknown = missing * (.35 + .75 * demand) * (1.2 - .5 * who.intelligence());
            // Some plans stay hard to apply at match speed even when learned.
            double overload = .7 * Math.max(0, demand - .2 - who.intelligence());
            sum += Math.clamp(1 - unknown - overload, 0, 1);
        }
        return sum / areas.length;
    }
}
