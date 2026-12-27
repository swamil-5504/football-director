package director.app;

import static org.junit.jupiter.api.Assertions.*;

import director.app.world.*;

import org.junit.jupiter.api.*;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.net.URI;
import java.net.http.*;

/** The Android and iOS apps: their own careers, a friend's career, and nobody else's. */
class PhoneIntegrationTest {
    static final String MINE = "a1".repeat(32), OTHER = "b2".repeat(32), LAN = "192.168.1.20:8080";
    static ConfigurableApplicationContext app;
    static JdbcTemplate db;
    static CareerService careers;
    static String base;
    static final HttpClient web;
    static { System.setProperty("jdk.httpclient.allowRestrictedHeaders", "host"); web = HttpClient.newHttpClient(); }

    @BeforeAll static void start() {
        app = SpringApplication.run(DirectorApplication.class, "--spring.datasource.url=" + TestDb.fresh("football_test_phone"), "--server.port=0");
        db = app.getBean(JdbcTemplate.class);
        careers = app.getBean(CareerService.class);
        base = "http://localhost:" + app.getEnvironment().getProperty("local.server.port");
    }

    @AfterAll static void stop() { if (app != null) app.close(); }

    static HttpResponse<String> ask(String method, String path, String key, String body, String origin) throws Exception {
        var q = HttpRequest.newBuilder(URI.create(base + path)).header("Host", LAN).method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (body != null) q.header("Content-Type", "application/json");
        if (key != null) q.header("X-Device-Key", key);
        if (origin != null) q.header("Origin", origin);
        return web.send(q.build(), HttpResponse.BodyHandlers.ofString());
    }

    static int status(String method, String path, String key) throws Exception { return ask(method, path, key, null, "https://localhost").statusCode(); }

    static String career(long club) { return "{\"manager\":\"Phone\",\"nationality\":\"India\",\"style\":\"BALANCED\",\"clubId\":" + club + "}"; }

    @Test void aPhoneHasItsOwnCareers() throws Exception {
        assertEquals(401, status("GET", "/api/careers", null));
        assertEquals(401, status("GET", "/api/careers", "short"), "a key has to be long enough to be secret");
        assertEquals("[]", ask("GET", "/api/careers", MINE, null, "capacitor://localhost").body());
        long club = db.queryForObject("select min(e.club_id) from initial_entry e join competition k on k.id = e.competition_id and k.type = 'LEAGUE' and k.country = 'England' and k.tier = 1", Long.class);
        assertEquals(401, ask("POST", "/api/careers", null, career(club), "https://localhost").statusCode());
        var made = ask("POST", "/api/careers", MINE, career(club), "https://localhost");
        assertEquals(201, made.statusCode(), made.body());
        long id = db.queryForObject("select max(id) from career", Long.class), solo = careers.create("Computer", "Computer", "England", "BALANCED", club, 3L).id;
        for (String page : new String[]{"", "/portal", "/squad", "/tactics", "/fixtures"}) {
            assertEquals(200, status("GET", "/api/careers/" + id + page, MINE), page);
            assertEquals(403, status("GET", "/api/careers/" + id + page, OTHER), page);
            assertEquals(401, status("GET", "/api/careers/" + id + page, null), page);
            assertEquals(403, status("GET", "/api/careers/" + solo + page, MINE), "a career begun at the computer");
        }
        long season = db.queryForObject("select min(id) from competition_season where career_id = ?", Long.class, id);
        assertEquals(200, status("GET", "/api/seasons/" + season + "/table", MINE));
        assertEquals(403, status("GET", "/api/seasons/" + db.queryForObject("select min(id) from competition_season where career_id = ?", Long.class, solo) + "/table", MINE));
        assertEquals(200, ask("POST", "/api/careers/" + id + "/advance", MINE, "{\"step\":\"DAY\"}", "capacitor://localhost").statusCode());
        assertEquals(403, ask("POST", "/api/careers/" + id + "/advance", MINE, "{\"step\":\"DAY\"}", "http://evil.example").statusCode());

        // The same phone joins a friend's career, and then has a place in both.
        var room = careers.places(solo, 2);
        long wanted = careers.invitation(room.code()).clubs().stream().filter(x -> x.takenBy() == null).findFirst().orElseThrow().id();
        String join = "{\"code\":\"" + room.code() + "\",\"manager\":\"Phone\",\"nationality\":\"India\",\"style\":\"BALANCED\",\"clubId\":" + wanted + "}";
        assertEquals(200, ask("POST", "/api/friends/join", MINE, join, "https://localhost").statusCode());
        assertEquals(200, status("GET", "/api/careers/" + solo + "/portal", MINE));
        assertEquals(200, status("GET", "/api/careers/" + id + "/portal", MINE));
        String list = ask("GET", "/api/careers", MINE, null, null).body();
        assertTrue(list.contains("\"id\":" + id) && list.contains("\"id\":" + solo) && !list.contains("\"managerName\":\"Computer\""), list);
        assertEquals("[]", ask("GET", "/api/careers", OTHER, null, null).body());

        assertEquals(403, status("DELETE", "/api/careers/" + solo, MINE), "only the host deletes a career");
        assertEquals(403, status("DELETE", "/api/careers/" + id, OTHER));
        assertEquals(204, status("DELETE", "/api/careers/" + id, MINE));
    }

    @Test void theAppMayAskFromItsOwnScreens() throws Exception {
        for (String from : new String[]{"https://localhost", "capacitor://localhost"}) {
            var r = ask("OPTIONS", "/api/careers", null, null, from);
            assertEquals(204, r.statusCode());
            assertEquals(from, r.headers().firstValue("Access-Control-Allow-Origin").orElse(null));
            assertTrue(r.headers().firstValue("Access-Control-Allow-Headers").orElse("").contains("X-Device-Key"));
            assertEquals(from, ask("GET", "/api/careers", null, null, from).headers().firstValue("Access-Control-Allow-Origin").orElse(null), "a refusal can be read as well");
        }
        assertTrue(ask("GET", "/api/meta", null, null, "http://evil.example").headers().firstValue("Access-Control-Allow-Origin").isEmpty());
    }
}
