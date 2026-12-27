package director.app;

import static org.junit.jupiter.api.Assertions.*;

import director.app.match.*;
import director.app.model.*;
import director.app.web.TacticController;
import director.app.world.*;
import director.domain.*;

import org.junit.jupiter.api.*;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.*;

/** AI managers in a real autumn: who they are, how they prepare for the user, and how they lose and find jobs. */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class ManagerIntegrationTest {
    static ConfigurableApplicationContext app;
    static JdbcTemplate db;
    static ManagerService managers;
    static long career;

    @BeforeAll static void start() {
        app = SpringApplication.run(DirectorApplication.class, "--spring.datasource.url=" + TestDb.fresh("football_test_managers"), "--server.port=0");
        db = app.getBean(JdbcTemplate.class);
        managers = app.getBean(ManagerService.class);
        career = app.getBean(CareerService.class).create("Managers", "Test", "England", "BALANCED", db.queryForObject("select id from club where code = 'ARS'", Long.class), 5L).id;
    }

    @AfterAll static void stop() { if (app != null) app.close(); }

    static Career c() { return app.getBean(CareerService.class).get(career); }
    static Long next(WorldService.Step s) { return app.getBean(WorldService.class).advance(career, s).userFixture(); }

    @Test @Order(1) void managersDifferAndShowIt() {
        var all = managers.managers(c());
        long employed = all.stream().filter(m -> m.clubId() != null).count();
        assertEquals(db.queryForObject("select count(*) from club_state where career_id = ?", Integer.class, career) - 1, employed, "every club but the user's");
        all.stream().limit(3).forEach(m -> System.out.println("manager " + m.name() + ", " + m.club() + ", " + m.reputation() + ": " + m.style()));
        var ids = db.queryForList("select f.id from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.home_id <> ? and f.away_id <> ? order by f.match_date, f.id limit 38", Long.class, career, c().clubId, c().clubId);
        var p = app.getBean(MatchdayService.class).prepare(c(), ids.stream().map(app.getBean(ResultService.class)::fixture).toList(), true);
        Map<String, Integer> shapes = new TreeMap<>();
        p.forEach(x -> { shapes.merge(x.home().tactic().formation(), 1, Integer::sum); shapes.merge(x.away().tactic().formation(), 1, Integer::sum); });
        System.out.println("formations " + shapes);
        assertTrue(shapes.size() >= 5);
        assertEquals(p.getFirst().home().tactic(), app.getBean(MatchdayService.class).prepare(c(), List.of(p.getFirst().fixture()), true).getFirst().home().tactic());
        System.out.println("own job " + managers.job(c()));
    }

    @Test @Order(2) void rivalsPrepareOnlyWithEvidence() {
        // Attack down the right in every match and see who notices.
        var api = app.getBean(TacticController.class);
        var t = api.list(career).stream().filter(TacticController.View::active).findFirst().orElseThrow();
        TeamInstructions i = t.tactic().instructions();
        var right = t.tactic().with(i.finalThird(i.workBallIntoBox(), i.earlyCrosses(), i.overlap(), i.underlap(), TeamInstructions.Focus.RIGHT));
        api.update(career, t.id(), new TacticController.Save(t.name(), right, Arrays.asList(t.starters()), Arrays.asList(t.bench())));
        int changed = 0, played = 0;
        for (Long f = next(WorldService.Step.NEXT_MATCH); c().today.isBefore(LocalDate.of(2026, 11, 25)); f = next(WorldService.Step.NEXT_MATCH)) {
            long id = f;
            assertThrows(ApiException.class, () -> managers.rivalPlan(c(), app.getBean(ResultService.class).fixture(id)), "secret before the match");
            app.getBean(LiveMatchService.class).instant(career, f);
            var plan = managers.rivalPlan(c(), app.getBean(ResultService.class).fixture(f));
            if (played++ < 4) assertTrue(plan.changes().isEmpty(), "too early to know anything");
            if (!plan.changes().isEmpty()) { changed++; System.out.println("rival plan after " + plan.matchesWatched() + " matches, " + plan.manager() + ": " + plan.changes()); }
        }
        System.out.println(played + " matches, " + changed + " rivals prepared something special");
        assertTrue(changed >= 1 && changed < played - 3, "some managers adapt, others do not");
    }

    @Test @Order(3) void clubsReplaceManagersWithinReason() {
        db.queryForList("select title, body from news where career_id = ? and kind in ('MANAGER', 'BOARD') order by id limit 14", career).forEach(x -> System.out.println("news " + x));
        int gone = db.queryForObject("select count(*) from manager_history where career_id = ? and reason = 'DISMISSED'", Integer.class, career);
        System.out.println("dismissals until late November: " + gone);
        int clubs = db.queryForObject("select count(*) from club_state where career_id = ?", Integer.class, career);
        assertTrue(gone * 5 <= clubs, "no wave of dismissals: " + gone + " of " + clubs);
        // The board of the weakest performer has seen enough.
        db.update("update manager set pressure = 1, since = date '2025-07-01' where id = (select m.id from manager m join club_state s on s.career_id = m.career_id and s.club_id = m.club_id where m.career_id = ? order by m.pressure desc limit 1)", career);
        Set<Long> before = new HashSet<>(db.queryForList("select id from manager where career_id = ? and pressure = 1", Long.class, career));
        while (c().today.isBefore(LocalDate.of(2027, 1, 25))) {
            // The board may well have seen enough of us too.
            if (db.queryForObject("select dismissed is not null from seat where career_id = ?", Boolean.class, career)) managers.accept(c(), ((Number) managers.offers(c()).getFirst().get("clubId")).longValue());
            Long f = next(WorldService.Step.WEEK); if (f != null) app.getBean(LiveMatchService.class).instant(career, f);
        }
        assertTrue(db.queryForObject("select count(*) from manager_history where career_id = ? and reason = 'DISMISSED'", Integer.class, career) >= 1);
        System.out.println("under most pressure: " + before + ", history " + db.queryForList("select reason, count(*) from manager_history where career_id = ? group by 1", career));
        assertEquals(0, db.queryForObject("select count(*) from club_state s where s.career_id = ? and s.club_id <> ? and not exists (select 1 from manager m where m.career_id = s.career_id and m.club_id = s.club_id) and not exists (select 1 from vacancy v where v.career_id = s.career_id and v.club_id = s.club_id)", Integer.class, career, c().clubId), "every club has a manager or is looking for one");
        assertEquals(0, db.queryForObject("select count(*) from vacancy where career_id = ? and fill_on < ?", Integer.class, career, c().today), "vacancies are filled in time");
        assertEquals(0, db.queryForObject("select count(*) from club_state s join manager m on m.career_id = s.career_id and m.club_id = s.club_id where s.career_id = ? and s.philosophy <> m.convictions->>'philosophy'", Integer.class, career), "clubs play their manager's football");
    }

    @Test @Order(4) void theUserCanChangeClubs() {
        long old = c().clubId, wanted = db.queryForObject("select club_id from club_state s join club k on k.id = s.club_id where career_id = ? and club_id <> ? order by k.reputation desc limit 1", Long.class, career, old), modest = db.queryForObject("select k.id from club k join club_state s on s.club_id = k.id and s.career_id = ? where k.country = 'England' and k.id <> ? order by k.reputation limit 1", Long.class, career, old);
        for (long k : List.of(wanted, modest)) { db.update("update manager set club_id = null where career_id = ? and club_id = ?", career, k); db.update("insert into vacancy (career_id, club_id, since, fill_on) values (?,?,?,?) on conflict do nothing", career, k, c().today, c().today.plusDays(10)); }
        db.update("update seat set manager_reputation = 66, board_pressure = 0.3 where career_id = ?", career);
        assertFalse(managers.apply(c(), wanted).offered());
        assertThrows(ApiException.class, () -> managers.accept(c(), wanted));
        assertTrue(managers.apply(c(), modest).offered());
        managers.accept(c(), modest);
        assertEquals(modest, c().clubId);
        assertEquals(1, db.queryForObject("select count(*) from vacancy where career_id = ? and club_id = ?", Integer.class, career, old), "the old club looks for a successor");
        long f = next(WorldService.Step.NEXT_MATCH);
        app.getBean(LiveMatchService.class).instant(career, f);
        assertTrue(app.getBean(PeopleService.class).view(c()).players().size() >= 18);
        assertTrue(app.getBean(MarketService.class).view(c()).wages() > 0);
        while (c().today.isBefore(LocalDate.of(2027, 2, 24))) { Long g = next(WorldService.Step.WEEK); if (g != null) app.getBean(LiveMatchService.class).instant(career, g); }
        assertEquals(1, db.queryForObject("select count(*) from manager where career_id = ? and club_id = ?", Integer.class, career, old));
        System.out.println("new job " + managers.job(c()));
    }

    @Test @Order(9) void aDismissedManagerChoosesTheNextClub() {
        var world = app.getBean(WorldService.class);
        long old = c().clubId;
        managers.dismiss(c(), 19, 8, new SplittableRandom(4));
        var web = app.getBean(director.app.web.CareerController.class);
        assertNotNull(web.get(career).get("dismissed"));
        assertThrows(ApiException.class, () -> world.advance(career, WorldService.Step.DAY), "time waits for the choice");
        var offers = managers.offers(c());
        System.out.println("offers after a dismissal: " + offers);
        assertTrue(offers.size() >= 3);
        assertTrue(offers.stream().noneMatch(o -> ((Number) o.get("clubId")).longValue() == old));
        long next = ((Number) offers.getLast().get("clubId")).longValue();
        managers.accept(c(), next);
        assertEquals(next, c().clubId);
        assertNull(web.get(career).get("dismissed"));
        assertEquals("DISMISSED", db.queryForObject("select reason from manager_history where career_id = ? and club_id = ? and manager_id is null order by id desc limit 1", String.class, career, old));
        assertEquals(1, db.queryForObject("select count(*) from vacancy where career_id = ? and club_id = ?", Integer.class, career, old));
        world.advance(career, WorldService.Step.DAY);
        // Someone who is away cannot hold the others up: the best offer is taken for them.
        managers.dismiss(c(), 18, 9, new SplittableRandom(5));
        long best = ((Number) managers.offers(c()).getFirst().get("clubId")).longValue();
        db.update("update seat set away = true where career_id = ?", career);
        world.advance(career, WorldService.Step.DAY);
        assertEquals(best, c().clubId);
        db.update("update seat set away = false where career_id = ?", career);
        assertEquals(0, db.queryForObject("select count(*) from (select club_id from manager where career_id = ? and club_id is not null group by club_id having count(*) > 1) x", Integer.class, career));
    }

    /** One review by the board of the club the user is in charge of. */
    static void review() throws ReflectiveOperationException {
        Object service = org.springframework.test.util.AopTestUtils.getTargetObject(managers);
        Career c = c();
        var table = ManagerService.class.getDeclaredMethod("table", Career.class); table.setAccessible(true);
        for (Object place : (List<?>) table.invoke(service, c)) {
            var club = place.getClass().getDeclaredMethod("club"); club.setAccessible(true);
            if ((Long) club.invoke(place) != c.clubId.longValue()) continue;
            var judge = ManagerService.class.getDeclaredMethod("judge", Career.class, place.getClass(), boolean.class, SplittableRandom.class); judge.setAccessible(true);
            judge.invoke(service, c, place, true, new SplittableRandom(1));
        }
    }

    static void form(String form) { db.update("update league_standing set form = ? where club_id = ? and season_id in (select s.id from competition_season s join competition k on k.id = s.competition_id and k.type = 'LEAGUE' where s.career_id = ?)", form, c().clubId, career); }

    @Test @Order(10) void theBoardWarnsOnceAndThenActs() throws Exception {
        db.update("update seat set club_since = date '2025-07-01', board_pressure = 0.35 where career_id = ?", career);
        assertNotEquals(6, c().today.getMonthValue());
        form("LLLLLL"); review();
        assertEquals(c().today, managers.job(c()).finalWarning());
        assertEquals("FINAL_WARNING", managers.job(c()).reviews().getFirst().get("verdict"));
        assertEquals(1, db.queryForObject("select count(*) from news where career_id = ? and title = 'Final warning from the board'", Integer.class, career));
        // Better results lift it. The clock then starts again with a new warning.
        db.update("update seat set board_pressure = 0.35 where career_id = ?", career);
        form("LLWWDW"); review();
        assertNull(managers.job(c()).finalWarning());
        db.update("update seat set board_pressure = 0.35 where career_id = ?", career);
        form("LLLLLL"); review();
        assertNull(app.getBean(director.app.web.CareerController.class).get(career).get("dismissed"));
        review();
        assertNotNull(app.getBean(director.app.web.CareerController.class).get(career).get("dismissed"));
        assertTrue(managers.offers(c()).size() >= 3);
        assertEquals(List.of("DISMISSED", "FINAL_WARNING"), managers.job(c()).reviews().stream().limit(2).map(r -> r.get("verdict")).toList());
    }

    @Test @Order(11) void trophiesStayWithTheManagerWhoWonThem() {
        long old = c().clubId, cup = db.queryForObject("select s.id from competition_season s join competition k on k.id = s.competition_id where s.career_id = ? and k.code = 'ENGCUP'", Long.class, career), other = db.queryForObject("select s.id from competition_season s join competition k on k.id = s.competition_id where s.career_id = ? and k.code = 'ESPCUP'", Long.class, career);
        int before = managers.trophies(c()).size();
        db.update("update competition_season set winner_id = ? where id = ?", old, cup);
        db.update("update competition_season set winner_id = (select club_id from manager where career_id = ? and club_id <> ? limit 1) where id = ?", career, old, other);
        assertEquals(before + 1, managers.trophies(c()).size(), "won before the dismissal");
        managers.accept(c(), ((Number) managers.offers(c()).getFirst().get("clubId")).longValue());
        var won = managers.trophies(c());
        assertEquals(before + 1, won.size(), "trophies move with the manager");
        assertTrue(won.stream().anyMatch(t -> t.get("code").equals("ENGCUP") && ((Number) t.get("clubId")).longValue() == old));
        // The new club's cup win before the manager arrived does not count.
        db.update("update competition_season set winner_id = ? where id = ?", c().clubId, other);
        db.update("update seat set club_since = ? where career_id = ?", c().today.plusDays(1), career);
        assertEquals(before + 1, managers.trophies(c()).size());
    }

    @Test @Order(12) void aRelegationIsNeverSatisfyingAndADisasterCostsTheJob() throws Exception {
        long club = c().clubId;
        long season = db.queryForObject("select t.season_id from league_standing t join competition_season s on s.id = t.season_id join competition k on k.id = s.competition_id where s.career_id = ? and t.club_id = ? and k.type = 'LEAGUE'", Long.class, career, club);
        List<Long> table = new ArrayList<>(db.queryForList("select club_id from league_standing where season_id = ? and club_id <> ? order by club_id", Long.class, season, club));
        table.add(club);
        int n = table.size();
        for (int i = 0; i < n; i++) db.update("insert into season_history (season_id, club_id, final_position, played, wins, draws, losses, goals_for, goals_against, points, points_deducted, champion, promoted, relegated) values (?,?,?,0,0,0,0,0,0,0,0,?,false,?)", season, table.get(i), i + 1, i == 0, i >= n - 3);
        // The board feared it: no dismissal, but no praise either.
        endSeason(n - 2);
        assertEquals("CONCERNED", managers.job(c()).reviews().getFirst().get("verdict"));
        assertNull(app.getBean(director.app.web.CareerController.class).get(career).get("dismissed"));
        db.update("delete from board_review");
        endSeason(3);
        assertEquals("DISMISSED", managers.job(c()).reviews().getFirst().get("verdict"));
        assertNotNull(app.getBean(director.app.web.CareerController.class).get(career).get("dismissed"));
        assertTrue(managers.offers(c()).size() >= 3);
    }

    /** What happens on the first day of a new season, with the board's target for the last one. */
    static void endSeason(int target) throws Exception {
        db.update("update seat set club_since = date '2025-07-01', season_target = ? where career_id = ?", target, career);
        Career c = c();
        c.seasonYear++;
        var m = ManagerService.class.getDeclaredMethod("newSeason", Career.class);
        m.setAccessible(true);
        m.invoke(org.springframework.test.util.AopTestUtils.getTargetObject(managers), c);
    }
}
