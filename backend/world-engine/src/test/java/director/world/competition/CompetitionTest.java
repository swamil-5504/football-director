package director.world.competition;

import static director.world.competition.TieBreaker.*;
import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.*;

import org.junit.jupiter.api.Test;

class CompetitionTest {
    private static final CompetitionRules PL = CompetitionRules.league(List.of(GOAL_DIFFERENCE, GOALS_SCORED, HEAD_TO_HEAD_POINTS), List.of());
    private long id;

    private Result r(long h, long a, int hg, int ag) { return new Result(++id, h, a, hg, ag, id); }

    private static List<Long> order(List<Standing> t) { return t.stream().map(Standing::club).toList(); }

    private static Standing of(List<Standing> t, long c) { return t.stream().filter(s -> s.club() == c).findFirst().orElseThrow(); }

    // --- points

    @Test void winDrawLossPoints() {
        var t = LeagueTable.calculate(PL, List.of(1L, 2L, 3L), List.of(r(1, 2, 2, 0), r(1, 3, 1, 1), r(2, 3, 0, 3)), List.of(), 1);
        assertEquals(4, of(t, 1).points());
        assertEquals(0, of(t, 2).points());
        assertEquals(4, of(t, 3).points());
        assertEquals(List.of(3L, 1L, 2L), order(t));
        var one = of(t, 1);
        assertEquals(List.of(2, 1, 1, 0, 3, 1, 2), List.of(one.played(), one.wins(), one.draws(), one.losses(), one.goalsFor(), one.goalsAgainst(), one.goalDifference()));
    }

    @Test void scoringIsConfigurable() {
        var old = PL.withPoints(2, 1, 0);
        assertEquals(2, of(LeagueTable.calculate(old, List.of(1L, 2L), List.of(r(1, 2, 1, 0)), List.of(), 1), 1).points());
    }

    @Test void deliveringTheSameResultTwiceCountsOnceAndConflictsAreRefused() {
        Result x = r(1, 2, 1, 0);
        assertEquals(3, of(LeagueTable.calculate(PL, List.of(1L, 2L), List.of(x, x), List.of(), 1), 1).points());
        assertThrows(IllegalArgumentException.class, () -> LeagueTable.calculate(PL, List.of(1L, 2L), List.of(x, new Result(x.fixtureId(), 1, 2, 0, 0, 1)), List.of(), 1));
    }

    @Test void aCorrectedResultReplacesTheOldContribution() {
        var before = LeagueTable.calculate(PL, List.of(1L, 2L), List.of(new Result(9, 1, 2, 2, 1, 1)), List.of(), 1);
        var after = LeagueTable.calculate(PL, List.of(1L, 2L), List.of(new Result(9, 1, 2, 0, 3, 1)), List.of(), 1);
        assertEquals(3, of(before, 1).points());
        assertEquals(0, of(after, 1).points());
        assertEquals(1, of(after, 1).played());
        assertEquals(3, of(after, 2).points());
    }

    @Test void deductionsKeepSportingPointsVisible() {
        var t = LeagueTable.calculate(PL, List.of(1L, 2L), List.of(r(1, 2, 1, 0)), List.of(new Adjustment(1, -6, Adjustment.Status.ACTIVE), new Adjustment(2, 2, Adjustment.Status.ACTIVE),
                new Adjustment(2, -9, Adjustment.Status.REVERSED), new Adjustment(2, -9, Adjustment.Status.SUSPENDED)), 1);
        assertEquals(3, of(t, 1).sportingPoints());
        assertEquals(6, of(t, 1).deducted());
        assertEquals(-3, of(t, 1).points());
        assertEquals(2, of(t, 2).points());
        assertEquals(List.of(2L, 1L), order(t));
    }

    // --- tie-breakers

    @Test void goalDifferenceThenGoalsThenHeadToHead() {
        var t = LeagueTable.calculate(PL, List.of(1L, 2L, 3L, 4L), List.of(r(1, 4, 1, 0), r(2, 4, 3, 2), r(3, 4, 4, 0)), List.of(), 1);
        assertEquals(List.of(3L, 2L, 1L, 4L), order(t));
    }

    @Test void theConfiguredOrderDecides() {
        var h2hFirst = CompetitionRules.league(List.of(HEAD_TO_HEAD_POINTS, GOAL_DIFFERENCE), List.of());
        var results = List.of(r(1, 2, 1, 0), r(1, 3, 0, 1), r(2, 3, 9, 0));
        // 1 and 2 and 3 have three points each; between them it is a cycle, so goal difference decides.
        assertEquals(2L, order(LeagueTable.calculate(h2hFirst, List.of(1L, 2L, 3L), results, List.of(), 1)).getFirst());
        var two = List.of(r(1, 2, 1, 0), r(3, 1, 1, 0), r(2, 3, 5, 0), r(3, 4, 0, 1), r(4, 3, 0, 1));
        var t = LeagueTable.calculate(h2hFirst, List.of(1L, 2L), List.of(two.get(0), new Result(99, 2, 1, 0, 0, 99)), List.of(), 1);
        assertEquals(List.of(1L, 2L), order(t));
    }

