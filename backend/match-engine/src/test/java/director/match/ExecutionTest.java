package director.match;

import static org.junit.jupiter.api.Assertions.*;

import director.domain.*;
import director.domain.TeamInstructions.*;
import director.tactics.understanding.*;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/** The acceptance criteria of tactical effectiveness, measured in simulated football. Fixed seeds, so results never vary. */
class ExecutionTest {
    static final int MATCHES = 300;
    static final TeamInstructions BASE = TeamInstructions.balanced();
    static final TeamInstructions COMPLEX = BASE.inPossession(Passing.SHORT, 4, 3, true, false)
            .transition(OnLoss.COUNTER_PRESS, OnWin.COUNTER, Distribution.CENTRE_BACKS, false)
            .outOfPossession(Block.HIGH, DefensiveLine.HIGH, 5, 3, true, true, Trap.NONE, Marking.MIXED, LineBehaviour.STEP_UP);
    static final Tactic T433 = Formations.tactic("4-3-3", BASE);

    static TeamSheet team(long base, Tactic t, int mental) {
        List<MatchPlayer> xi = new ArrayList<>(), bench = new ArrayList<>();
        for (int i = 0; i < 11; i++) xi.add(player(base + i, t.slots().get(i).position(), mental));
        Position[] subs = {Position.GK, Position.CB, Position.LB, Position.DM, Position.CM, Position.AM, Position.RW, Position.ST, Position.ST};
        for (int i = 0; i < subs.length; i++) bench.add(player(base + 11 + i, subs[i], mental));
        return new TeamSheet(base, "T" + base, t, xi, bench, .8, true);
    }

    static MatchPlayer player(long id, Position pos, int mental) {
        Attributes a = pos == Position.GK ? Attributes.flat(50, 72) : Attributes.flat(70, 5);
        for (Attr m : List.of(Attr.DECISIONS, Attr.ANTICIPATION, Attr.CONCENTRATION, Attr.TEAMWORK, Attr.POSITIONING)) a = a.with(m, mental);
        return new MatchPlayer(id, "P" + id, (int) (id % 100) + 1, pos, a, 1, .7);
    }

    static List<MatchPlayer> squad(TeamSheet s) { return Stream.concat(s.starters().stream(), s.bench().stream()).toList(); }

    static TeamSheet knowing(TeamSheet s, Understanding u) {
        Complexity c = Complexity.of(s.tactic(), 0);
        BuyIn b = BuyIn.of(BuyIn.Factors.neutral());
        var m = new HashMap<Long, Execution>();
        for (MatchPlayer p : squad(s)) m.put(p.id(), Execution.of(u, Learner.of(p.attributes()), b, c));
        return s.withExecution(m);
    }

    record Tally(double xgFor, double xgAgainst, double points) { double diff() { return xgFor - xgAgainst; } }

    static Tally play(TeamSheet a, TeamSheet b) { return play(a, b, MATCHES); }

    static Tally play(TeamSheet a, TeamSheet b, int matches) {
        double[] t = IntStream.range(0, matches).parallel().mapToObj(i -> {
            // Swap ends so that neither side gains from being first.
            boolean swap = i % 2 == 1;
            var r = MatchSimulation.play(swap ? b : a, swap ? a : b, new MatchContext(9000 + i / 2 * 1009L, true, .5, 1, MatchContext.Weather.CLEAR, false, false, 0, 0));
            int me = swap ? 1 : 0;
            double f = 0, g = 0;
            for (MatchEvent e : r.events()) if (e.type() == EventType.SHOT) { if (e.side() == me) f += e.xg(); else g += e.xg(); }
            int gf = swap ? r.awayGoals() : r.homeGoals(), ga = swap ? r.homeGoals() : r.awayGoals();
            return new double[]{f, g, gf > ga ? 3 : gf == ga ? 1 : 0};
        }).reduce(new double[3], (x, y) -> new double[]{x[0] + y[0], x[1] + y[1], x[2] + y[2]});
        return new Tally(t[0] / matches, t[1] / matches, t[2] / matches);
    }

