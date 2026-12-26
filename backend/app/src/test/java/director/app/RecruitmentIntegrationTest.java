package director.app;

import static org.junit.jupiter.api.Assertions.*;

import director.app.model.Career;
import director.app.web.CareerController;
import director.app.world.*;
import director.world.scout.*;
import director.world.scout.Estimate.Confidence;

import org.junit.jupiter.api.*;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.*;

/** Scouts in a real career: searches, single players, growing knowledge and reports that agree with every other screen. */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class RecruitmentIntegrationTest {
    static ConfigurableApplicationContext app;
    static JdbcTemplate db;
    static RecruitmentService recruitment;
    static long career;

    @BeforeAll static void start() {
        app = SpringApplication.run(DirectorApplication.class, "--spring.datasource.url=" + TestDb.fresh("football_test_recruitment"), "--server.port=0");
        db = app.getBean(JdbcTemplate.class);
        recruitment = app.getBean(RecruitmentService.class);
        career = app.getBean(CareerService.class).create("Scouts", "Test", "England", "BALANCED", db.queryForObject("select id from club where code = 'BHA'", Long.class), 21L).id;
    }

    @AfterAll static void stop() { if (app != null) app.close(); }

    static Career c() { return app.getBean(CareerService.class).get(career); }

    static Map<String, Object> page(long player) { return app.getBean(CareerController.class).player(career, player); }

    /** One Monday after another without playing the days between. */
    static void weeks(int n) { for (int i = 0; i < n; i++) recruitment.week(c()); }

    @Test @Order(1) void aSearchFindsPlayersWhoFitTheBrief() {
        assertTrue(recruitment.view(c()).reports().isEmpty());
        long scout = recruitment.view(c()).scouts().getFirst().id();
        var brief = new Brief(List.of("NED1", "BEL1"), List.of(director.domain.Position.ST), 17, 24, 40_000_000L, Brief.Priority.POTENTIAL);
        recruitment.search(c(), scout, brief);
        assertEquals(brief, recruitment.view(c()).scouts().getFirst().brief());
        weeks(4);
        var reports = recruitment.view(c()).reports();
        assertFalse(reports.isEmpty());
        for (var r : reports) {
            assertTrue(Set.of("NED1", "BEL1").contains(r.league()) && r.age() >= 17 && r.age() <= 24 && r.value() <= 40_000_000 && r.positions().contains("ST"), r.toString());
            assertTrue(r.knowledge() < 1 && r.ability().low() < r.ability().high());
        }
        System.out.println("SCOUTING: " + reports.size() + " reports, best: " + reports.getFirst());
    }

    @Test @Order(2) void watchingOnePlayerNarrowsTheEstimate() {
        long scout = recruitment.view(c()).scouts().getLast().id();
        long player = db.queryForObject("select x.player_id from career_player x join club k on k.id = x.club_id where x.career_id = ? and k.code = 'BEV' order by x.ability desc limit 1", Long.class, career);
        double truth = db.queryForObject("select ability from career_player where career_id = ? and player_id = ?", Double.class, career, player);
        var before = (Estimate) page(player).get("abilityRange");
        assertEquals(Confidence.LOW, page(player).get("confidence"));
        recruitment.watch(c(), scout, player);
        assertEquals(player, recruitment.view(c()).scouts().getLast().playerId());
        for (int i = 0; i < 30 && recruitment.view(c()).scouts().getLast().playerId() != null; i++) weeks(1);
        assertNull(recruitment.view(c()).scouts().getLast().playerId(), "a finished job frees the scout");
        var after = (Estimate) page(player).get("abilityRange");
        System.out.println("SCOUTING: true ability " + truth + ", estimate " + before + " became " + after);
        assertTrue(after.high() - after.low() < (before.high() - before.low()) / 2);
        assertTrue(Math.abs(after.middle() - truth) <= 2);
        assertEquals(Confidence.HIGH, page(player).get("confidence"));
        assertTrue(db.queryForObject("select count(*) from news where career_id = ? and kind = 'SCOUTING'", Integer.class, career) > 0);
        // The market and the report show the same numbers as the player's page.
        var report = recruitment.view(c()).reports().stream().filter(r -> r.id() == player).findFirst().orElseThrow();
        assertEquals(after, report.ability());
        assertEquals(after, app.getBean(MarketService.class).assess(c(), player).player().abilityRange());
        recruitment.dismiss(c(), player);
        assertTrue(recruitment.view(c()).reports().stream().noneMatch(r -> r.id() == player));
    }

    @Test @Order(3) void ownPlayersAreKnownExactlyAndWrongRequestsAreRefused() {
        long mine = db.queryForObject("select player_id from career_player where career_id = ? and club_id = ? limit 1", Long.class, career, c().clubId), scout = recruitment.view(c()).scouts().getFirst().id();
        assertEquals(Confidence.CERTAIN, page(mine).get("confidence"));
        assertThrows(ApiException.class, () -> recruitment.watch(c(), scout, mine));
        assertThrows(ApiException.class, () -> recruitment.search(c(), scout, new Brief(List.of("NOWHERE"), null, null, null, null, null)));
        assertThrows(ApiException.class, () -> recruitment.search(c(), -5, new Brief(null, null, null, null, null, null)));
        recruitment.rest(c(), scout);
        assertNull(recruitment.view(c()).scouts().getFirst().since());
    }

    @Test @Order(4) void theWeekRunsWithTheCalendar() {
        long scout = recruitment.view(c()).scouts().getFirst().id();
        recruitment.search(c(), scout, new Brief(List.of(), List.of(), null, null, null, Brief.Priority.READY_NOW));
        int before = db.queryForObject("select count(*) from player_knowledge where career_id = ?", Integer.class, career);
        for (int i = 0; i < 8; i++) app.getBean(WorldService.class).advance(career, WorldService.Step.DAY);
        assertTrue(db.queryForObject("select count(*) from player_knowledge where career_id = ?", Integer.class, career) > before);
    }
}