    @Test void multiClubTiesUseAMiniTableAndRestartItWhenPartlyResolved() {
        var rules = CompetitionRules.league(List.of(HEAD_TO_HEAD_POINTS, HEAD_TO_HEAD_GOAL_DIFFERENCE, HEAD_TO_HEAD_GOALS, GOAL_DIFFERENCE), List.of());
        // A, B and C finish level. Mini-table: A 3 (+3), B 3 (-1), C 3 (-2): goal difference separates A, then B v C is judged on their own game.
        long A = 1, B = 2, C = 3;
        var results = List.of(r(A, B, 4, 1), r(B, C, 3, 1), r(C, A, 1, 0));
        var t = LeagueTable.calculate(rules, List.of(A, B, C), results, List.of(), 1);
        assertEquals(List.of(A, B, C), order(t));
        // Here goal differences of +5, 0 and -5 separate all three at once, so B's win over C is never consulted.
        var results2 = List.of(r(A, B, 6, 0), r(B, C, 1, 0), r(C, A, 1, 0));
        assertEquals(List.of(A, C, B), order(LeagueTable.calculate(rules, List.of(A, B, C), results2, List.of(), 1)));
    }

    @Test void fairPlaySeparatesOtherwiseIdenticalClubs() {
        var rules = CompetitionRules.league(List.of(GOAL_DIFFERENCE, FAIR_PLAY), List.of());
        var res = List.of(new Result(1, 1, 2, 1, 1, 1, new Result.Discipline(2, 0, 1), new Result.Discipline(5, 0, 0)));
        var t = LeagueTable.calculate(rules, List.of(1L, 2L), res, List.of(), 1);
        assertEquals(List.of(2L, 1L), order(t));
        assertEquals(6, of(t, 1).fairPlay());
    }

    @Test void unresolvedTiesShareAPositionUnlessLotsAreAllowed() {
        var t = LeagueTable.calculate(PL, List.of(1L, 2L), List.of(r(1, 2, 0, 0)), List.of(), 1);
        assertTrue(t.stream().allMatch(s -> s.position() == 1 && s.shared()));
        var lots = CompetitionRules.league(List.of(GOAL_DIFFERENCE, LOTS), List.of());
        var a = LeagueTable.calculate(lots, List.of(1L, 2L), List.of(r(1, 2, 0, 0)), List.of(), 5);
        assertEquals(order(a), order(LeagueTable.calculate(lots, List.of(2L, 1L), List.of(r(1, 2, 0, 0)), List.of(), 5)), "same seed, same draw");
        assertFalse(a.getFirst().shared());
    }

    // --- views and form

    @Test void homeAndAwayTablesAddUpToTheFullTable() {
        var clubs = List.of(1L, 2L, 3L, 4L);
        var rnd = new Random(3);
        var results = FixtureGenerator.roundRobin(clubs, 2, 1).stream().map(p -> r(p.home(), p.away(), rnd.nextInt(4), rnd.nextInt(4))).toList();
        var all = LeagueTable.calculate(PL, clubs, results, List.of(), 1);
        var home = LeagueTable.calculate(PL, clubs, results, List.of(), LeagueTable.Scope.HOME, 99, 1);
        var away = LeagueTable.calculate(PL, clubs, results, List.of(), LeagueTable.Scope.AWAY, 99, 1);
        for (long c : clubs) {
            assertEquals(of(all, c).points(), of(home, c).points() + of(away, c).points());
            assertEquals(of(all, c).goalsFor(), of(home, c).goalsFor() + of(away, c).goalsFor());
            assertEquals(3, of(home, c).played());
        }
        assertTrue(LeagueTable.calculate(PL, clubs, results, List.of(), LeagueTable.Scope.ALL, 2, 1).stream().allMatch(s -> s.played() == 2));
    }

