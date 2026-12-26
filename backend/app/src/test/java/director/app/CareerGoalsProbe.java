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
            var fixtures = db.queryForList("select id from fixture where stage = ? and round <= 6 order by id", Long.class, SeasonService.LEAGUE).stream().map(results::fixture).toList();
            var full = days.prepare(c, fixtures, true);
            show("as in a career", full, p -> p);
            show("no set-piece plans", full, p -> with(p, s -> s.withSetPieces(null), p.context()));
            show("no execution", full, p -> with(p, s -> s.withExecution(Map.of()), p.context()));
            show("no referee/weather", full, p -> with(p, s -> s, MatchContext.league(p.context().seed())));
            show("nobody changes tactics", full, p -> with(p, s -> new TeamSheet(s.id(), s.name(), s.tactic(), s.starters(), s.bench(), s.familiarity(), false, s.execution(), s.setPieces()), p.context()));
            show("neutral mentality", full, p -> with(p, s -> tactic(s, s.tactic().with(s.tactic().instructions().withMentality(TeamInstructions.balanced().mentality()))), p.context()));
            show("balanced instructions", full, p -> with(p, s -> tactic(s, s.tactic().with(TeamInstructions.balanced())), p.context()));
            show("equal lab players", full, p -> with(p, s -> level(s), p.context()));
            show("no counterattack order", full, p -> with(p, s -> tactic(s, s.tactic().with(calm(s.tactic().instructions()))), p.context()));
            show("none of these", full, p -> with(p, s -> s.withExecution(Map.of()).withSetPieces(null), MatchContext.league(p.context().seed())));
        }
    }

    static TeamSheet tactic(TeamSheet s, Tactic t) { return new TeamSheet(s.id(), s.name(), t, s.starters(), s.bench(), s.familiarity(), s.autoManaged(), s.execution(), s.setPieces()); }

    static TeamInstructions calm(TeamInstructions i) { return i.transition(i.onLoss(), TeamInstructions.OnWin.BALANCED, i.distribution(), i.distributeQuickly()); }

    static TeamSheet level(TeamSheet s) {
        UnaryOperator<MatchPlayer> same = p -> new MatchPlayer(p.id(), p.name(), p.shirt(), p.position(), director.world.squad.AttributeEstimator.estimate(73, p.position(), 26, 184, p.id()), .97, .7);
        return new TeamSheet(s.id(), s.name(), s.tactic(), s.starters().stream().map(same).toList(), s.bench().stream().map(same).toList(), s.familiarity(), s.autoManaged(), s.execution(), s.setPieces());
    }

    static MatchdayService.Prepared with(MatchdayService.Prepared p, UnaryOperator<TeamSheet> s, MatchContext c) { return new MatchdayService.Prepared(p.fixture(), s.apply(p.home()), s.apply(p.away()), c); }

    static void show(String name, List<MatchdayService.Prepared> all, UnaryOperator<MatchdayService.Prepared> change) {
        var r = all.parallelStream().map(change).map(p -> MatchdayService.played(p, MatchSimulation.play(p.home(), p.away(), p.context()))).toList();
        double[] v = new double[6];
        for (var m : r) for (var t : m.analysis().teams) { double n = 2.0 * r.size(); v[0] += t.goals() / n; v[1] += t.xg() / n; v[2] += t.shots() / n; v[3] += t.setPieceXg() / n; v[4] += t.counterXg() / n; v[5] += t.passes() / n; }
        double home = r.stream().filter(m -> m.analysis().teams[0].goals() > m.analysis().teams[1].goals()).count() * 100.0 / r.size(), level = r.stream().filter(m -> m.analysis().teams[0].goals() == m.analysis().teams[1].goals()).count() * 100.0 / r.size();
        System.out.printf(Locale.ROOT, "PROBE %-20s home wins %.1f draws %.1f n %d goals %.2f xG %.2f shots %.1f setxG %.2f counterxG %.2f passes %.0f%n", name, home, level, r.size(), v[0], v[1], v[2], v[3], v[4], v[5]);
    }
}
