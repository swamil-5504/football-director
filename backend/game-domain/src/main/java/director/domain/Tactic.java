package director.domain;

import java.util.List;

/** A full tactical system: eleven slots (the first is the goalkeeper) and team instructions. */
public record Tactic(String name, String formation, List<TacticSlot> slots, TeamInstructions instructions) {
    public Tactic {
        slots = List.copyOf(slots);
        if (slots.size() != 11) throw new IllegalArgumentException("A tactic needs exactly 11 slots, got " + slots.size());
        if (!slots.getFirst().isGoalkeeper()) throw new IllegalArgumentException("The first slot must be the goalkeeper");
        if (slots.stream().filter(TacticSlot::isGoalkeeper).count() != 1) throw new IllegalArgumentException("A tactic needs exactly one goalkeeper");
    }

    public Tactic with(TeamInstructions ti) { return new Tactic(name, formation, slots, ti); }

    public Tactic withSlot(int index, TacticSlot slot) {
        var copy = new java.util.ArrayList<>(slots);
        copy.set(index, slot);
        return new Tactic(name, formation, copy, instructions);
    }
}
