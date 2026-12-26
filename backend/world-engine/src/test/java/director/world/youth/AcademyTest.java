package director.world.youth;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.util.*;

class AcademyTest {
    @Test void goodAcademiesProduceMoreTalentButNoFactory() {
        var r = new SplittableRandom(1);
        int[] stars = new int[2], useful = new int[2];
        for (int i = 0; i < 2; i++) for (int n = 0; n < 8000; n++) {
            var t = Academy.talent(i == 0 ? .25 : .9, 16, r);
            assertTrue(t.ability() < t.potential() + .01 && t.ability() < 75, "nobody is finished at sixteen");
            if (t.potential() >= 82) stars[i]++;
            if (t.potential() >= 68) useful[i]++;
        }
        System.out.printf("per 100 talents: weak academy %.1f useful, %.1f stars; strong academy %.1f useful, %.1f stars%n", useful[0] / 80.0, stars[0] / 80.0, useful[1] / 80.0, stars[1] / 80.0);
        assertTrue(useful[1] > 1.8 * useful[0] && stars[1] > 2 * stars[0]);
        assertTrue(stars[1] < 8000 * .06);
    }

    @Test void coachesLearnMoreEveryYear() {
        double[] off = new double[3];
        for (int i = 0; i < 1000; i++) { off[0] += Math.abs(Academy.judged(45, 70, .3, 0, i) - 70); off[1] += Math.abs(Academy.judged(45, 70, .3, 2, i) - 70); off[2] += Math.abs(Academy.judged(45, 70, .9, 0, i) - 70); }
        assertTrue(off[1] < .6 * off[0] && off[2] < .5 * off[0]);
    }

    @Test void careersEndGradually() {
        assertEquals(0, Academy.retires(31, false, 70, false));
        assertEquals(0, Academy.retires(35, true, 70, false));
        assertTrue(Academy.retires(36, false, 70, false) > Academy.retires(34, false, 70, false));
        assertTrue(Academy.retires(35, false, 85, false) < Academy.retires(35, false, 70, false), "the best go on longer");
        assertTrue(Academy.retires(31, false, 65, true) > .3);
    }

    @Test void onlyTheReadyArePromoted() {
        assertTrue(Academy.readyForFirstTeam(68, 72, 18, 74));
        assertTrue(Academy.readyForFirstTeam(58, 80, 18, 75));
        assertFalse(Academy.readyForFirstTeam(50, 80, 17, 75));
        assertFalse(Academy.readyForFirstTeam(55, 62, 19, 75));
        assertTrue(Academy.wage(500, 50, 85) > Academy.wage(500, 50, 58));
    }
}
