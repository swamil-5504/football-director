package director.lab;

import director.analytics.*;
import director.domain.*;
import director.match.*;
import director.world.squad.*;
import director.world.squad.ManagerBrain.Philosophy;

import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;

/** Every AI style against every other with realistic squads of equal quality: args [matches per pairing] [ability]. */
public final class Styles {
    static List<SquadPlayer> squad(double ability, int base) {
        List<SquadPlayer> l = new ArrayList<>();
        Position[] ps = {Position.GK, Position.GK, Position.CB, Position.CB, Position.CB, Position.CB, Position.LB, Position.LB, Position.RB, Position.RB, Position.DM, Position.DM, Position.CM, Position.CM, Position.CM, Position.AM, Position.AM, Position.LW, Position.LW, Position.RW, Position.RW, Position.ST, Position.ST, Position.ST};
        for (int i = 0; i < ps.length; i++) l.add(new SquadPlayer(base + i, "P" + (base + i), i + 1, List.of(ps[i]), AttributeEstimator.estimate(ability - (i % 2) * 2, ps[i], 26, 184, base * 31L + i), .97, .7, true));
        return l;
    }

    public static void main(String[] a) {
        int n = a.length > 0 ? Integer.parseInt(a[0]) : 16;
        double ability = a.length > 1 ? Double.parseDouble(a[1]) : 72;
        Philosophy[] ph = Philosophy.values();
        double[][] tot = new double[ph.length][12];
        AtomicLong cpu = new AtomicLong();
        System.out.printf("%-11s", "xG for");
        for (Philosophy p : ph) System.out.printf("%10.9s", p);
        System.out.println();
        double g = 0, m = 0;
        for (int i = 0; i < ph.length; i++) {
            System.out.printf("%-11s", ph[i]);
            for (int j = 0; j < ph.length; j++) {
                final int I = i, J = j;
                var rs = IntStream.range(0, n).parallel().mapToObj(k -> {
                    var h = squad(ability, 1000 + k * 100);
                    var w = squad(ability, 90000 + k * 100);
                    Tactic th = ManagerBrain.baseTactic(ph[I], h), tw = ManagerBrain.baseTactic(ph[J], w);
                    var sh = SquadSelector.select(th, h);
                    var sw = SquadSelector.select(tw, w);
                    long t = System.nanoTime();
                    var r = MatchSimulation.play(SquadSelector.sheet(1, "H", th, sh.starters(), sh.bench(), .85, true), SquadSelector.sheet(2, "A", tw, sw.starters(), sw.bench(), .85, true), MatchContext.league(k * 97L + I * 13 + J));
                    cpu.addAndGet(System.nanoTime() - t);
                    return MatchAnalysis.of(r);
                }).toList();
                double xg = 0;
                for (var r : rs) {
                    TeamStats s = r.teams[0], o = r.teams[1];
                    xg += s.xg() / n;
                    g += s.goals() + o.goals();
                    m++;
                    for (int side = 0; side < 2; side++) {
                        TeamStats x = r.teams[side], y = r.teams[1 - side];
                        double[] t = tot[side == 0 ? i : j];
                        double[] v = {1, x.goals(), y.goals(), x.xg(), x.shots(), x.possession(), x.passAccuracy(), x.ppda(), x.highTurnovers(), x.throughBallsCompleted(), x.endCondition(), x.counterXg()};
                        for (int q = 0; q < v.length; q++) t[q] += v[q];
                    }
                }
                System.out.printf("%10.2f", xg);
            }
            System.out.println();
        }
        System.out.printf("%n%-11s%7s%7s%7s%7s%7s%7s%7s%7s%7s%7s%7s%n", "per match", "GF", "GA", "xG", "shots", "poss", "pass%", "PPDA", "highT", "thru", "cond", "cntrXG");
        for (int i = 0; i < ph.length; i++) { System.out.printf("%-11s", ph[i]); for (int q = 1; q < 12; q++) System.out.printf("%7.2f", tot[i][q] / tot[i][0]); System.out.println(); }
        System.out.printf("%ngoals per match %.2f over %.0f matches; engine %.0f ms per match on one thread%n", g / m, m, cpu.get() / 1e6 / m);
    }
}
