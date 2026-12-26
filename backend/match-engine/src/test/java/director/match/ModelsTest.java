package director.match;

import static director.match.Models.*;
import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ModelsTest {
    @Test void xgFallsWithDistanceAndNarrowAngles() {
        double close = xg(98, 34, false, 0, 0, 0, Chance.OPEN_PLAY), spot = xg(94, 34, false, 0, 0, 0, Chance.OPEN_PLAY), edge = xg(87, 34, false, 0, 0, 0, Chance.OPEN_PLAY),
                far = xg(77, 34, false, 0, 0, 0, Chance.OPEN_PLAY), byline = xg(103, 20, false, 0, 0, 0, Chance.OPEN_PLAY);
        assertTrue(close > spot && spot > edge && edge > far);
        assertTrue(byline < spot / 2);
        // Unmarked with a clear view, and then with the pressure and bodies of an ordinary chance.
        assertEquals(.27, spot, .05);
        assertEquals(.17, xg(94, 34, false, .5, 1, 0, Chance.OPEN_PLAY), .04);
        assertTrue(far < .04);
    }

    @Test void xgReflectsContextNotOutcome() {
        double free = xg(94, 34, false, 0, 0, 0, Chance.OPEN_PLAY);
        assertTrue(xg(94, 34, true, 0, 0, 0, Chance.OPEN_PLAY) < free, "headers are harder");
        assertTrue(xg(94, 34, false, .8, 0, 0, Chance.OPEN_PLAY) < free, "pressure hurts");
        assertTrue(xg(94, 34, false, 0, 3, 0, Chance.OPEN_PLAY) < free, "bodies in the way hurt");
        assertTrue(xg(94, 34, false, 0, 0, 1, Chance.OPEN_PLAY) > free, "an exposed goal helps");
        assertEquals(.77, xg(94, 34, false, 1, 5, 0, Chance.PENALTY));
    }

    @Test void finishersAndKeepersShiftTheChanceNotTheXg() {
        assertEquals(.3, goalChance(.3, 0, 0), 1e-9);
        assertTrue(goalChance(.3, 1, 0) > .3 && goalChance(.3, 0, 1) < .3);
    }

    @Test void passingDependsOnSkillDistancePressureAndType() {
        double base = passExecution(0, 15, 0, 0, false, false);
        assertTrue(base > .95);
        assertTrue(passExecution(1, 15, 0, 0, false, false) > base);
        assertTrue(passExecution(0, 40, 0, 0, false, false) < base);
        assertTrue(passExecution(0, 15, 1, 0, false, false) < base);
        assertTrue(passExecution(0, 15, 0, 1, false, false) < base);
        assertTrue(passExecution(0, 30, 0, 0, true, true) < passExecution(0, 30, 0, 0, false, false));
    }

    @Test void interceptionNeedsArrivingInTime() {
        assertTrue(interception(-.5, 0) > interception(0, 0) && interception(0, 0) > interception(.5, 0));
        assertTrue(interception(1.2, 1) < .01);
        assertTrue(interception(-.3, 1) > interception(-.3, -1));
    }

    @Test void threatRisesTowardsGoalAndCentre() {
        assertTrue(threat(95, 34) > threat(80, 34) && threat(80, 34) > threat(50, 34) && threat(50, 34) > threat(15, 34));
        assertTrue(threat(90, 34) > threat(90, 5));
        assertEquals(threat(90, 20), threat(90, 48), 1e-12);
    }

    @Test void sprintingCostsFarMoreThanJogging() {
        assertTrue(energyCost(1, 0, false) > 5 * energyCost(.4, 0, false));
        assertTrue(energyCost(.8, 1, false) < energyCost(.8, -1, false));
        assertTrue(energyCost(.8, 0, true) > energyCost(.8, 0, false));
    }
}
