package director.lab;

import director.analytics.*;
import director.domain.*;
import director.match.*;
import director.tactics.understanding.Execution;
import director.world.squad.*;
import director.world.squad.ManagerBrain.Philosophy;

import java.util.*;
import java.util.stream.IntStream;

/** What makes matches in the living world differ from matches between fresh, equal teams: one difference at a time. Args [matches per variant]. */
public final class WorldGap {
    record Variant(String name, double gap, double condition, double spread, double familiarity, double morale, double execution, boolean outside) {
        Variant(String name, double gap, double condition, double spread, double familiarity, double morale) { this(name, gap, condition, spread, familiarity, morale, 0, false); }
    }

    private static List<SquadPlayer> squad(Variant v, double ability, int base) {
        List<SquadPlayer> l = new ArrayList<>();
        var r = new Random(base);
        for (SquadPlayer p : Styles.squad(ability, base)) {
            Attributes a = v.spread == 0 ? p.attributes() : AttributeEstimator.estimate(ability + v.spread * r.nextGaussian(), p.positions().getFirst(), 26, 184, p.id() * 31);
            l.add(new SquadPlayer(p.id(), p.name(), p.shirt(), p.positions(), a, v.condition, v.morale, true));
        }
        return l;
    }

    private static TeamSheet run(Variant v, TeamSheet s) {
        if (v.execution == 0) return s;
        Map<Long, Execution> m = new HashMap<>();
        for (var l : List.of(s.starters(), s.bench())) for (var p : l) m.put(p.id(), new Execution(v.execution, v.execution, v.execution, v.execution, v.execution));
        return s.withExecution(m);
    }

    public static void main(String[] x) {
        int n = x.length > 0 ? Integer.parseInt(x[0]) : 200;
        var ph = Philosophy.values();
        System.out.println("variant                 goals     xG  shots poss-gap  endCond");
        for (Variant v : List.of(new Variant("fresh and equal", 0, .97, 0, .85, .7), new Variant("condition .85", 0, .85, 0, .85, .7), new Variant("condition .70", 0, .70, 0, .85, .7), new Variant("gap 3", 3, .97, 0, .85, .7), new Variant("gap 6", 6, .97, 0, .85, .7),
                new Variant("players vary by 4", 0, .97, 4, .85, .7), new Variant("familiarity .60", 0, .97, 0, .60, .7), new Variant("familiarity 1", 0, .97, 0, 1, .7), new Variant("morale .9", 0, .97, 0, .85, .9),
                new Variant("execution .8", 0, .97, 0, .85, .7, .8, false), new Variant("execution .7", 0, .97, 0, .85, .7, .7, false), new Variant("execution .6", 0, .97, 0, .85, .7, .6, false), new Variant("winter afternoon", 0, .97, 0, .85, .7, 0, true))) {
            var rs = IntStream.range(0, n).parallel().mapToObj(k -> {
                double up = k % 2 == 0 ? v.gap / 2 : -v.gap / 2;
                var h = squad(v, 73 + up, 1000 + k * 100);
                var w = squad(v, 73 - up, 900000 + k * 100);
                Tactic th = ManagerBrain.baseTactic(ph[k % 6], h), tw = ManagerBrain.baseTactic(ph[k / 6 % 6], w);
                var sh = SquadSelector.select(th, h);
                var sw = SquadSelector.select(tw, w);
                return MatchAnalysis.of(MatchSimulation.play(run(v, SquadSelector.sheet(1, "H", th, sh.starters(), sh.bench(), v.familiarity, true)), run(v, SquadSelector.sheet(2, "A", tw, sw.starters(), sw.bench(), v.familiarity, true)), v.outside ? MatchContext.league(k * 97L + 5).with(null, Environment.mild().onDate(51, 30, k)) : MatchContext.league(k * 97L + 5)));
            }).toList();
            double g = 0, xg = 0, s = 0, p = 0, c = 0;
            for (var r : rs) for (int i = 0; i < 2; i++) { TeamStats t = r.teams[i]; g += t.goals(); xg += t.xg(); s += t.shots(); p += Math.abs(t.possession() - 50); c += t.endCondition() / 2; }
            System.out.printf("%-22s %6.2f %6.2f %6.1f %7.1f %8.2f%n", v.name, g / n, xg / n, s / n, p / n / 2, c / n);
        }
    }
}
