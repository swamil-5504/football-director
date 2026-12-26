package director.tactics.understanding;

/**
 * How far a player accepts the manager's football.
 *
 * @param acceptance 0-1 what the player thinks of it
 * @param commitment 0-1 how fully they carry it out; professionals commit even when they disagree
 * @param mainDoubt  the factor pulling acceptance down the most, or null if nothing stands out
 */
public record BuyIn(double acceptance, double commitment, String mainDoubt) {
    /** All values 0-1. */
    public record Factors(double managerReputation, double trust, double playingTime, double roleFit, double recentResults, double styleMatch,
                          double morale, double adaptability, double professionalism) {
        public static Factors neutral() { return new Factors(.5, .6, .7, .6, .5, .6, .7, .6, .7); }
    }

    private static final String[] NAMES = {"Manager's reputation", "Trust in the manager", "Playing time", "Role does not suit them", "Recent results", "Prefers a different style", "Low morale"};
    private static final double[] WEIGHTS = {.10, .24, .18, .16, .10, .12, .10};

    public static BuyIn of(Factors f) {
        // Adaptable players mind an unfamiliar role or style less.
        double bend = .4 * f.adaptability();
        double[] v = {f.managerReputation(), f.trust(), f.playingTime(), soften(f.roleFit(), bend), f.recentResults(), soften(f.styleMatch(), bend), f.morale()};
        double sum = 0, worst = .06;
        String doubt = null;
        for (int i = 0; i < v.length; i++) {
            sum += WEIGHTS[i] * v[i];
            double cost = WEIGHTS[i] * Math.max(0, .55 - v[i]);
            if (cost > .02 && (doubt == null || cost > worst)) { worst = cost; doubt = NAMES[i]; }
        }
        double acceptance = Math.clamp(sum, 0, 1);
        return new BuyIn(acceptance, acceptance + (1 - acceptance) * .6 * f.professionalism(), doubt);
    }

    private static double soften(double v, double bend) { return v + (1 - v) * bend; }
}
