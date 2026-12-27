package director.world.squad;

import static org.junit.jupiter.api.Assertions.*;

import director.domain.*;
import director.match.MatchPlayer;
import director.match.TeamSheet;
import director.tactics.setpieces.SetPiecePlan;

import java.util.*;

import org.junit.jupiter.api.Test;

class SetPiecePlannerTest {
    static MatchPlayer player(long id, Position pos, int leadership, int penalties) {
        return new MatchPlayer(id, "P" + id, (int) id, pos, Attributes.flat(60, pos == Position.GK ? 70 : 10).with(Attr.LEADERSHIP, leadership).with(Attr.PENALTIES, penalties).with(Attr.SET_PIECES, penalties), 1, .7);
    }

    /** Player 5 leads best and player 8 strikes best among the eleven; 20 and 21 sit on the bench and are better at both. */
    static TeamSheet sheet() {
        Tactic t = Formations.tactic("4-3-3", TeamInstructions.balanced());
        List<MatchPlayer> xi = new ArrayList<>();
        for (int i = 0; i < 11; i++) xi.add(player(i + 1, t.slots().get(i).position(), i == 4 ? 90 : 50 + i, i == 7 ? 90 : 50));
        return new TeamSheet(1, "T", t, xi, List.of(player(20, Position.CM, 99, 99), player(21, Position.ST, 98, 98)), .8, true);
    }

    static SetPiecePlan ready(List<Long> jobs, List<Long> captains) {
        SetPiecePlan p = SetPiecePlanner.basic(.5);
        return SetPiecePlanner.ready(sheet(), new SetPiecePlan(p.corners(), p.freeKicks(), p.defence(), jobs, jobs, p.keeperHabit(), jobs, captains)).setPieces();
    }

    static long first(List<Long> ids) { return ids.stream().filter(id -> id <= 11).findFirst().orElseThrow(); }

    @Test void theBestLeaderInTheElevenCaptainsWhenTheNamedOnesDoNotPlay() {
        assertEquals(5, first(ready(List.of(), List.of(20L, 21L)).captains()));
        assertEquals(20, ready(List.of(), List.of(20L, 21L)).captains().getFirst(), "the named captain takes over when he comes on");
        assertEquals(3, first(ready(List.of(), List.of(20L, 3L)).captains()), "a named captain who plays goes before better leaders");
        assertEquals(5, first(ready(List.of(), List.of()).captains()));
    }

    @Test void theBestInTheElevenTakeSetPiecesWhenTheNamedOnesDoNotPlay() {
        var p = ready(List.of(20L), List.of());
        assertEquals(List.of(8L, 8L, 8L), List.of(first(p.takers()), first(p.freeKickTakers()), first(p.penaltyTakers())));
        assertEquals(4, first(ready(List.of(20L, 4L), List.of()).penaltyTakers()));
    }
}
