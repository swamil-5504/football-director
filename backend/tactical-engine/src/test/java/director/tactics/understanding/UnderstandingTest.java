package director.tactics.understanding;

import static org.junit.jupiter.api.Assertions.*;

import director.domain.*;
import director.domain.TeamInstructions.*;
import director.tactics.understanding.Understanding.*;
import org.junit.jupiter.api.Test;

import java.util.*;

class UnderstandingTest {
    static final TeamInstructions BASE = TeamInstructions.balanced();
    static final TeamInstructions COMPLEX = BASE.inPossession(Passing.SHORT, 4, 4, true, false).finalThird(true, false, true, true, Focus.BALANCED)
            .transition(OnLoss.COUNTER_PRESS, OnWin.COUNTER, Distribution.CENTRE_BACKS, false)
            .outOfPossession(Block.HIGH, DefensiveLine.HIGH, 5, 3, true, true, Trap.INSIDE, Marking.MAN, LineBehaviour.STEP_UP);
    static final Tactic SIMPLE_433 = Formations.tactic("4-3-3", BASE);
    static final Learner CLEVER = Learner.of(Attributes.flat(85, 20)), LIMITED = Learner.of(Attributes.flat(48, 20));

    static Attributes with(int flat, Object... kv) {
        Attributes a = Attributes.flat(flat, 10);
        for (int i = 0; i < kv.length; i += 2) a = a.with((Attr) kv[i], (Integer) kv[i + 1]);
        return a;
    }

    static Understanding weeks(int n, Learner w, Complexity c, double coaching) {
        Understanding u = Understanding.uniform(.2);
        for (int i = 0; i < n; i++) u = RecruitmentFit.week(u, w, c, coaching, .8);
        return u;
    }

    @Test void trainingImprovesUnderstandingGraduallyWithDiminishingReturns() {
        Complexity c = Complexity.of(SIMPLE_433, 0);
        double w1 = weeks(1, CLEVER, c, .7).average(), w5 = weeks(5, CLEVER, c, .7).average(), w6 = weeks(6, CLEVER, c, .7).average();
        assertTrue(w1 > .2 && w1 < .4, "one week is not enough: " + w1);
        assertTrue(w6 > w5);
        assertTrue(w6 - w5 < w1 - .2);
        assertTrue(weeks(200, CLEVER, c, 1).average() <= 1);
    }

    @Test void coachingIntelligenceAndSimplicityAllSpeedUpLearning() {
        Complexity simple = Complexity.of(SIMPLE_433, 0), hard = Complexity.of(SIMPLE_433.with(COMPLEX), 0);
        assertTrue(weeks(6, CLEVER, simple, .9).average() > weeks(6, CLEVER, simple, .2).average());
        assertTrue(weeks(6, CLEVER, simple, .7).average() > weeks(6, LIMITED, simple, .7).average());
        assertTrue(weeks(6, CLEVER, simple, .7).average() > weeks(6, CLEVER, hard, .7).average());
    }

    @Test void focusedSessionsTeachTheirSubject() {
        var u = Understanding.uniform(.3).learn(new Lesson(Source.TRAINING, Map.of(Area.PRESSING_TRIGGERS, 1.0), 1, .7, .7), CLEVER, Complexity.of(SIMPLE_433, 0));
        assertTrue(u.level(Area.PRESSING_TRIGGERS) > .35);
        assertEquals(.3, u.level(Area.BUILD_UP), 1e-9);
    }

    @Test void changesCostKnowledgeInProportion() {
        Understanding u = Understanding.uniform(.9);
        assertEquals(.9, u.after(SIMPLE_433, 5, SIMPLE_433, 5).average(), 1e-9, "no change, no loss");
        double tempo = u.after(SIMPLE_433, 5, SIMPLE_433.with(BASE.inPossession(Passing.MIXED, 4, 3, false, false)), 5).average();
        double style = u.after(SIMPLE_433, 5, SIMPLE_433.with(COMPLEX), 5).average();
        var formation = u.after(SIMPLE_433, 5, Formations.tactic("3-5-2", BASE), 5);
        assertTrue(tempo < .9 && tempo > .88, "small tweak: " + tempo);
        assertTrue(style < tempo - .05);
        assertTrue(formation.level(Area.FORMATION) < .6, "new formation: " + formation.level(Area.FORMATION));
        assertEquals(.9, formation.level(Area.SET_PIECES), 1e-9, "set pieces do not depend on the formation");
    }

