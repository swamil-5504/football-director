package director.world.training;

import static org.junit.jupiter.api.Assertions.*;

import director.domain.*;
import director.tactics.understanding.*;
import director.world.squad.Ability;
import director.world.training.Microcycle.*;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.*;

class TrainingTest {
    static final LocalDate SUNDAY = LocalDate.of(2026, 8, 16);
    static final Tactic T433 = Formations.tactic("4-3-3", TeamInstructions.balanced());
    static final List<Coach> GOOD = List.of(new Coach(1, "A", .8, .8, .7, .7, .3, .8), new Coach(2, "B", .5, .6, .8, .5, .8, .5)), POOR = List.of(new Coach(3, "C", .2, .2, .2, .2, .1, .1));
    static final Set<Facility> ALL = EnumSet.allOf(Facility.class);

    static TrainingGround.Club club(List<Coach> staff) { return new TrainingGround.Club(staff, Complexity.of(T433, 0), .8); }

    static Trainee player(int age, int level, double potential, double professionalism) {
        return Trainee.of(age * 100L + level, age, Position.CM, Attributes.flat(level, 10), potential, professionalism, Workload.settled(), Understanding.uniform(.4));
    }

    record Run(Trainee player, int injuries, double trainingLoad, double matchdayCondition) {}

    /** Trains for some weeks with a match every {@code every} days. Injuries are counted but do not stop the player, to compare exposure fairly. */
    static Run train(Trainee t, int days, int every, int minutes, DevelopmentPlan plan, List<Coach> staff, List<Session> ignoringThePlanner, long seed) {
        var fixtures = new ArrayList<Fixture>();
        for (int i = every - 1; i < days + 10; i += every) fixtures.add(new Fixture(SUNDAY.plusDays(i), 0));
        var rng = new SplittableRandom(seed);
        int injuries = 0;
        double worked = 0, ready = 0;
        int matches = 0;
        for (Day d : Microcycle.plan(SUNDAY, days, SUNDAY.minusDays(1), fixtures, .95, List.of(), ALL)) {
            if (d.match()) {
                var w = t.workload();
                ready += w.condition();
                matches++;
                t = with(t, new Workload(w.acute(), w.chronic(), Math.max(.2, w.condition() - .28 * minutes / 90), w.daysSinceInjury(), w.pastInjuries()));
            }
            var sessions = ignoringThePlanner != null && !d.match() ? ignoringThePlanner : d.sessions();
            var o = TrainingGround.day(t, sessions, d.match() ? minutes : 0, plan, club(staff), rng);
            if (o.injuredIn() != null) injuries++;
            t = new Trainee(o.player().id(), o.player().age(), o.player().position(), o.player().attributes(), o.player().potential(), o.player().professionalism(),
                    new Workload(o.player().workload().acute(), o.player().workload().chronic(), o.player().workload().condition(), 999, 0), o.player().understanding(), o.player().progress(), o.player().positionWork(), o.player().weakFoot(), o.player().traitWork(), false);
            worked += o.load() - (d.match() ? Math.min(1, minutes / 90.0) : 0);
        }
        return new Run(t, injuries, worked, ready / matches);
    }

    static Trainee with(Trainee t, Workload w) {
        return new Trainee(t.id(), t.age(), t.position(), t.attributes(), t.potential(), t.professionalism(), w, t.understanding(), t.progress(), t.positionWork(), t.weakFoot(), t.traitWork(), t.injured());
    }

    /** Ability including unfinished points, which the whole-number attributes hide. */
    static double ability(Trainee t) {
        double s = 0;
        var keys = Ability.keyAttributes(t.position());
        for (Attr a : keys) s += t.progress().getOrDefault(a, 0.0);
        return Ability.in(t.attributes(), t.position()) + s / keys.size();
    }

    @Test void aNormalWeekFollowsTheMatchCycle() {
        var week = Microcycle.plan(SUNDAY, 7, SUNDAY.minusDays(1), List.of(new Fixture(SUNDAY.plusDays(6), 0)), .95, List.of(), ALL);
        assertEquals(SessionType.RECOVERY, week.getFirst().sessions().getFirst().type());
        assertTrue(week.get(6).match());
        double hardest = week.stream().mapToDouble(Day::load).max().orElseThrow();
        assertTrue(week.get(3).load() == hardest || week.get(2).load() == hardest, "the load peaks in midweek");
        assertTrue(week.get(5).load() < .6 * hardest, "light the day before");
        assertTrue(week.get(5).sessions().stream().anyMatch(s -> s.type() == SessionType.SET_PIECE_PRACTICE));
        assertTrue(week.get(4).sessions().stream().anyMatch(s -> s.type() == SessionType.OPPONENT_PREPARATION));
    }

