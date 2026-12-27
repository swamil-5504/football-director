package director.app;

import static org.junit.jupiter.api.Assertions.*;

import director.app.model.*;
import director.app.model.Repositories.Careers;
import director.app.world.*;

import org.junit.jupiter.api.*;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.*;

/** Young players from intake to first team, and older ones into retirement. Matches are cancelled to move quickly through the year. */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AcademyIntegrationTest {
    /** Limits are per club, so they hold for a world of any size. */
    private static final int CLUBS = 408;

    static ConfigurableApplicationContext app;
    static JdbcTemplate db;
    static AcademyService academy;
    static long career;

    @BeforeAll static void start() {
        app = SpringApplication.run(DirectorApplication.class, "--spring.datasource.url=" + TestDb.fresh("football_test_academy"), "--server.port=0");
        db = app.getBean(JdbcTemplate.class);
        academy = app.getBean(AcademyService.class);
        career = create();
        db.update("update fixture set status = 'CANCELLED' where status = 'SCHEDULED' and season_id in (select id from competition_season where career_id = ?)", career);
    }

    @AfterAll static void stop() { if (app != null) app.close(); }

    static long create() { return app.getBean(CareerService.class).create("Academy", "Test", "England", "BALANCED", db.queryForObject("select id from club where code = 'SOU'", Long.class), 21L).id; }
    static Career c() { return app.getBean(CareerService.class).get(career); }
    static int count(String sql, Object... a) { return db.queryForObject(sql, Integer.class, a); }
    static void until(LocalDate day) { while (c().today.isBefore(day)) app.getBean(WorldService.class).advance(career, WorldService.Step.DAY); }
    static void jump(LocalDate day) { db.update("with x as (update career set today = ? where id = ? returning id, today) update seat s set today = x.today from x where s.career_id = x.id", day, career); }

    @Test @Order(1) void prospectsGrowAndCanBeSigned() {
        var v = academy.view(c());
        System.out.printf("academy level %.2f (usual %.2f), extension %d%n", v.level(), v.usual(), v.extensionCost());
        v.prospects().stream().limit(4).forEach(p -> System.out.println("prospect " + p.name() + " " + p.age() + " " + p.position() + " " + p.ability() + "/" + p.potential() + " asks " + p.wage() + ", leaves " + p.leavesOn() + ": " + p.advice()));
        assertEquals(12, v.prospects().size());
        assertTrue(v.prospects().stream().allMatch(p -> p.attributes().size() > 20 && p.attributes().values().stream().allMatch(a -> a > 0)));
        assertEquals(v, academy.view(c()));
        double before = db.queryForObject("select avg(ability) from prospect where career_id = ?", Double.class, career);
        long t = System.nanoTime();
        until(LocalDate.of(2026, 12, 2));
        double after = db.queryForObject("select avg(ability) from prospect where career_id = ?", Double.class, career);
        System.out.printf("average ability %.2f, four months later %.2f (%.0f s)%n", before, after, (System.nanoTime() - t) / 1e9);
        assertTrue(after > before + .3 && after < before + 6);
        assertEquals(0, count("select count(*) from prospect where ability > potential + 0.01"));

        var p = academy.view(c()).prospects().getFirst();
        assertThrows(ApiException.class, () -> academy.promote(c(), p.id()), "needs a contract");
        assertFalse(academy.sign(c(), p.id(), 0, 2).accepted());
        assertTrue(academy.sign(c(), p.id(), p.wage(), 2).accepted());
        long player = academy.promote(c(), p.id());
        assertEquals(p.name(), db.queryForObject("select name from player where id = ? and source = 'GENERATED' and only_career = ?", String.class, player, career));
        assertTrue(app.getBean(SquadService.class).squad(career, c().clubId, c().today).stream().anyMatch(x -> x.id() == player && x.available()));
        assertTrue(academy.view(c()).prospects().stream().noneMatch(x -> x.id() == p.id()));
        long other = create();
        assertEquals(0, count("select count(*) from career_player where career_id = ? and player_id = ?", other, player), "other careers never see this player");
        app.getBean(CareerService.class).delete(other);
    }

    @Test @Order(2) void buildingsCostMoneyAndHelpLater() {
        var v = academy.view(c());
        db.update("update club_finance set balance = balance + 100000000 where career_id = ? and club_id = ?", career, c().clubId);
        long before = db.queryForObject("select balance from club_finance where career_id = ? and club_id = ?", Long.class, career, c().clubId);
        var after = academy.extend(c());
        assertNull(after.extensionCost());
        assertEquals(before - v.extensionCost(), db.queryForObject("select balance from club_finance where career_id = ? and club_id = ?", Long.class, career, c().clubId));
        assertThrows(ApiException.class, () -> academy.extend(c()));
        db.update("update club_state set academy_ready = ? where career_id = ? and club_id = ?", c().today.plusDays(1), career, c().clubId);
        until(c().today.plusDays(2));
        assertEquals(v.level() + .12, academy.view(c()).level(), .001);
    }

    @Test @Order(3) void everyMarchANewGroupArrives() {
        jump(LocalDate.of(2027, 1, 31));
        until(LocalDate.of(2027, 2, 2));
        int retiring = count("select count(*) from career_player where career_id = ? and retiring", career);
        System.out.println(retiring + " players announce the end of their career, for example " + db.queryForList("select p.name || ' (' || extract(year from age(date '2027-07-01', p.dob)) || ')' from career_player x join player p on p.id = x.player_id where x.career_id = ? and x.retiring order by x.ability desc limit 5", String.class, career));
        assertTrue(retiring > .1 * CLUBS && retiring < .7 * CLUBS, retiring + " retiring");
        jump(LocalDate.of(2027, 3, 14));
        int before = academy.view(c()).prospects().size();
        until(LocalDate.of(2027, 3, 16));
        int now = academy.view(c()).prospects().size();
        assertTrue(now >= before + 6 && now <= before + 8);
        db.queryForList("select title, body from news where career_id = ? and kind in ('ACADEMY', 'RETIREMENT') order by id desc limit 4", career).forEach(x -> System.out.println("news " + x));
    }

    @Test @Order(4) void summerDecidesWhoStays() {
        int players = count("select count(*) from career_player where career_id = ? and club_id is not null", career), mine = academy.view(c()).prospects().size();
        long old = academy.view(c()).prospects().stream().filter(p -> p.age() >= 18 && p.contractUntil() == null).findFirst().orElseThrow().id();
        jump(LocalDate.of(2027, 7, 1));
        academy.newSeason(app.getBean(Careers.class).findById(career).orElseThrow());
        int promoted = count("select count(*) from player where only_career = ?", career), retired = count("select count(*) from career_player where career_id = ? and retired", career), left = count("select count(*) from career_player where career_id = ? and club_id is not null", career);
        System.out.println(retired + " retired, " + promoted + " promoted, players at clubs " + players + " -> " + left + ", own prospects " + mine + " -> " + academy.view(c()).prospects().size());
        assertTrue(promoted >= .13 * CLUBS && promoted <= .86 * CLUBS, promoted + " promoted");
        assertEquals(0, count("select count(*) from career_player where career_id = ? and retired and club_id is not null", career));
        assertEquals(0, count("select count(*) from prospect where id = ? and club_id = ?", old, c().clubId), "nobody stays without a contract after 18");
        assertEquals(0, count("select count(*) from (select club_id from career_player where career_id = ? and club_id is not null group by club_id having count(*) < 18) x", career));
        // The market copes with retired players.
        app.getBean(MarketService.class).view(c());
        long gone = db.queryForObject("select player_id from career_player where career_id = ? and retired limit 1", Long.class, career);
        assertEquals("Retired", app.getBean(director.app.web.CareerController.class).player(career, gone).get("club"));
        assertTrue(app.getBean(MarketService.class).search(c(), new MarketService.Search(null, null, 34, null, null, null, null, false, true)).stream().noneMatch(p -> p.id() == gone));
        app.getBean(CareerService.class).delete(career);
        assertEquals(0, count("select count(*) from player where only_career is not null"), "deleting a career removes its own players");
    }
}
