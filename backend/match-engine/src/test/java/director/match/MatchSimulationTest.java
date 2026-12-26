package director.match;

import static org.junit.jupiter.api.Assertions.*;

import director.domain.*;

import java.util.*;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

class MatchSimulationTest {
    static final Position[] BENCH = {Position.GK, Position.CB, Position.LB, Position.CM, Position.AM, Position.RW, Position.ST};

    static MatchPlayer player(long id, Position pos, int level) {
        return new MatchPlayer(id, "P" + id, (int) (id % 100), pos, Attributes.flat(level, pos == Position.GK ? level : 10), 1, .7);
    }

    static TeamSheet team(long id, String formation, int level, boolean managed, int benchSize) {
        Tactic t = Formations.tactic(formation, TeamInstructions.balanced());
        var xi = IntStream.range(0, 11).mapToObj(i -> player(id + i, t.slots().get(i).position(), level)).toList();
        var bench = IntStream.range(0, benchSize).mapToObj(i -> player(id + 20 + i, BENCH[i], level - 3)).toList();
        return new TeamSheet(id, "T" + id, t, xi, bench, .85, managed);
    }

    private final TeamSheet home = team(100, "4-3-3", 70, true, 7), away = team(200, "4-4-2", 70, true, 7);

    @Test void sameSeedGivesTheSameMatchAndOthersDiffer() {
        var a = MatchSimulation.play(home, away, MatchContext.league(9));
        var b = MatchSimulation.play(home, away, MatchContext.league(9));
        assertEquals(a.events(), b.events());
        assertNotEquals(a.events(), MatchSimulation.play(home, away, MatchContext.league(10)).events());
    }

    @Test void scoreAlwaysEqualsGoalEventsAndEventsAreWellFormed() {
        for (int seed = 0; seed < 40; seed++) {
            var r = MatchSimulation.play(home, away, MatchContext.league(seed));
            for (int s = 0; s < 2; s++) {
                final int side = s;
                long goals = r.events().stream().filter(e -> e.type() == EventType.SHOT && e.outcome() == Outcome.GOAL && e.side() == side).count();
                assertEquals(s == 0 ? r.homeGoals() : r.awayGoals(), goals);
            }
            Set<Long> ids = new HashSet<>();
            for (TeamSheet t : List.of(home, away)) { t.starters().forEach(p -> ids.add(p.id())); t.bench().forEach(p -> ids.add(p.id())); }
            for (MatchEvent e : r.events()) {
                assertTrue(e.player() == 0 || ids.contains(e.player()));
                assertTrue(e.x() >= -.1 && e.x() <= 105.1 && e.y() >= -.1 && e.y() <= 68.1, e.toString());
                assertTrue(e.xg() >= 0 && e.xg() < 1);
            }
            assertEquals(EventType.FULL_TIME, r.events().getLast().type());
        }
    }

    @Test void substitutionsFollowTheLaws() {
        var m = new MatchSimulation(team(100, "4-3-3", 70, false, 7), team(200, "4-3-3", 70, false, 7), MatchContext.league(3));
        m.advance(60); // before an injury can force a change
        m.apply(new Command.Substitute(0, 105, 123));
        assertTrue(m.onPitch(0).stream().anyMatch(p -> p.id() == 123) && m.onPitch(0).stream().noneMatch(p -> p.id() == 105));
        assertThrows(IllegalArgumentException.class, () -> m.apply(new Command.Substitute(0, 106, 105)), "a player who left cannot return");
        assertThrows(IllegalArgumentException.class, () -> m.apply(new Command.Substitute(0, 999, 122)));
        int used = m.substitutionsUsed(0);
        // An injury may already have brought somebody on.
        long[] on = java.util.stream.LongStream.of(121, 122, 124, 125, 126).filter(x -> m.onPitch(0).stream().noneMatch(p -> p.id() == x)).toArray();
        for (int i = 0; used + i < 5; i++) m.apply(new Command.Substitute(0, m.onPitch(0).stream().filter(p -> p.id() < 120 && p.slot() > 0).findFirst().orElseThrow().id(), on[i]));
        assertThrows(IllegalArgumentException.class, () -> m.apply(new Command.Substitute(0, 100, 126)));
    }