    @Test void theScheduleAdaptsToCongestionTravelTirednessAndFacilities() {
        var saturday = new Fixture(SUNDAY.plusDays(6), 0);
        var busy = Microcycle.plan(SUNDAY, 7, SUNDAY.minusDays(1), List.of(new Fixture(SUNDAY.plusDays(2), 0), saturday), .95, List.of(), ALL);
        var normal = Microcycle.plan(SUNDAY, 7, SUNDAY.minusDays(1), List.of(saturday), .95, List.of(), ALL);
        assertTrue(load(busy) < .6 * load(normal), load(busy) + " v " + load(normal));
        assertTrue(load(Microcycle.plan(SUNDAY, 7, SUNDAY.minusDays(1), List.of(saturday), .75, List.of(), ALL)) < .9 * load(normal), "tired squads train less");
        var away = Microcycle.plan(SUNDAY, 9, SUNDAY.minusDays(3), List.of(new Fixture(SUNDAY, 2500), new Fixture(SUNDAY.plusDays(7), 0)), .95, List.of(), ALL);
        assertEquals("Recovery after a long journey", away.get(2).note());
        assertTrue(normal.stream().flatMap(d -> d.sessions().stream()).anyMatch(s -> s.type() == SessionType.CONDITIONING));
        assertTrue(Microcycle.plan(SUNDAY, 7, SUNDAY.minusDays(1), List.of(saturday), .95, List.of(), Set.of()).stream().flatMap(d -> d.sessions().stream()).noneMatch(s -> s.type() == SessionType.CONDITIONING), "no gym, no gym work");
        assertEquals(SessionType.HIGH_PRESS, Microcycle.tactical(List.of(Area.PRESSING_TRIGGERS), 0));
    }

    @Test void thePlanIsTheSameHoweverFarAheadItIsMadeAndPreseasonIsVaried() {
        var next = List.of(new Fixture(SUNDAY.plusDays(13), 0), new Fixture(SUNDAY.plusDays(17), 0));
        for (LocalDate last : new LocalDate[]{null, SUNDAY.minusDays(1)}) {
            var ahead = Microcycle.plan(SUNDAY, 13, last, next, .95, List.of(), ALL);
            for (int i = 0; i < 13; i++) assertEquals(ahead.get(i), Microcycle.plan(SUNDAY.plusDays(i), 1, last, next, .95, List.of(), ALL).getFirst());
            assertTrue(ahead.stream().flatMap(d -> d.sessions().stream()).map(Session::type).filter(t -> t.category == SessionType.Category.TACTICAL).distinct().count() >= 3, "varied tactical work");
            assertTrue(ahead.stream().anyMatch(d -> d.load() == 0), "a day off");
        }
    }

    static double load(List<Day> days) { return days.stream().mapToDouble(Day::load).sum(); }

    @Test void tacticalTrainingImprovesExecution() {
        Trainee before = player(25, 72, 74, .7), after = train(before, 42, 7, 90, DevelopmentPlan.NONE, GOOD, null, 1).player(), bad = train(before, 42, 7, 90, DevelopmentPlan.NONE, POOR, null, 1).player();
        Complexity c = Complexity.of(T433, 0);
        BuyIn b = BuyIn.of(BuyIn.Factors.neutral());
        double e0 = Execution.of(before.understanding(), Learner.of(before.attributes()), b, c).attack(), e1 = Execution.of(after.understanding(), Learner.of(after.attributes()), b, c).attack();
        System.out.printf("understanding %.2f -> %.2f (poor staff %.2f), execution %.2f -> %.2f%n", before.understanding().average(), after.understanding().average(), bad.understanding().average(), e0, e1);
        assertTrue(e1 > e0 + .05);
        assertTrue(after.understanding().average() > bad.understanding().average() + .02);
    }

