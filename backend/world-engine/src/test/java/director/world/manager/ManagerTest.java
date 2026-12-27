package director.world.manager;

import static org.junit.jupiter.api.Assertions.*;

import director.domain.*;
import director.world.squad.*;
import director.world.squad.ManagerBrain.Philosophy;
import org.junit.jupiter.api.Test;

import java.util.*;

class ManagerTest {
    static final List<Position> SHAPE = List.of(Position.GK, Position.GK, Position.CB, Position.CB, Position.CB, Position.CB, Position.LB, Position.LB, Position.RB, Position.RB, Position.DM, Position.DM, Position.CM, Position.CM, Position.CM, Position.AM, Position.AM, Position.LW, Position.LW, Position.RW, Position.RW, Position.ST, Position.ST, Position.ST);

    /** A regular and a weaker deputy for every place. @param tired ids with low condition */
    static List<SquadPlayer> squad(Set<Long> tired) {
        List<SquadPlayer> l = new ArrayList<>();
        for (int i = 0; i < SHAPE.size(); i++) l.add(new SquadPlayer(i + 1, "P" + i, i + 1, List.of(SHAPE.get(i)), Attributes.flat(SHAPE.get(i) == Position.GK ? 30 : 74 - i % 2 * 4, SHAPE.get(i) == Position.GK ? 74 - i % 2 * 4 : 20), tired.contains(i + 1L) ? .84 : .96, .7, true));
        return l;
    }

    static Manager who(Philosophy p, String formation, int pressing, double rotation, double youth, double flexibility) {
        return new Manager("M", 50, "England", p, formation, pressing, 0, .5, rotation, youth, Manager.Transfers.BALANCED, flexibility, .5, 70, .5);
    }

    @Test void identityShowsInTheTactic() {
        var s = squad(Set.of());
        Tactic ball = who(Philosophy.POSSESSION, "4-3-3", 0, .5, .5, .5).tactic(s), counter = who(Philosophy.COUNTER, "5-3-2", 0, .5, .5, .5).tactic(s);
        assertNotEquals(ball.instructions(), counter.instructions());
        assertEquals("4-4-2", who(Philosophy.BALANCED, "4-4-2", 0, .5, .5, 0).tactic(s).formation(), "a stubborn manager plays the favourite formation");
        assertEquals(who(Philosophy.BALANCED, "4-4-2", 0, .5, .5, 0).tactic(s).instructions().pressing() + 1, who(Philosophy.BALANCED, "4-4-2", 1, .5, .5, 0).tactic(s).instructions().pressing());
        var r = new SplittableRandom(3);
        Set<List<String>> kinds = new HashSet<>();
        for (int i = 0; i < 100; i++) kinds.add(Manager.create("x", "England", Philosophy.values()[i % 6], 70, r).description());
        assertTrue(kinds.size() > 45, "managers differ: " + kinds.size());
    }

    static long tiredIn(Manager m, double importance) {
        Set<Long> tired = Set.of(3L, 5L, 7L, 9L, 11L, 13L, 16L, 18L, 20L, 22L);
        var s = squad(tired);
        return m.pick(m.tactic(s), s, importance, Set.of()).starters().stream().filter(p -> tired.contains(p.id())).count();
    }

    @Test void rotationDependsOnManagerAndMatch() {
        Manager rests = who(Philosophy.BALANCED, "4-3-3", 0, .95, .5, .5), sticks = who(Philosophy.BALANCED, "4-3-3", 0, .05, .5, .5);
        System.out.printf("tired regulars in the team: rotating manager %d (league) %d (final), other manager %d%n", tiredIn(rests, .5), tiredIn(rests, 1), tiredIn(sticks, .5));
        assertTrue(tiredIn(rests, .5) < tiredIn(sticks, .5));
        assertTrue(tiredIn(rests, 1) > tiredIn(rests, .5));
        var s = squad(Set.of());
        s.forEach(p -> assertTrue(p.condition() > .9));
        assertTrue(rests.pick(rests.tactic(s), s, .5, Set.of()).starters().stream().allMatch(p -> p.condition() == .96), "the picture used for picking never reaches the match");
    }

