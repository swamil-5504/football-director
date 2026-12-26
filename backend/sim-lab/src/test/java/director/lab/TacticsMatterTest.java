package director.lab;

import static director.lab.SimLab.*;
import static org.junit.jupiter.api.Assertions.*;

import director.analytics.TeamStats;
import director.domain.*;

import org.junit.jupiter.api.Test;

/** Statistical proof that the football is plausible and that tactics change it. Seeds are fixed, so results are stable. */
class TacticsMatterTest {
    private static final int N = 120;
    private final Tactic base = Formations.tactic("4-3-3", BASE);

    @Test void footballIsStatisticallyPlausible() {
        Batch b = run(squad(100, "H", base, 72, true), squad(300, "A", base, 72, true), 1000, 7, false);
        for (int s = 0; s < 2; s++) {
            // Two identical neutral teams cancel each other out; goalsMatchRealFootball checks the matches the game really plays.
            range(b.avg(s, TeamStats::goals), .75, 2.0, "goals");
            range(b.avg(s, TeamStats::shots), 9, 17, "shots");
            range(100 * b.avg(s, TeamStats::passesCompleted) / b.avg(s, TeamStats::passes), 78, 89, "pass accuracy");
            range(b.avg(s, TeamStats::passes), 350, 600, "passes");
            range(b.avg(s, TeamStats::fouls), 8, 15, "fouls");
            range(b.avg(s, TeamStats::corners), 2, 7, "corners");
            range(b.avg(s, TeamStats::distanceKm), 100, 145, "distance");
        }
        // Both sides together: one side alone scores too few goals to tell 5% from chance.
        range((b.avg(0, TeamStats::goals) + b.avg(1, TeamStats::goals)) / (b.avg(0, TeamStats::xg) + b.avg(1, TeamStats::xg)), .90, 1.10, "goals per xG");
        range(b.draws, 15, 40, "draws");
        assertTrue(b.homeWins > b.awayWins, "home advantage exists");
        assertTrue(b.homeWins < 60, "but does not decide matches");
    }

    @Test void goalsMatchRealFootball() {
        var rs = Realism.play(400, 0);
        range(rs.stream().mapToInt(r -> r[0].goals() + r[1].goals()).average().orElse(0), 2.2, 3.1, "goals per match");
        range(100.0 * rs.stream().filter(r -> r[0].goals() == r[1].goals()).count() / rs.size(), 18, 35, "draws between equal teams");
    }

    @Test void betterPlayersUsuallyWinButNotAlways() {
        Batch b = run(squad(100, "H", base, 76, true), squad(300, "A", base, 70, true), N, 7, true);
        assertTrue(b.homeWins > 50 && b.homeWins < 92, "home wins " + b.homeWins);
    }

    @Test void highPressWinsTheBallHighButCostsEnergyAndSpace() {
        Batch press = duel(base.with(press()), base.with(outFromBack()), N), calm = duel(base, base.with(outFromBack()), N);
        assertTrue(press.avg(0, TeamStats::highTurnovers) > 1.25 * calm.avg(0, TeamStats::highTurnovers));
        assertTrue(press.avg(0, TeamStats::ppda) < .6 * calm.avg(0, TeamStats::ppda));
        assertTrue(press.avg(1, TeamStats::buildUpCompletion) < calm.avg(1, TeamStats::buildUpCompletion) - 4);
        assertTrue(press.avg(0, TeamStats::endCondition) < calm.avg(0, TeamStats::endCondition) - .03);
        assertTrue(press.avg(1, TeamStats::throughBallsCompleted) > calm.avg(1, TeamStats::throughBallsCompleted), "space appears behind the press");
    }

    @Test void lowBlockGivesUpTheBallButNotGoodChances() {
        Batch low = duel(Formations.tactic("5-3-2", lowBlock()), base.with(outFromBack()), N), open = duel(base, base.with(outFromBack()), N);
        System.out.printf("low block xG/shot against %.3f, open %.3f%n", low.avg(1, TeamStats::xg) / low.avg(1, TeamStats::shots), open.avg(1, TeamStats::xg) / open.avg(1, TeamStats::shots));
        assertTrue(low.avg(1, TeamStats::possession) > 60);
        assertTrue(low.avg(1, TeamStats::xg) < .7 * open.avg(1, TeamStats::xg), "far fewer good chances");
        assertTrue(low.avg(1, TeamStats::xg) / low.avg(1, TeamStats::shots) < .92 * open.avg(1, TeamStats::xg) / open.avg(1, TeamStats::shots), "and worse ones");
    }

    @Test void highLineIsMoreExposedToBallsInBehind() {
        Batch high = duel(base.with(highLine()), base.with(direct()), N), normal = duel(base, base.with(direct()), N);
        assertTrue(high.avg(1, TeamStats::throughBallsCompleted) > 1.2 * normal.avg(1, TeamStats::throughBallsCompleted));
        assertTrue(high.avg(1, TeamStats::offsides) > normal.avg(1, TeamStats::offsides), "but it also catches runners offside");
    }

    @Test void tempoAndPassingStyleChangeTheBall() {
        Batch b = duel(base.with(outFromBack()), base.with(direct()), N);
        assertTrue(b.avg(0, TeamStats::possession) > b.avg(1, TeamStats::possession) + 8);
        assertTrue(b.avg(0, TeamStats::passAccuracy) > b.avg(1, TeamStats::passAccuracy) + 4);
    }

    @Test void rotationsPullManMarkersAround() {
        Batch man = duel(base.with(marking(TeamInstructions.Marking.MAN)), rotations(true), N), fixed = duel(base.with(marking(TeamInstructions.Marking.MAN)), rotations(false), N);
        assertTrue(man.avg(0, TeamStats::distanceKm) > fixed.avg(0, TeamStats::distanceKm) + 4, "following roaming players costs running");
    }

    private static void range(double v, double lo, double hi, String what) { assertTrue(v >= lo && v <= hi, what + " = " + v + " outside " + lo + "-" + hi); }
}
