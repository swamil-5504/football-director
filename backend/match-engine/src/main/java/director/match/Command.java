package director.match;

import director.domain.Tactic;

/** A manager decision during a match. Recorded with its step so that the match can be replayed exactly. */
public sealed interface Command {
    int side();

    record ChangeTactic(int side, Tactic tactic) implements Command {}

    record Substitute(int side, long off, long on) implements Command {}

    record Timed(int step, Command command) {}
}
