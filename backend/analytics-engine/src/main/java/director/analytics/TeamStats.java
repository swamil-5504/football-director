package director.analytics;

/** Team totals for one match, all counted from events. */
public record TeamStats(int goals, double xg, int shots, int shotsOnTarget, int blockedShots, int bigChances, double possession,
                        int passes, int passesCompleted, int longPasses, int crosses, int crossesCompleted, int throughBalls, int throughBallsCompleted,
                        int progressivePasses, int progressiveCarries, int finalThirdEntries, int boxEntries,
                        int recoveries, int highTurnovers, int highTurnoverShots, double ppda, int tackles, int tackleAttempts, int interceptions, int clearances, int blocks,
                        int dribbles, int dribblesCompleted, int aerialsWon, int aerials, int saves, int fouls, int yellows, int reds, int offsides, int corners,
                        double setPieceXg, double counterXg, double distanceKm, double sprintKm, double endCondition,
                        double leftShare, double centreShare, double rightShare, double buildUpCompletion, double fieldTilt) {
    public double passAccuracy() { return passes == 0 ? 0 : 100.0 * passesCompleted / passes; }
    public double xgPerShot() { return shots == 0 ? 0 : xg / shots; }
}
