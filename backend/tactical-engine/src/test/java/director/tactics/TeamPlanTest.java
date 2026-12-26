package director.tactics;

import static org.junit.jupiter.api.Assertions.*;

import director.domain.*;
import director.domain.TeamInstructions.*;
import org.junit.jupiter.api.Test;

class TeamPlanTest {
    private final TeamInstructions base = TeamInstructions.balanced();

    private TeamPlan plan(String f, TeamInstructions ti) { return new TeamPlan(Formations.tactic(f, ti)); }

    @Test void everyFormationStaysOnThePitchInEveryPhase() {
        for (String f : Formations.names()) {
            TeamPlan p = plan(f, base);
            for (Phase ph : Phase.values()) for (double bx = 0; bx <= 105; bx += 5) for (double by = 0; by <= 68; by += 17) for (int i = 0; i < 11; i++) {
                double x = p.targetX(i, ph, bx), y = p.targetY(i, ph, bx, by);
                assertTrue(x >= 0 && x <= 105 && y >= 0 && y <= 68, f + " " + ph + " slot " + i + " at " + x + "," + y);
            }
            assertEquals(10, java.util.Arrays.stream(p.shape(Phase.ATTACK).label().split("-")).mapToInt(Integer::parseInt).sum());
        }
    }

    @Test void highLineSitsHigherThanDeepLine() {
        var high = plan("4-3-3", base.outOfPossession(Block.HIGH, DefensiveLine.HIGH, 5, 3, false, false, Trap.NONE, Marking.MIXED, LineBehaviour.HOLD));
        var deep = plan("4-3-3", base.outOfPossession(Block.LOW, DefensiveLine.DEEP, 2, 3, false, false, Trap.NONE, Marking.MIXED, LineBehaviour.HOLD));
        assertTrue(high.defensiveLine(70) > deep.defensiveLine(70) + 12);
        assertTrue(high.engageX > deep.engageX + 20, "a low block still contests midfield, but far later than a high one");
    }

    @Test void rolesInTheSameSlotMoveDifferently() {
        Tactic t = Formations.tactic("4-3-3", base);
        TacticSlot s = t.slots().get(1);
        var wb = new TeamPlan(t.withSlot(1, new TacticSlot(s.x(), s.y(), Role.WING_BACK, Duty.ATTACK)));
        var iwb = new TeamPlan(t.withSlot(1, new TacticSlot(s.x(), s.y(), Role.INVERTED_WING_BACK, Duty.SUPPORT)));
        assertTrue(iwb.targetY(1, Phase.ATTACK, 75, 34) > wb.targetY(1, Phase.ATTACK, 75, 34) + 12, "inverted wing-back comes inside");
        assertTrue(wb.targetX(1, Phase.ATTACK, 75) > iwb.targetX(1, Phase.ATTACK, 75), "attacking wing-back goes higher");
        assertEquals(wb.targetX(1, Phase.DEFEND, 40), iwb.targetX(1, Phase.DEFEND, 40), 3, "both defend as full-backs");
    }

    @Test void halfBackDropsBetweenTheCentreBacks() {
        Tactic t = Formations.tactic("4-3-3", base);
        var hb = new TeamPlan(t.withSlot(5, new TacticSlot(36, 34, Role.HALF_BACK, Duty.DEFEND)));
        assertEquals(hb.targetX(2, Phase.BUILD_UP, 16), hb.targetX(5, Phase.BUILD_UP, 16), 5);
    }

    @Test void widthAndDefensiveWidthChangeTheSpread() {
        var wide = plan("4-4-2", base.inPossession(Passing.MIXED, 3, 5, false, false));
        var narrow = plan("4-4-2", base.inPossession(Passing.MIXED, 3, 1, false, false));
        assertTrue(wide.targetY(8, Phase.ATTACK, 70, 34) > narrow.targetY(8, Phase.ATTACK, 70, 34) + 3);
    }
}
