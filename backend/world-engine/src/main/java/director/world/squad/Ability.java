package director.world.squad;

import static director.domain.Attr.*;

import director.domain.*;

import java.util.*;

/** Overall ability in a position: a weighted average of the attributes that position relies on. */
public final class Ability {
    private Ability() {}

    private static final Map<Position, Map<Attr, Double>> WEIGHTS = new EnumMap<>(Position.class);

    private static void w(List<Position> ps, Object... kv) {
        Map<Attr, Double> m = new EnumMap<>(Attr.class);
        for (int i = 0; i < kv.length; i += 2) m.put((Attr) kv[i], ((Number) kv[i + 1]).doubleValue());
        for (Position p : ps) WEIGHTS.put(p, m);
    }

    static {
        w(List.of(Position.GK), REFLEXES, 5, HANDLING, 4, GK_POSITIONING, 5, ONE_ON_ONES, 4, AERIAL_REACH, 3, DISTRIBUTION, 2, COMMUNICATION, 2, COMMAND_OF_AREA, 3, DECISIONS, 1, CONCENTRATION, 2);
        w(List.of(Position.CB), TACKLING, 5, MARKING, 5, POSITIONING, 5, HEADING, 4, STRENGTH, 3, JUMPING, 3, ANTICIPATION, 4, CONCENTRATION, 3, DEFENSIVE_AWARENESS, 5, PASSING, 2, COMPOSURE, 2, SPRINT_SPEED, 2, DECISIONS, 2);
        w(List.of(Position.RB, Position.LB, Position.RWB, Position.LWB), TACKLING, 4, MARKING, 3, POSITIONING, 3, CROSSING, 3, SPRINT_SPEED, 3, ACCELERATION, 3, STAMINA, 4, ANTICIPATION, 3, PASSING, 3, DEFENSIVE_AWARENESS, 4, WORK_RATE, 3, FIRST_TOUCH, 2, DECISIONS, 2, DRIBBLING, 2);
        w(List.of(Position.DM), TACKLING, 5, POSITIONING, 4, PASSING, 5, DECISIONS, 4, ANTICIPATION, 4, STAMINA, 3, STRENGTH, 2, WORK_RATE, 3, FIRST_TOUCH, 3, DEFENSIVE_AWARENESS, 4, COMPOSURE, 2, TEAMWORK, 2);
        w(List.of(Position.CM), PASSING, 6, VISION, 4, DECISIONS, 5, FIRST_TOUCH, 4, TECHNIQUE, 4, STAMINA, 4, WORK_RATE, 3, TACKLING, 3, ANTICIPATION, 3, COMPOSURE, 2, TEAMWORK, 2, LONG_SHOTS, 1);
        w(List.of(Position.AM), PASSING, 5, VISION, 6, TECHNIQUE, 5, FIRST_TOUCH, 5, DRIBBLING, 4, DECISIONS, 4, OFF_THE_BALL, 4, LONG_SHOTS, 2, FINISHING, 3, COMPOSURE, 3, AGILITY, 2);
        w(List.of(Position.RM, Position.LM, Position.RW, Position.LW), DRIBBLING, 6, CROSSING, 3, SPRINT_SPEED, 4, ACCELERATION, 5, TECHNIQUE, 4, FIRST_TOUCH, 4, OFF_THE_BALL, 4, AGILITY, 3, FINISHING, 3, PASSING, 3, VISION, 2, DECISIONS, 2);
        w(List.of(Position.ST), FINISHING, 7, OFF_THE_BALL, 5, COMPOSURE, 5, FIRST_TOUCH, 4, ANTICIPATION, 3, ACCELERATION, 3, SPRINT_SPEED, 3, HEADING, 3, STRENGTH, 2, TECHNIQUE, 3, DRIBBLING, 2, DECISIONS, 2);
    }

    public static double in(Attributes a, Position p) {
        double s = 0, n = 0;
        for (var e : WEIGHTS.get(p).entrySet()) { s += a.get(e.getKey()) * e.getValue(); n += e.getValue(); }
        return s / n;
    }

    private static final Map<Position, List<Attr>> KEYS = new EnumMap<>(Position.class);
    static { WEIGHTS.forEach((p, w) -> KEYS.put(p, w.entrySet().stream().sorted((x, y) -> Double.compare(y.getValue(), x.getValue())).map(Map.Entry::getKey).toList())); }

    /** The attributes that matter for a position, most important first. */
    public static List<Attr> keyAttributes(Position p) { return KEYS.get(p); }

    /** Best familiarity among a player's listed positions. */
    public static double familiarity(Collection<Position> natural, Position asked) { return natural.stream().mapToDouble(p -> p.familiarityWith(asked)).max().orElse(.45); }
}
