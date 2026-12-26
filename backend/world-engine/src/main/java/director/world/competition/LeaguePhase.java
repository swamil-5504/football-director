package director.world.competition;

import java.util.*;

/** One table in which every club meets only some of the others, half of them at home. */
public final class LeaguePhase {
    private LeaguePhase() {}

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
