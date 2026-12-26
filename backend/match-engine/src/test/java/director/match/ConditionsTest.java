package director.match;

import static org.junit.jupiter.api.Assertions.*;

import director.match.Environment.Surface;
import director.match.Officials.Referee;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.stream.IntStream;

/** Referees and playing conditions, alone and inside simulated matches. Seeds are fixed. */
class ConditionsTest {
    static final Environment MILD = Environment.mild();
    static final Officials AVERAGE = officials(Referee.average("A. Average"), false);

    static Officials officials(Referee r, boolean var) { return new Officials(r, .8, "F. Fourth", var); }

    static Referee referee(double fouls, double advantage, double cards, double penalties, double added) { return new Referee("R", .6, .7, fouls, advantage, cards, penalties, added); }

    /** Per-match averages, home then away where there are two. */
    record Tally(double[] fouls, double yellows, double reds, double penalties, double advantages, double reviews, double overturned, double added, double goals,
                 double groundAccuracy, double airAccuracy, double longBalls, double endCondition, double homePoints) {}

    static Tally play(int matches, boolean neutral, Officials o, Environment e) {
        TeamSheet a = ExecutionTest.team(100, ExecutionTest.T433, 70), b = ExecutionTest.team(300, ExecutionTest.T433, 70);
        double[] t = IntStream.range(0, matches).parallel().mapToObj(i -> {
            var r = MatchSimulation.play(a, b, new MatchContext(700 + i * 1009L, neutral, .5, 1, MatchContext.Weather.CLEAR, false, false, 0, 0).with(o, e));
            var rep = OfficiatingReport.of(r.events());
            double[] v = new double[17];
            v[0] = rep.fouls()[0]; v[1] = rep.fouls()[1];
            v[2] = rep.yellows()[0] + rep.yellows()[1]; v[3] = rep.reds()[0] + rep.reds()[1];
            v[4] = rep.penaltiesWon()[0] + rep.penaltiesWon()[1]; v[5] = rep.advantages()[0] + rep.advantages()[1];
            v[6] = rep.reviews().size(); v[7] = rep.reviews().stream().filter(OfficiatingReport.Review::overturned).count();
            v[8] = rep.addedMinutes().stream().mapToInt(x -> x).sum(); v[9] = r.homeGoals() + r.awayGoals();
            for (MatchEvent x : r.events()) {
                if (x.detail().contains("set piece")) continue;
                if (x.type() == EventType.CROSS || x.type() == EventType.PASS && Math.hypot(x.endX() - x.x(), x.endY() - x.y()) > 35) { v[12]++; if (x.outcome() == Outcome.SUCCESS) v[13]++; }
                else if (x.type() == EventType.PASS) { v[10]++; if (x.outcome() == Outcome.SUCCESS) v[11]++; }
            }
            v[14] = r.tracks().stream().filter(x -> x.minutes() > 80).mapToDouble(PlayerTrack::endCondition).average().orElse(0);
            v[15] = r.homeGoals() > r.awayGoals() ? 3 : r.homeGoals() == r.awayGoals() ? 1 : 0;
            return v;
        }).reduce(new double[17], (x, y) -> { double[] z = new double[17]; for (int i = 0; i < 17; i++) z[i] = x[i] + y[i]; return z; });
        double n = matches;
        var out = new Tally(new double[]{t[0] / n, t[1] / n}, t[2] / n, t[3] / n, t[4] / n, t[5] / n, t[6] / n, t[7] / n, t[8] / n, t[9] / n, t[11] / t[10], t[13] / t[12], t[13] / n, t[14] / n, t[15] / n);
        System.out.printf(Locale.ROOT, "fouls %.1f/%.1f yel %.2f red %.2f pen %.2f adv %.1f var %.2f/%.2f added %.1f goals %.2f ground %.3f air %.3f long %.1f end %.3f homepts %.2f%n", out.fouls[0], out.fouls[1], out.yellows, out.reds,
                out.penalties, out.advantages, out.reviews, out.overturned, out.added, out.goals, out.groundAccuracy, out.airAccuracy, out.longBalls, out.endCondition, out.homePoints);
        return out;
    }

    static double fouls(Tally t) { return t.fouls[0] + t.fouls[1]; }

    @Test void averageOfficialsOnAMildDayMatchTheSimpleModelAndFavourNobody() {
        Tally plain = play(160, true, null, null), full = play(160, true, AVERAGE, MILD);
        assertEquals(fouls(plain), fouls(full), .15 * fouls(plain));
        assertEquals(plain.yellows, full.yellows, .25 * plain.yellows);
        assertEquals(plain.goals, full.goals, .5);
        assertEquals(plain.groundAccuracy, full.groundAccuracy, .02);
        assertEquals(full.fouls[0], full.fouls[1], .1 * fouls(full));
        assertTrue(full.penalties < .6, "penalties " + full.penalties);
    }

    @Test void refereeHabitsShow() {
        Tally strict = play(80, true, officials(referee(1.35, .1, .7, 1, 1.3), false), MILD), lenient = play(80, true, officials(referee(.75, .9, 1.5, 1, .7), false), MILD);
        assertTrue(fouls(strict) > 1.3 * fouls(lenient));
        assertTrue(strict.yellows > 1.8 * lenient.yellows);
        assertTrue(lenient.advantages / fouls(lenient) > 2 * strict.advantages / fouls(strict));
        assertTrue(strict.added > lenient.added + 1);
    }

