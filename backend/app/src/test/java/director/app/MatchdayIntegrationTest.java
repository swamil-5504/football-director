package director.app;

import static org.junit.jupiter.api.Assertions.*;

import director.app.match.*;
import director.app.model.*;
import director.app.world.*;
import director.match.*;
import director.tactics.setpieces.*;
import director.tactics.setpieces.Routine.*;
import director.tactics.setpieces.SetPiecePlan.*;

import org.junit.jupiter.api.*;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.*;

/** Referees, conditions and set pieces in a real career. */
class MatchdayIntegrationTest {
    static ConfigurableApplicationContext app;
    static JdbcTemplate db;
    static long career;

    @BeforeAll static void start() {
        app = SpringApplication.run(DirectorApplication.class, "--spring.datasource.url=" + TestDb.fresh("football_test_matchday"), "--server.port=0");
        db = app.getBean(JdbcTemplate.class);
        career = app.getBean(CareerService.class).create("Matchday", "Test", "England", "BALANCED", db.queryForObject("select id from club where code = 'ARS'", Long.class), 5L).id;
    }

    @AfterAll static void stop() { if (app != null) app.close(); }

    static Career c() { return app.getBean(CareerService.class).get(career); }

    static List<MatchdayService.Prepared> prepare(String code, int limit) {
        var ids = db.queryForList("select f.id from fixture f join competition_season s on s.id = f.season_id join competition k on k.id = s.competition_id where s.career_id = ? and k.code = ? order by f.match_date, f.id limit ?", Long.class, career, code, limit);
        return app.getBean(MatchdayService.class).prepare(c(), ids.stream().map(app.getBean(ResultService.class)::fixture).toList(), true);
    }

    @Test void officialsAndWeatherAreConsistentVariedAndConfigured() {
        var league = prepare("ENG1", 380);
        assertTrue(league.stream().allMatch(p -> p.context().officials().var()));
        assertTrue(prepare("ENG2", 20).stream().noneMatch(p -> p.context().officials().var()), "video review only where the competition uses it");
        assertEquals(league.getFirst().context(), prepare("ENG1", 1).getFirst().context(), "the day does not change when you look again");
        Set<String> names = new HashSet<>();
        league.forEach(p -> names.add(p.context().officials().referee().name()));
        assertTrue(names.size() >= 12 && names.size() <= 22, names.toString());
        Map<String, Set<Long>> busy = new HashMap<>();
        for (var p : league.subList(0, 10)) assertTrue(busy.computeIfAbsent(p.context().officials().referee().name(), k -> new HashSet<>()).add(p.fixture().id()) && busy.get(p.context().officials().referee().name()).size() == 1, "one match per referee and round");
        double warm = league.stream().filter(p -> p.fixture().matchDate().getMonthValue() == 8).mapToDouble(p -> p.context().environment().temperatureC()).average().orElseThrow(), cold = league.stream().filter(p -> p.fixture().matchDate().getMonthValue() == 1).mapToDouble(p -> p.context().environment().temperatureC()).average().orElseThrow();
        double wet = league.stream().filter(p -> p.context().environment().rain() > 0).count() / 380.0, loud = league.stream().mapToDouble(p -> p.context().environment().atmosphere()).average().orElseThrow();
        System.out.printf("August %.1f C, January %.1f C, wet matches %.0f%%, atmosphere %.2f, referees %d%n", warm, cold, wet * 100, loud, names.size());
        assertTrue(warm > cold + 8 && wet > .15 && wet < .5 && loud > .35 && loud < .75);
    }

    @Test void theUserNamesACaptainAndTakers() {
        var pieces = app.getBean(SetPieceService.class);
        var people = app.getBean(PeopleService.class);
        var before = pieces.plan(c());
        var able = pieces.candidates(c());
        assertEquals(app.getBean(SquadService.class).squad(career, c().clubId, c().today).size(), able.size());
        long quiet = able.stream().min(Comparator.comparingInt(SetPieceService.Candidate::captain)).orElseThrow().id(), other = able.stream().filter(x -> x.id() != quiet).findFirst().orElseThrow().id();
        db.update("update career_player set morale = .5 where career_id = ? and player_id in (?, ?)", career, quiet, other);
        try {
            var p = pieces.change(c(), new SetPieceService.Change(null, null, null, null, null, null, List.of(other), List.of(quiet, other)));
            assertEquals(List.of(quiet, other), p.captains());
            assertEquals(List.of(other), p.freeKickTakers());
            assertEquals(before.takers(), p.takers(), "what is left out stays");
            assertEquals(before.corners().size(), p.corners().size());
            assertTrue(people.view(c()).players().stream().allMatch(x -> x.captain() == (x.id() == quiet)));
            pieces.change(c(), new SetPieceService.Change(null, null, null, null, null, null, null, List.of(other)));
            var morale = new HashMap<Long, Double>();
            db.query("select player_id, morale from career_player where career_id = ? and player_id in (?, ?)", rs -> { morale.put(rs.getLong(1), rs.getDouble(2)); }, career, quiet, other);
            assertEquals(.47, morale.get(quiet), 1e-3);
            assertEquals(.55, morale.get(other), 1e-3);
            assertThrows(ApiException.class, () -> pieces.change(c(), new SetPieceService.Change(null, null, null, null, null, null, null, List.of(other, other))));
        } finally { pieces.change(c(), new SetPieceService.Change(null, null, null, null, null, null, before.freeKickTakers(), List.of())); }
    }

