package director.domain;

import java.util.Set;

/**
 * One place in the team. x is metres from the own goal line (0-105) and y metres from the left touchline
 * (0-68) as seen by the team when attacking.
 */
public record TacticSlot(double x, double y, Role role, Duty duty, Set<PlayerInstruction> instructions) {
    public TacticSlot {
        x = Math.clamp(x, 2, 100);
        y = Math.clamp(y, 2, 66);
        instructions = Set.copyOf(instructions);
    }

    public TacticSlot(double x, double y, Role role, Duty duty) { this(x, y, role, duty, Set.of()); }

    public boolean isGoalkeeper() { return role.line == Role.Line.GK; }

    /** The natural position this slot asks for, from where it sits on the pitch. */
    public Position position() {
        if (isGoalkeeper()) return Position.GK;
        boolean left = y < 17, right = y > 51;
        if (x < 30) return left ? Position.LB : right ? Position.RB : Position.CB;
        if (x < 42) return left ? Position.LWB : right ? Position.RWB : Position.DM;
        if (x < 56) return left ? Position.LM : right ? Position.RM : Position.CM;
        if (x < 70) return left ? Position.LW : right ? Position.RW : Position.AM;
        return left ? Position.LW : right ? Position.RW : Position.ST;
    }
}
