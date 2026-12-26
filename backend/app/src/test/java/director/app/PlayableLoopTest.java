package director.app;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.List;

/** The first milestone from start to finish over HTTP, including two real restarts: one in the middle of a match. */
class PlayableLoopTest {
    private static final JsonMapper JSON = new JsonMapper();
    private final String url = TestDb.fresh("football_test_loop");
    private ConfigurableApplicationContext app;
    private RestClient http;

    private void boot() {
        app = SpringApplication.run(DirectorApplication.class, "--spring.datasource.url=" + url, "--server.port=0");
        http = RestClient.create("http://localhost:" + app.getEnvironment().getProperty("local.server.port"));
    }

    private JsonNode call(HttpMethod m, String path, Object body, int status, String... header) {
        var r = http.method(m).uri(path);
        if (body != null) r.contentType(MediaType.APPLICATION_JSON).body(body instanceof JsonNode n ? n.toString() : JSON.writeValueAsString(body));
        if (header.length == 2) r.header(header[0], header[1]);
        return r.exchange((q, s) -> {
            String t = new String(s.getBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            assertEquals(status, s.getStatusCode().value(), m + " " + path + " -> " + t.substring(0, Math.min(400, t.length())));
            return t.isBlank() ? null : JSON.readTree(t);
        });
    }

    private JsonNode get(String path) { return call(HttpMethod.GET, path, null, 200); }
    private JsonNode post(String path, Object body) { return call(HttpMethod.POST, path, body, 200); }

    @Test void createManageSimulateSaveRestartAndContinue() {
        boot();
        JsonNode clubs = get("/api/clubs");
        assertEquals(138, clubs.size());
        long club = 0;
        for (JsonNode c : clubs) { assertTrue(c.get("players").asInt() >= 20, c.toString()); if (c.get("code").asString().equals("ARS")) club = c.get("id").asLong(); }

        // Create a manager at a real club
        call(HttpMethod.POST, "/api/careers", java.util.Map.of("manager", "", "nationality", "India", "style", "POSSESSION", "clubId", club), 400);
        JsonNode career = call(HttpMethod.POST, "/api/careers", java.util.Map.of("manager", "Test Manager", "nationality", "India", "style", "POSSESSION", "clubId", club, "seed", 42), 201);
        String base = "/api/careers/" + career.get("id").asLong();

        // Squad and a profile, with estimates labelled
        JsonNode squad = get(base + "/squad").get("players");
        JsonNode profile = get(base + "/players/" + squad.get(0).get("id").asLong());
        assertEquals("ESTIMATED", profile.get("attributesSource").asString());
        assertEquals(41, profile.get("attributes").size());

        // Formation, role, instructions, line-up
        JsonNode tactic = get(base + "/tactics").get(0);
        ObjectNode system = (ObjectNode) tactic.get("tactic").deepCopy();
        for (JsonNode f : get("/api/meta").get("formations")) if (f.get("name").asString().equals("4-2-3-1")) { system.set("slots", f.get("slots").deepCopy()); system.put("formation", "4-2-3-1"); }
        ObjectNode cm = (ObjectNode) system.get("slots").get(5);
        cm.put("role", "DEEP_LYING_PLAYMAKER");
        ((ObjectNode) system.get("instructions")).put("pressing", 5).put("block", "HIGH").put("line", "HIGH");
        JsonNode pick = post(base + "/tactics/auto-pick", system);
        ObjectNode save = JSON.createObjectNode().put("name", "High press");
        save.set("tactic", system);
        save.set("starters", pick.get("starters"));
        save.set("bench", pick.get("bench"));
        call(HttpMethod.PUT, base + "/tactics/" + tactic.get("id").asLong(), save, 200);
        JsonNode stored = get(base + "/tactics").get(0);
        assertEquals("DEEP_LYING_PLAYMAKER", stored.get("tactic").get("slots").get(5).get("role").asString());
        assertEquals(5, stored.get("tactic").get("instructions").get("pressing").asInt());
        assertEquals(5, post(base + "/tactics/preview", system).get("shapes").size());

        // Reach the first match; time then refuses to pass until it is played
        JsonNode moved = post(base + "/advance", java.util.Map.of("step", "NEXT_MATCH"));
        long fixture = moved.get("userFixture").asLong();
        assertEquals(0, post(base + "/advance", java.util.Map.of("step", "DAY")).get("days").asInt());
        assertTrue(get(base + "/opposition/" + fixture).get("players").size() == 11);

        // Play live, change things, and close the program mid-match
        post(base + "/live/start", java.util.Map.of("fixtureId", fixture));
        JsonNode live = post(base + "/live/advance", java.util.Map.of("seconds", 1500));
        int mine = live.get("mySide").asInt();
        ((ObjectNode) system.get("instructions")).put("tempo", 5);
        post(base + "/live/tactic", system);
        JsonNode me = live.get("sides").get(mine);
        long off = me.get("players").get(9).get("id").asLong(), on = 0;
        for (JsonNode b : me.get("bench")) if (!b.get("position").asString().equals("GK")) on = b.get("id").asLong();
        JsonNode before = post(base + "/live/substitution", java.util.Map.of("off", off, "on", on));
        call(HttpMethod.POST, base + "/live/finish", null, 409);
        app.close();
        boot();
        JsonNode after = get(base + "/live");
        assertEquals(before, after, "a match must resume exactly where it stopped");
        while (!after.get("finished").asBoolean()) after = post(base + "/live/advance", java.util.Map.of("seconds", 1800));
        post(base + "/live/finish", null);

        // The report agrees with itself
        JsonNode report = get("/api/matches/" + fixture);
        long goals = 0;
        for (JsonNode s : report.get("shots")) if (s.get("outcome").asString().equals("GOAL")) goals++;
        assertEquals(report.get("homeGoals").asInt() + report.get("awayGoals").asInt(), goals);
        assertFalse(report.get("insights").isEmpty());
        assertTrue(report.get("commentary").size() > 15);
        call(HttpMethod.POST, base + "/live/start", java.util.Map.of("fixtureId", fixture), 409);

        // Continue the calendar, restart, and find everything as it was
        post(base + "/advance", java.util.Map.of("step", "NEXT_MATCH"));
        List<String> paths = List.of("", "/portal", "/squad", "/tactics", "/fixtures");
        List<JsonNode> saved = new ArrayList<>();
        for (String p : paths) saved.add(get(base + p));
        app.close();
        boot();
        for (int i = 0; i < paths.size(); i++) assertEquals(saved.get(i), get(base + paths.get(i)), paths.get(i));
        long season = saved.get(1).get("standing").get("seasonId").asLong();

        // Official decisions are guarded, visible and reversible
        String adj = "/api/seasons/" + season + "/points-adjustments";
        var deduction = java.util.Map.of("clubId", club, "points", -6, "reason", "Accounting breach", "authority", "League panel");
        call(HttpMethod.POST, adj, deduction, 403);
        int points = points(season, club);
        call(HttpMethod.POST, adj, deduction, 204, "X-Official-Decision", "confirmed");
        assertEquals(points - 6, points(season, club));
        JsonNode table = get("/api/seasons/" + season + "/table");
        assertEquals("Accounting breach", table.get("adjustments").get(0).get("reason").asString());
        call(HttpMethod.POST, "/api/points-adjustments/" + table.get("adjustments").get(0).get("id").asLong() + "/status", java.util.Map.of("status", "REVERSED"), 204, "X-Official-Decision", "confirmed");
        assertEquals(points, points(season, club));
        call(HttpMethod.POST, adj, deduction, 403, "Origin", "https://example.com");
        app.close();
    }

    private int points(long season, long club) {
        for (JsonNode r : get("/api/seasons/" + season + "/table").get("rows")) if (r.get("clubId").asLong() == club) return r.get("points").asInt();
        throw new AssertionError("club missing from table");
    }
}
