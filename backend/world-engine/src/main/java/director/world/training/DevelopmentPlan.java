package director.world.training;

import director.domain.Attr;
import director.domain.Position;
import director.domain.Role;

import java.util.List;

/**
 * What one player works on alone. Everything is optional.
 *
 * @param role       trains the attributes the role needs
 * @param newPosition position to learn
 * @param attributes  up to three to focus on
 * @param trait       habit to learn, such as "Shoots from distance"
 * @param mentor      whether an experienced professional guides the player
 * @param rest        0-1 share of team training to skip for recovery
 */
public record DevelopmentPlan(Role role, Position newPosition, List<Attr> attributes, boolean weakFoot, String trait, boolean mentor, double rest) {
    public static final DevelopmentPlan NONE = new DevelopmentPlan(null, null, List.of(), false, null, false, 0);

    public DevelopmentPlan {
        attributes = List.copyOf(attributes);
        if (attributes.size() > 3) throw new IllegalArgumentException("Focus on at most three attributes");
        rest = Math.clamp(rest, 0, 1);
    }

    /** More aims mean slower progress on each. */
    int aims() { return (role != null ? 1 : 0) + (newPosition != null ? 1 : 0) + (attributes.isEmpty() ? 0 : 1) + (weakFoot ? 1 : 0) + (trait != null ? 1 : 0); }
}