    @Test void pressureBuildsAndPatienceVaries() {
        double bad = .35, good = .35, patient = .35;
        for (int i = 0; i < 2; i++) { bad = Board.pressure(bad, 18, 6, 20, 8 + 4 * i, .15, .3, true); good = Board.pressure(good, 3, 6, 20, 8 + 4 * i, .7, .3, false); patient = Board.pressure(patient, 18, 6, 20, 8 + 4 * i, .15, .9, true); }
        System.out.printf("pressure after two months: far below expectations %.2f (patient board %.2f), above %.2f%n", bad, patient, good);
        assertTrue(bad > .75 && good < .3 && patient < bad);
        assertTrue(Board.verdict(10, 4, 20, .3) > .55 && Board.verdict(10, 4, 20, .9) < Board.verdict(10, 4, 20, .3), "a poor season is remembered");
        assertTrue(Board.verdict(20, 1, 20, 0) < .64, "but nobody goes because of last season alone");
        assertTrue(Board.verdict(2, 8, 20, .5) < .25);
        assertEquals(0, Board.dismissal(.9, 3, 60, .5));
        assertEquals(0, Board.dismissal(.9, 20, 5, .5), "a new manager gets time");
        assertTrue(Board.dismissal(.8, 20, 60, .1) > Board.dismissal(.8, 20, 60, .9));
        assertTrue(Board.dismissal(Board.pressure(.4, 11, 9, 20, 20, .4, .5, false), 20, 60, .5) == 0, "slightly below expectations is no reason");
    }

    @Test void terribleResultsAndSeasonsCostTheJob() {
        assertTrue(Board.unacceptable(18, 6, 20, 14, .07, false), "far below expectations with one point from five matches");
        assertTrue(Board.unacceptable(18, 14, 20, 14, .2, true), "sinking into a relegation place");
        assertFalse(Board.unacceptable(18, 6, 20, 14, .4, false), "two wins earn more time");
        assertFalse(Board.unacceptable(18, 17, 20, 14, 0, false), "a weak club expects to struggle");
        assertFalse(Board.unacceptable(18, 6, 20, 6, 0, true), "the table says little after a few matches");
        assertTrue(Board.disaster(14, 4, 20, false) && Board.disaster(18, 12, 20, true));
        assertFalse(Board.disaster(11, 4, 20, false) || Board.disaster(19, 18, 20, true));
        assertEquals(Board.Verdict.IMPATIENT, Board.verdict(.8)); assertEquals(Board.Verdict.CONCERNED, Board.verdict(.6)); assertEquals(Board.Verdict.SATISFIED, Board.verdict(.35)); assertEquals(Board.Verdict.DELIGHTED, Board.verdict(.1));
    }

    @Test void jobsGoToManagersOfTheRightStanding() {
        var id = new Board.Identity(.5, .5, .5, Board.Recruitment.VALUE, Board.Money.SOLID);
        Manager m = who(Philosophy.BALANCED, "4-3-3", 0, .5, .5, .5);
        assertTrue(Board.suits(m, 70, id, false, 0) > Board.suits(m, 64, id, false, 0));
        assertEquals(-1, Board.suits(m, 82, id, false, 0));
        assertEquals(-1, Board.suits(m, 70, id, true, 72), "nobody steps down from a better club");
        assertTrue(Board.season(2, 10, 20, false, false, false) > 2 && Board.season(18, 6, 20, false, false, true) < -3);
        assertTrue(Board.expected(5, 20, .9) < Board.expected(5, 20, .1));
    }

    @Test void trendsMoveSlowlyTowardsSuccess() {
        var r = new SplittableRandom(9);
        List<Trends.Season> all = new ArrayList<>();
        // Pressing teams do well year after year; everything else is noise.
        for (int i = 0; i < 80; i++) all.add(new Trends.Season(i, Philosophy.values()[i % 6], r.nextDouble(), 60 + r.nextInt(20), 0));
        int start = count(all), biggest = 0;
        for (int year = 0; year < 10; year++) {
            all.replaceAll(s -> new Trends.Season(s.manager(), s.philosophy(), s.flexibility(), s.reputation(), Math.clamp((s.philosophy() == Philosophy.GEGENPRESS ? .15 : -.03) + .2 * r.nextGaussian(), -1, 1)));
            var c = Trends.converts(all, r);
            biggest = Math.max(biggest, c.size());
            all.replaceAll(s -> c.containsKey(s.manager()) ? new Trends.Season(s.manager(), c.get(s.manager()), s.flexibility(), s.reputation(), s.surplus()) : s);
        }
        System.out.println("managers who press: " + start + " at first, " + count(all) + " after ten seasons; most changes in one summer " + biggest);
        assertTrue(count(all) > start + 6 && count(all) < 65);
        assertTrue(biggest <= 8);
    }

    static int count(List<Trends.Season> l) { return (int) l.stream().filter(s -> s.philosophy() == Philosophy.GEGENPRESS).count(); }
}
