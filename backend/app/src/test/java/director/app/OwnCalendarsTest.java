package director.app;

import static org.junit.jupiter.api.Assertions.*;

import director.app.match.LiveMatchService;
import director.app.model.Career;
import director.app.world.*;
import director.app.world.WorldService.Step;

import org.junit.jupiter.api.*;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;

/** Two friends play a whole season at their own pace and only wait for each other when their teams meet. */
class OwnCalendarsTest {
    static ConfigurableApplicationContext app;
    static JdbcTemplate db;
    static CareerService careers;
    static WorldService world;
    static LiveMatchService live;

    @BeforeAll static void start() {
        System.setProperty("jdk.httpclient.allowRestrictedHeaders", "host");
        app = SpringApplication.run(DirectorApplication.class, "--spring.datasource.url=" + TestDb.fresh("football_test_calendars"), "--server.port=0");
        db = app.getBean(JdbcTemplate.class); careers = app.getBean(CareerService.class); world = app.getBean(WorldService.class); live = app.getBean(LiveMatchService.class);
    }

    @AfterAll static void stop() { Seats.asking(null); if (app != null) app.close(); }

    /** Every screen of the one who is behind shows the world as it was on their day. */
    static void nothingIsGivenAway(long id, String key) {
        Long me = Seats.asking();
        LocalDate day = careers.get(id).today;
        var http = java.net.http.HttpClient.newHttpClient();
        java.util.function.BiFunction<String, String, tools.jackson.databind.JsonNode> get = (path, k) -> {
            try {
                var q = java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://localhost:" + app.getEnvironment().getProperty("local.server.port") + "/api" + path)).header("Host", k == null ? "localhost" : "192.168.1.20:8080");
                if (k != null) q.header("Cookie", "fd_seat=" + k);
                var r = http.send(q.build(), java.net.http.HttpResponse.BodyHandlers.ofString());
                if (r.statusCode() == 204) return null; // no press conference today
                assertEquals(200, r.statusCode(), path + " " + r.body());
                return new tools.jackson.databind.ObjectMapper().readTree(r.body());
            } catch (java.io.IOException | InterruptedException e) { throw new RuntimeException(e); }
        };
        long club = careers.get(id).clubId;
        long season = db.queryForObject("select s.id from competition_season s join competition_registration r on r.season_id = s.id join competition k on k.id = s.competition_id and k.type = 'LEAGUE' where s.career_id = ? and r.club_id = ?", Long.class, id, club);
        int expected = 2 * count("select count(*) from fixture where season_id = ? and stage = 'LEAGUE' and status = 'COMPLETED' and match_date <= ?", season, day), all = 2 * count("select count(*) from fixture where season_id = ? and stage = 'LEAGUE' and status = 'COMPLETED'", season);
        assertTrue(all > expected, "the world is further");
        int mine = 0, world = 0;
        for (var r : get.apply("/seasons/" + season + "/table", key).get("rows")) mine += r.get("played").asInt();
        for (var r : get.apply("/seasons/" + season + "/table", null).get("rows")) world += r.get("played").asInt();
        assertEquals(expected, mine);
        assertEquals(all, world);
        assertEquals(expected / 2, get.apply("/seasons/" + season + "/results", key).size());
        var portal = get.apply("/careers/" + id + "/portal", key);
        int home = 0;
        for (var r : portal.get("table")) home += r.get("played").asInt();
        assertTrue(home <= expected);
        for (var n : portal.get("news")) if (LocalDate.parse(n.get("newsDate").asString()).isAfter(day)) assertEquals(1, count("select count(*) from news where id = ? and seat_id = ?", n.get("id").asLong(), me), n + " is still to come");
        for (var f : get.apply("/careers/" + id + "/fixtures", key)) if (LocalDate.parse(f.get("matchDate").asString()).isAfter(day)) assertTrue(f.get("homeGoals").isNull() && !f.get("status").asString().equals("COMPLETED"), f.toString());
        for (var k : get.apply("/competitions?careerId=" + id, key)) assertTrue(k.get("winner").isNull());
        for (String page : java.util.List.of("", "/squad", "/training", "/tactics", "/market", "/job", "/press", "/supporters", "/analytics/team", "/analytics/players", "/season-review", "/dressing-room", "/friends", "/scouting/" + db.queryForObject("select f.id from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.status = 'SCHEDULED' and (f.home_id = ? or f.away_id = ?) order by f.match_date limit 1", Long.class, id, club, club))) get.apply("/careers/" + id + page, key);
        for (String page : java.util.List.of("matchdays", "players", "teams", "top-scorers", "race", "qualification", "history", "promotion-relegation")) get.apply("/seasons/" + season + "/" + page, key);
        // The connection is as it was for the next one who asks.
        assertEquals("\"$user\", public", db.queryForObject("show search_path", String.class));
        Seats.asking(me);
    }

