package director.lab;

import director.analytics.*;
import director.match.*;
import director.world.squad.*;
import director.world.squad.ManagerBrain.Philosophy;

import java.util.*;
import java.util.stream.IntStream;

/** Team averages over all AI styles next to typical values from top-division football: args [matches] [ability gap]. */
public final class Realism {
    public static void main(String[] a) {
        int n = a.length > 0 ? Integer.parseInt(a[0]) : 400;
        double gap = a.length > 1 ? Double.parseDouble(a[1]) : 0;
        List<TeamStats[]> rs = play(n, gap);
        print(rs, n);
    }

    /** Matches between generated squads that use the tactics AI managers really choose. */
    static List<TeamStats[]> play(int n, double gap) {
        Philosophy[] ph = Philosophy.values();
        return IntStream.range(0, n).parallel().mapToObj(k -> {
            var h = Styles.squad(73 + gap / 2, 1000 + k * 100);
            var w = Styles.squad(73 - gap / 2, 900_000 + k * 100);
            var th = ManagerBrain.baseTactic(ph[k % ph.length], h);
            var tw = ManagerBrain.baseTactic(ph[k / ph.length % ph.length], w);
            var sh = SquadSelector.select(th, h);
            var sw = SquadSelector.select(tw, w);
            return MatchAnalysis.of(MatchSimulation.play(SquadSelector.sheet(1, "H", th, sh.starters(), sh.bench(), .85, true), SquadSelector.sheet(2, "A", tw, sw.starters(), sw.bench(), .85, true), MatchContext.league(k * 97L))).teams;
        }).toList();
    }

    private static void print(List<TeamStats[]> rs, int n) {
        Map<String, double[]> m = new LinkedHashMap<>();
        Map<String, String> real = new LinkedHashMap<>();
        for (int s = 0; s < 2; s++) for (TeamStats[] r : rs) {
            TeamStats x = r[s];
            Object[] v = {"goals", x.goals(), "1.4", "xG", x.xg(), "1.4", "set-piece xG", x.setPieceXg(), "0.35", "counter xG", x.counterXg(), "0.15", "shots", x.shots(), "12.5", "on target", x.shotsOnTarget(), "4.3", "passes", x.passes(), "450", "pass %", x.passAccuracy(), "81", "crosses", x.crosses(), "17", "tackles won", x.tackles(), "10-17", "interceptions", x.interceptions(), "8-10", "clearances", x.clearances(), "18-22", "dribbles tried", x.dribbles(), "17", "dribbles won", x.dribblesCompleted(), "8", "aerials won", x.aerialsWon(), "13", "fouls", x.fouls(), "11", "yellows", x.yellows(), "1.9", "offsides", x.offsides(), "1.8", "corners", x.corners(), "5", "1/PPDA x100", 100 / Math.max(1, x.ppda()), "8-9", "high turnovers", x.highTurnovers(), "7", "distance km", x.distanceKm(), "110", "sprint km", x.sprintKm(), "2-8 by definition", "end condition", x.endCondition(), "-"};
            for (int i = 0; i < v.length; i += 3) { m.computeIfAbsent((String) v[i], q -> new double[2])[s] += ((Number) v[i + 1]).doubleValue() / n; real.put((String) v[i], (String) v[i + 2]); }
        }
        System.out.printf("%-16s%9s%9s   %s%n", n + " matches", "home", "away", "typical");
        m.forEach((k, v) -> System.out.printf("%-16s%9.2f%9.2f   %s%n", k, v[0], v[1], real.get(k)));
        long hw = rs.stream().filter(r -> r[0].goals() > r[1].goals()).count(), d = rs.stream().filter(r -> r[0].goals() == r[1].goals()).count();
        System.out.printf("home wins %.1f%%  draws %.1f%%%n", 100.0 * hw / n, 100.0 * d / n);
    }
}