    @Test void heavyWorkTiresAndRecoveryRestores() {
        Attributes a = Attributes.flat(70, 10);
        Workload w = Workload.settled(), hard = w;
        for (int i = 0; i < 6; i++) hard = hard.day(.9, 0, a, 25);
        Workload rested = hard, trained = hard;
        for (int i = 0; i < 2; i++) { rested = rested.day(0, 1, a, 25); trained = trained.day(.5, 0, a, 25); }
        assertTrue(hard.condition() < .85, "condition " + hard.condition());
        assertTrue(rested.readiness() > hard.readiness() + .05 && rested.readiness() > trained.readiness());
        assertTrue(hard.day(0, 1, a, 25).condition() > hard.day(0, 1, a, 36).condition(), "older players recover more slowly");
        Workload idle = w;
        for (int i = 0; i < 40; i++) idle = idle.day(0, 1, a, 25);
        assertTrue(idle.condition() > .99 && idle.readiness() < .85, "rested but out of rhythm: " + idle.readiness());
    }

    @Test void injuryRiskCombinesManyCauses() {
        Attributes a = Attributes.flat(70, 10);
        double normal = Workload.settled().injuryRisk(.5, a, 25);
        assertTrue(normal > .0003 && normal < .003, "ordinary session " + normal);
        assertTrue(new Workload(.40, .40, .65, 999, 0).injuryRisk(.5, a, 25) > 1.5 * normal, "tired");
        assertTrue(new Workload(.80, .40, .97, 999, 0).injuryRisk(.5, a, 25) > 1.5 * normal, "sudden increase");
        assertTrue(new Workload(.80, .80, .97, 999, 0).injuryRisk(.5, a, 25) < 1.1 * normal, "the same load is safe for a body used to it");
        assertTrue(new Workload(.40, .40, .97, 3, 1).injuryRisk(.5, a, 25) > 1.5 * normal, "just back");
        assertTrue(Workload.settled().injuryRisk(.5, a, 35) > normal);
        assertTrue(Workload.settled().injuryRisk(.5, a.with(Attr.NATURAL_FITNESS, 95), 25) < normal);
    }

    @Test void badlyManagedWorkloadsCauseMoreInjuries() {
        // Hard work every day whatever the fixtures say. The coaches still hold back exhausted players.
        var flogging = List.of(new Session(SessionType.HIGH_PRESS, 90, .95), new Session(SessionType.SPEED_WORK, 40, .95));
        double managed = 0, reckless = 0, loadManaged = 0, loadReckless = 0, readyManaged = 0, readyReckless = 0;
        int n = 1500;
        for (int i = 0; i < n; i++) {
            var m = train(player(27, 70, 72, .7), 84, 7, 90, DevelopmentPlan.NONE, GOOD, null, i);
            var r = train(player(27, 70, 72, .7), 84, 7, 90, DevelopmentPlan.NONE, GOOD, flogging, i);
            managed += m.injuries(); reckless += r.injuries();
            loadManaged += m.trainingLoad(); loadReckless += r.trainingLoad();
            readyManaged += m.matchdayCondition() / n; readyReckless += r.matchdayCondition() / n;
        }
        System.out.printf("injuries per player in 12 weeks: managed %.3f, reckless %.3f; per unit of load %.4f v %.4f; matchday condition %.2f v %.2f%n", managed / n, reckless / n, managed / loadManaged, reckless / loadReckless, readyManaged, readyReckless);
        assertTrue(reckless / loadReckless > 1.4 * managed / loadManaged, "each unit of work is more dangerous, not just the total");
        assertTrue(readyManaged > .88 && readyReckless < readyManaged - .08);
        assertTrue(managed / n > .01 && managed / n < .15);
    }

    @Test void developmentIsGradualAndDependsOnThePerson() {
        double kid = gain(player(18, 60, 80, .8), GOOD, 60), lazy = gain(player(18, 60, 80, .2), GOOD, 60), badly = gain(player(18, 60, 80, .8), POOR, 60), benched = gain(player(18, 60, 80, .8), GOOD, 0),
                finished = gain(player(18, 60, 61, .8), GOOD, 60), prime = gain(player(27, 75, 78, .7), GOOD, 80), old = gain(player(35, 75, 78, .7), GOOD, 70);
        System.out.printf("ability gained in a year: talent %.1f, lazy %.1f, poor staff %.1f, no matches %.1f, no potential %.1f, prime %.1f, veteran %.1f%n", kid, lazy, badly, benched, finished, prime, old);
        assertTrue(kid > 2 && kid < 8, "talent " + kid);
        assertTrue(lazy < .8 * kid && badly < .8 * kid && benched < .85 * kid && finished < .4 * kid);
        assertTrue(prime >= 0 && prime < 2, "prime " + prime);
        assertTrue(old < 0 && old > -4, "veteran " + old);
    }

