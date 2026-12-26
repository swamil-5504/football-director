package director.world.competition;

import java.util.List;
import java.util.Optional;

/** The configurable regulations of a league or cup. Nothing about points or places is hardcoded elsewhere. */
public record CompetitionRules(
        Format format, int pointsForWin, int pointsForDraw, int pointsForLoss, int meetings, List<TieBreaker> tieBreakers, List<Zone> zones, FairPlay fairPlay,
        boolean deductionsAllowed, boolean administrativeResultsAllowed, boolean abandonedMatchesMayStand,
        /* knockout settings */ int legs, int finalLegs, boolean extraTime, boolean penalties, boolean awayGoals,
        /* what winning the competition earns, for cups */ Zone.Kind winnerQualifiesFor,
        /* league phase followed by a knockout phase; null for ordinary leagues and cups */ Integer phaseMatches, Integer knockoutPlaces) {

    public enum Format { LEAGUE, KNOCKOUT }

    /** Disciplinary points; lower totals rank higher. */
    public record FairPlay(int yellow, int secondYellow, int straightRed) {
        public static final FairPlay STANDARD = new FairPlay(1, 3, 4);

        public int score(int yellows, int secondYellows, int reds) { return yellow * yellows + secondYellow * secondYellows + straightRed * reds; }
    }

    public CompetitionRules {
        tieBreakers = List.copyOf(tieBreakers);
        zones = List.copyOf(zones);
        if (meetings < 1) throw new IllegalArgumentException("Clubs must meet at least once");
    }

    public static CompetitionRules league(List<TieBreaker> order, List<Zone> zones) {
        return new CompetitionRules(Format.LEAGUE, 3, 1, 0, 2, order, zones, FairPlay.STANDARD, true, true, true, 1, 1, false, false, false, null, null, null);
    }

    public static CompetitionRules knockout(int legs, int finalLegs, Zone.Kind winner) {
        return new CompetitionRules(Format.KNOCKOUT, 0, 0, 0, 1, List.of(), List.of(), FairPlay.STANDARD, false, true, false, legs, finalLegs, true, true, false, winner, null, null);
    }

    /**
     * Everyone plays a few matches in one table; the best go on to two-legged ties and a single final.
     * With 24 places the first eight are in the last sixteen, and the other sixteen play off to join them.
     */
    public static CompetitionRules phase(int matches, int knockoutPlaces, List<TieBreaker> order) {
        return new CompetitionRules(Format.LEAGUE, 3, 1, 0, 1, order, direct(knockoutPlaces) == knockoutPlaces ? List.of(new Zone(1, knockoutPlaces, Zone.Kind.KNOCKOUT))
                : List.of(new Zone(1, direct(knockoutPlaces), Zone.Kind.KNOCKOUT), new Zone(direct(knockoutPlaces) + 1, knockoutPlaces, Zone.Kind.KNOCKOUT_PLAYOFF)), FairPlay.STANDARD, true, true, false, 2, 1, true, true, false, null, matches, knockoutPlaces);
    }

    private static int direct(int places) { int bracket = Integer.highestOneBit(places); return places == bracket ? places : 2 * bracket - places; }

    /** How many clubs of the league phase skip the knockout play-offs. */
    public int directPlaces() { return direct(knockoutPlaces); }

    public boolean hasKnockoutPhase() { return knockoutPlaces != null; }

    public CompetitionRules withPoints(int win, int draw, int loss) {
        return new CompetitionRules(format, win, draw, loss, meetings, tieBreakers, zones, fairPlay, deductionsAllowed, administrativeResultsAllowed, abandonedMatchesMayStand, legs, finalLegs, extraTime, penalties, awayGoals, winnerQualifiesFor, phaseMatches, knockoutPlaces);
    }

    public CompetitionRules withMeetings(int times) {
        return new CompetitionRules(format, pointsForWin, pointsForDraw, pointsForLoss, times, tieBreakers, zones, fairPlay, deductionsAllowed, administrativeResultsAllowed, abandonedMatchesMayStand, legs, finalLegs, extraTime, penalties, awayGoals, winnerQualifiesFor, phaseMatches, knockoutPlaces);
    }

    public int points(int goalsFor, int goalsAgainst) { return goalsFor > goalsAgainst ? pointsForWin : goalsFor == goalsAgainst ? pointsForDraw : pointsForLoss; }

    public Optional<Zone> zoneAt(int position) { return zones.stream().filter(z -> z.contains(position)).findFirst(); }

    public Optional<Zone> zone(Zone.Kind kind) { return zones.stream().filter(z -> z.kind() == kind).findFirst(); }
}
