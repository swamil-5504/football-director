package director.app;

import static org.junit.jupiter.api.Assertions.*;

import director.app.model.*;
import director.app.world.*;
import director.world.staff.*;
import director.world.staff.Employee.*;

import org.junit.jupiter.api.*;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.*;

/** Staff in a real career: hiring, wages, treatment and expiring contracts. */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class StaffIntegrationTest {
    static ConfigurableApplicationContext app;
    static JdbcTemplate db;
    static StaffService staff;
    static long career;

    @BeforeAll static void start() {
        app = SpringApplication.run(DirectorApplication.class, "--spring.datasource.url=" + TestDb.fresh("football_test_staff"), "--server.port=0");
        db = app.getBean(JdbcTemplate.class);
        staff = app.getBean(StaffService.class);
        career = app.getBean(CareerService.class).create("Staff", "Test", "England", "BALANCED", db.queryForObject("select id from club where code = 'FUL'", Long.class), 12L).id;
    }

    @AfterAll static void stop() { if (app != null) app.close(); }

    static Career c() { return app.getBean(CareerService.class).get(career); }

    @Test @Order(1) void peopleCanBeHiredAndReplaced() {
        var v = staff.view(c());
        v.areas().forEach(a -> System.out.println("area " + a));
        System.out.println("weekly wages " + v.weeklyWages() + ", advice " + v.advice());
        assertTrue(v.places().stream().allMatch(p -> p.taken() == p.places()));
        assertEquals(v, staff.view(c()), "looking changes nothing");
        // The best available person whose job can be freed.
        var target = v.available().stream().filter(p -> p.level() < 75).findFirst().orElseThrow();
        var old = v.people().stream().filter(p -> p.role() == target.role()).findFirst().orElseThrow();
        assertThrows(ApiException.class, () -> staff.offer(c(), target.id(), 100_000, 2), "no free place");
        long before = db.queryForObject("select balance from club_finance where career_id = ? and club_id = ?", Long.class, career, c().clubId), paid = staff.dismiss(c(), old.id());
        assertTrue(paid > 0);
        assertEquals(before - paid, db.queryForObject("select balance from club_finance where career_id = ? and club_id = ?", Long.class, career, c().clubId));
        var no = staff.offer(c(), target.id(), 50, 2);
        assertEquals(Verdict.WANTS_MORE, no.verdict());
        assertEquals(Verdict.ACCEPT, staff.offer(c(), target.id(), no.wage(), 2).verdict());
        assertTrue(staff.view(c()).people().stream().anyMatch(p -> p.id() == target.id() && p.wage() == no.wage() && p.contractUntil().equals(LocalDate.of(c().today.getYear() + 2, 6, 30))));
    }

    static double absence(double skill) {
        db.update("update staff set skills = jsonb_set(skills, '{MEDICAL}', to_jsonb(?::numeric)) where career_id = ? and club_id is not null and role = 'PHYSIO'", skill, career);
        double q = staff.staff(c()).treatment();
        System.out.printf("physiotherapists at %.2f: %.2f days won per day%n", skill, q);
        return q;
    }

    @Test @Order(2) void treatmentWagesAndContractsWorkOverTime() {
        assertTrue(absence(.15) < 0 && absence(.95) > 0);
        long hurt = db.queryForObject("select player_id from career_player where career_id = ? and club_id = ? order by ability desc limit 1", Long.class, career, c().clubId);
        LocalDate until = c().today.plusDays(90);
        db.update("update career_player set injury = 'Knee ligament damage', injured_until = ? where career_id = ? and player_id = ?", until, career, hurt);
        long leaving = staff.view(c()).people().stream().filter(p -> p.role() == Role.SCOUT).findFirst().orElseThrow().id();
        db.update("update staff set contract_until = ? where id = ?", c().today.plusDays(20), leaving);
        long wages = staff.view(c()).weeklyWages();
        LocalDate stop = c().today.plusDays(45);
        while (c().today.isBefore(stop)) { Long f = app.getBean(WorldService.class).advance(career, WorldService.Step.WEEK).userFixture(); if (f != null) app.getBean(director.app.match.LiveMatchService.class).instant(career, f); }
        LocalDate now = db.queryForObject("select injured_until from career_player where career_id = ? and player_id = ?", LocalDate.class, career, hurt);
        System.out.println("90 days out became " + (now.toEpochDay() - until.toEpochDay() + 90));
        assertTrue(now.isBefore(until));
        assertTrue(staff.view(c()).people().stream().noneMatch(p -> p.id() == leaving), "an expired contract ends");
        long charged = -db.queryForObject("select sum(amount) from ledger where career_id = ? and kind = 'STAFF' and coalesce(note, '') not like 'Settlement%'", Long.class, career);
        System.out.println("staff wages per week " + wages + ", charged so far " + charged);
        assertTrue(charged > 2 * wages && charged < 8 * wages);
        assertEquals(0, db.queryForObject("select count(*) from club_finance f where career_id = ? and abs(balance - (select sum(amount) from ledger l where l.career_id = f.career_id and l.club_id = f.club_id)) > 1", Integer.class, career));
    }

    @Test @Order(3) void analystsDecideWhatReportsShow() {
        long next = db.queryForObject("select f.id from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.status = 'SCHEDULED' and (f.home_id = ? or f.away_id = ?) order by f.match_date limit 1", Long.class, career, c().clubId, c().clubId);
        var f = app.getBean(ResultService.class).fixture(next);
        int[] seen = new int[2];
        for (int i = 0; i < 2; i++) {
            db.update("update staff set skills = jsonb_set(skills, '{ANALYSIS}', to_jsonb(?::numeric)) where career_id = ? and club_id is not null and role = 'ANALYST'", i == 0 ? .1 : .95, career);
            seen[i] = app.getBean(ScoutingService.class).view(c(), f.id()).toString().length();
        }
        System.out.println("report length with weak and strong analysts " + Arrays.toString(seen));
        assertTrue(seen[1] > seen[0]);
    }
}
