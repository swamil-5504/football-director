package director.world.scout;

import director.domain.Position;
import director.world.scout.Brief.*;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.stream.*;

import static org.junit.jupiter.api.Assertions.*;

class ScoutingTest {
    private static final List<Position> ST = List.of(Position.ST);

    private static Seen player(long id, double ability, double potential, int age, double knowledge) { return new Seen(id, id % 2 == 0 ? "ENG1" : "GER1", id % 3 == 0 ? List.of(Position.CB) : ST, age, 10_000_000, ability, potential, knowledge); }

    @Test void theRangeNarrowsWithKnowledgeAndUsuallyHoldsTheTruth() {
        double before = 99;
        for (double k : new double[]{.1, .4, .7, .95}) {
            final double known = k;
            double width = LongStream.range(0, 2000).mapToObj(s -> Estimate.of(75, known, .6, 8, s)).mapToDouble(e -> e.high() - e.low()).average().orElseThrow();
            long inside = LongStream.range(0, 2000).mapToObj(s -> Estimate.of(75, known, .6, 8, s)).filter(e -> e.low() - .5 <= 75 && 75 <= e.high() + .5).count();
            assertTrue(width < before, "width " + width);
            assertTrue(inside > 1700 && (known > .9 || inside < 2000), "inside " + inside);
            before = width;
        }
        assertEquals(Estimate.exactly(75), Estimate.of(75, 1, .2, 8, 3));
    }

    @Test void goodScoutsAreCloserAndLearnFaster() {
        double good = LongStream.range(0, 2000).mapToDouble(s -> Math.abs(Estimate.of(75, .4, .95, 8, s).middle() - 75)).average().orElseThrow();
        double poor = LongStream.range(0, 2000).mapToDouble(s -> Math.abs(Estimate.of(75, .4, .1, 8, s).middle() - 75)).average().orElseThrow();
        assertTrue(good < poor * .85, good + " " + poor);
        assertTrue(Knowledge.after(.2, 14, .9, .5) > Knowledge.after(.2, 14, .2, .5));
        assertTrue(Knowledge.after(.2, 365, 1, 1) <= Knowledge.MOST);
    }

    @Test void famousPlayersAndTheOwnLeagueAreKnownWithoutScouting() {
        assertTrue(Knowledge.common(false, false, 90) > Knowledge.common(false, false, 66));
        assertTrue(Knowledge.common(true, true, 70) > Knowledge.common(false, true, 70));
        assertTrue(Knowledge.common(true, true, 95) < 1);
    }

    @Test void scoutsKeepToTheBriefAndFinishWhatTheyStart() {
        var market = new ArrayList<>(IntStream.range(1, 400).mapToObj(i -> player(i, 60 + i % 25, 70 + i % 25, 17 + i % 18, .2)).toList());
        var b = new Brief(List.of("ENG1"), ST, null, 23, null, Priority.POTENTIAL);
        for (int w = 0; w < 16; w++) {
            var seen = Scouting.week(b, market, .8, .7, 75, 10, 100 + w);
            assertEquals(Scouting.WATCHED, seen.size());
            for (var s : seen) {
                int at = IntStream.range(0, market.size()).filter(i -> market.get(i).id() == s.player()).findFirst().orElseThrow();
                Seen p = market.get(at);
                assertTrue(b.fits(p));
                assertTrue(s.knowledge() > p.knowledge());
                market.set(at, new Seen(p.id(), p.league(), p.positions(), p.age(), p.value(), p.ability(), p.potential(), s.knowledge()));
            }
        }
        var known = market.stream().filter(p -> p.knowledge() > .6).toList();
        assertTrue(known.size() >= 3, "after four months some reports are nearly complete: " + known.size());
        double chosen = known.stream().mapToDouble(Seen::potential).average().orElseThrow(), typical = market.stream().filter(b::fits).mapToDouble(Seen::potential).average().orElseThrow();
        assertTrue(chosen > typical + 3, chosen + " " + typical);
    }

    @Test void coveringManyLeaguesLeavesLessTimeForEachPlayer() {
        var market = IntStream.range(1, 200).mapToObj(i -> player(i, 75, 80, 22, .2)).toList();
        assertTrue(Scouting.week(new Brief(null, null, null, null, null, null), market, .8, .5, 75, 10, 1).size() < Scouting.week(new Brief(List.of("ENG1"), null, null, null, null, null), market, .8, .5, 75, 10, 1).size());
    }

    @Test void noSigningIsRecommendedOnHearsay() {
        assertEquals(Scouting.Verdict.WATCH, Scouting.verdict(80, .3));
        assertEquals(Scouting.Verdict.SIGN, Scouting.verdict(80, .8));
        assertEquals(Scouting.Verdict.PASS, Scouting.verdict(20, .9));
    }
}
