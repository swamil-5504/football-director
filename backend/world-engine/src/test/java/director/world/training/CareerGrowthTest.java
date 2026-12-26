package director.world.training;

import static org.junit.jupiter.api.Assertions.*;

import director.domain.*;
import director.tactics.understanding.*;
import director.world.squad.*;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.*;

/** Whole careers, day by day: small daily steps have to add up to believable players. */
class CareerGrowthTest {
    /** @return ability on each birthday from the starting age to the last one */
    static double[] career(int from, int to, double ability, double potential, int minutes, double coaching, long seed) {
        Position pos = List.of(Position.CB, Position.CM, Position.ST, Position.LW).get((int) (seed % 4));
        var r = new SplittableRandom(seed);
        Attributes a = AttributeEstimator.estimate(ability, pos, from, 180, seed);
        Trainee t = Trainee.of(seed, from, pos, a, Ability.in(a, pos) + potential - ability, .55, Workload.settled(), Understanding.uniform(.5));
        var club = new TrainingGround.Club(List.of(new Coach(1, "C", coaching, coaching, coaching, coaching, coaching, coaching)), Complexity.of(Formations.tactic("4-3-3", TeamInstructions.balanced()), 0), .8);
        LocalDate d = LocalDate.of(2026, 7, 1);
        List<Microcycle.Fixture> weekly = new ArrayList<>();
        for (int i = 6; i < 38; i += 7) weekly.add(new Microcycle.Fixture(d.plusDays(i), 0));
        var plan = Microcycle.plan(d, 28, d.minusDays(1), weekly, .95, List.of(), EnumSet.allOf(Microcycle.Facility.class));
        double[] out = new double[to - from + 1];
        for (int age = from; age <= to; age++) {
            out[age - from] = Ability.in(t.attributes(), pos);
            t = new Trainee(t.id(), age, pos, t.attributes(), t.potential(), .55, t.workload(), t.understanding(), t.progress(), Map.of(), 0, 0, false);
            // Forty weeks of matches a year.
            for (int m = 0; m < 13; m++) for (var x : plan) t = TrainingGround.day(t, x.sessions(), x.match() && m < 10 ? minutes : 0, DevelopmentPlan.NONE, club, r).player();
        }
        return out;
    }

    static double[] mean(int from, int to, double ability, double potential, int minutes, double coaching) {
        double[] sum = new double[to - from + 1];
        for (int s = 0; s < 24; s++) { var x = career(from, to, ability, potential, minutes, coaching, s); for (int i = 0; i < x.length; i++) sum[i] += x[i] / 24; }
        return sum;
    }

    static void show(String what, int from, double[] v) {
        var b = new StringBuilder(what + ":");
        for (int i = 0; i < v.length; i++) b.append(String.format(Locale.ROOT, " %d=%.1f", from + i, v[i]));
        System.out.println(b);
    }

    @Test void youngPlayersReachTheirLevelIfTheyPlay() {
        double[] plays = mean(18, 27, 66, 75, 75, .6), sits = mean(18, 27, 66, 75, 5, .6), talent = mean(16, 27, 50, 75, 60, .6), poor = mean(18, 27, 66, 75, 75, .15);
        show("regular 66/75", 18, plays); show("hardly plays 66/75", 18, sits); show("academy 50/75", 16, talent); show("weak coaches 66/75", 18, poor);
        assertTrue(plays[8] > 72.5 && plays[8] <= 75.5, "a regular comes close to the potential by 26");
        assertTrue(plays[1] - plays[0] < 3.2, "but nobody explodes in a year");
        assertTrue(sits[8] < plays[8] - 1.5 && poor[8] < plays[8] - .8);
        assertTrue(talent[5] > 60 && talent[5] < 70, "an academy player of 21 can be useful but is not finished");
        assertTrue(talent[10] > 69);
    }

    @Test void playersPeakAndThenDecline() {
        double[] v = mean(27, 37, 75, 75, 70, .6);
        show("veteran", 27, v);
        assertTrue(Math.abs(v[3] - 75) < 1.5 && v[7] < 75 && v[10] < v[7] - 1.5 && v[10] > 60);
    }
}
