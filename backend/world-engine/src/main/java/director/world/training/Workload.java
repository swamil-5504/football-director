package director.world.training;

import director.domain.Attr;
import director.domain.Attributes;

/**
 * A player's physical state. Tiredness is not stored twice: it is one minus the {@code condition} the rest of the game uses.
 *
 * @param acute           average daily load over about a week (1 = a match every day)
 * @param chronic         average daily load over about a month: what the body is used to
 * @param condition       0-1
 * @param daysSinceInjury days back in training after the last injury, 999 if long ago
 * @param pastInjuries    injuries in the last two seasons
 */
public record Workload(double acute, double chronic, double condition, int daysSinceInjury, int pastInjuries) {
    public static Workload settled() { return new Workload(.40, .40, .97, 999, 0); }

    /** Load now compared with what the body is used to. Around 1 is safe. */
    public double ratio() { return acute / Math.max(.15, chronic); }

    public double fatigue() { return 1 - condition; }

    private static double unit(int attribute) { return Math.clamp((attribute - 30) / 60.0, 0, 1); }

    /** One day passes. {@code recoveryWork} is 0-1. */
    public Workload day(double load, double recoveryWork, Attributes a, int age) {
        double fit = unit(a.get(Attr.NATURAL_FITNESS)), stamina = unit(a.get(Attr.STAMINA));
        double tired = Math.min(.8, fatigue() + load * .24 * (1.3 - .5 * stamina));
        double heal = .35 + .16 * fit + .10 * recoveryWork - .006 * Math.max(0, age - 28);
        // A hard day leaves less room to recover.
        heal *= 1 - .45 * Math.min(1, load);
        return new Workload(acute + .25 * (load - acute), chronic + .069 * (load - chronic), Math.clamp(1 - tired * (1 - heal), .2, 1), Math.min(999, daysSinceInjury + 1), pastInjuries);
    }

    /** 0-1: fresh, but also in rhythm. A rested player who has not trained for weeks is not ready. */
    public double readiness() {
        double sharp = Math.clamp(.70 + chronic * .85, .70, 1);
        double overload = Math.max(0, ratio() - 1.35) * .15;
        return Math.clamp(condition * sharp - overload, 0, 1);
    }

    /**
     * Chance of injury from today's work. No single factor decides: exposure is multiplied by tiredness, sudden
     * increases, age, history and robustness.
     *
     * @param exposure load weighted by how risky the work is
     */
    public double injuryRisk(double exposure, Attributes a, int age) {
        if (exposure <= 0) return 0;
        double r = .0030 * exposure;
        r *= 1 + 5 * Math.pow(Math.max(0, fatigue() - .08), 1.3);
        r *= 1 + 1.4 * Math.clamp(ratio() - 1.25, 0, 1.5);
        if (chronic < .22) r *= 1.35;
        r *= 1 + .035 * Math.max(0, age - 29);
        r *= 1 + .12 * Math.min(5, pastInjuries);
        if (daysSinceInjury < 28) r *= 1.9 - .9 * daysSinceInjury / 28.0;
        return Math.min(.25, r * (1.3 - .6 * unit(a.get(Attr.NATURAL_FITNESS))));
    }

    /** One night for a club whose training is not simulated day by day. The game applies the same formula in SQL. */
    public static double rivalRecovery(double condition, int naturalFitness) { return condition + (.935 - condition) * (.42 + .0025 * naturalFitness); }

    public Workload injured() { return new Workload(acute, chronic, condition, 0, pastInjuries + 1); }
}
