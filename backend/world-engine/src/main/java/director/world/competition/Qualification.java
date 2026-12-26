package director.world.competition;

import java.util.*;

/**
 * European places from final positions and the domestic cup. Simplified model: a cup winner who already has an equal
 * or better place passes the cup's place down the table, and league places below shift accordingly.
 */
public final class Qualification {
    private Qualification() {}

    public record Place(long club, Zone.Kind competition, String route) {}

    private static final List<Zone.Kind> EUROPE = List.of(Zone.Kind.CHAMPIONS_LEAGUE, Zone.Kind.EUROPA_LEAGUE, Zone.Kind.CONFERENCE_LEAGUE);

    public static List<Place> resolve(CompetitionRules rules, List<Long> table, Long cupWinner, Zone.Kind cupPlace) {
        // Slots in order of prestige, with the cup's own slot last within its competition.
        LinkedHashMap<Long, Place> out = new LinkedHashMap<>();
        Set<Long> taken = new HashSet<>();
        int cupRank = cupPlace == null ? 99 : EUROPE.indexOf(cupPlace);
        int next = 0;
        for (Zone.Kind k : EUROPE) {
            int slots = rules.zone(k).map(Zone::size).orElse(0);
            for (int i = 0; i < slots && next < table.size(); next++) {
                long c = table.get(next);
                if (!taken.add(c)) continue;
                out.put(c, new Place(c, k, "League position " + (next + 1)));
                i++;
            }
            if (EUROPE.indexOf(k) == cupRank && cupWinner != null) {
                if (taken.add(cupWinner)) out.put(cupWinner, new Place(cupWinner, k, "Domestic cup winner"));
                else {
                    while (next < table.size() && taken.contains(table.get(next))) next++;
                    if (next < table.size()) { long c = table.get(next++); taken.add(c); out.put(c, new Place(c, k, "League position " + next + " (cup winner already qualified)")); }
                }
            }
        }
        return List.copyOf(out.values());
    }
}
