package director.match;

import director.domain.Tactic;
import director.tactics.setpieces.SetPiecePlan;
import director.tactics.understanding.Execution;

import java.util.List;
import java.util.Map;

/**
 * Immutable input: one team. Starters are in tactic-slot order.
 *
 * @param familiarity 0-1 how well the squad knows the tactic
 * @param autoManaged whether the engine's touchline AI makes substitutions and adjustments
 * @param execution   how reliably each player (by id) carries out the plan; players without an entry are judged by {@code familiarity}
 * @param setPieces   rehearsed set pieces, or null for simple default ones
 */
public record TeamSheet(long id, String name, Tactic tactic, List<MatchPlayer> starters, List<MatchPlayer> bench, double familiarity, boolean autoManaged,
                        Map<Long, Execution> execution, SetPiecePlan setPieces) {
    public TeamSheet(long id, String name, Tactic tactic, List<MatchPlayer> starters, List<MatchPlayer> bench, double familiarity, boolean autoManaged) {
        this(id, name, tactic, starters, bench, familiarity, autoManaged, Map.of(), null);
    }

    public TeamSheet withExecution(Map<Long, Execution> byPlayer) {
        return new TeamSheet(id, name, tactic, starters, bench, familiarity, autoManaged, byPlayer, setPieces);
    }

    public TeamSheet withSetPieces(SetPiecePlan plan) {
        return new TeamSheet(id, name, tactic, starters, bench, familiarity, autoManaged, execution, plan);
    }

    public TeamSheet {
        starters = List.copyOf(starters);
        bench = List.copyOf(bench);
        execution = Map.copyOf(execution);
        if (starters.size() != 11) throw new IllegalArgumentException(name + " must field 11 players, got " + starters.size());
        long distinct = java.util.stream.Stream.concat(starters.stream(), bench.stream()).map(MatchPlayer::id).distinct().count();
        if (distinct != starters.size() + bench.size()) throw new IllegalArgumentException(name + " has the same player twice");
    }
}
