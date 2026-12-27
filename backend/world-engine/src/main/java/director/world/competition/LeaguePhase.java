package director.world.competition;

import java.util.*;

/** One table in which every club meets only some of the others, half of them at home. */
public final class LeaguePhase {
    private LeaguePhase() {}

    /**
     * A seeded draw. The clubs, strongest first, fill the pots from the top, and everyone meets equally many from each pot:
     * with two per pot one at home and one away, with one per pot the same over each two neighbouring pots.
     * Nobody meets a club of their own country, or more than two clubs of any other country.
     */
    public static List<FixtureGenerator.Pairing> draw(List<Long> strongestFirst, Map<Long, String> country, int matches, int pots, long seed) {
        int n = strongestFirst.size(), each = matches / pots, size = n / pots;
        if (n % pots != 0 || matches % pots != 0 || each > 2 || each == 1 && pots % 2 != 0) throw new IllegalArgumentException("These pots do not fit the league phase");
        List<String> names = strongestFirst.stream().map(country::get).distinct().toList();
        int[] pot = new int[n], from = new int[n];
        for (int i = 0; i < n; i++) { pot[i] = i / size; from[i] = names.indexOf(country.get(strongestFirst.get(i))); }
        var random = new Random(seed);
        // Where a seeded draw exists the first attempt nearly always finds it.
        for (int attempt = 0; attempt < 10 && possible(pot, from, pots, names.size(), size); attempt++) {
            int[][] rival = settle(n, matches, pots, each, pot, from, names.size(), random);
            if (rival == null) continue;
            boolean[][] home = sides(rival, pot, each);
            List<FixtureGenerator.Pairing> out = new ArrayList<>();
            for (int r = 0; r < matches; r++) for (int a = 0; a < n; a++) if (home[r][a]) out.add(new FixtureGenerator.Pairing(r + 1, strongestFirst.get(a), strongestFirst.get(rival[r][a])));
            return out;
        }
        return draw(strongestFirst, country, matches, seed); // No seeded draw keeps the countries apart, so that comes first.
    }

    /** The clubs of one country in a pot need opponents from abroad in every pot. Five of nine from one country cannot find them among the other four. */
    private static boolean possible(int[] pot, int[] from, int pots, int countries, int size) {
        int[][] in = new int[countries][pots];
        for (int i = 0; i < pot.length; i++) in[from[i]][pot[i]]++;
        for (int[] k : in) for (int p : k) for (int q : k) if (p > 0 && q > 0 && p + q > size) return false;
        return true;
    }

    /** Starts from random pairs in every round and exchanges opponents, at first also for the worse, until every condition holds. Null if it gets stuck. */
    private static int[][] settle(int n, int rounds, int pots, int each, int[] pot, int[] from, int countries, Random random) {
        int[][] rival = new int[rounds][n], met = new int[n][n], perPot = new int[n][pots], perCountry = new int[n][countries];
        for (int r = 0; r < rounds; r++) {
            List<Integer> order = new ArrayList<>();
            for (int i = 0; i < n; i++) order.add(i);
            Collections.shuffle(order, random);
            for (int i = 0; i < n; i += 2) {
                int a = order.get(i), b = order.get(i + 1);
                rival[r][a] = b; rival[r][b] = a;
                add(met, perPot, perCountry, pot, from, a, b, 1);
            }
        }
        int now = 0;
        for (int i = 0; i < n; i++) now += faults(i, met, perPot, perCountry, from, each);
        int steps = 400_000;
        for (int step = 0; step < steps && now > 0; step++) {
            int r = random.nextInt(rounds), a = random.nextInt(n), c = random.nextInt(n), b = rival[r][a], d = rival[r][c];
            if (a == c || b == c) continue;
            int before = 0, after = 0;
            for (int x : new int[]{a, b, c, d}) before += faults(x, met, perPot, perCountry, from, each);
            add(met, perPot, perCountry, pot, from, a, b, -1); add(met, perPot, perCountry, pot, from, c, d, -1);
            add(met, perPot, perCountry, pot, from, a, c, 1); add(met, perPot, perCountry, pot, from, b, d, 1);
            for (int x : new int[]{a, b, c, d}) after += faults(x, met, perPot, perCountry, from, each);
            double heat = 1.6 * (1 - step / (double) steps) + .12;
            if (after <= before || random.nextDouble() < Math.exp((before - after) / heat)) {
                rival[r][a] = c; rival[r][c] = a; rival[r][b] = d; rival[r][d] = b;
                now += after - before;
            } else {
                add(met, perPot, perCountry, pot, from, a, c, -1); add(met, perPot, perCountry, pot, from, b, d, -1);
                add(met, perPot, perCountry, pot, from, a, b, 1); add(met, perPot, perCountry, pot, from, c, d, 1);
            }
        }
        return now == 0 ? rival : null;
    }

