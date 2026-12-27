package director.app;

import static org.junit.jupiter.api.Assertions.*;

import director.app.match.LiveMatchService;
import director.app.model.*;
import director.app.world.*;
import director.app.world.WorldService.Step;

import org.junit.jupiter.api.*;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.net.URI;
import java.net.http.*;
import java.util.*;

/** Four friends, four clubs, one league. */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class FriendsIntegrationTest {
    static ConfigurableApplicationContext app;
    static JdbcTemplate db;
    static CareerService careers;
    static WorldService world;
    static LiveMatchService live;
    static long id;
    static String code;
    static final List<Long> seats = new ArrayList<>();
    static final List<String> keys = new ArrayList<>();

    @BeforeAll static void start() {
        System.setProperty("jdk.httpclient.allowRestrictedHeaders", "host");
        app = SpringApplication.run(DirectorApplication.class, "--spring.datasource.url=" + TestDb.fresh("football_test_friends"), "--server.port=0");
        db = app.getBean(JdbcTemplate.class);
        careers = app.getBean(CareerService.class);
        world = app.getBean(WorldService.class);
        live = app.getBean(LiveMatchService.class);
    }

    @AfterAll static void stop() { Seats.asking(null); if (app != null) app.close(); }

    static Career as(int i) { Seats.asking(seats.get(i)); return careers.get(id); }
    static final String LAN = "192.168.1.20:8080";

    static int count(String sql, Object... a) { return db.queryForObject(sql, Integer.class, a); }

    @Test @Order(1) void friendsJoinTheSameLeague() {
        Integer league = db.queryForObject("select id from competition where type = 'LEAGUE' and country = 'England' and tier = 1", Integer.class);
        Career c = careers.create("Friends", "Host", "England", "BALANCED", db.queryForObject("select min(e.club_id) from initial_entry e where e.competition_id = ?", Long.class, league), 5L, 4, league);
        id = c.id;
        code = c.joinCode;
        assertThrows(ApiException.class, () -> careers.join("WRONGONE", "X", "England", "BALANCED", null));
        assertThrows(ApiException.class, () -> careers.invitation("WRONGONE"));
        var offer = careers.invitation(code.toLowerCase());
        assertEquals("Host", offer.host());
        assertEquals(20, offer.clubs().size(), "only the league the host chose");
        assertEquals(List.of(c.clubId), offer.clubs().stream().filter(x -> x.takenBy() != null).map(CareerService.Choice::id).toList());
        assertTrue(offer.clubs().stream().allMatch(x -> x.players() > 15));
        long liked = offer.clubs().stream().filter(x -> x.takenBy() == null).skip(7).findFirst().orElseThrow().id();
        assertThrows(ApiException.class, () -> careers.join(code, "Ana", "England", "BALANCED", c.clubId), "the host's club is taken");
        var ana = careers.join(code, "Ana", "England", "BALANCED", liked);
        assertEquals(liked, ana.clubId(), "a friend gets the club they chose");
        keys.add(ana.key());
        assertEquals("Ana", careers.invitation(code).clubs().stream().filter(x -> x.id() == liked).findFirst().orElseThrow().takenBy());
        for (String n : List.of("Ben", "Cem")) keys.add(careers.join(code.substring(0, 4) + "-" + code.substring(4).toLowerCase(), n, "England", "BALANCED", null).key());
        assertThrows(ApiException.class, () -> careers.join(code, "Fifth", "England", "BALANCED", null), "the career is full");
        assertThrows(ApiException.class, () -> careers.invitation(code), "the career is full");
        seats.addAll(db.queryForList("select id from seat where career_id = ? order by id", Long.class, id));
        assertEquals(4, count("select count(distinct e.club_id) from seat s join initial_entry e on e.club_id = s.club_id and e.competition_id = ? where s.career_id = ?", league, id));
        assertEquals(0, count("select count(*) from manager m join seat s on s.career_id = m.career_id and s.club_id = m.club_id where m.career_id = ?", id), "no AI manager shares a club with a human");
        for (int i = 0; i < 4; i++) {
            Career me = as(i);
            assertEquals(count("select count(*) from user_tactic where seat_id = ?", me.seat), 1);
            assertTrue(app.getBean(StaffService.class).view(me).people().size() >= 8);
            int young = app.getBean(AcademyService.class).view(me).prospects().size();
            assertTrue(young >= 9 && young <= 15, young + " prospects");
            assertEquals(me.clubId, app.getBean(ManagerService.class).job(me) == null ? null : me.clubId);
        }
        System.out.println(careers.table(as(1)));
    }

    @Test @Order(2) void whatIsPrivateStaysPrivate() {
        long tactic = app.getBean(SquadService.class).active(as(0)).id;
        Seats.asking(seats.get(1));
        assertThrows(ApiException.class, () -> app.getBean(director.app.web.TacticController.class).activate(id, tactic));
        var portal = app.getBean(director.app.web.CareerController.class).portal(id).toString();
        assertTrue(portal.contains("Ana takes charge") && !portal.contains("Host takes charge") && portal.contains("appoint Ben"));
        db.update("update seat set board_pressure = 0.9 where id = ?", seats.get(2));
        assertEquals("In danger", app.getBean(ManagerService.class).job(as(2)).board());
        assertNotEquals("In danger", app.getBean(ManagerService.class).job(as(1)).board());
        db.update("update seat set board_pressure = 0.35 where id = ?", seats.get(2));
    }

    @Test @Order(3) void nobodyWaitsForAnotherManagersTurn() {
        var today = as(0).today;
        var a = world.advance(id, Step.WEEK);
        assertEquals(today.plusDays(7), a.today());
        assertTrue(a.waitingFor().isEmpty());
        assertEquals(today, as(1).today, "a friend keeps their own date");
        assertEquals(0, count("select count(*) from training_log l join career_player x on x.career_id = l.career_id and x.player_id = l.player_id where l.career_id = ? and x.club_id = ?", id, as(1).clubId));
        assertEquals(today.plusDays(1), world.advance(id, Step.DAY).today());
        assertEquals(today.plusDays(7), as(0).today, "whoever is ahead is not pulled back");
        assertEquals(today.plusDays(7), as(1).world);
        assertThrows(ApiException.class, () -> world.advance(id, Step.NEW_SEASON), "the season is not over");
        assertEquals(List.of(today.plusDays(7), today.plusDays(1), today, today), careers.table(as(1)).friends().stream().map(CareerService.Friend::today).toList());
        assertThrows(ApiException.class, () -> careers.away(as(1), as(2).clubId, true));
    }

    static void onward() { for (int i = 0; i < 4; i++) { as(i); world.advance(id, Step.NEXT_MATCH); } }

    @Test @Order(4) void friendsMeetInOneMatch() {
        // Bring the first meeting of two friends forward to the opening day.
        long a = as(0).clubId, b = as(1).clubId;
        long meeting = db.queryForObject("select f.id from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.stage = 'LEAGUE' and f.home_id = ? and f.away_id = ?", Long.class, id, a, b);
        var day = as(0).today.plusDays(2);
        assertTrue(day.isAfter(as(1).today));
        db.update("update fixture set match_date = ? where season_id in (select id from competition_season where career_id = ?) and match_date <= ? and (home_id in (?, ?) or away_id in (?, ?))", day.plusDays(200), id, day, a, b, a, b);
        db.update("update fixture set match_date = ? where id = ?", day, meeting);
        as(0);
        assertEquals(meeting, world.advance(id, Step.NEXT_MATCH).userFixture());
        assertEquals(day, as(0).today);
        assertThrows(ApiException.class, () -> live.start(id, meeting, false), "the friend has not got there yet");
        assertEquals(List.of("Ana"), world.advance(id, Step.SEASON_END).waitingFor(), "even the assistant waits for a match between friends");
        assertEquals(day, as(0).today);
        onward();
        assertEquals(day, as(1).today);
        assertThrows(ApiException.class, () -> { as(0); live.instant(id, meeting); }, "a match between friends is played together");
        as(0);
        var l = live.start(id, meeting, false);
        double before = l.sim().clock();
        live.advance(id, 60);
        assertEquals(before, l.sim().clock(), "the clock waits for the friend");
        as(1);
        assertSame(l, live.start(id, meeting, false));
        live.advance(id, 60);
        assertEquals(before, l.sim().clock(), "only one screen drives the clock");
        as(0);
        live.advance(id, 60);
        double moved = l.sim().clock();
        assertTrue(moved > before);
        as(1);
        live.pause(id, true);
        as(0);
        live.pause(id, false);
        live.advance(id, 60);
        assertEquals(moved, l.sim().clock(), "the friend's pause holds");
        as(1);
        live.pause(id, false);
        var controller = app.getBean(director.app.web.MatchController.class);
        var view = controller.view(id);
        assertEquals(1, view.mySide());
        assertFalse(view.together().drives());
        var bench = l.sim().bench(1).stream().filter(p -> p.position() != director.domain.Position.GK).findFirst().orElseThrow();
        var off = l.sim().onPitch(1).stream().filter(p -> p.slot() > 0).findFirst().orElseThrow();
        controller.sub(id, new director.app.web.MatchController.Sub(off.id(), bench.id()));
        assertThrows(ApiException.class, () -> { as(0); controller.sub(id, new director.app.web.MatchController.Sub(off.id(), bench.id())); }, "nobody changes the other team");
        as(0);
        for (int i = 0; i < 40 && !l.sim().finished(); i++) live.advance(id, 600);
        // Only an injury brings on another player without the manager asking for it.
        var changes = l.sim().events().stream().filter(e -> e.side() == 1 && e.type() == director.match.EventType.SUBSTITUTION && !"injury".equals(e.detail())).toList();
        assertEquals(java.util.List.of(bench.id()), changes.stream().map(director.match.MatchEvent::player).toList());
        // Both press the button at the end.
        live.finish(id);
        as(1);
        assertThrows(ApiException.class, () -> live.finish(id));
        assertEquals(1, count("select count(*) from match_result where fixture_id = ?", meeting));
        assertEquals(2, count("select count(*) from news where kind = 'RESULT' and fixture_id = ?", meeting), "each reads about it");
        assertEquals(2, count("select count(*) from news where kind = 'REPORT' and fixture_id = ?", meeting));
    }

    @Test @Order(5) void aSeasonTogetherGoesOn() {
        long t = System.nanoTime();
        int matches = 0;
        // Someone has to leave: the assistant takes over that team.
        careers.away(as(0), as(3).clubId, true);
        for (int round = 0; round < 6; round++) for (int i = 0; i < 3; i++) {
            final int mine = i;
            Career c = as(i);
            // Everyone plays when they like; only a match between friends needs both of them there.
            if (world.advance(id, Step.NEXT_MATCH).userFixture() == null) continue;
            c = as(i);
            long f = db.queryForList("select f.id from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.match_date <= ? and f.status = 'SCHEDULED' and (f.home_id = ? or f.away_id = ?) order by f.match_date", Long.class, id, c.today, c.clubId, c.clubId).getFirst();
            int other = java.util.stream.IntStream.range(0, 3).filter(x -> count("select count(*) from fixture where id = ? and ? in (home_id, away_id)", f, as(x).clubId) > 0).filter(x -> x != mine).findFirst().orElse(-1);
            as(i);
            if (other < 0) { live.instant(id, f); matches++; continue; }
            var meet = c.today;
            if (as(other).today.isBefore(meet)) continue;
            as(i); live.start(id, f, false); as(other); live.start(id, f, false);
            for (int k : new int[]{i, other}) { as(k); while (live.drives(careers.get(id), live.get(id)) && !live.get(id).sim().finished()) live.advance(id, 3000); }
            live.finish(id);
            matches++;
        }
        System.out.printf("%d matches of friends, now %s (%.0f s)%n", matches, as(0).today, (System.nanoTime() - t) / 1e9);
        assertTrue(matches >= 5, matches + " matches");
        assertTrue(count("select count(*) from match_result r join fixture f on f.id = r.fixture_id where f.home_id = ? or f.away_id = ?", as(3).clubId, as(3).clubId) >= 1, "the assistant plays for the absent friend");
        for (int i = 0; i < 4; i++) {
            Career c = as(i);
            assertTrue(count("select count(*) from training_log l join career_player x on x.career_id = l.career_id and x.player_id = l.player_id where l.career_id = ? and x.club_id = ?", id, c.clubId) > 100, "every squad trains in detail");
            app.getBean(MarketService.class).view(c);
            app.getBean(MediaService.class).supporters(c);
        }
        assertEquals(0, count("select count(*) from deal d join seat s on s.career_id = d.career_id and s.club_id = d.buyer where d.career_id = ?", id), "nobody buys players on a human's behalf");
    }

    @Test @Order(6) void friendsTradeWithEachOther() {
        var market = app.getBean(MarketService.class);
        long buyer = as(0).clubId, seller = as(1).clubId;
        db.update("update club_finance set transfer_budget = 300000000, wage_budget = 9000000, balance = 400000000 where career_id = ? and club_id = ?", id, buyer);
        db.update("with x as (update career set today = ? where id = ? returning id, today) update seat s set today = x.today from x where s.career_id = x.id", java.time.LocalDate.of(as(0).seasonYear + 1, 1, 8), id);
        long player = db.queryForObject("select x.player_id from career_player x join player p on p.id = x.player_id where x.career_id = ? and x.club_id = ? and x.parent_id is null and p.positions not like 'GK%' order by x.ability desc offset 12 limit 1", Long.class, id, seller);
        long value = db.queryForObject("select value from career_player where career_id = ? and player_id = ?", Long.class, id, player);
        long deal = market.bid(as(0), player, new director.world.market.Sale.Offer(value, 0, 0, 0, 0), null);
        assertEquals(1, count("select count(*) from news where seat_id = ? and title like ? and source = ?", seats.get(1), db.queryForObject("select name from club where id = ?", String.class, buyer) + " make an offer for%", "player:" + player));
        assertEquals(0, count("select count(*) from news where seat_id = ? and source = ?", seats.get(2), "player:" + player), "the others hear nothing");
        assertThrows(ApiException.class, () -> market.reply(as(2), deal, MarketService.Reply.ACCEPT, null), "not their player");
        assertThrows(ApiException.class, () -> market.reply(as(0), deal, MarketService.Reply.ACCEPT, null), "the buyer cannot accept");
        // Three nights later the offer still waits for the friend's answer.
        for (int i = 0; i < 3; i++) { db.update("with x as (update career set today = today + 1 where id = ? returning id, today) update seat s set today = x.today from x where s.career_id = x.id", id); Career c = as(0); c.nobody(() -> org.springframework.test.util.ReflectionTestUtils.invokeMethod(market, "day", c)); }
        assertEquals("OFFER", db.queryForObject("select stage from deal where id = ?", String.class, deal));
        market.reply(as(1), deal, MarketService.Reply.COUNTER, value * 2);
        assertEquals(1, count("select count(*) from news where seat_id = ? and title like '%want more for%' and source = ?", seats.get(0), "deal:" + deal));
        market.bid(as(0), player, new director.world.market.Sale.Offer(value * 2, 0, 0, 0, 0), null);
        market.reply(as(1), deal, MarketService.Reply.ACCEPT, null);
        assertEquals("NEGOTIATION", db.queryForObject("select stage from deal where id = ?", String.class, deal));
        assertEquals(1, count("select count(*) from news where seat_id = ? and title like '%accept your offer%' and source = ?", seats.get(0), "deal:" + deal));
        market.withdraw(as(0), deal);
        assertEquals(1, count("select count(*) from news where seat_id = ? and title like '%withdraw from the talks%'", seats.get(1)));
    }

    @Test @Order(7) void theDoorIsOnlyOpenForThoseWhoJoined() throws Exception {
        Seats.asking(null);
        String base = "http://localhost:" + app.getEnvironment().getProperty("local.server.port");
        // A visitor asks for this computer by its address in the network.
        String net = base;
        var web = HttpClient.newHttpClient();
        java.util.function.BiFunction<String, String, Integer> get = (url, key) -> {
            try { HttpRequest.Builder q; if (url.startsWith("net:")) q = HttpRequest.newBuilder(URI.create(url.substring(4))).header("Host", LAN); else q = HttpRequest.newBuilder(URI.create(url)); if (key != null) q.header("Cookie", "fd_seat=" + key); return web.send(q.build(), HttpResponse.BodyHandlers.discarding()).statusCode(); } catch (Exception e) { throw new RuntimeException(e); }
        };
        long solo = careers.create("Solo", "Host", "England", "BALANCED", db.queryForObject("select min(e.club_id) from initial_entry e join competition k on k.id = e.competition_id and k.type = 'EUROPE'", Long.class), 9L).id;
        assertEquals(200, get.apply(base + "/api/careers/" + solo + "/friends", null));
        assertEquals(200, get.apply(base + "/api/careers/" + solo + "/portal", null), "a club in Europe stands in two tables");
        assertEquals(401, get.apply("net:" + net + "/api/careers/" + id + "/portal", null));
        assertEquals(401, get.apply("net:" + net + "/api/careers/" + id + "/portal", "0123"));
        assertEquals(200, get.apply("net:" + net + "/api/careers/" + id + "/portal", keys.getFirst()));
        assertEquals(403, get.apply("net:" + net + "/api/careers/" + solo + "/portal", keys.getFirst()));
        // Every screen opens for a friend, with a match tomorrow so the press is there too.
        long friend = as(1).clubId;
        Seats.asking(null);
        long next = db.queryForObject("select f.id from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.status = 'SCHEDULED' and (f.home_id = ? or f.away_id = ?) order by f.match_date, f.id limit 1", Long.class, id, friend, friend);
        db.update("update fixture set match_date = (select today + 1 from career where id = ?) where id = ?", id, next);
        long player = db.queryForObject("select min(player_id) from career_player where career_id = ? and club_id = ?", Long.class, id, friend);
        for (String page : java.util.List.of("", "/portal", "/fixtures", "/squad", "/players/" + player, "/opposition/" + next, "/scouting/" + next, "/academy", "/staff", "/tactics", "/training", "/set-pieces", "/dressing-room", "/managers", "/clubs/" + friend + "/identity", "/trends", "/job", "/vacancies", "/market", "/market/players", "/finances", "/registration", "/supporters", "/press", "/journalists", "/friends", "/analytics/team", "/analytics/players"))
            assertEquals(200, get.apply("net:" + net + "/api/careers/" + id + page, keys.getFirst()), page);
        long season = db.queryForObject("select s.id from competition_season s join competition_registration r on r.season_id = s.id join competition k on k.id = s.competition_id where s.career_id = ? and r.club_id = ? and k.type = 'LEAGUE'", Long.class, id, friend);
        int league = db.queryForObject("select competition_id from competition_season where id = ?", Integer.class, season);
        for (String page : java.util.List.of("/competitions?careerId=" + id, "/competitions/" + league + "/seasons?careerId=" + id, "/clubs/" + friend + "/competition-history?careerId=" + id, "/seasons/" + season + "/table", "/seasons/" + season + "/matchdays", "/seasons/" + season + "/players", "/seasons/" + season + "/teams", "/seasons/" + season + "/top-scorers", "/seasons/" + season + "/race", "/seasons/" + season + "/qualification", "/seasons/" + season + "/history"))
            for (String key : new String[]{keys.getFirst(), null}) assertEquals(200, key == null ? get.apply(base + "/api" + page, null) : get.apply("net:" + net + "/api" + page, key), page);
        var mine = web.send(HttpRequest.newBuilder(URI.create(net + "/api/careers")).header("Host", LAN).header("Cookie", "fd_seat=" + keys.getFirst()).build(), HttpResponse.BodyHandlers.ofString()).body();
        assertTrue(mine.contains("Ana") && !mine.contains("Solo") && !mine.contains("Host"));
        assertEquals(403, web.send(HttpRequest.newBuilder(URI.create(net + "/api/careers/" + id)).header("Host", LAN).DELETE().header("Cookie", "fd_seat=" + keys.getFirst()).build(), HttpResponse.BodyHandlers.discarding()).statusCode());
        assertEquals(403, web.send(HttpRequest.newBuilder(URI.create(net + "/api/careers/" + id + "/advance")).header("Host", LAN).header("Origin", "http://evil.example").header("Cookie", "fd_seat=" + keys.getFirst()).POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.discarding()).statusCode());
        assertEquals(409, get.apply("net:" + net + "/api/friends/clubs?code=" + code, null), "a visitor may look with the code, but this career is full");
        assertEquals(404, get.apply("net:" + net + "/api/friends/clubs?code=AAAAAAAA", null));
        int last = 0;
        for (int i = 0; i < 14; i++) last = web.send(HttpRequest.newBuilder(URI.create(net + "/api/friends/join")).header("Host", LAN).header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString("{\"code\":\"AAAA" + i + "\",\"manager\":\"M\",\"nationality\":\"England\",\"style\":\"BALANCED\"}")).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
        assertEquals(429, last);
    }

    @Test @Order(8) void aCareerBegunAloneCanTakeFriendsLater() {
        Seats.asking(null);
        Career c = careers.create("Alone", "Host", "England", "BALANCED", db.queryForObject("select min(e.club_id) from initial_entry e join competition k on k.id = e.competition_id and k.country = 'England' and k.tier = 1 and k.type = 'LEAGUE'", Long.class), 11L);
        var began = c.today;
        world.advance(c.id, Step.DAY);
        assertEquals(began.plusDays(1), careers.get(c.id).today);
        assertThrows(ApiException.class, () -> careers.places(c.id, 5));
        var t = careers.places(c.id, 2);
        assertEquals(2, t.places());
        assertEquals(1, careers.places(c.id, 1).places());
        world.advance(c.id, Step.DAY);
        assertEquals(t.code(), careers.places(c.id, 2).code(), "a link sent earlier still works");
        long liked = careers.invitation(t.code()).clubs().stream().filter(x -> x.takenBy() == null).skip(30).findFirst().orElseThrow().id();
        assertEquals(liked, careers.join(t.code(), "Late", "Spain", "BALANCED", liked).clubId());
        assertThrows(ApiException.class, () -> careers.places(c.id, 1), "the friend is not thrown out");
        Seats.asking(db.queryForObject("select id from seat where career_id = ? and not host", Long.class, c.id));
        assertThrows(ApiException.class, () -> careers.places(c.id, 3), "only the host invites");
        assertEquals(began.plusDays(2), careers.get(c.id).today, "a friend starts on the day the world has reached");
        assertEquals(began.plusDays(3), world.advance(c.id, Step.DAY).today());
        Seats.asking(null);
        assertEquals(began.plusDays(2), careers.get(c.id).today);
        careers.places(c.id, 4);
        assertEquals(2, careers.places(c.id, 2).friends().size());
    }
}