    @Test void videoReviewIsOnlyThereWhenTheCompetitionUsesIt() {
        var weak = new Referee("New", .2, .1, 1, .5, 1, 1.4, 1);
        Tally without = play(120, true, new Officials(weak, .3, "", false), MILD), with = play(120, true, new Officials(weak, .3, "", true), MILD);
        assertEquals(0, without.reviews);
        assertTrue(with.reviews > .05 && with.reviews < 2, "reviews " + with.reviews);
        assertTrue(with.overturned > 0 && with.overturned < with.reviews);
    }

    @Test void conditionsAffectTheRightThings() {
        Tally calm = play(60, true, null, MILD), gale = play(60, true, null, MILD.weather(12, 0, 0, 17)), bog = play(60, true, null, MILD.weather(8, 1, 0, 2).pitch(.25, Surface.GRASS, 105, 68)),
                oven = play(60, true, null, MILD.weather(37, 0, 0, 2));
        // Players respond to wind by attempting fewer long balls, so count the ones that come off.
        assertTrue(gale.longBalls < .85 * calm.longBalls, "wind spoils long balls and crosses: " + gale.longBalls + " v " + calm.longBalls);
        assertTrue(calm.groundAccuracy - gale.groundAccuracy < .02, "but hardly touches passes along the ground");
        assertTrue(bog.groundAccuracy < calm.groundAccuracy - .03, "a bad wet pitch spoils passing");
        assertTrue(bog.groundAccuracy > calm.groundAccuracy - .11, "but football is still possible");
        assertTrue(oven.endCondition < calm.endCondition - .01, "heat drains players");
    }

    @Test void skillAndFitnessSoftenBadConditions() {
        Environment storm = MILD.weather(10, .8, 0, 14).pitch(.4, Surface.GRASS, 105, 68), hot = MILD.weather(35, 0, 0, 1);
        assertTrue(storm.passLoss(true, 40, 2) < .5 * storm.passLoss(true, 40, -1));
        assertTrue(storm.controlLoss(2) < storm.controlLoss(-1));
        assertTrue(storm.slip(2) < storm.slip(-1));
        assertTrue(hot.effort(2, true) < hot.effort(-1, true));
        assertTrue(storm.passLoss(false, 15, 0) > storm.pitch(.4, Surface.ARTIFICIAL, 105, 68).passLoss(false, 15, 0), "artificial pitches do not cut up");
        assertTrue(MILD.passLoss(true, 40, 0) < .001 && MILD.controlLoss(0) == 0 && MILD.slip(0) == 0, "an ordinary day costs nothing");
        assertEquals(1, MILD.effort(0, false), 1e-9);
    }

    @Test void altitudeTravelAndPitchSize() {
        Environment high = MILD.occasion(3000, .5, 100);
        assertTrue(high.effort(0, false) > high.effort(0, true), "the home side is used to it");
        assertEquals(0, MILD.occasion(50, .5, 200).jetLag(0));
        assertTrue(MILD.occasion(50, .5, 3000).jetLag(0) > .02);
        assertTrue(MILD.pitch(.85, Surface.HYBRID, 100, 60).crowding() > 1);
        assertTrue(MILD.pitch(.85, Surface.HYBRID, 100, 60).effort(0, true) < 1, "less ground to cover");
    }

    @Test void atmosphereNeedsAnEagerFullGround() {
        double derby = Environment.atmosphere(60000, 60000, .9, 1, .9, .8), ordinary = Environment.atmosphere(30000, 24000, .5, .1, .4, .5), empty = Environment.atmosphere(60000, 3000, .4, 0, .2, .3);
        assertTrue(derby > .8 && ordinary > .25 && ordinary < .65 && empty < .2, derby + " " + ordinary + " " + empty);
        assertEquals(0, Environment.atmosphere(60000, 0, 1, 1, 1, 1));
        assertTrue(MILD.occasion(0, 1, 0).homeLift() <= 1.5);
    }

    @Test void weatherFollowsPlaceAndSeason() {
        assertEquals(MILD.onDate(51.5, 20, 9), MILD.onDate(51.5, 20, 9));
        double january = mean(51.5, 20), july = mean(51.5, 200), tropics = mean(1, 200), southJuly = mean(-35, 200), southJanuary = mean(-35, 20);
        assertTrue(january > -1 && january < 9, "London January " + january);
        assertTrue(july > 16 && july < 27, "London July " + july);
        assertTrue(tropics > 24, "tropics " + tropics);
        assertTrue(southJanuary > southJuly + 5);
        for (int i = 0; i < 300; i++) { var e = MILD.onDate(60, 15, i); assertTrue(e.rain() == 0 || e.snow() == 0); }
    }

    static double mean(double lat, int day) { return IntStream.range(0, 400).mapToDouble(i -> MILD.onDate(lat, day, i).temperatureC()).average().orElse(0); }

    @Test void decisionsAreRecordedAndMatchesReplayExactly() {
        TeamSheet a = ExecutionTest.team(100, ExecutionTest.T433, 70), b = ExecutionTest.team(300, ExecutionTest.T433, 70);
        var ctx = MatchContext.knockout(4).with(officials(Referee.average("A"), true), MILD.weather(3, 0, .7, 9));
        var r = MatchSimulation.play(a, b, ctx);
        assertEquals(r.events(), MatchSimulation.play(a, b, ctx).events());
        var rep = OfficiatingReport.of(r.events());
        assertTrue(rep.addedMinutes().size() >= 2);
        assertEquals(r.events().stream().filter(e -> e.type() == EventType.FOUL).count(), rep.fouls()[0] + rep.fouls()[1]);
    }
}
