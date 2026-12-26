package director.world.squad;

import director.domain.Attributes;
import director.domain.Position;

import java.util.List;

/** What a manager knows when picking a team. Condition and morale run 0-1. */
public record SquadPlayer(long id, String name, int shirt, List<Position> positions, Attributes attributes, double condition, double morale, boolean available) {
    public SquadPlayer { positions = List.copyOf(positions); }

    /** Expected level in a position right now. */
    public double ratingIn(Position p) { return Ability.in(attributes, p) * (.55 + .45 * Ability.familiarity(positions, p)) * (.75 + .25 * condition); }

    public Position mainPosition() { return positions.getFirst(); }

    /** The natural position that best covers an assignment, so the engine judges familiarity fairly. */
    public Position positionFor(Position asked) { return positions.stream().max(java.util.Comparator.comparingDouble(p -> p.familiarityWith(asked))).orElse(mainPosition()); }
}