    static void log(String what, Tally t) { System.out.printf(Locale.ROOT, "%-46s xG %.2f - %.2f  (%+.2f)  points %.2f%n", what, t.xgFor(), t.xgAgainst(), t.diff(), t.points()); }

    @Test void baselineProfileIsNeutralToTheLastEvent() {
        TeamSheet a = team(100, T433, 70), b = team(300, T433, 70);
        var m = new HashMap<Long, Execution>();
        for (MatchPlayer p : squad(a)) m.put(p.id(), Execution.NORMAL);
        for (long seed = 1; seed <= 5; seed++)
            assertEquals(MatchSimulation.play(a, b, MatchContext.league(seed)).events(), MatchSimulation.play(a.withExecution(m), b, MatchContext.league(seed)).events());
    }

    @Test void identicalTeamsDifferByFamiliarity() {
        TeamSheet a = team(100, T433, 70), b = team(300, T433, 70);
        Tally t = play(knowing(a, Understanding.uniform(.9)), knowing(b, Understanding.uniform(.25)));
        log("settled v strangers, same players", t);
        assertTrue(t.diff() > .15, t.toString());
        assertTrue(t.points() < 2.4, "an advantage, not a guarantee: " + t);
    }

    /** Same tactic and same attributes on the pitch; only the execution derived from intelligence differs. */
    static Tally cleverAgainstLimited(Tactic t) {
        return play(thinking(team(100, t, 70), 85), thinking(team(300, t, 70), 48), 500);
    }

    static TeamSheet thinking(TeamSheet s, int iq) {
        var e = Execution.of(Understanding.uniform(.7), Learner.of(player(1, Position.CM, iq).attributes()), BuyIn.of(BuyIn.Factors.neutral()), Complexity.of(s.tactic(), 0));
        var m = new HashMap<Long, Execution>();
        for (MatchPlayer p : squad(s)) m.put(p.id(), e);
        return s.withExecution(m);
    }

    @Test void tacticalIntelligenceMattersMoreInAComplexPlan() {
        Tally simple = cleverAgainstLimited(T433), complex = cleverAgainstLimited(T433.with(COMPLEX));
        log("clever v limited, both simple plan", simple);
        log("clever v limited, both complex plan", complex);
        assertTrue(complex.diff() > .1, complex.toString());
        assertTrue(complex.diff() > simple.diff(), complex + " v " + simple);
    }

    @Test void changingFormationCostsUntilRelearned() {
        Tactic now = Formations.tactic("3-5-2", BASE);
        TeamSheet s = team(100, now, 70), rival = team(300, T433, 70);
        Learner who = Learner.of(s.starters().get(5).attributes());
        Understanding fresh = Understanding.uniform(.85).after(T433, 5, now, 5), later = fresh;
        for (int i = 0; i < 10; i++) later = RecruitmentFit.week(later, who, Complexity.of(now, 0), .7, .9);
        // The effect is about 0.1 xG a match, so it takes many matches to see it above the noise.
        Tally first = play(knowing(s, fresh), rival, 1200), settled = play(knowing(s, later), rival, 1200);
        System.out.printf(Locale.ROOT, "understanding after change %.2f, ten weeks later %.2f%n", fresh.average(), later.average());
        log("3-5-2, first match after switching", first);
        log("3-5-2, ten weeks later", settled);
        assertTrue(settled.diff() > first.diff() + .05, settled + " v " + first);
    }

    @Test void midMatchShapeChangeUnsettlesPlayers() {
        TeamSheet a = knowing(team(100, T433, 70), Understanding.uniform(.9));
        assertTrue(a.execution().get(105L).unsettled(.15).attack() < a.execution().get(105L).attack());
        var script = List.of(new Command.Timed(2000, new Command.ChangeTactic(0, Formations.tactic("3-5-2", BASE))));
        var one = MatchSimulation.replay(a, team(300, T433, 70), MatchContext.league(3), script);
        var two = MatchSimulation.replay(a, team(300, T433, 70), MatchContext.league(3), script);
        assertEquals(one.events(), two.events(), "still reproducible");
    }
}