    @Test void aLiveMatchWithDecisionsReplaysExactly() {
        TeamSheet h = team(100, "4-3-3", 70, false, 7);
        var live = new MatchSimulation(h, away, MatchContext.league(77));
        live.advance(1500);
        live.apply(new Command.ChangeTactic(0, Formations.tactic("3-5-2", TeamInstructions.balanced().withMentality(2))));
        live.advance(1800);
        live.apply(new Command.Substitute(0, live.onPitch(0).get(9).id(), 126));
        var halfway = MatchSimulation.resume(h, away, MatchContext.league(77), live.commands(), live.steps());
        assertEquals(live.events(), halfway.events(), "a match in progress can be rebuilt from its inputs");
        while (!live.finished()) live.advance(600);
        var again = MatchSimulation.replay(h, away, MatchContext.league(77), live.result().commands());
        assertEquals(live.result().events(), again.events());
    }

    @Test void levelKnockoutTiesGoToExtraTimeAndPenalties() {
        int extra = 0, shootouts = 0;
        for (int seed = 0; seed < 60; seed++) {
            var r = MatchSimulation.play(home, away, MatchContext.knockout(seed));
            boolean level = r.normalTimeHome() == r.normalTimeAway();
            assertEquals(level, r.extraTime());
            if (r.extraTime()) extra++;
            if (r.shootoutHome() >= 0) {
                shootouts++;
                assertEquals(r.homeGoals(), r.awayGoals());
                assertNotEquals(r.shootoutHome(), r.shootoutAway());
                long kicks = r.events().stream().filter(e -> e.type() == EventType.SHOOTOUT_KICK && e.outcome() == Outcome.GOAL).count();
                assertEquals(r.shootoutHome() + r.shootoutAway(), kicks);
            } else assertTrue(!r.extraTime() || r.homeGoals() != r.awayGoals());
        }
        assertTrue(extra > 5 && shootouts > 1, extra + " " + shootouts);
    }

    @Test void aggregateScoreDecidesSecondLegs() {
        for (int seed = 0; seed < 30; seed++) {
            var ctx = new MatchContext(seed, false, .8, 1, MatchContext.Weather.CLEAR, true, true, 1, 0);
            var r = MatchSimulation.play(home, away, ctx);
            assertEquals(r.normalTimeHome() + 1 == r.normalTimeAway(), r.extraTime());
        }
    }

    @Test void playersTireAndStaminaMatters() {
        var r = MatchSimulation.play(home, away, MatchContext.league(5));
        var full = r.tracks().stream().filter(t -> t.minutes() > 85 && t.avgX() > 18).toList();
        assertTrue(full.stream().allMatch(t -> t.endCondition() < .85));
        assertTrue(full.stream().mapToDouble(PlayerTrack::distanceKm).average().orElseThrow() > 8.5);
        assertTrue(full.stream().mapToDouble(PlayerTrack::distanceKm).average().orElseThrow() < 14.5);
    }

    @Test void anEmptyBenchNeverBreaksTheMatch() {
        TeamSheet a = team(100, "4-3-3", 70, true, 0), b = team(200, "4-3-3", 70, true, 0);
        var brutal = new MatchContext(0, true, 1, 3.5, MatchContext.Weather.HEAT, true, true, 0, 0);
        for (int seed = 0; seed < 60; seed++) {
            var r = MatchSimulation.play(a, b, new MatchContext(seed, true, 1, brutal.strictness(), brutal.weather(), true, true, 0, 0));
            for (var t : r.tracks()) assertTrue(r.events().stream().filter(e -> e.type() == EventType.INJURY && e.player() == t.player()).count() <= 1);
            assertTrue(r.tracks().stream().filter(t -> t.side() == 0 && t.sentOff()).count() <= 4);
        }
    }

    @Test void invalidTeamsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new TeamSheet(1, "x", home.tactic(), home.starters().subList(0, 10), List.of(), 1, false));
        assertThrows(IllegalArgumentException.class, () -> new TeamSheet(1, "x", home.tactic(), home.starters(), home.starters().subList(0, 1), 1, false));
    }
}
