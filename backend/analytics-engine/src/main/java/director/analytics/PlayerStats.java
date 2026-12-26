package director.analytics;

/** One player's match, all counted from events. */
public record PlayerStats(long player, int side, boolean started, double minutes, double rating, int goals, int assists, double xg, double xa, int shots, int shotsOnTarget,
                          int keyPasses, int passes, int passesCompleted, int progressivePasses, int progressiveCarries, int crosses, int dribbles, int dribblesCompleted,
                          int tackles, int interceptions, int clearances, int recoveries, int aerials, int aerialsWon, int foulsMade, int foulsWon, int yellows, int reds, int offsides,
                          int errors, int saves, int goalsConceded, double goalsPrevented, double distanceKm, double sprintKm, double endCondition, double avgX, double avgY, double threat, int pressedPasses, int pressedCompleted) {}