    @Test void formIsChronologicalWithTheLatestLast() {
        var rs = List.of(new Result(3, 1, 2, 0, 1, 30), new Result(1, 1, 2, 2, 0, 10), new Result(2, 2, 1, 1, 1, 20));
        var form = of(LeagueTable.calculate(PL, List.of(1L, 2L), rs, List.of(), 1), 1).form();
        assertEquals(List.of('W', 'D', 'L'), form);
        var f = Form.of(PL, List.of('L', 'W', 'D', 'W', 'W', 'W'));
        assertEquals(List.of('W', 'D', 'W', 'W', 'W'), f.lastFive());
        assertEquals(13, f.pointsLastFive());
        assertEquals(3, f.winningStreak());
        assertEquals(5, f.unbeatenStreak());
        assertEquals(0, f.losingStreak());
        assertEquals(1, Form.of(PL, List.of('W', 'W', 'L')).losingStreak());
        assertEquals(0, Form.of(PL, List.of('W', 'W', 'L')).winningStreak());
    }

    // --- fixtures

    @Test void doubleRoundRobinIsCompleteAndBalanced() {
        for (int n = 2; n <= 24; n++) {
            var clubs = LongStream.rangeClosed(1, n).boxed().toList();
            var f = FixtureGenerator.roundRobin(clubs, 2, n);
            assertEquals(n * (n - 1), f.size());
            assertEquals(f.size(), f.stream().map(p -> p.home() + ">" + p.away()).distinct().count(), "no fixture twice");
            assertTrue(f.stream().noneMatch(p -> p.home() == p.away()));
            for (long c : clubs) {
                assertEquals(n - 1, f.stream().filter(p -> p.home() == c).count());
                assertEquals(n - 1, f.stream().filter(p -> p.away() == c).count());
            }
            f.stream().collect(Collectors.groupingBy(FixtureGenerator.Pairing::round)).forEach((round, ps) ->
                    assertEquals(ps.size() * 2L, ps.stream().flatMap(p -> Stream.of(p.home(), p.away())).distinct().count(), "one match per club per round"));
        }
    }

    @Test void singleRoundRobinHasHalfTheMatches() {
        var f = FixtureGenerator.roundRobin(LongStream.rangeClosed(1, 7).boxed().toList(), 1, 4);
        assertEquals(21, f.size());
        for (long c = 1; c <= 7; c++) { final long k = c; assertEquals(6, f.stream().filter(p -> p.home() == k || p.away() == k).count()); }
    }

    @Test void calendarsFitTheSeason() {
        for (int rounds : new int[]{34, 38, 46}) {
            var d = FixtureGenerator.calendar(LocalDate.of(2027, 8, 14), LocalDate.of(2028, 5, 21), rounds);
            assertEquals(rounds, d.size());
            assertEquals(rounds, new HashSet<>(d).size());
            for (int i = 1; i < rounds; i++) assertTrue(d.get(i).isAfter(d.get(i - 1).plusDays(2)), "rest days");
        }
    }

    // --- races

    @Test void nothingIsCalledCertainWhileATieIsPossible() {
        var table = List.of(row(1, 1, 60), row(2, 2, 45), row(3, 3, 44));
        var o = Race.outlook(PL, table, Map.of(1L, 5, 2L, 5, 3L, 5));
        assertEquals(75, o.get(1L).maximum());
        assertEquals(60, o.get(2L).maximum());
        assertNotEquals(Race.Verdict.CONFIRMED, Race.verdict(o.get(1L), 1, 1, 1, 15), "level on 60 is possible and goal difference could decide");
        var later = Race.outlook(PL, List.of(row(1, 1, 61), row(2, 2, 45), row(3, 3, 44)), Map.of(1L, 5, 2L, 5, 3L, 5));
        assertEquals(Race.Verdict.CONFIRMED, Race.verdict(later.get(1L), 1, 1, 1, 16));
        assertEquals(Race.Verdict.ELIMINATED, Race.verdict(later.get(3L), 3, 1, 1, 0));
        assertEquals(1, Race.pointsToGuarantee(PL, table, Map.of(1L, 5, 2L, 5, 3L, 5), 1, 1));
        assertEquals(-1, Race.pointsToGuarantee(PL, table, Map.of(1L, 5, 2L, 5, 3L, 5), 3, 1));
    }

    private static Standing row(int pos, long club, int pts) { return new Standing(pos, club, 33, 0, 0, 0, 0, 0, pts, 0, 0, 0, 0, List.of(), false); }

    // --- knockouts

