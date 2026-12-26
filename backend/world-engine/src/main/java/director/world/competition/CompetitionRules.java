package director.world.competition;

import java.util.List;
import java.util.Optional;

/** The configurable regulations of a league or cup. Nothing about points or places is hardcoded elsewhere. */
public record CompetitionRules(
        Format format, int pointsForWin, int pointsForDraw, int pointsForLoss, int meetings, List<TieBreaker> tieBreakers, List<Zone> zones, FairPlay fairPlay,
        boolean deductionsAllowed, boolean administrativeResultsAllowed, boolean abandonedMatchesMayStand,
        /* knockout settings */ int legs, int finalLegs, boolean extraTime, boolean penalties, boolean awayGoals,
        /* what winning the competition earns, for cups */ Zone.Kind winnerQualifiesFor) {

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
        return new CompetitionRules(Format.LEAGUE, 3, 1, 0, 2, order, zones, FairPlay.STANDARD, true, true, true, 1, 1, false, false, false, null);
    }

    public static CompetitionRules knockout(int legs, int finalLegs, Zone.Kind winner) {
        return new CompetitionRules(Format.KNOCKOUT, 0, 0, 0, 1, List.of(), List.of(), FairPlay.STANDARD, false, true, false, legs, finalLegs, true, true, false, winner);
    }

    public CompetitionRules withPoints(int win, int draw, int loss) {
        return new CompetitionRules(format, win, draw, loss, meetings, tieBreakers, zones, fairPlay, deductionsAllowed, administrativeResultsAllowed, abandonedMatchesMayStand, legs, finalLegs, extraTime, penalties, awayGoals, winnerQualifiesFor);
    }

    public int points(int goalsFor, int goalsAgainst) { return goalsFor > goalsAgainst ? pointsForWin : goalsFor == goalsAgainst ? pointsForDraw : pointsForLoss; }

    public Optional<Zone> zoneAt(int position) { return zones.stream().filter(z -> z.contains(position)).findFirst(); }

    public Optional<Zone> zone(Zone.Kind kind) { return zones.stream().filter(z -> z.kind() == kind).findFirst(); }
}
