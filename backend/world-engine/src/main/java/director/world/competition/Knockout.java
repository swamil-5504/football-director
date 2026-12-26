package director.world.competition;

import java.util.*;

/** Knockout ties: draws with byes, aggregate scores, extra time, shootouts and (only where configured) away goals. */
public final class Knockout {
    private Knockout() {}

    /** One leg, with the home side being that leg's home side. Shootout scores are -1 when there was none. */
    public record Leg(long home, long away, int homeGoals, int awayGoals, int shootoutHome, int shootoutAway) {}

    /** First-round byes go to the strongest clubs so that later rounds have a power of two. Order: best first. */
    public static List<Long> byes(List<Long> seeded) {
        int size = Integer.highestOneBit(Math.max(1, seeded.size() - 1)) * 2;
        return List.copyOf(seeded.subList(0, size == seeded.size() ? 0 : size - seeded.size()));
    }

    /** Random draw. */
    public static List<long[]> draw(List<Long> clubs, long seed) {
        if (clubs.size() % 2 != 0) throw new IllegalArgumentException("Cannot draw an odd number of clubs");
        List<Long> l = new ArrayList<>(clubs);
        Collections.shuffle(l, new Random(seed));
        List<long[]> ties = new ArrayList<>();
        for (int i = 0; i < l.size(); i += 2) ties.add(new long[]{l.get(i), l.get(i + 1)});
        return ties;
    }

    /** Semi-final pairings for a play-off: best against worst, with the better club at home in the second leg. */
    public static List<long[]> seededDraw(List<Long> best) {
        List<long[]> ties = new ArrayList<>();
        for (int i = 0; i < best.size() / 2; i++) ties.add(new long[]{best.get(best.size() - 1 - i), best.get(i)});
        return ties;
    }

    /** The club that goes through, or empty while the tie is still level and needs extra time or penalties. */
    public static Optional<Long> winner(CompetitionRules rules, List<Leg> legs) {
        long a = legs.getFirst().home(), b = legs.getFirst().away();
        int ga = 0, gb = 0, awayA = 0, awayB = 0;
        for (Leg l : legs) {
            boolean aHome = l.home() == a;
            ga += aHome ? l.homeGoals() : l.awayGoals();
            gb += aHome ? l.awayGoals() : l.homeGoals();
            if (aHome) awayB += l.awayGoals(); else awayA += l.awayGoals();
        }
        if (ga != gb) return Optional.of(ga > gb ? a : b);
        if (rules.awayGoals() && legs.size() > 1 && awayA != awayB) return Optional.of(awayA > awayB ? a : b);
        Leg last = legs.getLast();
        if (last.shootoutHome() >= 0 && last.shootoutHome() != last.shootoutAway()) return Optional.of(last.shootoutHome() > last.shootoutAway() ? last.home() : last.away());
        return Optional.empty();
    }
}