    private static void add(int[][] met, int[][] perPot, int[][] perCountry, int[] pot, int[] from, int a, int b, int by) {
        met[a][b] += by; met[b][a] += by;
        perPot[a][pot[b]] += by; perPot[b][pot[a]] += by;
        perCountry[a][from[b]] += by; perCountry[b][from[a]] += by;
    }

    private static int faults(int x, int[][] met, int[][] perPot, int[][] perCountry, int[] from, int each) {
        int k = 0;
        for (int m : met[x]) if (m > 1) k += 2 * (m - 1);
        for (int p : perPot[x]) k += Math.abs(p - each);
        for (int c = 0; c < perCountry[x].length; c++) k += c == from[x] ? 3 * perCountry[x][c] : 2 * Math.max(0, perCountry[x][c] - 2);
        return k;
    }

    /** Every club has exactly two matches against each pot or pair of pots. Going in by one and out by the other closes loops, and gives one at home and one away. */
    private static boolean[][] sides(int[][] rival, int[] pot, int each) {
        int rounds = rival.length, n = pot.length;
        boolean[][] home = new boolean[rounds][n], done = new boolean[rounds][n];
        for (int r = 0; r < rounds; r++) for (int s = 0; s < n; s++) {
            int round = r, at = s;
            while (!done[round][at]) {
                int to = rival[round][at], group = pot[at] / (3 - each), next = -1;
                home[round][at] = true;
                done[round][at] = done[round][to] = true;
                for (int q = 0; q < rounds; q++) if (q != round && pot[rival[q][to]] / (3 - each) == group) next = q;
                at = to; round = next;
            }
        }
        return home;
    }

    /**
     * @param country where each club comes from; clubs of one country are kept apart as far as the numbers allow
     * @param matches rounds, and matches per club; even, so that everyone has as many home as away matches
     */
    public static List<FixtureGenerator.Pairing> draw(List<Long> clubs, Map<Long, String> country, int matches, long seed) {
        int n = clubs.size();
        if (n % 2 != 0 || matches % 2 != 0 || matches >= n) throw new IllegalArgumentException("A league phase needs an even number of clubs and matches, and fewer matches than clubs");
        var random = new Random(seed);
        List<int[]> rounds = new ArrayList<>(); // {round, a, b} as places in the draw
        for (int r = 0; r < matches; r++) for (int i = 0; i < n / 2; i++) rounds.add(new int[]{r + 1, i == 0 ? 0 : (r + i - 1) % (n - 1) + 1, (r + n - 2 - i) % (n - 1) + 1});
        boolean[][] meet = new boolean[n][n];
        for (int[] x : rounds) meet[x[1]][x[2]] = meet[x[2]][x[1]] = true;
        // Swap clubs between places for as long as that removes matches within one country.
        List<Long> best = null;
        int least = Integer.MAX_VALUE;
        for (int attempt = 0; attempt < 40 && least > 0; attempt++) {
            List<Long> place = new ArrayList<>(clubs);
            Collections.shuffle(place, random);
            int now = domestic(place, country, rounds);
            for (int step = 0; step < 3000 && now > 0; step++) {
                int a = random.nextInt(n), b = random.nextInt(n);
                Collections.swap(place, a, b);
                int after = domestic(place, country, rounds);
                if (after <= now) now = after; else Collections.swap(place, a, b);
            }
            if (now < least) { least = now; best = place; }
        }
        boolean[] atHome = orient(rounds, n);
        List<FixtureGenerator.Pairing> out = new ArrayList<>();
        for (int i = 0; i < rounds.size(); i++) {
            int[] x = rounds.get(i);
            long a = best.get(x[1]), b = best.get(x[2]);
            out.add(new FixtureGenerator.Pairing(x[0], atHome[i] ? a : b, atHome[i] ? b : a));
        }
        return out;
    }

    private static int domestic(List<Long> place, Map<Long, String> country, List<int[]> rounds) {
        int k = 0;
        for (int[] x : rounds) if (Objects.equals(country.get(place.get(x[1])), country.get(place.get(x[2])))) k++;
        return k;
    }

    /** Walks closed loops through the matches; going out of a club is a home match and coming in is an away match, so both are equal. */
    private static boolean[] orient(List<int[]> rounds, int n) {
        List<Deque<Integer>> open = new ArrayList<>();
        for (int i = 0; i < n; i++) open.add(new ArrayDeque<>());
        for (int i = 0; i < rounds.size(); i++) { open.get(rounds.get(i)[1]).add(i); open.get(rounds.get(i)[2]).add(i); }
        boolean[] firstAtHome = new boolean[rounds.size()], used = new boolean[rounds.size()];
        for (int start = 0; start < n; start++) for (int at = start; ; ) {
            Integer m;
            do m = open.get(at).poll(); while (m != null && used[m]);
            if (m == null) break;
            used[m] = true;
            firstAtHome[m] = rounds.get(m)[1] == at;
            at = rounds.get(m)[1] == at ? rounds.get(m)[2] : rounds.get(m)[1];
        }
        return firstAtHome;
    }
}