    /** Rival clubs recover by a simple daily rule in the database; a normal schedule must leave the user's team neither behind nor ahead. */
    @Test void aSensibleScheduleKeepsPaceWithOtherClubs() {
        var gaps = new ArrayList<Double>();
        for (int every : new int[]{3, 4, 7}) {
            double mine = 0;
            for (int i = 0; i < 30; i++) mine += train(player(26, 70, 72, .7), 84, every, 90, DevelopmentPlan.NONE, GOOD, null, i).matchdayCondition() / 30;
            double c = .97, rival = 0;
            int n = 0;
            for (int d = 0; d < 84; d++) {
                if (d % every == every - 1) { rival += c; n++; c = Math.max(.2, c - .28); }
                c = Workload.rivalRecovery(c, 70);
            }
            System.out.printf("match every %d days: matchday condition %.3f, rivals %.3f%n", every, mine, rival / n);
            gaps.add(Math.abs(mine - rival / n));
        }
        assertTrue(gaps.stream().allMatch(g -> g < .035), gaps.toString());
    }

    static double gain(Trainee t, List<Coach> staff, int minutes) { return ability(train(t, 330, 7, minutes, DevelopmentPlan.NONE, staff, null, 5).player()) - ability(t); }

    @Test void individualPlansMoveWhatTheyAimAt() {
        Trainee t = player(20, 62, 80, .8);
        var plan = new DevelopmentPlan(null, Position.DM, List.of(Attr.TACKLING), false, null, false, 0);
        Trainee with = train(t, 180, 7, 60, plan, GOOD, null, 3).player(), without = train(t, 180, 7, 60, DevelopmentPlan.NONE, GOOD, null, 3).player();
        double focus = points(with, Attr.TACKLING) - points(without, Attr.TACKLING);
        System.out.printf("half a year on tackling: +%.1f more than without; new position %.2f%n", focus, with.positionWork().get(Position.DM));
        assertTrue(focus > .4 && focus < 6, "focus " + focus);
        double start = Position.CM.familiarityWith(Position.DM);
        assertTrue(with.positionWork().get(Position.DM) > start + .03 && with.positionWork().get(Position.DM) < 1);
        assertTrue(train(t, 90, 7, 60, new DevelopmentPlan(null, null, List.of(), true, "Shoots from distance", false, 0), GOOD, null, 3).player().weakFoot() > t.weakFoot());
        assertThrows(IllegalArgumentException.class, () -> new DevelopmentPlan(null, null, List.of(Attr.PASSING, Attr.VISION, Attr.TACKLING, Attr.HEADING), false, null, false, 0));
    }

    static double points(Trainee t, Attr a) { return t.attributes().get(a) + t.progress().getOrDefault(a, 0.0); }

    @Test void coachesProtectTiredAndInjuredPlayers() {
        var sessions = List.of(new Session(SessionType.HIGH_PRESS, 75, .8));
        var rng = new SplittableRandom(1);
        Trainee fresh = player(25, 70, 75, .7), tired = with(fresh, new Workload(.5, .4, .65, 999, 0));
        assertTrue(TrainingGround.day(tired, sessions, 0, DevelopmentPlan.NONE, club(GOOD), rng).load() < TrainingGround.day(fresh, sessions, 0, DevelopmentPlan.NONE, club(GOOD), rng).load());
        Trainee hurt = new Trainee(1, 25, Position.CM, fresh.attributes(), 75, .7, fresh.workload(), fresh.understanding(), Map.of(), Map.of(), .3, 0, true);
        var o = TrainingGround.day(hurt, sessions, 0, DevelopmentPlan.NONE, club(GOOD), rng);
        assertEquals(0, o.load());
        assertEquals(0, o.attended());
    }
}
