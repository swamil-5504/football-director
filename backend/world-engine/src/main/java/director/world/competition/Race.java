package director.world.competition;

import java.util.*;

/**
 * What can still happen in a league. A place is only called certain when no combination of remaining results could
 * change it, including tie-breaks: clubs that could still finish level are treated as able to pass each other.
 */
public final class Race {
    private Race() {}

    public enum Verdict { CONFIRMED, LIKELY, POSSIBLE, ELIMINATED }

    public record Outlook(long club, int points, int remaining, int maximum, int bestPosition, int worstPosition) {}

    /** @param remaining fixtures still to play for each club */
    public static Map<Long, Outlook> outlook(CompetitionRules rules, List<Standing> table, Map<Long, Integer> remaining) {
        Map<Long, Outlook> out = new LinkedHashMap<>();
        boolean finished = remaining.values().stream().allMatch(r -> r == 0);
        for (Standing s : table) {
            int left = remaining.getOrDefault(s.club(), 0);
            int max = s.points() + left * rules.pointsForWin(), min = s.points() + left * rules.pointsForLoss();
            int certainlyAbove = 0, possiblyAbove = 0;
            for (Standing o : table) {
                if (o.club() == s.club()) continue;
                int oLeft = remaining.getOrDefault(o.club(), 0);
                int oMax = o.points() + oLeft * rules.pointsForWin(), oMin = o.points() + oLeft * rules.pointsForLoss();
                if (finished) { if (o.position() < s.position()) { certainlyAbove++; possiblyAbove++; } continue; }
                if (oMin > max) certainlyAbove++;
                if (oMax >= min) possiblyAbove++;
            }
            out.put(s.club(), new Outlook(s.club(), s.points(), left, max, certainlyAbove + 1, possiblyAbove + 1));
        }
        return out;
    }

    /** Whether a club will finish within a band of positions. "Likely" is a projection from current form, not a fact. */
    public static Verdict verdict(Outlook o, int position, int from, int to, int cushion) {
        if (o.bestPosition >= from && o.worstPosition <= to) return Verdict.CONFIRMED;
        if (o.worstPosition < from || o.bestPosition > to) return Verdict.ELIMINATED;
        boolean inside = position >= from && position <= to;
        return inside && cushion > o.remaining ? Verdict.LIKELY : Verdict.POSSIBLE;
    }

    /** Points that guarantee finishing in the top {@code places}, or -1 if it no longer depends on this club alone. */
    public static int pointsToGuarantee(CompetitionRules rules, List<Standing> table, Map<Long, Integer> remaining, long club, int places) {
        List<Integer> rivals = table.stream().filter(s -> s.club() != club).map(s -> s.points() + remaining.getOrDefault(s.club(), 0) * rules.pointsForWin()).sorted(Comparator.reverseOrder()).toList();
        Standing me = table.stream().filter(s -> s.club() == club).findFirst().orElseThrow();
        if (places > rivals.size()) return 0;
        int needed = Math.max(0, rivals.get(places - 1) + 1 - me.points());
        return needed > remaining.getOrDefault(club, 0) * rules.pointsForWin() ? -1 : needed;
    }
}
