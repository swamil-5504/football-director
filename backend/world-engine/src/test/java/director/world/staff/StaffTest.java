package director.world.staff;

import static org.junit.jupiter.api.Assertions.*;

import director.world.staff.Employee.*;
import director.world.training.*;
import org.junit.jupiter.api.Test;

import java.util.*;

class StaffTest {
    static Staff group(double level, long seed, Set<Role> without) {
        var r = new SplittableRandom(seed);
        List<Employee> l = new ArrayList<>();
        for (Role x : Role.values()) if (!without.contains(x)) for (int i = 0; i < x.places; i++) l.add(Employee.create(l.size() + 1, "P" + l.size(), x, level, r));
        return new Staff(l);
    }

    @Test void anOrdinaryStaffMatchesTheClub() {
        // Replacing the old single value must not change the balance of the game.
        for (double level : new double[]{.3, .6, .85}) {
            double[] sum = new double[8];
            for (int s = 0; s < 200; s++) { var a = group(level, s, Set.of()).areas(level); for (int i = 0; i < 8; i++) sum[i] += a.get(i).quality() / 200; }
            System.out.println("level " + level + " areas " + Arrays.toString(Arrays.stream(sum).map(x -> Math.round(x * 100) / 100.0).toArray()));
            for (double x : sum) assertEquals(level, x, .13);
        }
    }

    @Test void specialistsMatterInTheirOwnField() {
        Staff all = group(.75, 4, Set.of()), noPhysio = new Staff(all.people().stream().filter(p -> p.role() != Role.PHYSIO).toList());
        double lost = 0;
        for (int s = 0; s < 100; s++) {
            Staff a = group(.75, s, Set.of()), b = new Staff(a.people().stream().filter(p -> p.role() != Role.GOALKEEPING_COACH).toList());
            lost += (Coach.quality(a.coaches(), SessionType.GOALKEEPING_WORK) - Coach.quality(b.coaches(), SessionType.GOALKEEPING_WORK)) / 100;
        }
        System.out.printf("goalkeeping quality lost without a goalkeeping coach %.2f, treatment %.2f and without physiotherapists %.2f%n", lost, all.treatment(), noPhysio.treatment());
        assertTrue(lost > .05);
        assertTrue(all.treatment() > 0 && noPhysio.treatment() < 0);
        assertEquals("You have no physiotherapist.", noPhysio.advice(.6).orElseThrow());
        assertTrue(all.coaches().stream().noneMatch(c -> all.people().stream().anyMatch(p -> p.id() == c.id() && p.role() == Role.SCOUT)));
    }

    @Test void goodScoutsAreCloserToTheTruth() {
        double[] off = new double[2];
        for (int i = 0; i < 400; i++) { off[0] += Math.abs(group(.85, 1, Set.of()).potential(60, 80, 18, i) - 80) / 400; off[1] += Math.abs(group(.2, 1, Set.of()).potential(60, 80, 18, i) - 80) / 400; }
        System.out.printf("average error in potential: good scouts %.1f, poor scouts %.1f%n", off[0], off[1]);
        assertTrue(off[0] * 2 < off[1]);
        assertEquals(group(.5, 1, Set.of()).potential(60, 80, 18, 7), group(.5, 1, Set.of()).potential(60, 80, 18, 7));
    }

    @Test void peopleHaveTheirOwnIdeas() {
        var e = Employee.create(1, "A", Role.COACH, .7, new SplittableRandom(2));
        assertEquals(Verdict.REFUSES, e.consider(1_000_000, 2, .2, false).verdict(), "too small a club, whatever the wage");
        double level = e.level();
        var a = e.consider(100, 2, level - .05, false);
        assertEquals(Verdict.WANTS_MORE, a.verdict());
        assertEquals(Verdict.ACCEPT, e.consider(a.wage(), 2, level - .05, false).verdict());
        assertTrue(e.consider(100, 2, level + .1, false).wage() < a.wage(), "a bigger club can pay a little less");
    }
}
