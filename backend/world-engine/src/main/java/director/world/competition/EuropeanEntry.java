package director.world.competition;

import director.world.competition.Zone.Kind;

import java.util.*;

/**
 * Who plays in which European competition. Holders keep a place; the rest comes from the domestic seasons.
 * The game holds fewer countries than Europe, so places that would go to clubs from elsewhere pass to the next in line.
 */
public final class EuropeanEntry {
    private EuropeanEntry() {}

    /** Smallest field of each competition. */
    public static final Map<Kind, Integer> FIELD = Map.of(Kind.CHAMPIONS_LEAGUE, 22, Kind.EUROPA_LEAGUE, 12, Kind.CONFERENCE_LEAGUE, 8);
    private static final List<Kind> ORDER = List.of(Kind.CHAMPIONS_LEAGUE, Kind.EUROPA_LEAGUE, Kind.CONFERENCE_LEAGUE);

    /**
     * @param earned  clubs by the competition they qualified for, best first
     * @param holders last season's winner of each competition; Champions and Europa League winners enter the Champions League, Conference League winners the Europa League
     * @param next    clubs without a place, best first
     */
    public static Map<Kind, List<Long>> fields(Map<Kind, List<Long>> earned, Map<Kind, Long> holders, List<Long> next) {
        Map<Kind, List<Long>> out = new EnumMap<>(Kind.class);
        Set<Long> placed = new HashSet<>();
        for (int k = 0; k < ORDER.size(); k++) {
            Kind kind = ORDER.get(k);
            LinkedHashSet<Long> in = new LinkedHashSet<>();
            if (kind == Kind.CHAMPIONS_LEAGUE) { in.add(holders.get(Kind.CHAMPIONS_LEAGUE)); in.add(holders.get(Kind.EUROPA_LEAGUE)); }
            if (kind == Kind.EUROPA_LEAGUE) in.add(holders.get(Kind.CONFERENCE_LEAGUE));
            in.remove(null);
            in.addAll(earned.getOrDefault(kind, List.of()));
            in.removeAll(placed);
            List<Long> line = new ArrayList<>();
            for (int j = k + 1; j < ORDER.size(); j++) line.addAll(earned.getOrDefault(ORDER.get(j), List.of()));
            line.addAll(next);
            for (long c : line) {
                if (in.size() >= FIELD.get(kind) && in.size() % 2 == 0) break;
                if (!placed.contains(c)) in.add(c);
            }
            if (in.size() % 2 != 0 || in.size() < FIELD.get(kind)) throw new IllegalStateException("Not enough clubs for the " + kind);
            placed.addAll(in);
            out.put(kind, List.copyOf(in));
        }
        return out;
    }
}
