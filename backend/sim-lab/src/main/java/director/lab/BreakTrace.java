package director.lab;

import director.domain.*;
import director.match.*;
import director.world.squad.*;
import director.world.squad.ManagerBrain.Philosophy;

import java.util.*;
import java.util.stream.IntStream;

/** What becomes of a ball won in the own half, for each style: args [matches per style]. */
public final class BreakTrace {
    public static void main(String[] a) {
        int n = a.length > 0 ? Integer.parseInt(a[0]) : 60;
        System.out.printf("%-12s%8s%8s%8s%8s%8s%8s%8s   %s%n", "style", "won", "won x", "kept s", "passes", "gain m", "half%", "third%", "how it ended (share)");
        for (Philosophy p : Philosophy.values()) {
            Map<String, Integer> end = new TreeMap<>();
            double[] t = new double[7];
            Philosophy[] ph = Philosophy.values();
            List<MatchResult> all = IntStream.range(0, n).parallel().mapToObj(k -> {
                var h = Styles.squad(73, 1000 + k * 100);
                var w = Styles.squad(73, 90000 + k * 100);
                Tactic th = ManagerBrain.baseTactic(p, h), tw = ManagerBrain.baseTactic(ph[k % ph.length], w);
                var sh = SquadSelector.select(th, h);
                var sw = SquadSelector.select(tw, w);
                return MatchSimulation.play(SquadSelector.sheet(1, "H", th, sh.starters(), sh.bench(), .85, true), SquadSelector.sheet(2, "A", tw, sw.starters(), sw.bench(), .85, true), MatchContext.league(k * 97L));
            }).toList();
            for (MatchResult r : all) {
                List<MatchEvent> ev = r.events();
                for (int i = 0; i < ev.size(); i++) {
                    MatchEvent e = ev.get(i);
                    boolean win = e.side() == 0 && (e.type() == EventType.INTERCEPTION || e.type() == EventType.RECOVERY || e.type() == EventType.TACKLE && e.outcome() == Outcome.SUCCESS);
                    if (!win || e.x() > 45) continue;
                    double far = e.x(), last = e.second();
                    int passes = 0;
                    String how = "kept 25 s";
                    for (int j = i + 1; j < ev.size(); j++) {
                        MatchEvent f = ev.get(j);
                        if (f.second() > e.second() + 25) break;
                        last = f.second();
                        if (f.side() == 0) {
                            boolean ok = f.outcome() == Outcome.SUCCESS || f.type() == EventType.CARRY;
                            if (f.type() == EventType.SHOT) { how = "shot"; far = Math.max(far, f.x()); break; }
                            if (f.type() == EventType.CLEARANCE) { how = "cleared"; break; }
                            if (f.type() == EventType.PASS || f.type() == EventType.THROUGH_BALL || f.type() == EventType.CROSS) {
                                if (ok) { passes++; far = Math.max(far, f.endX()); }
                                else { how = "lost " + f.type().name().toLowerCase(); break; }
                            } else if (ok && f.type() == EventType.CARRY) far = Math.max(far, f.endX());
                        } else if (f.type() == EventType.TACKLE && f.outcome() == Outcome.SUCCESS || f.type() == EventType.INTERCEPTION || f.type() == EventType.RECOVERY) { how = "lost " + f.type().name().toLowerCase(); break; }
                    }
                    end.merge(how, 1, Integer::sum);
                    double[] v = {1, e.x(), last - e.second(), passes, far - e.x(), far > 52 ? 1 : 0, far > 70 ? 1 : 0};
                    for (int q = 0; q < 7; q++) t[q] += v[q];
                    i++;
                }
            }
            System.out.printf("%-12s%8.1f", p, t[0] / n);
            for (int q = 1; q < 7; q++) System.out.printf("%8.2f", t[q] / t[0]);
            StringBuilder s = new StringBuilder("   ");
            end.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(6).forEach(x -> s.append(String.format("%s %.0f%%, ", x.getKey(), 100 * x.getValue() / t[0])));
            System.out.println(s);
        }
    }
}
