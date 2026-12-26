package director.world.competition;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/** Round-robin schedules by the circle method, with home and away games alternated as evenly as possible. */
public final class FixtureGenerator {
    private FixtureGenerator() {}

    public record Pairing(int round, long home, long away) {}

    /**
     * @param meetings how often each pair meets: 1 for a single and 2 for a double round robin
     * @return for N clubs, meetings x N x (N-1) / 2 pairings
     */
    public static List<Pairing> roundRobin(List<Long> clubs, int meetings, long seed) {
        if (new HashSet<>(clubs).size() != clubs.size()) throw new IllegalArgumentException("A club is listed twice");
        if (clubs.size() < 2) throw new IllegalArgumentException("At least two clubs are needed");
        List<Long> ring = new ArrayList<>(clubs);
        Collections.shuffle(ring, new Random(seed));
        if (ring.size() % 2 == 1) ring.add(null); // the club drawn against nobody has a free week
        int n = ring.size(), rounds = n - 1;
        List<Pairing> first = new ArrayList<>();
        for (int r = 0; r < rounds; r++) for (int i = 0; i < n / 2; i++) {
            Long a = ring.get(i == 0 ? 0 : (r + i - 1) % (n - 1) + 1), b = ring.get((r + n - 1 - i - 1) % (n - 1) + 1);
            if (a == null || b == null) continue;
            boolean flip = i == 0 ? r % 2 == 1 : i % 2 == 1;
            first.add(new Pairing(r + 1, flip ? b : a, flip ? a : b));
        }
        List<Pairing> all = new ArrayList<>();
        for (int m = 0; m < meetings; m++) for (Pairing p : first)
            all.add(m % 2 == 0 ? new Pairing(p.round + m * rounds, p.home, p.away) : new Pairing(p.round + m * rounds, p.away, p.home));
        return all;
    }

    /** Saturdays for each round, using midweeks only when the season would otherwise overrun, with a winter break. */
    public static List<LocalDate> calendar(LocalDate from, LocalDate until, int rounds) {
        LocalDate day = from.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY));
        List<LocalDate> weekends = new ArrayList<>();
        for (LocalDate d = day; !d.isAfter(until); d = d.plusWeeks(1)) weekends.add(d);
        weekends.removeIf(d -> d.getMonthValue() == 1 && d.getDayOfMonth() < 10 && rounds < 36);
        List<LocalDate> dates = new ArrayList<>(weekends);
        for (int i = 3; dates.size() < rounds; i += 3) {
            if (i >= weekends.size()) throw new IllegalArgumentException("No room for " + rounds + " rounds");
            dates.add(weekends.get(i).plusDays(4)); // Wednesday
        }
        Collections.sort(dates);
        if (dates.size() > rounds) { // spread the spare weekends out as breaks
            List<LocalDate> kept = new ArrayList<>();
            for (int i = 0; i < rounds; i++) kept.add(dates.get((int) ((long) i * (dates.size() - 1) / Math.max(1, rounds - 1))));
            return kept;
        }
        return dates;
    }
}
