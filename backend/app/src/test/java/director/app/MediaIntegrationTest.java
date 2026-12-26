package director.app;

import static org.junit.jupiter.api.Assertions.*;

import director.app.match.*;
import director.app.model.*;
import director.app.world.*;
import director.world.media.Press.Tone;

import org.junit.jupiter.api.*;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.*;

/** Supporters, stories and press conferences in a real autumn. */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class MediaIntegrationTest {
    static ConfigurableApplicationContext app;
    static JdbcTemplate db;
    static MediaService media;
    static long career;

    @BeforeAll static void start() {
        app = SpringApplication.run(DirectorApplication.class, "--spring.datasource.url=" + TestDb.fresh("football_test_media"), "--server.port=0");
        db = app.getBean(JdbcTemplate.class);
        media = app.getBean(MediaService.class);
        career = app.getBean(CareerService.class).create("Media", "Alex Test", "England", "BALANCED", db.queryForObject("select id from club where code = 'TOT'", Long.class), 8L).id;
    }

    @AfterAll static void stop() { if (app != null) app.close(); }

    static Career c() { return app.getBean(CareerService.class).get(career); }
    static double mood(long club) { return db.queryForObject("select mood from club_state where career_id = ? and club_id = ?", Double.class, career, club); }

    @Test @Order(1) void aSeasonIsAccompaniedByTrueStories() {
        assertNull(media.conference(c()), "nothing to talk about ten days before the first match");
        Set<String> topics = new TreeSet<>();
        int n = 0;
        for (Long f = app.getBean(WorldService.class).advance(career, WorldService.Step.NEXT_MATCH).userFixture(); c().today.isBefore(LocalDate.of(2026, 11, 20)); f = app.getBean(WorldService.class).advance(career, WorldService.Step.NEXT_MATCH).userFixture()) {
            var before = media.conference(c());
            assertEquals("BEFORE", before.stage());
            assertEquals(f, before.fixtureId());
            assertEquals(before, media.conference(c()), "the same questions when opened again");
            double was = mood(c().clubId);
            app.getBean(LiveMatchService.class).instant(career, f);
            assertTrue(Math.abs(mood(c().clubId) - was) < .1, "no match turns the mood around");
            var after = media.conference(c());
            assertEquals("AFTER", after.stage());
            assertFalse(after.questions().isEmpty());
            for (var p : List.of(before, after)) for (var q : p.questions()) { topics.add(q.topic()); if (n < 14 || n % 9 == 0) System.out.println("asked " + p.stage() + " " + q.journalist() + ": " + q.text()); n++; }
            Tone tone = Tone.values()[n % 6];
            var done = media.answer(c(), after.id(), after.questions().stream().map(q -> new MediaService.Reply(q.number(), tone)).toList());
            assertEquals(after.questions().size(), done.answers().size());
            assertThrows(ApiException.class, () -> media.answer(c(), after.id(), List.of()));
        }
        System.out.println("topics " + topics);
        assertTrue(topics.size() >= 5);

        db.queryForList("select kind, count(*) from news where career_id = ? group by 1 order by 1", career).forEach(x -> System.out.println("kind " + x));
        db.queryForList("select distinct on (kind) n.kind, n.title, n.body, n.source, j.publication from news n join journalist j on j.id = n.journalist_id where n.career_id = ? order by kind, n.id desc", career).forEach(x -> System.out.println("story " + x));
        assertEquals(0, db.queryForObject("select count(*) from news where career_id = ? and source is null", Integer.class, career), "every story names its origin");
        for (var x : Map.of("fixture:", "match_result r join fixture f on f.id = r.fixture_id where f.id", "deal:", "deal where id", "rumour:", "rumour where id", "manager:", "manager where id", "player:", "player where id").entrySet())
            assertEquals(0, db.queryForObject("select count(*) from news n where career_id = ? and kind <> 'PREVIEW' and source like ? and not exists (select 1 from " + x.getValue() + " = split_part(n.source, ':', 2)::bigint)", Integer.class, career, x.getKey() + "%"), x.getKey());
        assertEquals(0, db.queryForObject("select count(*) from (select 1 from news where career_id = ? and journalist_id is not null group by title, body having count(*) > 1) q", Integer.class, career), "no repeated stories");
        // The report tells the true score.
        assertEquals(0, db.queryForObject("select count(*) from news n join match_result r on r.fixture_id = n.fixture_id where n.career_id = ? and n.kind = 'REPORT' and n.body not like '% ' || r.home_goals || '-' || r.away_goals || ' %'", Integer.class, career));
    }

    @Test @Order(2) void supportersFollowLongerDevelopments() {
        var m = db.queryForMap("select min(mood) low, avg(mood) mid, max(mood) high, corr(w.mood, l.official_points::float / l.played) link from club_state w join league_standing l on l.club_id = w.club_id join competition_season s on s.id = l.season_id and s.career_id = w.career_id where w.career_id = ? and l.played > 0", career);
        System.out.println("moods in late November " + m + "; own " + media.supporters(c()));
        assertTrue(((Number) m.get("low")).doubleValue() > .1 && ((Number) m.get("high")).doubleValue() < .95);
        assertTrue(((Number) m.get("link")).doubleValue() > .3, "winning helps");
        assertEquals("North London derby", media.supporters(c()).rivals().getFirst().get("name"));
    }

    @Test @Order(3) void moodAndPricesReachTheMatch() {
        var days = app.getBean(MatchdayService.class);
        long home = db.queryForObject("select f.id from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.home_id = ? and f.status = 'SCHEDULED' and f.stage = 'LEAGUE' order by f.match_date limit 1", Long.class, career, c().clubId);
        var f = app.getBean(ResultService.class).fixture(home);
        double importance = days.prepare(c(), List.of(f), true).getFirst().context().importance();
        db.update("update club_state set mood = 0.85 where career_id = ? and club_id = ?", career, c().clubId);
        var happy = app.getBean(OccasionService.class).setting(c(), f, importance);
        db.update("update club_state set mood = 0.15 where career_id = ? and club_id = ?", career, c().clubId);
        var angry = app.getBean(OccasionService.class).setting(c(), f, importance);
        media.price(c(), 1.4);
        var dear = app.getBean(OccasionService.class).setting(c(), f, importance);
        System.out.printf("attendance happy %d, angry %d, angry and expensive %d; atmosphere %.2f, %.2f, %.2f%n", happy.attendance(), angry.attendance(), dear.attendance(), happy.environment().atmosphere(), angry.environment().atmosphere(), dear.environment().atmosphere());
        assertTrue(happy.attendance() > angry.attendance() && angry.attendance() > dear.attendance());
        assertTrue(happy.environment().atmosphere() > angry.environment().atmosphere() + .03);
        assertEquals(dear.environment(), days.prepare(c(), List.of(f), true).getFirst().context().environment(), "the match gets this atmosphere");
        assertThrows(ApiException.class, () -> media.price(c(), 3));
    }
}
