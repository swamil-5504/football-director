package director.world.competition;

import java.util.List;

/** One row of a table. Form runs oldest to newest. */
public record Standing(int position, long club, int played, int wins, int draws, int losses, int goalsFor, int goalsAgainst, int sportingPoints, int deducted, int added,
                       int cleanSheets, int fairPlay, List<Character> form, boolean shared) {
    public int goalDifference() { return goalsFor - goalsAgainst; }
    public int points() { return sportingPoints - deducted + added; }
}
