package director.lab;

import director.analytics.*;
import director.domain.*;
import director.domain.TeamInstructions.*;
import director.match.*;
import director.world.squad.*;
import director.world.squad.ManagerBrain.Philosophy;

import java.util.*;
import java.util.stream.IntStream;

/** Takes the deep counterattacking style apart, one instruction at a time, against every AI style: args [matches per opponent]. */
public final class CounterProbe {
    public static void main(String[] a) {
        int n = a.length > 0 ? Integer.parseInt(a[0]) : 24;
        TeamInstructions c = ManagerBrain.instructions(Philosophy.COUNTER);
        Map<String, TeamInstructions> v = new LinkedHashMap<>();
        v.put("counter style", c);
        v.put("mid block", out(c, Block.MID, DefensiveLine.DEEP, 3, 2));
        v.put("standard line", out(c, Block.LOW, DefensiveLine.STANDARD, 3, 2));
        v.put("mid+standard", out(c, Block.MID, DefensiveLine.STANDARD, 3, 2));
        v.put("pressing 4", out(c, Block.LOW, DefensiveLine.DEEP, 4, 2));
        v.put("width 3", out(c, Block.LOW, DefensiveLine.DEEP, 3, 3));
        v.put("onWin balanced", c.transition(OnLoss.REGROUP, OnWin.BALANCED, Distribution.MIXED, false));
        v.put("tempo 3 no space", c.inPossession(Passing.MIXED, 3, 3, false, false));
        v.put("direct", c.inPossession(Passing.DIRECT, 4, 3, false, true));
        v.put("balanced", TeamInstructions.balanced());
        System.out.printf("%-17s%7s%7s%7s%7s%7s%7s%7s%7s%7s%7s%n", "variant", "GF", "GA", "xG", "xGA", "shots", "poss", "pass%", "PPDA", "highT", "cntrXG");
        if (a.length > 1) v.keySet().retainAll(Set.of(a[1]));
        v.forEach((name, ti) -> {
            double[] t = new double[10];
            Philosophy[] ph = Philosophy.values();
            double[][] rs = IntStream.range(0, n * ph.length).parallel().mapToObj(k -> {
                var h = Styles.squad(73, 1000 + k * 100);
                var w = Styles.squad(73, 90000 + k * 100);
                Tactic b = ManagerBrain.baseTactic(Philosophy.COUNTER, h), th = new Tactic(b.name(), b.formation(), b.slots(), ti), tw = ManagerBrain.baseTactic(ph[k % ph.length], w);
                var sh = SquadSelector.select(th, h);
                var sw = SquadSelector.select(tw, w);
                var r = MatchAnalysis.of(MatchSimulation.play(SquadSelector.sheet(1, "H", th, sh.starters(), sh.bench(), .85, true), SquadSelector.sheet(2, "A", tw, sw.starters(), sw.bench(), .85, true), MatchContext.league(k * 97L)));
                TeamStats x = r.teams[0], y = r.teams[1];
                return new double[]{x.goals(), y.goals(), x.xg(), y.xg(), x.shots(), x.possession(), x.passAccuracy(), x.ppda(), x.highTurnovers(), x.counterXg()};
            }).toArray(double[][]::new);
            for (double[] r : rs) for (int q = 0; q < 10; q++) t[q] += r[q] / rs.length;
            System.out.printf("%-17s", name);
            for (double q : t) System.out.printf("%7.2f", q);
            System.out.println();
        });
    }

    private static TeamInstructions out(TeamInstructions c, Block b, DefensiveLine l, int pressing, int width) {
        return c.outOfPossession(b, l, pressing, width, false, false, Trap.NONE, Marking.MIXED, LineBehaviour.HOLD);
    }
}
