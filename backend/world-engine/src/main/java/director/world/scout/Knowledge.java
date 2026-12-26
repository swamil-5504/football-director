package director.world.scout;

/** How much a club knows about a player, 0-1. Everyone knows the famous; the rest has to be watched. */
public final class Knowledge {
    private Knowledge() {}

    /** Watching can never make another club's player as well known as one's own. */
    public static final double MOST = .95;

    /**
     * Without any scouting.
     *
     * @param ability present ability, which stands for how much is written and shown about a player
     */
    public static double common(boolean sameLeague, boolean sameCountry, double ability) {
        double fame = Math.clamp((ability - 62) / 26, 0, 1);
        return Math.min(.85, (sameLeague ? .5 : sameCountry ? .32 : .15) + .4 * fame);
    }

    /**
     * After some days of watching. The first matches teach most.
     *
     * @param judging   0-1 the scout's eye
     * @param familiar  0-1 how well the scout knows the league
     */
    public static double after(double before, double days, double judging, double familiar) {
        double rate = .035 * (.6 + .8 * judging) * (.7 + .6 * familiar);
        return before >= MOST ? before : MOST - (MOST - before) * Math.exp(-rate * days);
    }
}
