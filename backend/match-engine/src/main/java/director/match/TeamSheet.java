package director.match;

import director.domain.Tactic;

import java.util.List;

/**
 * Immutable input: one team. Starters are in tactic-slot order.
 *
 * @param familiarity 0-1 how well the squad knows the tactic
 * @param autoManaged whether the engine's touchline AI makes substitutions and adjustments
 */
public record TeamSheet(long id, String name, Tactic tactic, List<MatchPlayer> starters, List<MatchPlayer> bench, double familiarity, boolean autoManaged) {
    public TeamSheet {
        starters = List.copyOf(starters);
        bench = List.copyOf(bench);
        if (starters.size() != 11) throw new IllegalArgumentException(name + " must field 11 players, got " + starters.size());
        long distinct = java.util.stream.Stream.concat(starters.stream(), bench.stream()).map(MatchPlayer::id).distinct().count();
        if (distinct != starters.size() + bench.size()) throw new IllegalArgumentException(name + " has the same player twice");
    }
}
