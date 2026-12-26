package director.world.people;

/** What a player expects to be in the squad, as a share of the minutes of important matches. */
public enum Status {
    STAR(.85), IMPORTANT(.74), REGULAR(.60), SQUAD(.35), IMPACT(.22), PROSPECT(.10), BACKUP(.03);

    public final double share;

    Status(double share) { this.share = share; }

    /**
     * @param rank   0 = best player of the squad
     * @param edge   ability compared with the eleventh best player
     */
    public static Status expected(int rank, double edge, int age, Personality p) {
        // Ambitious players rate themselves a little higher.
        double r = rank - 3 * (p.ambition() - .5);
        if (age <= 20 && r > 9) return PROSPECT;
        if (r < 2.5 && edge > 3) return STAR;
        if (r < 6) return IMPORTANT;
        if (r < 11.5) return REGULAR;
        if (r < 17.5) return SQUAD;
        if (r < 21.5) return IMPACT;
        return BACKUP;
    }
}
