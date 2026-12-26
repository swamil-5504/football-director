package director.domain;

import static director.domain.Duty.*;
import static director.domain.Role.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Starting templates for the supported formations. */
public final class Formations {
    private Formations() {}

    private static final Map<String, List<TacticSlot>> ALL = new LinkedHashMap<>();

    private static TacticSlot s(double x, double y, Role r, Duty d) { return new TacticSlot(x, y, r, d); }

    private static final TacticSlot KEEPER = s(5, 34, GOALKEEPER, DEFEND);

    private static List<TacticSlot> back4(TacticSlot... rest) {
        return join(List.of(KEEPER, s(25, 8, FULL_BACK, SUPPORT), s(21, 25, CENTRE_BACK, DEFEND), s(21, 43, CENTRE_BACK, DEFEND), s(25, 60, FULL_BACK, SUPPORT)), rest);
    }

    private static List<TacticSlot> back3(TacticSlot... rest) {
        return join(List.of(KEEPER, s(22, 18, CENTRE_BACK, DEFEND), s(20, 34, CENTRE_BACK, DEFEND), s(22, 50, CENTRE_BACK, DEFEND)), rest);
    }

    private static List<TacticSlot> join(List<TacticSlot> a, TacticSlot... b) {
        var l = new ArrayList<>(a);
        l.addAll(List.of(b));
        return List.copyOf(l);
    }

    static {
        ALL.put("4-3-3", back4(s(36, 34, DEFENSIVE_MIDFIELDER, DEFEND), s(48, 22, CENTRAL_MIDFIELDER, SUPPORT), s(48, 46, BOX_TO_BOX, SUPPORT),
                s(67, 9, INVERTED_WINGER, SUPPORT), s(78, 34, ADVANCED_FORWARD, ATTACK), s(67, 59, INVERTED_WINGER, ATTACK)));
        ALL.put("4-2-3-1", back4(s(38, 25, DEEP_LYING_PLAYMAKER, SUPPORT), s(38, 43, BALL_WINNER, DEFEND),
                s(65, 9, INVERTED_WINGER, SUPPORT), s(62, 34, ATTACKING_MIDFIELDER, ATTACK), s(65, 59, WINGER, ATTACK), s(78, 34, ADVANCED_FORWARD, ATTACK)));
        ALL.put("4-4-2", back4(s(50, 9, WINGER, SUPPORT), s(46, 26, CENTRAL_MIDFIELDER, SUPPORT), s(46, 42, BALL_WINNER, DEFEND), s(50, 59, WINGER, SUPPORT),
                s(76, 27, DEEP_LYING_FORWARD, SUPPORT), s(78, 41, ADVANCED_FORWARD, ATTACK)));
        ALL.put("4-1-4-1", back4(s(36, 34, ANCHOR, DEFEND), s(52, 9, WINGER, SUPPORT), s(49, 25, CENTRAL_MIDFIELDER, SUPPORT), s(49, 43, MEZZALA, SUPPORT),
                s(52, 59, WINGER, SUPPORT), s(77, 34, COMPLETE_FORWARD, SUPPORT)));
        ALL.put("4-3-1-2", back4(s(37, 34, DEFENSIVE_MIDFIELDER, DEFEND), s(46, 19, MEZZALA, SUPPORT), s(46, 49, BOX_TO_BOX, SUPPORT),
                s(62, 34, ADVANCED_PLAYMAKER, SUPPORT), s(77, 26, PRESSING_FORWARD, SUPPORT), s(78, 42, ADVANCED_FORWARD, ATTACK)));
        ALL.put("4-2-2-2", back4(s(38, 26, BALL_WINNER, DEFEND), s(38, 42, SEGUNDO_VOLANTE, SUPPORT), s(62, 16, ADVANCED_PLAYMAKER, SUPPORT), s(62, 52, SHADOW_STRIKER, ATTACK),
                s(77, 26, PRESSING_FORWARD, SUPPORT), s(78, 42, ADVANCED_FORWARD, ATTACK)));
        ALL.put("3-4-3", back3(s(46, 8, WING_BACK, SUPPORT), s(45, 26, CENTRAL_MIDFIELDER, SUPPORT), s(45, 42, BALL_WINNER, SUPPORT), s(46, 60, WING_BACK, SUPPORT),
                s(70, 13, INSIDE_FORWARD, ATTACK), s(78, 34, COMPLETE_FORWARD, SUPPORT), s(70, 55, INSIDE_FORWARD, SUPPORT)));
        ALL.put("3-5-2", back3(s(46, 8, WING_BACK, ATTACK), s(36, 34, ANCHOR, DEFEND), s(48, 23, MEZZALA, SUPPORT), s(48, 45, BOX_TO_BOX, SUPPORT), s(46, 60, WING_BACK, ATTACK),
                s(76, 27, DEEP_LYING_FORWARD, SUPPORT), s(78, 41, ADVANCED_FORWARD, ATTACK)));
        ALL.put("3-4-2-1", back3(s(46, 8, WING_BACK, SUPPORT), s(42, 26, DEEP_LYING_PLAYMAKER, SUPPORT), s(42, 42, BALL_WINNER, DEFEND), s(46, 60, WING_BACK, SUPPORT),
                s(65, 24, ADVANCED_PLAYMAKER, SUPPORT), s(65, 44, SHADOW_STRIKER, ATTACK), s(78, 34, ADVANCED_FORWARD, ATTACK)));
        ALL.put("5-3-2", back3(s(29, 7, WING_BACK, ATTACK), s(29, 61, WING_BACK, SUPPORT), s(40, 34, DEFENSIVE_MIDFIELDER, DEFEND), s(48, 21, BOX_TO_BOX, SUPPORT), s(48, 47, CENTRAL_MIDFIELDER, SUPPORT),
                s(75, 27, TARGET_FORWARD, SUPPORT), s(78, 41, ADVANCED_FORWARD, ATTACK)));
        ALL.put("5-2-3", back3(s(28, 7, WING_BACK, SUPPORT), s(28, 61, WING_BACK, SUPPORT), s(44, 26, CENTRAL_MIDFIELDER, SUPPORT), s(44, 42, BALL_WINNER, DEFEND),
                s(69, 14, INSIDE_FORWARD, ATTACK), s(78, 34, TARGET_FORWARD, SUPPORT), s(69, 54, INSIDE_FORWARD, ATTACK)));
    }

    public static List<String> names() { return List.copyOf(ALL.keySet()); }

    public static List<TacticSlot> slots(String name) {
        var s = ALL.get(name);
        if (s == null) throw new IllegalArgumentException("Unknown formation: " + name);
        return s;
    }

    public static Tactic tactic(String formation, TeamInstructions ti) { return new Tactic(formation, formation, slots(formation), ti); }
}
