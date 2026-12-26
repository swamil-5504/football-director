package director.match;

import java.util.List;

/**
 * Output of a match. Goals include extra time; {@code normalTime*} is the score after ninety minutes and shootout
 * scores are -1 when there was none.
 */
public record MatchResult(long homeId, long awayId, int homeGoals, int awayGoals, int normalTimeHome, int normalTimeAway, boolean extraTime,
                          int shootoutHome, int shootoutAway, List<MatchEvent> events, List<PlayerTrack> tracks, List<Command.Timed> commands, double[] possessionSeconds) {}
