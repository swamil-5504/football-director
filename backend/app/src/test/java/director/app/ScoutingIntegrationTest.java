package director.app;

import static org.junit.jupiter.api.Assertions.*;

import director.analytics.scouting.*;
import director.app.match.*;
import director.app.model.*;
import director.app.world.*;
import director.domain.*;
import director.match.TeamSheet;

import org.junit.jupiter.api.*;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.*;

/** Scout a real opponent, prepare, play and look back. */
class ScoutingIntegrationTest {
    static ConfigurableApplicationContext app;
    static JdbcTemplate db;
    static ScoutingService scouting;
    static long career;

    @BeforeAll static void start() {
        app = SpringApplication.run(DirectorApplication.class, "--spring.datasource.url=" + TestDb.fresh("football_test_scouting"), "--server.port=0");
        db = app.getBean(JdbcTemplate.class);
        scouting = app.getBean(ScoutingService.class);
        career = app.getBean(CareerService.class).create("Scouting", "Test", "England", "BALANCED", db.queryForObject("select id from club where code = 'ARS'", Long.class), 5L).id;
    }

    @AfterAll static void stop() { if (app != null) app.close(); }

    static Career c() { return app.getBean(CareerService.class).get(career); }
    static long next() { return app.getBean(WorldService.class).advance(career, WorldService.Step.NEXT_MATCH).userFixture(); }
    static void play(long f) { app.getBean(LiveMatchService.class).instant(career, f); }

    static TeamSheet mine(long fixture) {
        var f = app.getBean(ResultService.class).fixture(fixture);
        var p = app.getBean(MatchdayService.class).prepare(c(), List.of(f), true).getFirst();
        return f.homeId() == c().clubId ? p.home() : p.away();
    }

    static double mean(TeamSheet s) { return s.execution().values().stream().mapToDouble(x -> (x.buildUp() + x.attack() + x.defence() + x.pressing() + x.transition()) / 5).average().orElseThrow(); }

    @Test void reportPlanMatchAndReview() {
        long first = next();
        assertEquals(0, scouting.view(c(), first).report().matches(), "nothing is invented before anyone has played");
        play(first);
        for (int i = 0; i < 6; i++) play(next());
        long f = next();
        var v = scouting.view(c(), f);
        System.out.println(v.name() + ", matches analysed " + v.report().matches() + ", latest " + v.report().latest() + ", form " + v.form());
        v.report().findings().forEach(x -> System.out.println("finding [" + x.confidence() + "] " + x.topic() + ": " + x.text() + " (" + x.evidence() + ")"));
        v.report().suggestions().forEach(x -> System.out.println("suggestion [" + x.confidence() + "] " + x.title() + ": " + x.why()));
        v.players().stream().filter(p -> !p.strengths().isEmpty() || !p.weaknesses().isEmpty()).forEach(p -> System.out.println("player " + p));
        assertEquals(v.report().findings().size(), v.answers().size());
        v.answers().forEach(x -> System.out.println("answer " + x));
        assertTrue(v.report().matches() >= 5 && v.report().findings().size() >= 2, "how much stands out depends on the opponent");
        String played = db.queryForObject("select mode() within group (order by x) from (select case when f.home_id = ? then home_pattern else away_pattern end ->> 'formation' x from match_detail d join fixture f on f.id = d.fixture_id where f.home_id = ? or f.away_id = ?) q", String.class, v.club(), v.club(), v.club());
        assertEquals(played, v.report().formation());

        var before = mine(f);
        // The suggestions, and what the manager adds until there is enough to rehearse for a difference to show.
        List<Move> moves = new java.util.ArrayList<>(v.report().suggestions().stream().map(Scout.Suggestion::move).toList());
        for (Move m : Move.values()) if (moves.size() < 3 && !moves.contains(m) && moves.stream().noneMatch(m::clashes)) moves.add(m);
        long star = v.players().stream().filter(p -> p.key()).findFirst().orElse(v.players().getFirst()).id();
        assertThrows(ApiException.class, () -> scouting.prepare(c(), f, List.of(Move.ATTACK_LEFT, Move.ATTACK_RIGHT), null));
        assertThrows(ApiException.class, () -> scouting.prepare(c(), f, List.of(), before.starters().getFirst().id()));
        scouting.prepare(c(), f, moves, star);
        var after = mine(f);
        assertNotEquals(before.tactic().instructions(), after.tactic().instructions(), "the plan reaches the match");
        assertTrue(after.tactic().slots().stream().anyMatch(s -> s.instructions().contains(PlayerInstruction.MARK_TIGHTER)));
        db.update("update seat set preparation = 0 where career_id = ?", career);
        double unprepared = mean(mine(f));
        db.update("update seat set preparation = 1 where career_id = ?", career);
        double prepared = mean(mine(f));
        System.out.printf("execution: normal tactic %.3f, plan without preparation %.3f, with %.3f%n", mean(before), unprepared, prepared);
        assertTrue(prepared > unprepared + .003 && unprepared < mean(before));
        scouting.prepare(c(), f, List.of(), null);
        assertEquals(before.tactic(), mine(f).tactic(), "the manager can reject everything");
        scouting.prepare(c(), f, moves, star);

        assertThrows(ApiException.class, () -> scouting.review(c(), f));
        play(f);
        assertThrows(ApiException.class, () -> scouting.prepare(c(), f, List.of(), null));
        var r = scouting.review(c(), f);
        System.out.println("review: " + r.review().summary());
        r.review().findings().forEach(x -> System.out.println("  " + x.verdict() + " " + x.finding().text() + " - " + x.actual()));
        r.review().moves().forEach(x -> System.out.println("  " + x));
        assertEquals(moves.size(), r.review().moves().size());
        assertFalse(r.review().findings().isEmpty());
        assertEquals(v.report(), r.report(), "the review uses what was known before the match");
        assertTrue(scouting.review(c(), first).review().findings().isEmpty());
    }
}
