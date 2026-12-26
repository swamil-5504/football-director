package director.match;

import static org.junit.jupiter.api.Assertions.*;

import director.domain.*;
import director.tactics.setpieces.*;
import director.tactics.setpieces.Routine.*;
import director.tactics.setpieces.SetPiecePlan.*;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.stream.IntStream;

/** Rehearsed set pieces inside real simulated matches. Seeds are fixed. */
class SetPieceTest {
    static final int MATCHES = 160;

    static TeamSheet team(long base, int aerial) {
        TeamSheet s = ExecutionTest.team(base, ExecutionTest.T433, 70);
        return new TeamSheet(base, s.name(), s.tactic(), tall(s.starters(), aerial), tall(s.bench(), aerial), .8, true);
    }

    static List<MatchPlayer> tall(List<MatchPlayer> l, int aerial) {
        return l.stream().map(p -> p.position() == Position.GK ? p : new MatchPlayer(p.id(), p.name(), p.shirt(), p.position(), p.attributes().with(Attr.HEADING, aerial).with(Attr.JUMPING, aerial), 1, .7)).toList();
    }

    static SetPiecePlan plan(TeamSheet s, double familiarity, Defence d, Play... plays) {
        var a = s.starters().stream().map(MatchPlayer::attributes).toList();
        var corners = Arrays.stream(plays).filter(p -> !p.shot()).map(p -> Routine.assign(p.name(), p, Swing.IN, a, familiarity)).toList();
        var free = Arrays.stream(plays).map(p -> Routine.assign(p.name(), p, Swing.IN, a, familiarity)).toList();
        return SetPiecePlan.of(corners, free, d);
    }

    record Tally(double corners, double xgPerCorner, double goals, double setPieceGoals, Set<String> used) {}

    /** What the home side gets directly from its own corner deliveries, not from rebounds and later play. */
    static Tally play(TeamSheet a, TeamSheet b) { return play(a, b, MATCHES); }

    static Tally play(TeamSheet a, TeamSheet b, int matches) {
        var used = Collections.synchronizedSet(new TreeSet<String>());
        double[] t = IntStream.range(0, matches).parallel().mapToObj(i -> {
            var r = MatchSimulation.play(a, b, new MatchContext(5000 + i * 1009L, true, .5, 1, MatchContext.Weather.CLEAR, false, false, 0, 0));
            double corners = 0, xg = 0, goals = 0;
            double since = -99;
            for (MatchEvent e : r.events()) {
                if (e.side() != 0) continue;
                if (e.type() == EventType.CORNER) { corners++; since = e.second(); used.add(e.detail()); }
                if (e.type() == EventType.SHOT && e.detail().startsWith("SET_PIECE") && e.second() - since < 12 && e.second() >= since) { xg += e.xg(); if (e.outcome() == Outcome.GOAL) goals++; }
            }
            return new double[]{corners, xg, r.homeGoals(), goals};
        }).reduce(new double[4], (x, y) -> new double[]{x[0] + y[0], x[1] + y[1], x[2] + y[2], x[3] + y[3]});
        var out = new Tally(t[0] / matches, t[1] / t[0], t[2] / matches, t[3] / matches, used);
        System.out.printf(Locale.ROOT, "corners %.1f  xG per corner %.4f  goals %.2f  from corners %.2f  %s%n", out.corners(), out.xgPerCorner(), out.goals(), out.setPieceGoals(), out.used());
        return out;
    }

    static final Play[] CROSSES = {Play.NEAR_POST, Play.FAR_POST, Play.CENTRAL};

    @Test void rehearsalPaysAndTheFootballStaysPlausible() {
        TeamSheet a = team(100, 72), b = team(300, 72);
        Tally none = play(a, b), raw = play(a.withSetPieces(plan(a, .05, Defence.STANDARD, CROSSES)), b), drilled = play(a.withSetPieces(plan(a, .95, Defence.STANDARD, CROSSES)), b);
        assertTrue(drilled.xgPerCorner() > raw.xgPerCorner() * 1.15, drilled + " v " + raw);
        for (Tally t : List.of(none, raw, drilled)) assertTrue(t.xgPerCorner() > .012 && t.xgPerCorner() < .065, t.toString());
        assertTrue(drilled.setPieceGoals() < .45, "corners must not dominate: " + drilled);
    }

