package director.app;

import director.app.match.*;
import director.app.world.*;
import director.domain.*;
import director.match.*;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.SpringApplication;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.*;
import java.util.function.*;

/** Measurement, not a check: career matches replayed with one ingredient removed. Runs only with GOALS_PROBE set. */
@EnabledIfEnvironmentVariable(named = "GOALS_PROBE", matches = ".+")
class CareerGoalsProbe {
    @Test void removeOneIngredientAtATime() {
        try (var app = SpringApplication.run(DirectorApplication.class, "--spring.datasource.url=" + TestDb.fresh("football_test_probe"), "--server.port=0")) {
            var db = app.getBean(JdbcTemplate.class);
            var days = app.getBean(MatchdayService.class);
            long id = app.getBean(CareerService.class).create("Probe", "Test", "England", "BALANCED", db.queryForObject("select id from club where code = 'ARS'", Long.class), 5L).id;
            var c = app.getBean(CareerService.class).get(id);
            var results = app.getBean(ResultService.class);
            var fixtures = db.queryForList("select id from fixture where stage = ? and round <= 9 order by id", Long.class, SeasonService.LEAGUE).stream().map(results::fixture).toList();
            var full = days.prepare(c, fixtures, true);
            show("as in a career", full, p -> p);
            show("no set-piece plans", full, p -> with(p, s -> s.withSetPieces(null), p.context()));
            show("no execution", full, p -> with(p, s -> s.withExecution(Map.of()), p.context()));
            show("no referee/weather", full, p -> with(p, s -> s, MatchContext.league(p.context().seed())));
            show("none of these", full, p -> with(p, s -> s.withExecution(Map.of()).withSetPieces(null), MatchContext.league(p.context().seed())));
        }
    }

    static MatchdayService.Prepared with(MatchdayService.Prepared p, UnaryOperator<TeamSheet> s, MatchContext c) { return new MatchdayService.Prepared(p.fixture(), s.apply(p.home()), s.apply(p.away()), c); }

    static void show(String name, List<MatchdayService.Prepared> all, UnaryOperator<MatchdayService.Prepared> change) {
        var r = all.parallelStream().map(change).map(p -> MatchdayService.played(p, MatchSimulation.play(p.home(), p.away(), p.context()))).toList();
        double[] v = new double[6];
        for (var m : r) for (var t : m.analysis().teams) { double n = 2.0 * r.size(); v[0] += t.goals() / n; v[1] += t.xg() / n; v[2] += t.shots() / n; v[3] += t.setPieceXg() / n; v[4] += t.counterXg() / n; v[5] += t.passes() / n; }
        System.out.printf(Locale.ROOT, "PROBE %-20s n %d goals %.2f xG %.2f shots %.1f setxG %.2f counterxG %.2f passes %.0f%n", name, r.size(), v[0], v[1], v[2], v[3], v[4], v[5]);
    }
}
