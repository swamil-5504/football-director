package director.lab;

import director.analytics.TeamStats;
import director.domain.*;

import java.util.*;

/** Every formation against every other with equal players: no shape should dominate. */
public final class RoundRobin {
    public static void main(String[] a) {
        int n = a.length > 0 ? Integer.parseInt(a[0]) : 60;
        Map<String, double[]> t = new LinkedHashMap<>();
        for (String x : Formations.names()) for (String y : Formations.names()) {
            if (x.compareTo(y) >= 0) continue;
            var b = SimLab.duel(Formations.tactic(x, TeamInstructions.balanced()), Formations.tactic(y, TeamInstructions.balanced()), n);
            double[] q = t.computeIfAbsent(x, k -> new double[6]), r = t.computeIfAbsent(y, k -> new double[6]);
            q[0]++; r[0]++;
            q[1] += (3 * b.homeWins + b.draws) / 100; r[1] += (3 * b.awayWins + b.draws) / 100;
            q[2] += b.avg(0, TeamStats::xg); q[3] += b.avg(1, TeamStats::xg); r[2] += b.avg(1, TeamStats::xg); r[3] += b.avg(0, TeamStats::xg);
            q[4] += b.avg(0, TeamStats::possession); r[4] += b.avg(1, TeamStats::possession);
        }
        t.entrySet().stream().sorted(Comparator.comparingDouble(e -> -e.getValue()[1] / e.getValue()[0])).forEach(e -> { double[] q = e.getValue();
            System.out.printf("%-8s pts/match %.2f  xG %.2f  xGA %.2f  poss %.0f%n", e.getKey(), q[1] / q[0], q[2] / q[0], q[3] / q[0], q[4] / q[0]); });
    }
}
