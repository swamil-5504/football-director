package director.lab;

import director.domain.*;
import director.match.*;

import java.util.*;
import java.util.stream.IntStream;

/** Breaks the event stream down by zone and chance type: where the ball goes, is lost, and how shots arise. */
public final class Diagnose {
    public static void main(String[] a) {
        int n = 200;
        Tactic t = Formations.tactic("4-3-3", TeamInstructions.balanced());
        var h = SimLab.squad(100, "A", t, 72, false);
        var w = SimLab.squad(300, "B", t, 72, false);
        // Same players on both sides, so any home/away gap at a neutral venue is a bug.
        var mirror = new TeamSheet(100, "A2", t, h.starters(), h.bench(), .85, false);
        var b = SimLab.run(h, mirror, 600, 5, true);
        System.out.printf("symmetry: goals %.2f v %.2f, W%.0f D%.0f L%.0f%n", b.avg(0, x -> x.goals()), b.avg(1, x -> x.goals()), b.homeWins, b.draws, b.awayWins);
        var res = IntStream.range(0, n).parallel().mapToObj(i -> MatchSimulation.play(h, w, new MatchContext(i, true, .5, 1, MatchContext.Weather.CLEAR, false, false, 0, 0))).toList();
        double[][] z = new double[7][6];
        Map<String, double[]> shots = new TreeMap<>();
        Map<String, Integer> types = new TreeMap<>();
        double live = 0;
        for (var r : res) {
            live += r.possessionSeconds()[0] + r.possessionSeconds()[1];
            for (var e : r.events()) {
                types.merge(e.type() + "/" + e.outcome() + (e.type() == EventType.RECOVERY ? "/" + e.detail() : ""), 1, Integer::sum);
                if (e.type() == EventType.PASS || e.type() == EventType.THROUGH_BALL || e.type() == EventType.CROSS) {
                    double[] q = z[(int) Math.min(6, e.x() / 15)];
                    q[0]++;
                    if (e.outcome() == Outcome.SUCCESS) { q[1]++; q[2] += e.endX() - e.x(); q[3] += Math.hypot(e.endX() - e.x(), e.endY() - e.y()); }
                    q[4] += e.pressure();
                }
                if (e.type() == EventType.SHOT) {
                    double[] q = shots.computeIfAbsent(e.detail(), k -> new double[4]);
                    q[0]++; q[1] += e.xg(); q[2] += Math.hypot(105 - e.x(), 34 - e.y()); if (e.outcome() == Outcome.GOAL) q[3]++;
                }
            }
        }
        System.out.printf("live minutes %.1f%n", live / n / 60);
        for (int i = 0; i < 7; i++) System.out.printf("x %d-%d: passes %.0f acc %.0f%% gain %.1f len %.1f pressure %.2f%n", i * 15, i * 15 + 15, z[i][0] / n / 2, 100 * z[i][1] / z[i][0], z[i][2] / z[i][1], z[i][3] / z[i][1], z[i][4] / z[i][0]);
        shots.forEach((k, q) -> System.out.printf("%-26s %.2f/team xg %.3f dist %.1f goals %.2f%n", k, q[0] / n / 2, q[1] / q[0], q[2] / q[0], q[3] / n / 2));
        StringBuilder s = new StringBuilder();
        types.forEach((k, v) -> s.append(k).append(' ').append(String.format("%.1f", v / (double) n / 2)).append("  "));
        System.out.println(s); 
    }
}
