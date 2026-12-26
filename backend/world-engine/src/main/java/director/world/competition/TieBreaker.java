package director.world.competition;

/** Ways to separate clubs level on points. Each competition lists the ones it uses, in order. */
public enum TieBreaker {
    GOAL_DIFFERENCE, GOALS_SCORED, HEAD_TO_HEAD_POINTS, HEAD_TO_HEAD_GOAL_DIFFERENCE, HEAD_TO_HEAD_GOALS, HEAD_TO_HEAD_AWAY_GOALS,
    AWAY_GOALS, WINS, AWAY_WINS, FAIR_PLAY,
    /** A play-off match has to be arranged; until then the clubs share the position. */
    PLAYOFF,
    /** Drawing of lots, reproducible from the season's seed. Only used when a competition lists it. */
    LOTS;

    public boolean headToHead() { return name().startsWith("HEAD_TO_HEAD"); }
}
