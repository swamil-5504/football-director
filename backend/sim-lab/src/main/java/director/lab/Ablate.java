package director.lab;

import director.analytics.*;
import director.domain.*;
import director.domain.TeamInstructions.*;
import director.match.*;
import director.world.squad.*;
import director.world.squad.ManagerBrain.Philosophy;

import java.util.*;
import java.util.stream.IntStream;

/** Starts from full pressing on both sides and removes one instruction at a time: args [matches]. */
public final class Ablate {
    public static void main(String[] a) {
        int n = a.length > 0 ? Integer.parseInt(a[0]) : 40;
        TeamInstructions g = ManagerBrain.instructions(Philosophy.GEGENPRESS);
        Map<String, TeamInstructions> v = new LinkedHashMap<>();
        v.put("full press", g);
        v.put("standard line", g.outOfPossession(g.block(), DefensiveLine.STANDARD, 4, 3, true, false, g.trap(), g.marking(), g.lineBehaviour()));
        v.put("mid block", g.outOfPossession(Block.MID, g.line(), 4, 3, true, false, g.trap(), g.marking(), g.lineBehaviour()));
        v.put("pressing 3", g.outOfPossession(g.block(), g.line(), 3, 3, true, false, g.trap(), g.marking(), g.lineBehaviour()));
        v.put("no trigger or trap", g.outOfPossession(g.block(), g.line(), 4, 3, false, false, Trap.NONE, g.marking(), g.lineBehaviour()));
        v.put("no counter-press", g.transition(OnLoss.BALANCED, g.onWin(), g.distribution(), true));
        v.put("no counter", g.transition(g.onLoss(), OnWin.BALANCED, g.distribution(), false));
        v.put("tempo 3, no space", g.inPossession(Passing.MIXED, 3, 3, false, false));
        TeamInstructions b = TeamInstructions.balanced();
        v.put("balanced", b);
        v.put("+ high block", b.outOfPossession(Block.HIGH, b.line(), 3, 3, false, false, Trap.NONE, b.marking(), b.lineBehaviour()));
        v.put("+ high line", b.outOfPossession(b.block(), DefensiveLine.HIGH, 3, 3, false, false, Trap.NONE, b.marking(), b.lineBehaviour()));
        v.put("+ pressing 4", b.outOfPossession(b.block(), b.line(), 4, 3, false, false, Trap.NONE, b.marking(), b.lineBehaviour()));
        v.put("+ trigger", b.outOfPossession(b.block(), b.line(), 3, 3, true, false, Trap.NONE, b.marking(), b.lineBehaviour()));
        v.put("+ counter-press", b.transition(OnLoss.COUNTER_PRESS, b.onWin(), b.distribution(), false));
        v.put("+ counter", b.transition(b.onLoss(), OnWin.COUNTER, b.distribution(), false));
        v.put("+ tempo 4", b.inPossession(Passing.MIXED, 4, 3, false, false));
        v.put("+ into space", b.inPossession(Passing.MIXED, 3, 3, false, true));
        System.out.printf("%-22s%7s%7s%7s%8s%7s%7s%7s%7s%n", "both sides, 4-2-3-1", "xG", "shots", "xG/sh", "highT", "PPDA", "pass%", "entries", "box");
        v.forEach((name, ti) -> {
            double[] t = new double[8];
            IntStream.range(0, n).parallel().mapToObj(k -> {
                var h = Styles.squad(72, 1000 + k * 100);
                var w = Styles.squad(72, 90000 + k * 100);
                Tactic x = Formations.tactic("4-2-3-1", ti);
                var sh = SquadSelector.select(x, h);
                var sw = SquadSelector.select(x, w);
                return MatchAnalysis.of(MatchSimulation.play(SquadSelector.sheet(1, "H", x, sh.starters(), sh.bench(), .85, true), SquadSelector.sheet(2, "A", x, sw.starters(), sw.bench(), .85, true), MatchContext.league(k * 97L)));
            }).toList().forEach(r -> { for (TeamStats s : r.teams) { double[] q = {s.xg(), s.shots(), s.xgPerShot(), s.highTurnovers(), s.ppda(), s.passAccuracy(), s.finalThirdEntries(), s.boxEntries()}; for (int i = 0; i < 8; i++) t[i] += q[i] / (2 * n); } });
            System.out.printf("%-22s%7.2f%7.1f%7.3f%8.1f%7.1f%7.1f%7.1f%7.1f%n", name, t[0], t[1], t[2], t[3], t[4], t[5], t[6], t[7]);
        });
    }
}
