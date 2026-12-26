package director.world.manager;

import director.world.squad.ManagerBrain.Philosophy;

import java.util.*;

/** How ideas spread. Success is copied, but only by the open-minded and only slowly. */
public final class Trends {
    private Trends() {}

    /** @param surplus places gained over expectation as a share of the league, -1 to 1 */
    public record Season(long manager, Philosophy philosophy, double flexibility, double reputation, double surplus) {}

    public record Style(Philosophy philosophy, int managers, double success) {}

    /** The largest share of managers who may change in one summer. */
    public static final double LIMIT = .10;

    public static List<Style> table(List<Season> all) {
        List<Style> out = new ArrayList<>();
        for (Philosophy p : Philosophy.values()) {
            var l = all.stream().filter(s -> s.philosophy == p).toList();
            // Famous managers are watched more closely. Few examples prove little.
            double w = l.stream().mapToDouble(s -> weight(s)).sum(), v = l.stream().mapToDouble(s -> weight(s) * s.surplus).sum();
            out.add(new Style(p, l.size(), v / (w + 4)));
        }
        return out;
    }

    private static double weight(Season s) { return Math.clamp((s.reputation - 50) / 20, .2, 1.8); }

    /** Who changes their mind this summer, and to what. Only disappointed and flexible managers do. */
    public static Map<Long, Philosophy> converts(List<Season> all, SplittableRandom r) {
        var table = table(all);
        Map<Long, Philosophy> out = new LinkedHashMap<>();
        int most = (int) (all.size() * LIMIT);
        for (Season s : all.stream().sorted(Comparator.comparingDouble((Season x) -> x.surplus).thenComparingLong(Season::manager)).toList()) {
            if (out.size() >= most || s.surplus > 0) break;
            if (r.nextDouble() > s.flexibility * (.25 + 1.2 * -s.surplus)) continue;
            double own = table.stream().filter(t -> t.philosophy == s.philosophy).findFirst().orElseThrow().success;
            table.stream().filter(t -> t.philosophy != s.philosophy && t.managers > 0 && t.success > own + .01).max(Comparator.comparingDouble(t -> t.success * 10 + r.nextDouble() * .5)).ifPresent(t -> out.put(s.manager, t.philosophy));
        }
        return out;
    }
}