    @Test void newPositionRoleManagerAndDeparturesAllCost() {
        Understanding u = Understanding.uniform(.9);
        TacticSlot s = SIMPLE_433.slots().get(1);
        Tactic newRole = SIMPLE_433.withSlot(1, new TacticSlot(s.x(), s.y(), Role.INVERTED_WING_BACK, s.duty()));
        double role = u.after(SIMPLE_433, 1, newRole, 1).average(), position = u.after(SIMPLE_433, 1, SIMPLE_433, 9).average();
        assertTrue(role < .9);
        assertTrue(position < role);
        assertTrue(u.afterNewManager().average() < .7);
        assertTrue(u.afterTeammatesLeft(.5).average() < u.afterTeammatesLeft(.1).average());
        assertTrue(u.afterTransfer(SIMPLE_433, 5, SIMPLE_433, 5).average() < u.afterNewManager().average(), "same system, new club, still not settled");
    }

    @Test void paceDoesNotMakeAnInvertedFullBack() {
        TacticSlot s = new TacticSlot(25, 60, Role.INVERTED_FULL_BACK, Duty.SUPPORT);
        var runner = with(68, Attr.ACCELERATION, 95, Attr.SPRINT_SPEED, 95, Attr.PASSING, 50, Attr.DECISIONS, 48);
        var thinker = with(68, Attr.ACCELERATION, 50, Attr.SPRINT_SPEED, 50, Attr.PASSING, 80, Attr.DECISIONS, 80);
        var a = RoleSuitability.of(runner, Position.RB, s, 70);
        var b = RoleSuitability.of(thinker, Position.RB, s, 70);
        assertTrue(b.score() > a.score() + .15, b.score() + " v " + a.score());
        assertEquals(Attr.DECISIONS, a.gaps().getFirst().attribute());
        assertTrue(RoleSuitability.of(thinker, Position.ST, s, 70).score() < b.score());
    }

    @Test void everyRoleHasNeedsWithoutDuplicates() {
        for (Role r : Role.values()) {
            var n = RoleSuitability.needs(r);
            assertNotNull(n, r.name());
            var all = new ArrayList<>(n.essential());
            all.addAll(n.useful());
            assertEquals(all.size(), new HashSet<>(all).size(), r.name());
        }
    }

    @Test void complexityHurtsLimitedPlayersMuchMoreThanCleverOnes() {
        Complexity simple = Complexity.of(SIMPLE_433, 0), hard = Complexity.of(SIMPLE_433.with(COMPLEX), 0);
        assertTrue(hard.overall() > simple.overall() + .15);
        assertTrue(hard.drivers().contains("Pressing triggers"));
        assertTrue(simple.drivers().isEmpty(), simple.drivers().toString());
        BuyIn b = BuyIn.of(BuyIn.Factors.neutral());
        Understanding settled = Understanding.uniform(.9);
        double cleverLoss = Execution.of(settled, CLEVER, b, simple).pressing() - Execution.of(settled, CLEVER, b, hard).pressing();
        double limitedLoss = Execution.of(settled, LIMITED, b, simple).pressing() - Execution.of(settled, LIMITED, b, hard).pressing();
        assertTrue(cleverLoss < .1, "clever: " + cleverLoss);
        assertTrue(limitedLoss > cleverLoss + .15, "limited: " + limitedLoss);
    }

