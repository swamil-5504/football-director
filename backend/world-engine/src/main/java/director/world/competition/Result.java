package director.world.competition;

/**
 * An official result as the table sees it. Order is chronological: later results have larger values.
 * Scores are after normal time for leagues; a shootout never earns league points.
 */
public record Result(long fixtureId, long home, long away, int homeGoals, int awayGoals, long order, Discipline homeCards, Discipline awayCards) {
    public record Discipline(int yellows, int secondYellows, int straightReds) {
        public static final Discipline NONE = new Discipline(0, 0, 0);
    }

    public Result(long fixtureId, long home, long away, int homeGoals, int awayGoals, long order) { this(fixtureId, home, away, homeGoals, awayGoals, order, Discipline.NONE, Discipline.NONE); }

    public Result {
        if (home == away) throw new IllegalArgumentException("A club cannot play itself");
        if (homeGoals < 0 || awayGoals < 0) throw new IllegalArgumentException("Goals cannot be negative");
    }

    public boolean involves(long club) { return home == club || away == club; }
    public int goalsFor(long club) { return club == home ? homeGoals : awayGoals; }
    public int goalsAgainst(long club) { return club == home ? awayGoals : homeGoals; }
}