    static int count(String sql, Object... a) { return db.queryForObject(sql, Integer.class, a); }

    @Test void aSeasonAtTwoSpeeds() {
        Integer league = db.queryForObject("select id from competition where type = 'LEAGUE' and country = 'England' and tier = 1", Integer.class);
        var best = db.queryForList("select c.id from club c join initial_entry e on e.club_id = c.id and e.competition_id = ? order by c.reputation desc limit 2", Long.class, league);
        long id = careers.create("Two speeds", "Fast", "England", "BALANCED", best.get(0), 21L, 2, league).id;
        String key = careers.join(careers.get(id).joinCode, "Slow", "England", "BALANCED", best.get(1)).key();
        long fast = db.queryForObject("select id from seat where career_id = ? and host", Long.class, id), slow = db.queryForObject("select id from seat where career_id = ? and not host", Long.class, id);
        Seats.asking(slow);
        LocalDate began = careers.get(id).today;
        // The fast one simulates until the first meeting; the slow one has not moved.
        Seats.asking(fast);
        var a = world.advance(id, Step.SEASON_END);
        assertFalse(a.waitingFor().isEmpty());
        long gap = a.days();
        System.out.println("alone until " + a);
        assertTrue(gap > 14, "goes on alone: " + a);
        Seats.asking(slow);
        Career c = careers.get(id);
        assertEquals(began, c.today);
        assertEquals(began.plusDays(gap), c.world);
        nothingIsGivenAway(id, key);
        // The slow one plays their first match on its own day, although the world is further.
        var stop = world.advance(id, Step.NEXT_MATCH);
        assertNotNull(stop.userFixture());
        live.instant(id, stop.userFixture());
        assertEquals(1, count("select count(*) from match_result r join fixture f on f.id = r.fixture_id where f.id = ? and r.official_date = f.match_date", stop.userFixture()));
        assertEquals(0, count("select count(*) from career_player where career_id = ? and club_id = ? and injured_until > ?", id, c.clubId, stop.today().plusDays(400)));
        nothingIsGivenAway(id, key);
        // Money for home matches played after the month was settled arrives as well.
        for (int i = 0; i < 6 && careers.get(id).today.isBefore(c.world); i++) { var s = world.advance(id, Step.NEXT_MATCH); if (s.userFixture() == null || !s.waitingFor().isEmpty()) break; try { live.instant(id, s.userFixture()); } catch (ApiException meeting) { break; } }
        assertEquals(count("select count(*) from fixture f join competition_season s on s.id = f.season_id join match_result r on r.fixture_id = f.id where s.career_id = ? and f.home_id = ? and f.match_date < (select min(settled) from club_finance where career_id = ?)", id, c.clubId, id) > 0,
                count("select count(*) from ledger where career_id = ? and club_id = ? and kind = 'TICKETS'", id, c.clubId) > 0);
        assertFalse(count("select count(*) from seat where career_id = ? and dismissed is not null", id) > 0);
        // From here both simulate, each stopping where the other is needed.
        int turns = 0;
        long t = System.nanoTime();
        for (; turns < 200; turns++) {
            Seats.asking(turns % 2 == 0 ? slow : fast);
            var x = world.advance(id, Step.SEASON_END);
            Career now = careers.get(id);
            assertFalse(now.today.isAfter(now.world));
            for (Career.Seat s : now.seats) assertEquals(0, count("select count(*) from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.match_date < ? and f.status in ('SCHEDULED', 'POSTPONED') and (f.home_id = ? or f.away_id = ?)", id, s.today(), s.clubId(), s.clubId()), "no match is left behind");
            if (x.seasonOver() || world.over(now)) break;
        }
        System.out.printf("season over after %d turns, %.0f s, %s%n", turns, (System.nanoTime() - t) / 1e9, careers.table(careers.get(id)).friends());
        assertTrue(world.over(careers.get(id)));
        assertEquals(0, count("select count(*) from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.status <> 'COMPLETED'", id));
        // One of them starts the next season; the other is there too.
        var n = world.advance(id, Step.NEW_SEASON);
        assertTrue(n.newSeason());
        for (long s : new long[]{fast, slow}) { Seats.asking(s); assertEquals(LocalDate.of(2027, 7, 1), careers.get(id).today); assertEquals(1, world.advance(id, Step.DAY).days()); }
    }
}
