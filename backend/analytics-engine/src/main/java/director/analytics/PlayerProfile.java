package director.analytics;

import java.util.*;

/**
 * Players measured per ninety minutes and ranked only against others who do the same job.
 *
 * @param values      per ninety minutes, or a rate
 * @param percentiles 0-100 within {@code group}; 100 is always good
 */
public record PlayerProfile(long player, Group group, int minutes, int compared, Map<String, Double> values, Map<String, Integer> percentiles) {
    public enum Group { GOALKEEPER, CENTRE_BACK, FULL_BACK, MIDFIELDER, WINGER, FORWARD }

    /** Totals over the chosen matches. Keys are the columns of a player's match record. */
    public record Totals(long player, Group group, int minutes, Map<String, Double> sums) {
        double per90(String k) { return minutes == 0 ? 0 : sums.getOrDefault(k, 0.0) * 90 / minutes; }
        double rate(String a, String b) { double n = sums.getOrDefault(b, 0.0); return n == 0 ? 0 : 100 * sums.getOrDefault(a, 0.0) / n; }
    }

    private static final List<String> OUTFIELD = List.of("goals", "assists", "xg", "xa", "shots", "keyPasses", "progressivePasses", "progressiveCarries", "threat", "dribblesCompleted", "tackles", "interceptions", "recoveries", "clearances", "aerialsWon");
    /** Goalkeepers are judged by what goalkeepers do. */
    private static final List<String> KEEPER = List.of("goalsPrevented", "saves", "conceded", "clearances", "recoveries");

    static Map<String, Double> values(Totals t) {
        Map<String, Double> m = new LinkedHashMap<>();
        for (String k : t.group == Group.GOALKEEPER ? KEEPER : OUTFIELD) m.put(k, round(t.per90(k)));
        m.put("passCompletion", round(t.rate("passesCompleted", "passes")));
        m.put("completionUnderPressure", round(t.rate("pressedCompleted", "pressedPasses")));
        if (t.group != Group.GOALKEEPER) { m.put("aerialSuccess", round(t.rate("aerialsWon", "aerials"))); m.put("dribbleSuccess", round(t.rate("dribblesCompleted", "dribbles"))); }
        m.put("errors", round(t.per90("errors")));
        m.put("rating", round(t.minutes == 0 ? 0 : t.sums.getOrDefault("ratingMinutes", 0.0) / t.minutes));
        return m;
    }

    private static double round(double v) { return MatchAnalysis.round(v, 3); }

    private static final Set<String> LOW_IS_GOOD = Set.of("errors", "conceded");

    /** @param pool everyone to compare with; other groups and players below {@code minimum} minutes are ignored */
    public static PlayerProfile of(Totals t, Collection<Totals> pool, int minimum) {
        var mine = values(t);
        var peers = pool.stream().filter(p -> p.group == t.group && p.minutes >= minimum && p.player != t.player).map(PlayerProfile::values).toList();
        Map<String, Integer> pct = new LinkedHashMap<>();
        // With a handful of peers a percentile would only look precise.
        if (peers.size() >= 5) mine.forEach((k, v) -> {
            double below = 0;
            for (var o : peers) { double x = o.get(k); below += x == v ? .5 : (x < v) != LOW_IS_GOOD.contains(k) ? 1 : 0; }
            pct.put(k, (int) Math.round(100 * below / peers.size()));
        });
        return new PlayerProfile(t.player, t.group, t.minutes, peers.size(), mine, pct);
    }

    /** 0-100: how alike two players' styles are, by the shape of their percentiles rather than their level. */
    public static int similarity(PlayerProfile a, PlayerProfile b) {
        if (a.group != b.group || a.percentiles.isEmpty() || b.percentiles.isEmpty()) return 0;
        double ma = a.percentiles.values().stream().mapToInt(i -> i).average().orElse(0), mb = b.percentiles.values().stream().mapToInt(i -> i).average().orElse(0), ab = 0, aa = 0, bb = 0;
        for (String k : a.percentiles.keySet()) { double x = a.percentiles.get(k) - ma, y = b.percentiles.getOrDefault(k, 50) - mb; ab += x * y; aa += x * x; bb += y * y; }
        return aa == 0 || bb == 0 ? 0 : (int) Math.round(100 * Math.max(0, ab / Math.sqrt(aa * bb)));
    }
}
