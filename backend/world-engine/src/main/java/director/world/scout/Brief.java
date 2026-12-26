package director.world.scout;

import director.domain.Position;

import java.util.*;

/**
 * What a scout is asked to find. Empty lists and nulls mean anything goes.
 *
 * @param leagues  competition codes
 * @param maxValue highest transfer value in euros
 */
public record Brief(List<String> leagues, List<Position> positions, Integer minAge, Integer maxAge, Long maxValue, Priority priority) {
    public enum Priority { READY_NOW, POTENTIAL, VALUE }

    public Brief {
        leagues = leagues == null ? List.of() : List.copyOf(leagues);
        positions = positions == null ? List.of() : List.copyOf(positions);
        priority = priority == null ? Priority.READY_NOW : priority;
    }

    /** A player as the scout meets them. */
    public record Seen(long id, String league, List<Position> positions, int age, long value, double ability, double potential, double knowledge) {}

    public boolean fits(Seen p) {
        return (leagues.isEmpty() || leagues.contains(p.league)) && (positions.isEmpty() || p.positions.stream().anyMatch(positions::contains))
                && (minAge == null || p.age >= minAge) && (maxAge == null || p.age <= maxAge) && (maxValue == null || p.value <= maxValue);
    }

    /** Leagues a scout covers: more ground means less time for each player. */
    public int breadth(int allLeagues) { return leagues.isEmpty() ? allLeagues : leagues.size(); }
}
