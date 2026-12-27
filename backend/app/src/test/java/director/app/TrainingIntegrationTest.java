package director.app;

import static org.junit.jupiter.api.Assertions.*;

import director.app.match.MatchdayService;
import director.app.model.*;
import director.app.model.Repositories.*;
import director.app.web.TacticController;
import director.app.world.*;
import director.domain.*;
import director.world.training.*;

import org.junit.jupiter.api.*;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.*;

/** Training in a real career: plans, days passing, tactics changing and the match engine receiving the result. */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class TrainingIntegrationTest {
    static ConfigurableApplicationContext app;
    static JdbcTemplate db;
    static TrainingService training;
    static long career;

    @BeforeAll static void start() {
        app = SpringApplication.run(DirectorApplication.class, "--spring.datasource.url=" + TestDb.fresh("football_test_training"), "--server.port=0");
        db = app.getBean(JdbcTemplate.class);
        training = app.getBean(TrainingService.class);
        career = app.getBean(CareerService.class).create("Training", "Test", "England", "BALANCED", db.queryForObject("select id from club where code = 'ARS'", Long.class), 11L).id;
    }

    @AfterAll static void stop() { if (app != null) app.close(); }

    static Career c() { return app.getBean(CareerService.class).get(career); }
    static double familiarity() { return tactic().familiarity(); }
    static TacticController.View tactic() { return app.getBean(TacticController.class).list(career).stream().filter(TacticController.View::active).findFirst().orElseThrow(); }
    static double mean(director.match.TeamSheet s) { return s.execution().values().stream().mapToDouble(x -> (x.buildUp() + x.attack() + x.defence() + x.pressing() + x.transition()) / 5).average().orElseThrow(); }
    static double condition(director.match.TeamSheet s) { return s.starters().stream().mapToDouble(director.match.MatchPlayer::condition).average().orElseThrow(); }
    static void day() { app.getBean(WorldService.class).advance(career, WorldService.Step.DAY); }

    @Test @Order(1) void theManagersChoicesAreUsedAndGuarded() {
        LocalDate today = c().today;
        assertEquals(7, training.view(c()).week().size());
        training.choose(c(), today, List.of(new Session(SessionType.HIGH_PRESS, 90, .9)));
        var first = training.view(c()).week().getFirst();
        assertTrue(first.chosen());
        assertEquals(SessionType.HIGH_PRESS, first.sessions().getFirst().type());
        assertThrows(ApiException.class, () -> training.choose(c(), today.plusDays(30), List.of()));
        long keeper = db.queryForObject("select player_id from career_player cp join player p on p.id = cp.player_id where career_id = ? and cp.club_id = ? and positions like 'GK%' limit 1", Long.class, career, c().clubId);
        assertThrows(ApiException.class, () -> training.develop(c(), keeper, new DevelopmentPlan(null, Position.ST, List.of(), false, null, false, 0)));
        assertThrows(ApiException.class, () -> training.develop(c(), keeper, new DevelopmentPlan(null, null, List.of(), true, null, false, 0)));
        var before = training.view(c());
        day();
        var after = training.view(c());
        var press = director.tactics.understanding.Area.PRESSING_TRIGGERS;
        assertTrue(after.understanding().get(press) > before.understanding().get(press) + .003, "pressing work teaches pressing");
        assertTrue(after.players().stream().mapToDouble(TrainingService.PlayerView::condition).average().orElseThrow() < before.players().stream().mapToDouble(TrainingService.PlayerView::condition).average().orElseThrow() - .02, "and it tires");
        assertEquals(before.players().size(), db.queryForObject("select count(*) from training_log where career_id = ? and day = ?", Integer.class, career, today));
    }

    @Test @Order(2) void trainingTeachesTheTacticAndANewFormationCostsKnowledge() {
        double start = familiarity();
        for (int i = 0; i < 6; i++) day();
        double trained = familiarity();
        assertTrue(trained > start + .01 && trained < start + .15, start + " -> " + trained);

        var api = app.getBean(TacticController.class);
        var t = tactic();
        var ti = t.tactic().instructions();
        String other = t.tactic().formation().equals("3-5-2") ? "4-4-2" : "3-5-2";
        api.update(career, t.id(), new TacticController.Save(t.name(), t.tactic(), List.of(t.starters()), List.of(t.bench())));
        assertEquals(trained, familiarity(), .0002, "saving without changes costs nothing");
        // A second tactic starts from what carries over; the first is not touched.
        var made = api.create(career, new TacticController.Save("Plan B", Formations.tactic(other, ti), List.of(t.starters()), List.of()));
        assertTrue(made.familiarity() < trained - .1, "a new shape must be learned: " + made.familiarity());
        assertEquals(trained, familiarity(), .0002);
    }

    @Test @Order(3) void theMatchEngineReceivesEveryPlayersExecutionAndOtherClubsDevelop() {
        String grown = "select coalesce(avg((select sum(value::numeric) from jsonb_each_text(coalesce(cp.training->'progress', '{}')))), 0) from career_player cp join player p on p.id = cp.player_id where cp.career_id = ? and cp.club_id <> ? and p.dob ";
        // The career may already have passed the first of a month, so only the change from here on counts.
        double youngBefore = db.queryForObject(grown + "> '2005-07-01'", Double.class, career, c().clubId), oldBefore = db.queryForObject(grown + "< '1993-07-01'", Double.class, career, c().clubId);
        double ability = db.queryForObject("select avg(ability) from career_player where career_id = ?", Double.class, career);
        long took = 0;
        int months = 0;
        for (int i = 0; i < 40 && months == 0; i++) {
            int m = c().today.getMonthValue();
            long t0 = System.nanoTime();
            var a = app.getBean(WorldService.class).advance(career, WorldService.Step.DAY);
            took = (System.nanoTime() - t0) / 1_000_000;
            if (a.userFixture() != null) {
                var f = app.getBean(ResultService.class).fixture(a.userFixture());
                var p = app.getBean(MatchdayService.class).prepare(c(), List.of(f), true).getFirst();
                var mine = f.homeId() == c().clubId ? p.home() : p.away();
                var theirs = f.homeId() == c().clubId ? p.away() : p.home();
                assertEquals(mine.starters().size() + mine.bench().size(), mine.execution().size());
                assertEquals(theirs.starters().size() + theirs.bench().size(), theirs.execution().size());
                System.out.printf("average execution before the match %.3f, opponents %.3f, familiarity %.3f%n", mean(mine), mean(theirs), mine.familiarity());
                assertEquals(mean(theirs), mean(mine), .08, "a settled user team has no built-in advantage");
                double fresh = condition(mine), rival = condition(theirs);
                System.out.printf("condition at kick-off %.3f, opponents %.3f%n", fresh, rival);
                assertEquals(rival, fresh, .06);
                app.getBean(director.app.match.LiveMatchService.class).instant(career, a.userFixture());
            }
            if (c().today.getMonthValue() != m) months++;
        }
        assertEquals(1, months);
        System.out.printf("the day that also develops every other club took %d ms%n", took);
        double young = db.queryForObject(grown + "> '2005-07-01'", Double.class, career, c().clubId) - youngBefore, old = db.queryForObject(grown + "< '1993-07-01'", Double.class, career, c().clubId) - oldBefore;
        System.out.printf("attribute points per rival player in a month, all attributes together: under 21 %.2f, over 33 %.2f%n", young, old);
        assertTrue(young > 0 && old < 0);
        assertEquals(ability, db.queryForObject("select avg(ability) from career_player where career_id = ?", Double.class, career), .5, "a month changes little");
    }

    @Test @Order(4) void aReportComesAfterEveryRoundOfSessions() {
        LocalDate last = training.view(c()).report().day();
        Map<Long, Double> start = new HashMap<>();
        db.query("select player_id, since from training_rating", rs -> { start.put(rs.getLong(1), rs.getDouble(2)); });
        var v = training.view(c());
        for (int i = 0; i < 40 && Objects.equals(v.report().day(), last); i++) {
            var fixture = app.getBean(WorldService.class).advance(career, WorldService.Step.DAY).userFixture();
            if (fixture != null) app.getBean(director.app.match.LiveMatchService.class).instant(career, fixture);
            v = training.view(c());
        }
        assertTrue(!Objects.equals(v.report().day(), last) && v.report().done() < v.report().every());
        for (var p : v.players()) if (start.containsKey(p.id()) && p.change() != null) assertEquals(p.rating() - start.get(p.id()), p.change(), .02, p.name());
        var change = v.players().stream().filter(p -> p.change() != null).mapToDouble(TrainingService.PlayerView::change).summaryStatistics();
        System.out.println("rating change in one report: " + change + ", since the start " + v.players().stream().mapToDouble(TrainingService.PlayerView::total).summaryStatistics());
        assertTrue(change.getMax() > .01 && change.getMax() < 2 && change.getMin() > -2);
    }
}
