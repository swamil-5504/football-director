package director.lab;

import static org.junit.jupiter.api.Assertions.*;

import director.analytics.*;
import director.match.*;
import director.world.competition.*;
import director.world.squad.*;

import org.junit.jupiter.api.Test;

import java.util.*;

/** Two small divisions from fixtures through simulated matches to champions, movement and the next season. */
class FourClubLeagueTest {
    private static final List<TieBreaker> ORDER = List.of(TieBreaker.GOAL_DIFFERENCE, TieBreaker.GOALS_SCORED, TieBreaker.HEAD_TO_HEAD_POINTS, TieBreaker.LOTS);
    private final CompetitionRules upper = CompetitionRules.league(ORDER, List.of(new Zone(4, 4, Zone.Kind.RELEGATION))), lower = CompetitionRules.league(ORDER, List.of(new Zone(1, 1, Zone.Kind.PROMOTION)));

    private static TeamSheet sheet(long club) {
        var squad = Styles.squad((int) (66 + club), (int) club * 10_000);
        var tactic = ManagerBrain.baseTactic(ManagerBrain.Philosophy.values()[(int) club % ManagerBrain.Philosophy.values().length], squad);
        var pick = SquadSelector.select(tactic, squad);
        return SquadSelector.sheet(club, "Club " + club, tactic, pick.starters(), pick.bench(), .85, true);
    }

    private static List<Result> season(List<Long> clubs, long seed) {
        var fixtures = FixtureGenerator.roundRobin(clubs, 2, seed);
        assertEquals(12, fixtures.size());
        List<Result> out = new ArrayList<>();
        for (var f : fixtures) {
            var t = MatchAnalysis.of(MatchSimulation.play(sheet(f.home()), sheet(f.away()), MatchContext.league(seed * 100 + out.size()))).teams;
            out.add(new Result(out.size() + 1, f.home(), f.away(), t[0].goals(), t[1].goals(), f.round(), Result.Discipline.NONE, Result.Discipline.NONE));
        }
        return out;
    }

    /** Points and goals counted by hand from the scores, without the table code. */
    private static void verify(List<Standing> table, List<Result> results) {
        for (Standing s : table) {
            int pts = 0, gf = 0, ga = 0;
            for (Result r : results) {
                if (r.home() != s.club() && r.away() != s.club()) continue;
                int us = r.home() == s.club() ? r.homeGoals() : r.awayGoals(), them = r.home() == s.club() ? r.awayGoals() : r.homeGoals();
                pts += us > them ? 3 : us == them ? 1 : 0; gf += us; ga += them;
            }
            assertEquals(List.of(6, pts, gf, ga, gf - ga), List.of(s.played(), s.points(), s.goalsFor(), s.goalsAgainst(), s.goalDifference()));
            assertEquals(6, s.wins() + s.draws() + s.losses());
        }
        for (int i = 1; i < 4; i++) {
            Standing a = table.get(i - 1), b = table.get(i);
            assertEquals(i + 1, b.position());
            int c = Comparator.comparingInt(Standing::points).thenComparingInt(Standing::goalDifference).thenComparingInt(Standing::goalsFor).compare(a, b);
            assertTrue(c >= 0, "ranked by points, goal difference, then goals");
        }
    }

    @Test void aSmallLeagueRunsFromFixturesToTheNextSeason() {
        List<Long> top = List.of(1L, 2L, 3L, 4L), second = List.of(5L, 6L, 7L, 8L);
        var r1 = season(top, 1); var r2 = season(second, 2);
        var t1 = LeagueTable.calculate(upper, top, r1, List.of(), 1); var t2 = LeagueTable.calculate(lower, second, r2, List.of(), 2);
        verify(t1, r1); verify(t2, r2);
        List<Standing> archive = List.copyOf(t1);
        var order1 = t1.stream().map(Standing::club).toList(); var order2 = t2.stream().map(Standing::club).toList();
        var moved = Movement.apply(upper, order1, lower, order2, List.of(), List.of());
        assertEquals(List.of(order2.getFirst()), moved.promoted()); assertEquals(List.of(order1.getLast()), moved.relegated());

        var next = season(moved.upperNext(), 3);
        verify(LeagueTable.calculate(upper, moved.upperNext(), next, List.of(), 3), next);
        assertEquals(archive, LeagueTable.calculate(upper, top, r1, List.of(), 1), "the old season is unchanged");
        assertEquals(order1.getFirst(), archive.getFirst().club(), "the champion stays on record");
    }
}
