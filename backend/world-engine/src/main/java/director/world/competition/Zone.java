package director.world.competition;

/** A band of final positions with a consequence, 1-based and inclusive. */
public record Zone(int from, int to, Kind kind) {
    public enum Kind {
        CHAMPIONS_LEAGUE, EUROPA_LEAGUE, CONFERENCE_LEAGUE, PROMOTION, PROMOTION_PLAYOFF, RELEGATION_PLAYOFF, RELEGATION, KNOCKOUT, KNOCKOUT_PLAYOFF
    }

    public boolean contains(int position) { return position >= from && position <= to; }

    public int size() { return to - from + 1; }
}
