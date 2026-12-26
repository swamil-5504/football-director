package director.lab;

import director.analytics.*;
import director.domain.*;
import director.domain.TeamInstructions.*;
import director.match.*;
import director.world.squad.*;
import director.world.squad.ManagerBrain.Philosophy;

import java.util.*;
import java.util.stream.IntStream;

/** Changes one instruction of a neutral team at a time and plays it against every AI style: args [matches per variant]. */
public final class Ablation {
    public static void main(String[] a) {
        int n = a.length > 0 ? Integer.parseInt(a[0]) : 300;
        TeamInstructions b = TeamInstructions.balanced();
        Map<String, TeamInstructions> v = new LinkedHashMap<>();
        v.put("neutral", b);
        v.put("short passing", b.inPossession(Passing.SHORT, 3, 3, false, false));
        v.put("direct passing", b.inPossession(Passing.DIRECT, 3, 3, false, false));
        v.put("tempo 4", b.inPossession(Passing.MIXED, 4, 3, false, false));
        v.put("tempo 2", b.inPossession(Passing.MIXED, 2, 3, false, false));
        v.put("width 4", b.inPossession(Passing.MIXED, 3, 4, false, false));
        v.put("play out", b.inPossession(Passing.MIXED, 3, 3, true, false));
        v.put("into space", b.inPossession(Passing.MIXED, 3, 3, false, true));
        v.put("counter-press", b.transition(OnLoss.COUNTER_PRESS, OnWin.BALANCED, Distribution.MIXED, false));
        v.put("counter", b.transition(OnLoss.BALANCED, OnWin.COUNTER, Distribution.MIXED, false));
        for (int p : new int[]{2, 4}) v.put("pressing " + p, def(b, Block.MID, DefensiveLine.STANDARD, p));
        v.put("high line", def(b, Block.MID, DefensiveLine.HIGH, 3));
        v.put("high block", def(b, Block.HIGH, DefensiveLine.STANDARD, 3));
        v.put("low block", def(b, Block.LOW, DefensiveLine.DEEP, 3));
        v.put("bold", b.withMentality(1));
        v.put("cautious", b.withMentality(-1));
        Philosophy[] ph = Philosophy.values();
        System.out.printf("%-15s%7s%7s%7s%7s%7s%7s%n", "variant", "xG", "xGA", "diff", "poss", "PPDA", "highT");
        v.forEach((name, ti) -> {
            double[] t = IntStream.range(0, n).parallel().mapToObj(k -> {
                var h = Styles.squad(73, 1000 + k * 100);
                var w = Styles.squad(73, 90000 + k * 100);
                Tactic th = Formations.tactic(k % 2 == 0 ? "4-3-3" : "4-2-3-1", ti), tw = ManagerBrain.baseTactic(ph[k % ph.length], w);
                var sh = SquadSelector.select(th, h);
                var sw = SquadSelector.select(tw, w);
                var s = MatchAnalysis.of(MatchSimulation.play(SquadSelector.sheet(1, "H", th, sh.starters(), sh.bench(), .85, true), SquadSelector.sheet(2, "A", tw, sw.starters(), sw.bench(), .85, true), MatchContext.league(k * 97L))).teams;
                return new double[]{s[0].xg(), s[1].xg(), s[0].possession(), 1 / Math.max(1, s[0].ppda()), s[0].highTurnovers()};
            }).reduce(new double[5], (x, y) -> { double[] z = new double[5]; for (int i = 0; i < 5; i++) z[i] = x[i] + y[i]; return z; });
            System.out.printf("%-15s%7.2f%7.2f%7.2f%7.1f%7.1f%7.1f%n", name, t[0] / n, t[1] / n, (t[0] - t[1]) / n, t[2] / n, n / t[3], t[4] / n);
        });
    }

    private static TeamInstructions def(TeamInstructions b, Block k, DefensiveLine l, int p) { return b.outOfPossession(k, l, p, 3, false, false, Trap.NONE, Marking.MIXED, LineBehaviour.HOLD); }
}