    @Test void aerialAbilityDecidesCrosses() {
        TeamSheet tall = team(100, 85), small = team(100, 55), rival = team(300, 72);
        Tally t = play(tall.withSetPieces(plan(tall, .6, Defence.STANDARD, CROSSES)), rival, 400), s = play(small.withSetPieces(plan(small, .6, Defence.STANDARD, CROSSES)), rival, 400);
        assertTrue(t.xgPerCorner() > s.xgPerCorner() * 1.15, t + " v " + s);
    }

    @Test void everyRoutineIsPlayableAndNamedInTheReport() {
        TeamSheet a = team(100, 72), b = team(300, 72);
        Tally t = play(a.withSetPieces(plan(a, .6, new Defence(Marking.ZONAL, 2, 3), Play.values())), b.withSetPieces(plan(b, .6, new Defence(Marking.MAN, 1, 2), Play.values())));
        assertEquals(Set.of("NEAR_POST", "FAR_POST", "CENTRAL", "EDGE_OF_BOX", "SHORT"), t.used());
    }

    @Test void namedTakersTakeThemAndMatchesReplayExactly() {
        TeamSheet a = team(100, 72), b = team(300, 72);
        var p = plan(a, .6, Defence.STANDARD, Play.values());
        var named = a.withSetPieces(new SetPiecePlan(p.corners(), p.freeKicks(), p.defence(), List.of(106L), List.of(109L), KeeperHabit.WAITS));
        int corners = 0;
        for (long seed = 1; seed <= 16; seed++) {
            var r = MatchSimulation.play(named, b, MatchContext.knockout(seed));
            assertEquals(r.events(), MatchSimulation.play(named, b, MatchContext.knockout(seed)).events());
            boolean on = true;
            for (MatchEvent e : r.events()) {
                if (e.side() == 0 && (e.type() == EventType.SUBSTITUTION || e.type() == EventType.RED_CARD || e.type() == EventType.INJURY)) on = false;
                if (on && e.side() == 0 && e.type() == EventType.CORNER) { corners++; assertEquals(106L, e.player()); }
            }
        }
        assertTrue(corners > 5);
    }

    @Test void freeKicksHaveTheirOwnTakersAndOldPlansUseTheSameForBoth() {
        TeamSheet a = team(100, 72), b = team(300, 72);
        var p = plan(a, .6, Defence.STANDARD, Play.values());
        assertEquals(List.of(106L), new SetPiecePlan(p.corners(), p.freeKicks(), p.defence(), List.of(106L), List.of(), KeeperHabit.WAITS).freeKickTakers());
        var named = a.withSetPieces(new SetPiecePlan(p.corners(), p.freeKicks(), p.defence(), List.of(106L), List.of(109L), KeeperHabit.WAITS, List.of(107L), List.of(105L)));
        int corners = 0, free = 0;
        for (long seed = 1; seed <= 30; seed++) for (MatchEvent e : MatchSimulation.play(named, b, MatchContext.knockout(seed)).events()) {
            if (e.side() == 0 && (e.type() == EventType.SUBSTITUTION || e.type() == EventType.RED_CARD || e.type() == EventType.INJURY)) break;
            if (e.side() == 0 && e.type() == EventType.CORNER) { corners++; assertEquals(106L, e.player()); }
            if (e.side() == 0 && e.type() == EventType.FREE_KICK && !e.detail().isEmpty()) { free++; assertEquals(107L, e.player()); }
        }
        assertTrue(corners > 5 && free > 3, corners + " corners, " + free + " free kicks");
    }

    @Test void aGoodCaptainTakesPressureOffThePenaltyTaker() {
        assertEquals(.8, SetPieceModel.calmed(.8, 45), 1e-9);
        assertTrue(SetPieceModel.calmed(.8, 90) < SetPieceModel.calmed(.8, 70) && SetPieceModel.calmed(.8, 99) >= .59);
    }
}
