package director.app;

import static org.junit.jupiter.api.Assertions.*;

import director.app.model.*;
import director.app.model.Repositories.*;
import director.app.world.*;
import director.match.*;
import director.world.competition.*;

import org.junit.jupiter.api.*;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;

/** A real season of every competition from kick-off to the next season, then the rules that protect results. */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class SeasonTest {
    static ConfigurableApplicationContext app;
    static JdbcTemplate db;
    static Career career;

    @BeforeAll static void start() {
        app = SpringApplication.run(DirectorApplication.class, "--spring.datasource.url=" + TestDb.fresh("football_test_season"), "--server.port=0");
        db = app.getBean(JdbcTemplate.class);
        long club = db.queryForObject("select id from club where code = 'LIN'", Long.class);
        career = app.getBean(CareerService.class).create("Season", "Test", "England", "BALANCED", club, 7L);
    }

    @AfterAll static void stop() { app.close(); }

    static int n(String sql, Object... a) { return db.queryForObject(sql, Integer.class, a); }

    static CompetitionSeason season(String code, int year) {
        return app.getBean(Seasons.class).findByCareerIdAndSeasonYearOrderByCompetitionId(career.id, year).stream().filter(s -> app.getBean(Competitions.class).findById(s.competitionId).orElseThrow().code.equals(code)).findFirst().orElseThrow();
    }

    static ResultService.Final score(long f, int h, int a) { return new ResultService.Final(f, h, a, h, a, false, null, null, Result.Discipline.NONE, Result.Discipline.NONE, 1, 1); }

    @Test @Order(1) void resultsCannotBeCountedTwiceEvenUnderConcurrency() throws Exception {
        ResultService results = app.getBean(ResultService.class);
        long season = season("GER2", 2026).id;
        var f = db.queryForList("select id from fixture where season_id = ? and round = 1 order by id", Long.class, season);
        var pool = Executors.newFixedThreadPool(8);
        List<Future<?>> jobs = new ArrayList<>();
        // Every result delivered four times at once, all matches of the round at the same time.
        for (int i = 0; i < 4; i++) for (long id : f) jobs.add(pool.submit(() -> results.record(List.of(score(id, 2, 1)), LocalDate.of(2026, 8, 14))));
        for (var j : jobs) j.get(30, TimeUnit.SECONDS);
        pool.shutdown();
        assertEquals(9, n("select count(*) from match_result r join fixture f on f.id = r.fixture_id where f.season_id = ?", season));
        assertEquals(27, n("select sum(official_points) from league_standing where season_id = ?", season));
        assertEquals(18, n("select sum(played) from league_standing where season_id = ?", season));
        assertThrows(ApiException.class, () -> results.record(List.of(score(f.getFirst(), 0, 5)), LocalDate.of(2026, 8, 14)));
        assertThrows(DataAccessException.class, () -> db.update("insert into match_result (fixture_id, home_goals, away_goals, normal_home, normal_away, official_date) values (?,1,1,1,1,now())", f.getFirst()));

        // A correction replaces the old contribution instead of adding to it.
        results.correct(f.getFirst(), 0, 3, "Ineligible player", LocalDate.of(2026, 8, 20));
        assertEquals(27, n("select sum(official_points) from league_standing where season_id = ?", season));
        long away = db.queryForObject("select away_id from fixture where id = ?", Long.class, f.getFirst()), home = db.queryForObject("select home_id from fixture where id = ?", Long.class, f.getFirst());
        assertEquals(3, n("select official_points from league_standing where season_id = ? and club_id = ?", season, away));
        assertEquals(0, n("select official_points from league_standing where season_id = ? and club_id = ?", season, home));
        assertEquals(1, n("select count(*) from result_correction where fixture_id = ? and reason = 'Ineligible player'", f.getFirst()));
    }

    @Test @Order(2) void postponedAbandonedAndCancelledMatchesFollowTheRules() {
        ResultService results = app.getBean(ResultService.class);
        CompetitionAdmin admin = app.getBean(CompetitionAdmin.class);
        long season = season("GER2", 2026).id;
        var f = db.queryForList("select id from fixture where season_id = ? and round = 2 order by id", Long.class, season);
        int total = n("select count(*) from fixture where season_id = ?", season);
        LocalDate free = LocalDate.of(2026, 9, 3);
        results.postpone(f.get(0), free);
        assertEquals("POSTPONED", db.queryForObject("select status from fixture where id = ?", String.class, f.get(0)));
        assertThrows(ApiException.class, () -> results.postpone(f.get(1), LocalDate.of(2027, 8, 1)));
        admin.abandon(f.get(1), 1, 0, true, free);
        assertEquals(30, n("select sum(official_points) from league_standing where season_id = ?", season));
        admin.abandon(f.get(2), null, null, false, free);
        assertEquals("ABANDONED", db.queryForObject("select status from fixture where id = ?", String.class, f.get(2)));
        results.postpone(f.get(2), LocalDate.of(2026, 9, 4));
        assertEquals(total, n("select count(*) from fixture where season_id = ?", season), "moving matches never duplicates them");
    }

    @Test @Order(3) void aWholeSeasonPlaysItselfAndTheNextOneStarts() {
        WorldService world = app.getBean(WorldService.class);
        long t = System.nanoTime();
        var out = world.advance(career.id, WorldService.Step.SEASON_END);
        System.out.printf("SEASON: %d matches over %d days in %.1f s%n", out.matchesPlayed(), out.days(), (System.nanoTime() - t) / 1e9);
        assertTrue(out.newSeason());
        assertEquals(LocalDate.of(2027, 7, 1), out.today());
        int[] sizes = {20, 24, 18, 18};
        String[] codes = {"ENG1", "ENG2", "GER1", "GER2"};
        Map<String, Set<Long>> next = new HashMap<>();
        for (int i = 0; i < 4; i++) {
            CompetitionSeason s = season(codes[i], 2026);
            assertEquals("COMPLETED", s.status);
            int size = sizes[i], games = 2 * (size - 1);
            assertEquals(size * (size - 1), n("select count(*) from fixture where season_id = ? and stage = 'LEAGUE' and status = 'COMPLETED'", s.id));
            assertEquals(size, n("select count(*) from season_history where season_id = ? and played = ?", s.id, games));
            assertEquals(1, n("select count(*) from season_history where season_id = ? and champion and final_position = 1", s.id));
            assertEquals(n("select sum(goals_for) from season_history where season_id = ?", s.id), n("select sum(goals_against) from season_history where season_id = ?", s.id));
            // Independently recompute points straight from the results.
            assertEquals(0, n("""
                    select count(*) from season_history h where h.season_id = ? and h.points <> (select sum(case when (f.home_id = h.club_id) = (r.normal_home > r.normal_away) and r.normal_home <> r.normal_away then 3 when r.normal_home = r.normal_away then 1 else 0 end)
                        from fixture f join match_result r on r.fixture_id = f.id where f.season_id = h.season_id and f.stage = 'LEAGUE' and h.club_id in (f.home_id, f.away_id))""", s.id));
            assertEquals(10, n("select count(*) from season_award where season_id = ? and kind = 'GOALS'", s.id));
            next.put(codes[i], new HashSet<>(app.getBean(ResultService.class).clubs(season(codes[i], 2027).id)));
            assertEquals(size, next.get(codes[i]).size());
            assertEquals(size * (size - 1), n("select count(*) from fixture where season_id = ?", season(codes[i], 2027).id));
        }
        assertEquals(80, next.values().stream().mapToInt(Set::size).sum());
        assertEquals(80, n("select count(*) from club"));
        check("ENG1", "ENG2", 3, next);
        int german = n("select count(*) from season_history where season_id = ? and promoted", season("GER2", 2026).id);
        assertTrue(german == 2 || german == 3);
        check("GER1", "GER2", german, next);
        for (String cup : List.of("ENGCUP", "GERCUP")) assertNotNull(season(cup, 2026).winnerId);
        // Two two-legged semi-finals and a final; every European place awarded.
        assertEquals(5, n("select count(*) from fixture where season_id = ? and stage like 'PLAYOFF%'", season("ENG2", 2026).id));
        for (String l : List.of("ENG1", "GER1")) assertTrue(n("select count(*) from season_history where season_id = ? and qualification is not null", season(l, 2026).id) >= 6);
        // Nobody is on the pitch twice in a day, and players carry sensible states.
        assertEquals(0, n("select count(*) from (select m.player_id, f.match_date from player_match m join fixture f on f.id = m.fixture_id group by 1, 2 having count(*) > 1) x"));
        var goals = db.queryForMap("select round(avg(home_goals + away_goals), 2) g, round(100.0 * avg((home_goals > away_goals)::int), 1) h, round(100.0 * avg((home_goals = away_goals)::int), 1) d from match_result r join fixture f on f.id = r.fixture_id where f.stage = 'LEAGUE' and result_type = 'PLAYED'");
        System.out.println("SEASON: goals per match, home wins, draws: " + goals);
        double g = ((Number) goals.get("g")).doubleValue();
        assertTrue(g > 2.2 && g < 3.8, "goals per match " + g);
        db.query("select k.code, c.name, h.points, h.goals_for, h.goals_against, h.qualification, h.promoted, h.relegated from season_history h join competition_season s on s.id = h.season_id join competition k on k.id = s.competition_id join club c on c.id = h.club_id where h.final_position <= 3 or h.relegated or h.promoted order by k.id, h.final_position",
                rs -> { System.out.println("SEASON: " + rs.getString(1) + " " + rs.getString(2) + " " + rs.getInt(3) + "pts " + rs.getInt(4) + ":" + rs.getInt(5) + " " + rs.getString(6) + (rs.getBoolean(7) ? " UP" : "") + (rs.getBoolean(8) ? " DOWN" : "")); });
        db.query("select k.code, p.name, a.total from season_award a join competition_season s on s.id = a.season_id join competition k on k.id = s.competition_id join player p on p.id = a.player_id where a.rank = 1 and a.kind = 'GOALS' order by k.id", rs -> { System.out.println("SEASON: top scorer " + rs.getString(1) + " " + rs.getString(2) + " " + rs.getInt(3)); });
    }

    /** The race table must tell the same story as the places that were awarded, also when the cup moved one. */
    @SuppressWarnings("unchecked")
    @Test @Order(4) void theRaceAgreesWithTheEuropeanPlaces() {
        var web = app.getBean(director.app.web.CompetitionController.class);
        for (String l : List.of("ENG1", "GER1")) {
            long id = season(l, 2026).id;
            Map<Long, String> awarded = new HashMap<>();
            db.queryForList("select club_id, qualification from season_history where season_id = ? and qualification is not null", id).forEach(r -> awarded.put((Long) r.get("club_id"), (String) r.get("qualification")));
            var race = web.race(id);
            var targets = (List<director.app.web.CompetitionController.Target>) race.get("targets");
            Map<Long, String> shown = new HashMap<>();
            for (var row : (List<director.app.web.CompetitionController.RaceRow>) race.get("rows")) for (var g : targets)
                if (g.kind() != null && g.kind().ordinal() <= Zone.Kind.CONFERENCE_LEAGUE.ordinal() && row.verdicts().get(g.name()) == Race.Verdict.CONFIRMED) shown.put(row.outlook().club(), g.kind().name());
            assertEquals(awarded, shown, l);
        }
    }

    private static void check(String upper, String lower, int moves, Map<String, Set<Long>> next) {
        var up = db.queryForList("select club_id from season_history where season_id = ? and promoted", Long.class, season(lower, 2026).id);
        var down = db.queryForList("select club_id from season_history where season_id = ? and relegated", Long.class, season(upper, 2026).id);
        assertEquals(moves, up.size());
        assertEquals(moves, down.size());
        assertTrue(next.get(upper).containsAll(up) && next.get(lower).containsAll(down));
        assertTrue(Collections.disjoint(next.get(upper), down));
    }

    @Test @Order(5) void theArchiveSurvivesLaterSeasons() {
        String snapshot = "select md5(string_agg(h::text, ',' order by season_id, club_id)) from season_history h join competition_season s on s.id = h.season_id where s.season_year = 2026";
        String before = db.queryForObject(snapshot.replace("season_id, club_id", "h.season_id, h.club_id"), String.class);
        // Into the new season far enough to play many matches.
        for (int i = 0; i < 6; i++) app.getBean(WorldService.class).advance(career.id, WorldService.Step.WEEK);
        long s = season("ENG1", 2026).id;
        assertThrows(DataAccessException.class, () -> db.update("update season_history set points = 0 where season_id = ?", s));
        assertThrows(ApiException.class, () -> app.getBean(ResultService.class).adjust(s, app.getBean(ResultService.class).clubs(s).getFirst(), -3, "x", "y", "ACTIVE", LocalDate.now()));
        assertEquals(before, db.queryForObject(snapshot.replace("season_id, club_id", "h.season_id, h.club_id"), String.class));
    }
}