    @Test void buyInAffectsEffortNotKnowledge() {
        var happy = BuyIn.of(new BuyIn.Factors(.8, .9, .9, .9, .7, .9, .8, .5, .5));
        var unhappy = BuyIn.of(new BuyIn.Factors(.3, .2, .1, .4, .3, .2, .3, .3, .3));
        var pro = BuyIn.of(new BuyIn.Factors(.3, .2, .1, .4, .3, .2, .3, .3, .95));
        assertNull(happy.mainDoubt());
        assertEquals("Trust in the manager", unhappy.mainDoubt());
        assertEquals(unhappy.acceptance(), pro.acceptance(), 1e-9);
        assertTrue(pro.commitment() > unhappy.commitment() + .15);
        Complexity c = Complexity.of(SIMPLE_433, 0);
        var u = Understanding.uniform(.9);
        assertEquals(Execution.of(u, CLEVER, happy, c).buildUp(), Execution.of(u, CLEVER, unhappy, c).buildUp(), 1e-9);
        assertTrue(Execution.of(u, CLEVER, happy, c).pressing() > Execution.of(u, CLEVER, unhappy, c).pressing());
    }

    @Test void settledProfessionalIsCloseToTheEngineBaseline() {
        var e = Execution.of(Understanding.uniform(.8), Learner.of(Attributes.flat(70, 20)), BuyIn.of(BuyIn.Factors.neutral()), Complexity.of(SIMPLE_433, 0));
        for (double v : new double[]{e.buildUp(), e.attack(), e.defence(), e.pressing(), e.transition()}) assertEquals(Execution.BASELINE, v, .12, e.toString());
    }

    static Effectiveness view(double understanding, int attributes) {
        var l = new ArrayList<Effectiveness.Selected>();
        for (int i = 0; i < 11; i++) l.add(new Effectiveness.Selected(i, Attributes.flat(attributes, attributes), SIMPLE_433.slots().get(i).position(), Understanding.uniform(understanding), BuyIn.of(BuyIn.Factors.neutral())));
        return Effectiveness.of(SIMPLE_433, l, 0, 70, OptionalDouble.empty());
    }

    @Test void fourMeasurementsStaySeparateAndPhasesExplainThemselves() {
        var strangers = view(.2, 75);
        var settled = view(.95, 75);
        var weak = view(.95, 48);
        assertEquals(strangers.ability(), settled.ability(), 1e-9);
        assertTrue(settled.preparation().isEmpty());
        for (var ph : Effectiveness.PhaseOfPlay.values()) {
            assertEquals(Effectiveness.Grade.STRONG, settled.phases().get(ph).grade(), ph + " " + settled.phases().get(ph));
            assertTrue(strangers.phases().get(ph).score() < settled.phases().get(ph).score());
            assertEquals("Players lack the attributes for it", weak.phases().get(ph).reason());
        }
        assertEquals("Not yet understood well enough", strangers.phases().get(Effectiveness.PhaseOfPlay.BUILD_UP).reason());
    }

    @Test void recruitmentShowsAdaptationTimeAndGaps() {
        var incumbent = RoleSuitability.of(Attributes.flat(66, 10), Position.RB, SIMPLE_433.slots().get(4), 70);
        var u = Understanding.uniform(.8).afterTransfer(Formations.tactic("4-4-2", BASE), 4, SIMPLE_433, 4);
        var clever = RecruitmentFit.of(Attributes.flat(80, 10), Attributes.flat(88, 10), Position.RB, u, SIMPLE_433, 4, incumbent, 70, .6);
        var limited = RecruitmentFit.of(with(80, Attr.DECISIONS, 40, Attr.ANTICIPATION, 40, Attr.CONCENTRATION, 40, Attr.POSITIONING, 40), Attributes.flat(80, 10), Position.RB, u, SIMPLE_433, 4, incumbent, 70, .6);
        int w = clever.adaptationWeeks().orElseThrow();
        System.out.println("adaptation weeks: clever " + w + ", limited " + limited.adaptationWeeks());
        assertTrue(w >= 4 && w <= 20, "weeks " + w);
        assertTrue(limited.adaptationWeeks().orElse(99) > w);
        assertTrue(clever.contribution() > 0);
        assertTrue(clever.potential().score() > clever.current().score());
        assertTrue(clever.gaps().isEmpty());
        assertFalse(limited.gaps().isEmpty());
        assertTrue(clever.styleMatch() > limited.styleMatch());
    }
}
