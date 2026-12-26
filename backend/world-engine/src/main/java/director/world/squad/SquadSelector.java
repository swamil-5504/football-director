package director.world.squad;

import director.domain.*;
import director.match.MatchPlayer;
import director.match.TeamSheet;

import java.util.*;

/** Picks the best line-up for a tactic by solving the slot assignment, then a balanced bench. */
public final class SquadSelector {
    private SquadSelector() {}

    public static final int BENCH = 9;

    public record Selection(List<SquadPlayer> starters, List<SquadPlayer> bench) {}

    public static Selection select(Tactic tactic, List<SquadPlayer> squad) {
        List<SquadPlayer> pool = new ArrayList<>(squad.stream().filter(SquadPlayer::available).toList());
        // An injury crisis: field whoever is left rather than forfeit.
        if (pool.size() < 11) squad.stream().filter(p -> !p.available()).sorted(Comparator.comparingDouble(p -> -p.condition())).limit(11 - pool.size()).forEach(pool::add);
        if (pool.size() < 11) throw new IllegalStateException("A club needs at least 11 players, has " + squad.size());
        int n = 11, m = pool.size();
        double[][] cost = new double[n][m];
        for (int i = 0; i < n; i++) {
            Position pos = tactic.slots().get(i).position();
            for (int j = 0; j < m; j++) cost[i][j] = 100 - pool.get(j).ratingIn(pos);
        }
        int[] pick = assign(cost);
        List<SquadPlayer> xi = new ArrayList<>();
        for (int i = 0; i < n; i++) xi.add(pool.get(pick[i]));
        return new Selection(xi, bench(pool, xi));
    }

    public static List<SquadPlayer> bench(List<SquadPlayer> pool, List<SquadPlayer> starters) {
        List<SquadPlayer> rest = new ArrayList<>(pool.stream().filter(p -> p.available() && !starters.contains(p)).toList()), bench = new ArrayList<>();
        for (Position p : List.of(Position.GK, Position.CB, Position.LB, Position.DM, Position.CM, Position.AM, Position.LW, Position.ST)) {
            rest.stream().filter(x -> (x.mainPosition() == Position.GK) == (p == Position.GK)).max(Comparator.comparingDouble(x -> x.ratingIn(p))).ifPresent(x -> { rest.remove(x); bench.add(x); });
        }
        rest.stream().filter(x -> x.mainPosition() != Position.GK).max(Comparator.comparingDouble(x -> x.ratingIn(x.mainPosition()))).ifPresent(bench::add);
        return bench.size() > BENCH ? bench.subList(0, BENCH) : bench;
    }

    public static TeamSheet sheet(long clubId, String name, Tactic tactic, List<SquadPlayer> starters, List<SquadPlayer> bench, double familiarity, boolean managed) {
        List<MatchPlayer> xi = new ArrayList<>();
        for (int i = 0; i < 11; i++) xi.add(toMatch(starters.get(i), starters.get(i).positionFor(tactic.slots().get(i).position())));
        return new TeamSheet(clubId, name, tactic, xi, bench.stream().map(p -> toMatch(p, p.mainPosition())).toList(), familiarity, managed);
    }

    private static MatchPlayer toMatch(SquadPlayer p, Position pos) { return new MatchPlayer(p.id(), p.name(), p.shirt(), pos, p.attributes(), p.condition(), p.morale()); }

    /** Hungarian algorithm for rows <= columns: the column chosen for each row at least total cost. */
    static int[] assign(double[][] a) {
        int n = a.length, m = a[0].length;
        double[] u = new double[n + 1], v = new double[m + 1];
        int[] p = new int[m + 1], way = new int[m + 1];
        for (int i = 1; i <= n; i++) {
            p[0] = i;
            int j0 = 0;
            double[] min = new double[m + 1];
            Arrays.fill(min, Double.MAX_VALUE);
            boolean[] used = new boolean[m + 1];
            do {
                used[j0] = true;
                int i0 = p[j0], j1 = 0;
                double delta = Double.MAX_VALUE;
                for (int j = 1; j <= m; j++) if (!used[j]) {
                    double cur = a[i0 - 1][j - 1] - u[i0] - v[j];
                    if (cur < min[j]) { min[j] = cur; way[j] = j0; }
                    if (min[j] < delta) { delta = min[j]; j1 = j; }
                }
                for (int j = 0; j <= m; j++) if (used[j]) { u[p[j]] += delta; v[j] -= delta; } else min[j] -= delta;
                j0 = j1;
            } while (p[j0] != 0);
            do { int j1 = way[j0]; p[j0] = p[j1]; j0 = j1; } while (j0 != 0);
        }
        int[] ans = new int[n];
        for (int j = 1; j <= m; j++) if (p[j] > 0) ans[p[j] - 1] = j - 1;
        return ans;
    }
}
