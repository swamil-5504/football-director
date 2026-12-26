package director.lab;

import director.domain.*;
import director.match.*;
import director.world.squad.*;
import director.world.squad.ManagerBrain.Philosophy;

import java.util.*;
import java.util.stream.IntStream;

/** Where the chances come from when a style meets itself: args [matches] [ability]. */
public final class ShotMix {
    public static void main(String[] a) {
        int n = a.length > 0 ? Integer.parseInt(a[0]) : 40;
        double ability = a.length > 1 ? Double.parseDouble(a[1]) : 72;
        for (Philosophy ph : List.of(Philosophy.BALANCED, Philosophy.GEGENPRESS, Philosophy.POSSESSION)) {
            Map<String, double[]> m = new TreeMap<>();
            var rs = IntStream.range(0, n).parallel().mapToObj(k -> {
                var h = Styles.squad(ability, 1000 + k * 100);
                var w = Styles.squad(ability, 90000 + k * 100);
                Tactic th = ManagerBrain.baseTactic(ph, h), tw = ManagerBrain.baseTactic(ph, w);
                var sh = SquadSelector.select(th, h);
                var sw = SquadSelector.select(tw, w);
                return MatchSimulation.play(SquadSelector.sheet(1, "H", th, sh.starters(), sh.bench(), .85, true), SquadSelector.sheet(2, "A", tw, sw.starters(), sw.bench(), .85, true), MatchContext.league(k * 97L));
            }).toList();
            Map<String, double[]> who = new TreeMap<>();
            for (var r : rs) for (MatchEvent e : r.events()) if (e.type() == EventType.SHOT) {
                int i = (int) (e.player() - (e.side() == 0 ? 1000 : 90000)) % 100;
                who.computeIfAbsent(i < 2 ? "GK" : i < 6 ? "CB" : i < 10 ? "FB" : i < 12 ? "DM" : i < 15 ? "CM" : i < 17 ? "AM" : i < 21 ? "WING" : "ST", q -> new double[2])[0]++;
            }
            double all = who.values().stream().mapToDouble(q -> q[0]).sum();
            who.forEach((k, q) -> System.out.printf("%s %.0f%%  ", k, 100 * q[0] / all));
            System.out.println();
            double[] won = new double[2];
            for (var r : rs) {
                double[] x = new double[2];
                Arrays.fill(won, -99);
                for (MatchEvent e : r.events()) {
                    if (e.type() == EventType.RECOVERY) { won[e.side()] = e.second(); x[e.side()] = e.x(); }
                    if (e.type() == EventType.THROUGH_BALL || e.type() == EventType.CROSS) { double[] t = m.computeIfAbsent("~" + e.type() + " " + e.outcome(), q -> new double[4]); t[0]++; t[2] += e.x(); t[3] += e.pressure(); }
                    if (e.type() != EventType.SHOT) continue;
                    double ago = e.second() - won[e.side()];
                    String kind = e.detail().split("[ ,]")[0], when = ago < 10 ? x[e.side()] > 65 ? "won high" : "won deep" : "settled";
                    for (String key : List.of(kind, " " + when)) { double[] t = m.computeIfAbsent(key, q -> new double[4]); t[0]++; t[1] += e.xg(); t[2] += Models.goalDistance(e.x(), e.y()); t[3] += e.pressure(); }
                }
            }
            System.out.println(ph + "  (per match, both teams)      count      xG   xG/shot  dist/x  pressure");
            m.forEach((k, v) -> System.out.printf("  %-32s%8.2f%8.2f%8.3f%8.1f%8.2f%n", k, v[0] / n, v[1] / n, v[1] / v[0], v[2] / v[0], v[3] / v[0]));
        }
    }
}
