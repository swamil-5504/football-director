package director.app;

import static org.junit.jupiter.api.Assertions.*;

import director.analytics.PlayerProfile.Group;
import director.app.match.LiveMatchService;
import director.app.model.*;
import director.app.world.*;
import director.app.world.AnalyticsService.*;
import director.domain.Role;

import org.junit.jupiter.api.*;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.*;

/** Every figure in the data hub must be traceable to stored matches. */
class AnalyticsIntegrationTest {
    static ConfigurableApplicationContext app;
    static JdbcTemplate db;
    static AnalyticsService hub;
    static Career career;

    @BeforeAll static void start() {
        app = SpringApplication.run(DirectorApplication.class, "--spring.datasource.url=" + TestDb.fresh("football_test_hub"), "--server.port=0");
        db = app.getBean(JdbcTemplate.class);
        hub = app.getBean(AnalyticsService.class);
        career = app.getBean(CareerService.class).create("Hub", "Test", "England", "BALANCED", db.queryForObject("select id from club where code = 'ARS'", Long.class), 5L);
        var world = app.getBean(WorldService.class);
        for (int i = 0; i < 7; i++) app.getBean(LiveMatchService.class).instant(career.id, world.advance(career.id, WorldService.Step.NEXT_MATCH).userFixture());
        career = app.getBean(CareerService.class).get(career.id);
    }

    @AfterAll static void stop() { if (app != null) app.close(); }

    static double n(String sql, Object... a) { return db.queryForObject(sql, Double.class, a); }

    static Filter filter(Group g, Integer maxAge, Role role, Long like, String sort) { return new Filter(g, null, null, maxAge, null, role, like, 2026, 2026, 180, sort, 50); }

    @Test void teamFiguresMatchTheStoredResults() {
        var t = hub.team(career, career.clubId, 2026);
        assertEquals(7, t.form().size() - t.form().stream().filter(f -> !f.competition().equals("Premier League")).count(), 2);
        String mine = "from match_result r join fixture f on f.id = r.fixture_id join competition_season s on s.id = f.season_id join competition k on k.id = s.competition_id where k.type = 'LEAGUE' and s.career_id = " + career.id + " and ";
        double xg = n("select avg(case when home_id = ? then home_xg else away_xg end) " + mine + "(home_id = ? or away_id = ?)", career.clubId, career.clubId, career.clubId);
        var m = t.profile().metrics().stream().filter(x -> x.id().equals("xg")).findFirst().orElseThrow();
        assertEquals(xg, m.value(), .006);
        assertEquals(20, m.teams());
        assertTrue(m.rank() >= 1 && m.rank() <= 20);
        t.profile().metrics().forEach(x -> System.out.printf("%-34s %8.2f  league %8.2f  rank %d%n", x.label(), x.value(), x.average(), x.rank()));
        t.profile().advice().forEach(a -> System.out.println("advice: " + a.title() + " [" + a.evidence() + "]"));
        assertThrows(ApiException.class, () -> hub.team(career, career.clubId, 2031));
    }

    @Test void theCompetitionListOpensAndMarksTheUsersOwn() {
        var list = app.getBean(director.app.web.CompetitionController.class).list(career.id);
        assertEquals(1, list.stream().filter(k -> "LEAGUE".equals(k.get("type")) && Boolean.TRUE.equals(k.get("mine"))).count());
        assertTrue(list.stream().anyMatch(k -> Boolean.FALSE.equals(k.get("mine"))));
    }

    @Test void playerSearchComparesLikeWithLike() {
        var forwards = hub.players(career, filter(Group.FORWARD, null, null, null, "xg"));
        assertTrue(forwards.size() > 10 && forwards.stream().allMatch(r -> r.profile().group() == Group.FORWARD));
        var top = forwards.getFirst();
        double per90 = n("select sum(m.xg) * 90.0 / sum(m.minutes) from player_match m join competition_season s on s.id = m.season_id where s.career_id = ? and m.player_id = ?", career.id, top.id());
        assertEquals(per90, top.profile().values().get("xg"), .001);
        assertTrue(top.profile().percentiles().get("xg") > 90);
        System.out.println("best forward by xG: " + top);
        assertTrue(hub.players(career, filter(Group.GOALKEEPER, null, null, null, "goalsPrevented")).stream().noneMatch(r -> r.profile().percentiles().containsKey("goals")));
        assertTrue(hub.players(career, filter(Group.MIDFIELDER, 21, null, null, null)).stream().allMatch(r -> r.age() <= 21));
        var makers = hub.players(career, filter(Group.MIDFIELDER, null, Role.DEEP_LYING_PLAYMAKER, null, null));
        assertTrue(makers.getFirst().roleSuitability() >= makers.getLast().roleSuitability() && makers.getFirst().roleSuitability() > 50, makers.getFirst().toString());
        var like = hub.players(career, filter(null, null, null, top.id(), null));
        assertTrue(like.stream().allMatch(r -> r.id() != top.id() && r.profile().group() == Group.FORWARD) && like.getFirst().similarity() > 50);
        assertThrows(ApiException.class, () -> hub.players(career, filter(Group.FORWARD, null, null, null, "nonsense")));
        var two = hub.compare(career, List.of(top.id(), forwards.get(1).id()), 2025, 2026);
        assertEquals(List.of(2026), two.getFirst().seasons().stream().map(Season::season).toList(), "only seasons that were played");
        assertThrows(ApiException.class, () -> hub.compare(career, List.of(top.id()), 2026, 2026));
    }

    @Test void mapsShowEveryRecordedAction() {
        var all = hub.maps(career, 2026, null);
        assertEquals(7, all.matches());
        assertEquals(n("select sum(shots) from player_match m join competition_season s on s.id = m.season_id where s.career_id = ? and m.club_id = ? ", career.id, career.clubId), all.shots().size());
        assertTrue(all.pressing().stream().allMatch(p -> p.x() > 52.5) && !all.pressing().isEmpty() && !all.entries().isEmpty() && !all.defending().isEmpty());
        assertTrue(all.average().size() >= 11 && Arrays.stream(all.heat()).sum() > 0);
        long someone = all.shots().getFirst().player();
        var one = hub.maps(career, 2026, someone);
        assertTrue(one.shots().stream().allMatch(p -> p.player() == someone) && Arrays.stream(one.heat()).sum() < Arrays.stream(all.heat()).sum());
        assertEquals(1, one.average().size());
        double threat = n("select avg(t) from (select sum(threat) t from player_match group by fixture_id, club_id) x"), pressed = n("select sum(pressed_passes)::float / sum(passes) from player_match"), held = n("select sum(pressed_completed)::float / sum(pressed_passes) from player_match");
        System.out.printf("per team and match: threat added %.2f; passes under pressure %.0f%%, completed %.0f%%%n", threat, pressed * 100, held * 100);
        assertTrue(threat > .3 && threat < 6 && pressed > .03 && pressed < .7);
    }
}
