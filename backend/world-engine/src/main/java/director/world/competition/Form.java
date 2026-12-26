package director.world.competition;

import java.util.List;

/** Recent form of one club, from results listed oldest to newest. */
public record Form(List<Character> lastFive, int pointsLastFive, int pointsLastTen, double winPercent, double drawPercent, double lossPercent, int winningStreak, int unbeatenStreak, int losingStreak) {
    public static Form of(CompetitionRules rules, List<Character> all) {
        int n = Math.max(1, all.size());
        return new Form(List.copyOf(tail(all, 5)), points(rules, tail(all, 5)), points(rules, tail(all, 10)),
                100.0 * count(all, 'W') / n, 100.0 * count(all, 'D') / n, 100.0 * count(all, 'L') / n, streak(all, "W"), streak(all, "WD"), streak(all, "L"));
    }

    private static List<Character> tail(List<Character> l, int n) { return l.subList(Math.max(0, l.size() - n), l.size()); }

    private static long count(List<Character> l, char c) { return l.stream().filter(x -> x == c).count(); }

    private static int points(CompetitionRules r, List<Character> l) {
        return l.stream().mapToInt(c -> c == 'W' ? r.pointsForWin() : c == 'D' ? r.pointsForDraw() : r.pointsForLoss()).sum();
    }

    private static int streak(List<Character> l, String of) {
        int n = 0;
        for (int i = l.size() - 1; i >= 0 && of.indexOf(l.get(i)) >= 0; i--) n++;
        return n;
    }
}
