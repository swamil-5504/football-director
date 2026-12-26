package director.world.competition;

import java.util.*;

/** Works out who changes division at the end of a season. Clubs keep their identity: only registrations move. */
public final class Movement {
    private Movement() {}

    public record Outcome(List<Long> upperNext, List<Long> lowerNext, List<Long> promoted, List<Long> relegated) {}

    /**
     * @param playoffPromoted promoted through play-offs (either a promotion play-off winner or the winner of a tie against an upper-division club)
     * @param playoffRelegated relegated through play-offs
     */
    public static Outcome apply(CompetitionRules upper, List<Long> upperTable, CompetitionRules lower, List<Long> lowerTable, List<Long> playoffPromoted, List<Long> playoffRelegated) {
        List<Long> down = new ArrayList<>(at(upperTable, upper.zone(Zone.Kind.RELEGATION).orElse(null)));
        down.addAll(playoffRelegated);
        List<Long> up = new ArrayList<>(at(lowerTable, lower.zone(Zone.Kind.PROMOTION).orElse(null)));
        up.addAll(playoffPromoted);
        if (up.size() != down.size()) throw new IllegalStateException("Promotion (" + up.size() + ") and relegation (" + down.size() + ") must balance");
        if (new HashSet<>(up).size() != up.size() || new HashSet<>(down).size() != down.size()) throw new IllegalStateException("A club cannot move twice");
        List<Long> u = new ArrayList<>(upperTable), l = new ArrayList<>(lowerTable);
        if (!u.containsAll(down) || !l.containsAll(up)) throw new IllegalStateException("A moving club is not in the division it leaves");
        u.removeAll(down);
        u.addAll(up);
        l.removeAll(up);
        l.addAll(down);
        return new Outcome(List.copyOf(u), List.copyOf(l), List.copyOf(up), List.copyOf(down));
    }

    public static List<Long> at(List<Long> table, Zone z) { return z == null ? List.of() : List.copyOf(table.subList(z.from() - 1, Math.min(table.size(), z.to()))); }
}
