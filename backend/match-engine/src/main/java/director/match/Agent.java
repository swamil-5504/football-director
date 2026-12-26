package director.match;

import director.domain.Attr;
import director.tactics.understanding.Execution;

/** Mutable state of a player on the pitch. Positions are in the global frame (home attacks towards x = 105). */
final class Agent {
    private static final Attr[] ATTRS = Attr.values();
    static final double Z_MEAN = 67, Z_SCALE = 30;

    final MatchPlayer p;
    final int side;
    final boolean started;
    int slot;
    double x, y, vx, vy;
    /** 0-1, starts at the player's condition. */
    double energy;
    double onSecond, minutes;
    double distance, sprint, sumX, sumY;
    int samples;
    final int[] heat = new int[PlayerTrack.COLS * PlayerTrack.ROWS];
    int yellows;
    boolean sentOff, injured, offPitch;
    double beatenUntil = -1, runUntil = -1, runX, runY, nextRunCheck, wanderX, wanderY, nextWander, supportX, supportY, nextSupport;
    final double dayForm;
    double suitability = 1;
    /** How much football a lapse is worth. Calibrated so that familiarity matters less than a clear gap in quality. */
    private static final double LAPSE_WEIGHT = .8;
    /** Null when the team sheet says nothing about this player. */
    Execution execution;
    private final double[] z = new double[ATTRS.length];
    double topSpeed, quickness;

    Agent(MatchPlayer p, int side, int slot, double dayForm, boolean started) {
        this.p = p;
        this.side = side;
        this.slot = slot;
        this.dayForm = dayForm;
        this.started = started;
        this.energy = p.condition();
    }

    /** Recomputes effective attributes from fatigue, form, morale and how well the position suits the player. */
    void refresh(double teamBoost) {
        double tired = Math.max(0, .92 - energy);
        double general = 1 - .20 * tired - .28 * tired * tired;
        double physical = (1 - .30 * tired - .35 * tired * tired) * (injured ? .82 : 1);
        double mind = dayForm + .03 * (p.morale() - .6) + teamBoost;
        for (Attr a : ATTRS) {
            double v = p.attributes().get(a);
            double f = a.group == Attr.Group.PHYSICAL ? physical : general * (1 + mind) * (.82 + .18 * suitability);
            z[a.ordinal()] = (v * f - Z_MEAN) / Z_SCALE;
        }
        topSpeed = 5.7 + .037 * p.attributes().get(Attr.SPRINT_SPEED) * physical;
        quickness = .60 + .0028 * p.attributes().get(Attr.ACCELERATION) * physical;
    }

    /** Effective attribute in standard-deviation-like units around a solid professional. */
    double z(Attr a) { return z[a.ordinal()]; }

    /** Seconds to cover a distance flat out, including reaction. */
    double timeTo(double tx, double ty) {
        double d = Models.dist(tx - x, ty - y);
        double burst = Math.min(d, 9), rest = d - burst;
        return burst / (topSpeed * quickness) + rest / topSpeed;
    }

    /** Shortfall from a normal, settled professional: 0 = neutral, up to .8 = lost, slightly negative = drilled. */
    double lapse(java.util.function.ToDoubleFunction<Execution> part) {
        return execution == null ? 0 : LAPSE_WEIGHT * (Execution.BASELINE - part.applyAsDouble(execution));
    }

    boolean keeper() { return slot == 0; }
}