    @Test void routinesReachTheMatchAndTrainingImprovesThem() {
        var pieces = app.getBean(SetPieceService.class);
        long corner = app.getBean(SquadService.class).squad(career, c().clubId, c().today).get(5).id();
        var made = pieces.change(c(), new SetPieceService.Change(List.of(new SetPieceService.Draft("Short one", Play.SHORT, Swing.IN, null), new SetPieceService.Draft("Near post", Play.NEAR_POST, Swing.IN, null)), null, new Defence(Marking.ZONAL, 1, 2), List.of(corner), List.of(), KeeperHabit.WAITS, null, null));
        assertTrue(made.corners().getFirst().familiarity() < made.corners().get(1).familiarity(), "a new routine is hardly known");
        assertThrows(ApiException.class, () -> pieces.change(c(), new SetPieceService.Change(null, null, null, List.of(999999L), null, null, null, null)));
        long f = app.getBean(WorldService.class).advance(career, WorldService.Step.NEXT_MATCH).userFixture();
        double later = pieces.plan(c()).corners().getFirst().familiarity();
        System.out.printf("short corner known %.2f, after preparing for one match %.2f%n", made.corners().getFirst().familiarity(), later);
        assertTrue(later > made.corners().getFirst().familiarity());
        var fixture = app.getBean(ResultService.class).fixture(f);
        var p = app.getBean(MatchdayService.class).prepare(c(), List.of(fixture), true).getFirst();
        TeamSheet mine = fixture.homeId() == c().clubId ? p.home() : p.away(), theirs = mine == p.home() ? p.away() : p.home();
        assertEquals(10, mine.setPieces().corners().getFirst().jobs().size(), "jobs are filled in from the line-up");
        assertEquals(Marking.ZONAL, mine.setPieces().defence().marking());
        assertEquals(corner, mine.setPieces().takers().getFirst(), "the named taker comes first");
        assertTrue(mine.setPieces().takers().stream().skip(1).allMatch(id -> mine.starters().stream().anyMatch(m -> m.id() == id)) && mine.setPieces().takers().size() > 1, "then the best in the line-up, in case he does not play");
        assertEquals(List.of(corner), pieces.plan(c()).takers(), "the choice itself stays as it was made");
        assertEquals(3, theirs.setPieces().corners().size());

        // A live match stored half-way must come back with the same officials, weather and routines.
        var live = app.getBean(LiveMatchService.class);
        live.start(career, f, false);
        live.advance(career, 1800);
        var before = live.get(career).sim().events();
        live.forget(career);
        assertEquals(before, live.get(career).sim().events());
        while (!live.get(career).sim().finished()) live.advance(career, 3600);
        live.finish(career);
        var o = db.queryForMap("select occasion->>'referee' r, (occasion->>'attendance')::int att, (occasion->>'capacity')::int cap, jsonb_array_length(occasion->'decisions'->'addedMinutes') halves, (occasion->'decisions'->'yellows'->>0)::int + (occasion->'decisions'->'yellows'->>1)::int yellows, (select count(*) from match_event e where e.fixture_id = d.fixture_id and type = 'YELLOW_CARD') shown from match_detail d where fixture_id = ?", f);
        System.out.println("stored occasion " + o);
        // Supporters react to the result, so only what was stored counts, not a new calculation.
        assertEquals(p.context().environment(), app.getBean(Json.class).read(db.queryForObject("select (occasion->'conditions')::text from match_detail where fixture_id = ?", String.class, f), Environment.class), "the report shows the conditions the match was played in");
        assertEquals(p.context().officials().referee().name(), o.get("r"));
        assertTrue((int) o.get("att") <= (int) o.get("cap") && (int) o.get("halves") >= 2);
        assertEquals(((Number) o.get("shown")).intValue(), o.get("yellows"));
    }
}
