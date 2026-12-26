package director.match;

/** Physical record of one player. The heat grid is 21 x 14 cells in the player's own attacking frame, in seconds. */
public record PlayerTrack(long player, int side, boolean started, double minutes, double distanceKm, double sprintKm, double endCondition,
                          double avgX, double avgY, int[] heat, boolean injured, boolean sentOff) {
    public static final int COLS = 21, ROWS = 14;
}
