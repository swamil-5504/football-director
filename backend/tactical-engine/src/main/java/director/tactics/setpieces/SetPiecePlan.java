package director.tactics.setpieces;

import java.util.List;

/**
 * Everything a team has prepared for dead balls, and who carries the responsibility. Several routines may be saved; the best one for the opponent is
 * chosen most often, but not always.
 *
 * @param takers         player ids in order of preference for corners; the best on the pitch if empty
 * @param penaltyTakers  player ids in order of preference
 * @param freeKickTakers like takers; plans from before there were two lists use the same players for both
 * @param captains       the captain, then who wears the armband without him
 */
public record SetPiecePlan(List<Routine> corners, List<Routine> freeKicks, Defence defence, List<Long> takers, List<Long> penaltyTakers, KeeperHabit keeperHabit, List<Long> freeKickTakers, List<Long> captains) {
    /**
     * @param onPosts players guarding the posts, 0-2
     * @param outlets players left upfield for a counter, 0-3
     */
    public record Defence(Marking marking, int onPosts, int outlets) {
        public Defence {
            if (onPosts < 0 || onPosts > 2 || outlets < 0 || outlets > 3) throw new IllegalArgumentException("Up to 2 players on the posts and 3 outlets");
        }

        public static final Defence STANDARD = new Defence(Marking.MIXED, 0, 1);
    }

    public enum Marking { ZONAL, MAN, MIXED }

    /** How the goalkeeper faces penalties. */
    public enum KeeperHabit { BALANCED, DIVES_EARLY, WAITS }

    public SetPiecePlan {
        corners = List.copyOf(corners);
        freeKicks = List.copyOf(freeKicks);
        takers = List.copyOf(takers);
        penaltyTakers = List.copyOf(penaltyTakers);
        freeKickTakers = freeKickTakers == null ? takers : List.copyOf(freeKickTakers);
        captains = captains == null ? List.of() : List.copyOf(captains);
        for (Routine r : corners) if (r.play().shot()) throw new IllegalArgumentException(r.name() + " is a free-kick routine, not a corner");
    }

    /** The same takers for corners and free kicks, and no captain named. */
    public SetPiecePlan(List<Routine> corners, List<Routine> freeKicks, Defence defence, List<Long> takers, List<Long> penaltyTakers, KeeperHabit keeperHabit) { this(corners, freeKicks, defence, takers, penaltyTakers, keeperHabit, null, null); }

    public SetPiecePlan withRoutines(List<Routine> corners, List<Routine> freeKicks) { return new SetPiecePlan(corners, freeKicks, defence, takers, penaltyTakers, keeperHabit, freeKickTakers, captains); }

    public static SetPiecePlan of(List<Routine> corners, List<Routine> freeKicks, Defence defence) {
        return new SetPiecePlan(corners, freeKicks, defence, List.of(), List.of(), KeeperHabit.BALANCED);
    }

    /** Only a way of defending; attacking set pieces stay unplanned. */
    public static SetPiecePlan defending(Defence d) { return of(List.of(), List.of(), d); }
}
