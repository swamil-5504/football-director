package director.match;

/**
 * Everything about the occasion that is not a team. Strictness 1.0 is an average referee; importance 0-1.
 *
 * @param officials   the referee team, which then replaces {@code strictness}; null for a plain average one
 * @param environment detailed conditions, which then replace {@code weather}; null for the simple weather only
 */
public record MatchContext(long seed, boolean neutralVenue, double importance, double strictness, Weather weather, boolean extraTimeIfLevel,
                           boolean penaltiesIfLevel, int aggregateHome, int aggregateAway,
                           Officials officials, Environment environment) {
    public MatchContext(long seed, boolean neutralVenue, double importance, double strictness, Weather weather, boolean extraTimeIfLevel, boolean penaltiesIfLevel, int aggregateHome, int aggregateAway) {
        this(seed, neutralVenue, importance, strictness, weather, extraTimeIfLevel, penaltiesIfLevel, aggregateHome, aggregateAway, null, null);
    }

    public MatchContext with(Officials o, Environment e) {
        return new MatchContext(seed, neutralVenue, importance, strictness, weather, extraTimeIfLevel, penaltiesIfLevel, aggregateHome, aggregateAway, o, e);
    }

    public enum Weather { CLEAR, RAIN, WIND, HEAT }

    public static MatchContext league(long seed) { return new MatchContext(seed, false, .5, 1, Weather.CLEAR, false, false, 0, 0); }

    public static MatchContext knockout(long seed) { return new MatchContext(seed, false, .8, 1, Weather.CLEAR, true, true, 0, 0); }

    public MatchContext at(Weather w, double importance, double strictness) {
        return new MatchContext(seed, neutralVenue, importance, strictness, w, extraTimeIfLevel, penaltiesIfLevel, aggregateHome, aggregateAway, officials, environment);
    }
}
