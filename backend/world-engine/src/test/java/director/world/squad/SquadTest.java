package director.world.squad;

import static org.junit.jupiter.api.Assertions.*;

import director.domain.*;

import java.util.*;

import org.junit.jupiter.api.Test;

class SquadTest {
    static SquadPlayer p(long id, Position pos, double ability, double condition, boolean available) {
        return new SquadPlayer(id, "P" + id, (int) id, List.of(pos), AttributeEstimator.estimate(ability, pos, 25, 183, id), condition, .7, available);
    }

    static List<SquadPlayer> squad() {
        List<SquadPlayer> l = new ArrayList<>();
        long id = 1;
        for (Position pos : new Position[]{Position.GK, Position.GK, Position.CB, Position.CB, Position.CB, Position.LB, Position.LB, Position.RB, Position.RB, Position.DM, Position.DM, Position.CM, Position.CM, Position.CM, Position.AM, Position.AM, Position.LW, Position.LW, Position.RW, Position.RW, Position.ST, Position.ST})
            l.add(p(id, pos, 70 + id++ % 5, 1, true));
        return l;
    }

    @Test void estimatedAttributesHitTheRequestedAbilityAndAreStable() {
        for (Position pos : Position.values()) {
            var a = AttributeEstimator.estimate(75, pos, 26, 180, 99);
            assertEquals(75, Ability.in(a, pos), 1.2, pos.name());
            assertEquals(a.asMap(), AttributeEstimator.estimate(75, pos, 26, 180, 99).asMap());
        }
    }

    @Test void everyFormationIsFilledWithPlayersWhoFit() {
        for (String f : Formations.names()) {
            Tactic t = Formations.tactic(f, TeamInstructions.balanced());
            var s = SquadSelector.select(t, squad());
            assertEquals(11, new HashSet<>(s.starters()).size());
            assertEquals(Position.GK, s.starters().getFirst().mainPosition());
            for (int i = 1; i < 11; i++) assertTrue(Ability.familiarity(s.starters().get(i).positions(), t.slots().get(i).position()) >= .6, f + " slot " + i + " " + s.starters().get(i).mainPosition() + " as " + t.slots().get(i).position());
            assertTrue(s.bench().stream().noneMatch(s.starters()::contains));
            assertEquals(1, s.bench().stream().filter(x -> x.mainPosition() == Position.GK).count());
        }
    }

    @Test void unavailableAndTiredPlayersAreLeftOut() {
        var l = squad();
        l.set(0, p(1, Position.GK, 90, 1, false));
        Tactic t = Formations.tactic("4-3-3", TeamInstructions.balanced());
        assertEquals(2, SquadSelector.select(t, l).starters().getFirst().id());
        l.add(p(50, Position.ST, 78, .35, true));
        l.add(p(51, Position.ST, 76, 1, true));
        assertEquals(51, SquadSelector.select(t, l).starters().get(9).id());
    }

    @Test void aCrisisStillFieldsEleven() {
        var l = new ArrayList<SquadPlayer>();
        for (var x : squad()) l.add(new SquadPlayer(x.id(), x.name(), x.shirt(), x.positions(), x.attributes(), 1, .7, x.id() < 9));
        assertEquals(11, SquadSelector.select(Formations.tactic("4-4-2", TeamInstructions.balanced()), l).starters().size());
    }

    @Test void managersHaveStableIdentitiesAndRespectOpponents() {
        assertEquals(ManagerBrain.philosophy(5, .5), ManagerBrain.philosophy(5, .5));
        Set<ManagerBrain.Philosophy> seen = new HashSet<>();
        for (int i = 0; i < 60; i++) seen.add(ManagerBrain.philosophy(i, i % 10 / 10.0));
        assertTrue(seen.size() >= 5);
        Tactic t = ManagerBrain.baseTactic(ManagerBrain.Philosophy.GEGENPRESS, squad());
        assertEquals(TeamInstructions.Block.LOW, ManagerBrain.forOpponent(t, -12, false).instructions().block());
        assertEquals(t.instructions().mentality() + 1, ManagerBrain.forOpponent(t, 8, true).instructions().mentality());
    }
}
