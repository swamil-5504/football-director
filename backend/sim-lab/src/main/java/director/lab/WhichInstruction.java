package director.lab;

import director.analytics.*;
import director.domain.*;
import director.domain.TeamInstructions.*;
import director.match.*;
import director.world.squad.*;
import director.world.squad.ManagerBrain.Philosophy;

import java.util.*;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;

/** Removes one instruction at a time from an AI style and plays it against a balanced side. Args [matches] [style]. */
public final class WhichInstruction {
    public static void main(String[] a) {
        int n = Integer.parseInt(a[0]);
        TeamInstructions b = TeamInstructions.balanced(), s = ManagerBrain.instructions(Philosophy.valueOf(a.length > 1 ? a[1] : "GEGENPRESS"));
        Map<String, UnaryOperator<TeamInstructions>> v = new LinkedHashMap<>();
        v.put("as it is", t -> t);
        v.put("all balanced", t -> b);
        for (int m = -2; m <= 2; m++) { int k = m; v.put("balanced, mentality " + m, t -> b.withMentality(k)); }
        v.put("tempo 3", t -> t.inPossession(t.passing(), 3, t.width(), t.playOutFromBack(), t.passIntoSpace()));
        v.put("mixed passing", t -> t.inPossession(Passing.MIXED, t.tempo(), t.width(), t.playOutFromBack(), t.passIntoSpace()));
        v.put("not into space", t -> t.inPossession(t.passing(), t.tempo(), t.width(), t.playOutFromBack(), false));
        v.put("no early crosses", t -> t.finalThird(t.workBallIntoBox(), false, t.overlap(), t.underlap(), t.focus()));
        v.put("loss balanced", t -> t.transition(OnLoss.BALANCED, t.onWin(), t.distribution(), t.distributeQuickly()));
        v.put("win balanced", t -> t.transition(t.onLoss(), OnWin.BALANCED, t.distribution(), t.distributeQuickly()));
        v.put("no quick distribution", t -> t.transition(t.onLoss(), t.onWin(), Distribution.MIXED, false));
        v.put("mid block", t -> out(t, Block.MID, t.line(), t.pressing(), t.triggerPress(), t.trap()));
        v.put("standard line", t -> out(t, t.block(), DefensiveLine.STANDARD, t.pressing(), t.triggerPress(), t.trap()));
        v.put("pressing 3", t -> out(t, t.block(), t.line(), 3, t.triggerPress(), t.trap()));
        v.put("no trigger or trap", t -> out(t, t.block(), t.line(), t.pressing(), false, Trap.NONE));
        System.out.println("variant                  xG for  against  shots  own goals xG: open  counter  setp   poss  highT");
        v.forEach((name, f) -> {
            var rs = IntStream.range(0, n).parallel().mapToObj(k -> {
                var h = Styles.squad(73, 1000 + k * 100);
                var w = Styles.squad(73, 900000 + k * 100);
                String[] shapes = {"4-2-3-1", "4-3-3", "4-4-2"};
                Tactic th = Formations.tactic(shapes[k % 3], f.apply(s)), tw = Formations.tactic(shapes[k / 3 % 3], b);
                var sh = SquadSelector.select(th, h);
                var sw = SquadSelector.select(tw, w);
                return MatchAnalysis.of(MatchSimulation.play(SquadSelector.sheet(1, "H", th, sh.starters(), sh.bench(), .85, false), SquadSelector.sheet(2, "A", tw, sw.starters(), sw.bench(), .85, false), MatchContext.league(k * 97L + 5)));
            }).toList();
            double[] q = new double[8];
            for (var r : rs) { TeamStats t = r.teams[0]; double[] x = {t.xg(), r.teams[1].xg(), t.shots(), t.xg() - t.counterXg() - t.setPieceXg(), t.counterXg(), t.setPieceXg(), t.possession(), t.highTurnovers()}; for (int i = 0; i < 8; i++) q[i] += x[i] / n; }
            System.out.printf("%-22s %8.2f %8.2f %6.1f %18.2f %8.2f %5.2f %6.0f %6.1f%n", name, q[0], q[1], q[2], q[3], q[4], q[5], q[6], q[7]);
        });
    }

    private static TeamInstructions out(TeamInstructions t, Block b, DefensiveLine l, int press, boolean trigger, Trap trap) { return t.outOfPossession(b, l, press, t.defensiveWidth(), trigger, false, trap, t.marking(), t.lineBehaviour()); }
}
