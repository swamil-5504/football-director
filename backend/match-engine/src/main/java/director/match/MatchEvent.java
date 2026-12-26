package director.match;

/**
 * One thing that happened. Coordinates are in the acting team's attacking frame: x 0-105 towards the goal it
 * attacks, y 0-68 from its left. {@code other} is the receiver, opponent, assister or replaced player.
 *
 * @param second   match clock in seconds (45:00 restarts at 2700 in the second half)
 * @param xg       expected goals for shots, else 0
 * @param pressure 0-1 pressure on the acting player
 */
public record MatchEvent(int seq, int period, double second, int side, EventType type, Outcome outcome, long player, long other,
                         double x, double y, double endX, double endY, double xg, double pressure, String detail) {
    public int minute() { return (int) (second / 60) + 1; }
}