    @Test void knockoutTies() {
        var one = CompetitionRules.knockout(1, 1, null);
        assertEquals(Optional.of(1L), Knockout.winner(one, List.of(new Knockout.Leg(1, 2, 2, 1, -1, -1))));
        assertEquals(Optional.empty(), Knockout.winner(one, List.of(new Knockout.Leg(1, 2, 1, 1, -1, -1))));
        assertEquals(Optional.of(2L), Knockout.winner(one, List.of(new Knockout.Leg(1, 2, 1, 1, 3, 4))));
        var legs = List.of(new Knockout.Leg(1, 2, 2, 1, -1, -1), new Knockout.Leg(2, 1, 1, 0, -1, -1));
        assertEquals(Optional.empty(), Knockout.winner(CompetitionRules.knockout(2, 1, null), legs), "2-2 on aggregate, no away-goals rule");
        var away = new CompetitionRules(CompetitionRules.Format.KNOCKOUT, 0, 0, 0, 1, List.of(), List.of(), CompetitionRules.FairPlay.STANDARD, false, true, false, 2, 1, true, true, true, null, null, null);
        assertEquals(Optional.of(2L), Knockout.winner(away, legs), "with the away-goals rule club 2 goes through");
        assertEquals(Optional.of(1L), Knockout.winner(away, List.of(new Knockout.Leg(1, 2, 0, 2, -1, -1), new Knockout.Leg(2, 1, 0, 3, -1, -1))));
    }

    @Test void byesLeaveAPowerOfTwo() {
        for (int n = 2; n <= 64; n++) {
            var clubs = LongStream.rangeClosed(1, n).boxed().toList();
            int byes = Knockout.byes(clubs).size(), next = byes + (n - byes) / 2;
            assertEquals(0, (n - byes) % 2);
            assertEquals(1, Integer.bitCount(next), n + " clubs");
        }
    }

    // --- promotion, relegation, qualification

    @Test void aReserveSidePassesItsPromotionPlaceToTheNextClub() {
        var upper = CompetitionRules.league(List.of(), List.of(new Zone(4, 4, Zone.Kind.RELEGATION)));
        var lower = CompetitionRules.league(List.of(), List.of(new Zone(1, 1, Zone.Kind.PROMOTION)));
        var m = Movement.apply(upper, List.of(1L, 2L, 3L, 4L), lower, List.of(5L, 6L, 7L, 8L), List.of(), List.of(), Set.of(5L));
        assertEquals(List.of(6L), m.promoted());
        assertEquals(Set.of(4L, 5L, 7L, 8L), Set.copyOf(m.lowerNext()));
    }

    @Test void clubsMoveBetweenDivisionsWithoutBeingLost() {
        var upper = CompetitionRules.league(List.of(), List.of(new Zone(4, 4, Zone.Kind.RELEGATION)));
        var lower = CompetitionRules.league(List.of(), List.of(new Zone(1, 1, Zone.Kind.PROMOTION), new Zone(2, 3, Zone.Kind.PROMOTION_PLAYOFF)));
        var m = Movement.apply(upper, List.of(1L, 2L, 3L, 4L), lower, List.of(5L, 6L, 7L, 8L), List.of(), List.of());
        assertEquals(Set.of(1L, 2L, 3L, 5L), Set.copyOf(m.upperNext()));
        assertEquals(Set.of(4L, 6L, 7L, 8L), Set.copyOf(m.lowerNext()));
        var p = Movement.apply(upper, List.of(1L, 2L, 3L, 4L), lower, List.of(5L, 6L, 7L, 8L), List.of(6L), List.of(3L));
        assertEquals(List.of(5L, 6L), p.promoted());
        assertEquals(4, p.upperNext().size());
        assertThrows(IllegalStateException.class, () -> Movement.apply(upper, List.of(1L, 2L, 3L, 4L), lower, List.of(5L, 6L, 7L, 8L), List.of(6L), List.of()));
    }

    @Test void cupWinnersPassTheirPlaceDownWhenAlreadyQualified() {
        var rules = CompetitionRules.league(List.of(), List.of(new Zone(1, 2, Zone.Kind.CHAMPIONS_LEAGUE), new Zone(3, 3, Zone.Kind.EUROPA_LEAGUE), new Zone(4, 4, Zone.Kind.CONFERENCE_LEAGUE)));
        var table = List.of(1L, 2L, 3L, 4L, 5L, 6L, 7L);
        var low = Qualification.resolve(rules, table, 7L, Zone.Kind.EUROPA_LEAGUE);
        assertTrue(low.contains(new Qualification.Place(7, Zone.Kind.EUROPA_LEAGUE, "Domestic cup winner")));
        assertEquals(5, low.size());
        var top = Qualification.resolve(rules, table, 1L, Zone.Kind.EUROPA_LEAGUE);
        assertEquals(Zone.Kind.EUROPA_LEAGUE, top.stream().filter(p -> p.club() == 4).findFirst().orElseThrow().competition());
        assertEquals(Zone.Kind.CONFERENCE_LEAGUE, top.stream().filter(p -> p.club() == 5).findFirst().orElseThrow().competition());
    }
}
