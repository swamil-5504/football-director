package director.match;

import director.domain.Attributes;
import director.domain.Position;

/** Immutable input: one player as they arrive at the match. Condition and morale run 0-1. */
public record MatchPlayer(long id, String name, int shirt, Position position, Attributes attributes, double condition, double morale) {}
