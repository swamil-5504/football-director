package director.app;

import static org.junit.jupiter.api.Assertions.*;

import director.app.match.*;
import director.app.model.*;
import director.app.web.TacticController;
import director.app.world.*;
import director.domain.*;
import director.world.people.*;

import org.junit.jupiter.api.*;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.*;

/** The dressing room in a real career: selection, conversations and tactics have consequences that reach the pitch. */
class DressingRoomIntegrationTest {
    static ConfigurableApplicationContext app;
    static JdbcTemplate db;
    static PeopleService people;
    static long career;

    @BeforeAll static void start() {
        app = SpringApplication.run(DirectorApplication.class, "--spring.datasource.url=" + TestDb.fresh("football_test_people"), "--server.port=0");
        db = app.getBean(JdbcTemplate.class);
        people = app.getBean(PeopleService.class);
        career = app.getBean(CareerService.class).create("People", "Test", "England", "BALANCED", db.queryForObject("select id from club where code = 'ARS'", Long.class), 11L).id;
    }

    @AfterAll static void stop() { if (app != null) app.close(); }

    static Career c() { return app.getBean(CareerService.class).get(career); }

    static double execution(long fixture) {
        var f = app.getBean(ResultService.class).fixture(fixture);
        var p = app.getBean(MatchdayService.class).prepare(c(), List.of(f), true).getFirst();
        return (f.homeId() == c().clubId ? p.home() : p.away()).execution().values().stream().mapToDouble(x -> (x.pressing() + x.transition() + x.defence()) / 3).average().orElseThrow();
    }

    static void leaveOut(TacticController api, TacticController.View t, long star) {
        var squad = app.getBean(SquadService.class).squad(career, c().clubId, c().today).stream().filter(p -> p.id() != star).toList();
        var pick = director.world.squad.SquadSelector.select(t.tactic(), squad);
        api.update(career, t.id(), new TacticController.Save(t.name(), t.tactic(), pick.starters().stream().map(p -> p.id()).toList(), pick.bench().stream().map(p -> p.id()).toList()));
    }

    @Test void selectionAndWordsHaveConsequences() {
        var first = people.view(c());
        System.out.printf("start: cohesion %.2f %s, bonds %d%n", first.cohesion().value(), first.cohesion().reasons(), first.bonds().size());
        assertTrue(first.cohesion().value() > .5 && first.cohesion().value() < .95);
        assertTrue(first.players().stream().allMatch(p -> p.mood().equals("Content")), "nobody starts with a grievance");
        assertFalse(first.players().stream().filter(p -> p.rank() == Squad.Rank.TEAM_LEADER).toList().isEmpty());

        // Leave the best outfield player out of everything.
        var api = app.getBean(TacticController.class);
        var t = api.list(career).stream().filter(TacticController.View::active).findFirst().orElseThrow();
        long star = first.players().stream().filter(p -> p.expects() == Status.STAR || p.expects() == Status.IMPORTANT).map(PeopleService.PlayerView::id)
                .filter(id -> !db.queryForObject("select positions from player where id = ?", String.class, id).startsWith("GK")).findFirst().orElseThrow();
        assertTrue(first.bonds().stream().noneMatch(b -> b.kind() == Squad.Bond.POOR || b.kind() == Squad.Bond.RIVALRY), "nobody starts with an enemy");
        leaveOut(api, t, star);

        Long next = null;
        int played = 0;
        while (played < 9) {
            next = app.getBean(WorldService.class).advance(career, WorldService.Step.NEXT_MATCH).userFixture();
            // Repeat the choice every time; otherwise the player comes in when a starter is injured.
            leaveOut(api, t, star);
            if (played < 8) app.getBean(LiveMatchService.class).instant(career, next);
            played++;
        }
        var later = people.view(c());
        var left = later.players().stream().filter(p -> p.id() == star).findFirst().orElseThrow();
        System.out.println("left out for eight matches: " + left);
        later.events().forEach(e -> System.out.println("event " + e.get("day") + " " + e.get("title") + " - " + e.get("body")));
        assertNotEquals("Content", left.mood());
        assertTrue(left.actualShare() < left.expectedShare() - .3);
        assertTrue(later.players().stream().filter(p -> p.mood().equals("Content")).count() > later.players().size() / 2, "the rest of the squad is not in revolt");

        var answer = people.talk(c(), star, Talk.Topic.PLAYING_TIME, Talk.Tone.PROMISE);
        assertFalse(answer.reasons().isEmpty());
        assertNotNull(people.view(c()).players().stream().filter(p -> p.id() == star).findFirst().orElseThrow().promisedBy());
        assertThrows(IllegalArgumentException.class, () -> people.talk(c(), star, Talk.Topic.PLAYING_TIME, Talk.Tone.PROMISE));

        // The mood reaches the match engine, but only moderately.
        double normal = execution(next);
        String was = db.queryForObject("select jsonb_object_agg(player_id, mind)::text from career_player where career_id = ? and club_id = ?", String.class, career, c().clubId);
        assertNotNull(was);
        db.update("update career_player set mind = '{\"trust\":0.1,\"frustration\":0.9,\"playing\":0.2}', morale = 0.2 where career_id = ? and club_id = ?", career, c().clubId);
        db.update("update seat set cohesion = 0.3 where career_id = ?", career);
        double mutiny = execution(next);
        System.out.printf("execution: normal %.3f, dressing room lost %.3f%n", normal, mutiny);
        assertTrue(mutiny < normal - .04 && mutiny > normal - .35);
    }
}
