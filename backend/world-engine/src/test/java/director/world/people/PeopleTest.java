package director.world.people;

import static org.junit.jupiter.api.Assertions.*;

import director.domain.*;
import director.world.people.Squad.*;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.*;

class PeopleTest {
    static final LocalDate DAY = LocalDate.of(2026, 9, 1);

    /** professionalism, ambition, determination, leadership, temperament, loyalty, adaptability, sociability, pressure, discipline */
    static final Personality MODEL = new Personality(.9, .5, .9, .8, .9, .7, .8, .7, .8, .9), FIERY = new Personality(.25, .9, .3, .3, .1, .2, .4, .4, .4, .2), MODEST = new Personality(.6, .15, .5, .3, .7, .8, .6, .5, .5, .6);

    static Mind bench(Personality p, Status s, int matches, double share, double importance) {
        Mind m = Mind.fresh(s);
        for (int i = 0; i < matches; i++) m = m.match(share, true, importance, 6.7, 0, s, p);
        return m;
    }

    static Person person(long id, int age, double ability, Personality p, Mind m, double morale, Status s, int matches, double months) { return new Person(id, "P" + id, age, id % 3 == 0 ? "France" : "England", 1 + (int) (id % 3), ability, p, m, morale, s, matches, months, .75, 6.7, 3); }

    static List<Person> team(double months, double morale) {
        List<Person> l = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            var p = Personality.of(Attributes.flat(66, 12).with(Attr.LEADERSHIP, 45 + i * 2), i);
            var s = Status.expected(i, 11 - i, 21 + i % 12, p);
            l.add(person(i + 1, 21 + i % 12, 78 - i * .6, p, Mind.fresh(s), morale, s, (int) Math.min(30, months * 3), months));
        }
        return l;
    }

    static Map<Long, Double> influence(List<Person> l) { Map<Long, Double> m = new HashMap<>(); l.forEach(p -> m.put(p.id(), Squad.influence(p, 0))); return m; }
    static double cohesion(List<Person> l) { return Squad.cohesion(l, influence(l), (a, b) -> Squad.affinity(a, b, 0)).value(); }

    @Test void beingLeftOutOnceIsAcceptedButARunOnTheBenchIsNot() {
        Mind once = bench(FIERY, Status.REGULAR, 1, 0, 1), month = bench(FIERY, Status.REGULAR, 6, 0, 1), long_ = bench(FIERY, Status.REGULAR, 14, 0, 1);
        System.out.printf("ambitious regular left out: 1 match %.2f, 6 matches %.2f, 14 matches %.2f; modest after 14 %.2f; in cups only %.2f%n", once.frustration(), month.frustration(), long_.frustration(), bench(MODEST, Status.REGULAR, 14, 0, 1).frustration(), bench(FIERY, Status.REGULAR, 3, 0, 0).frustration());
        assertTrue(once.frustration() < .02);
        assertTrue(month.frustration() > .1 && long_.frustration() > .5);
        assertTrue(bench(MODEST, Status.REGULAR, 14, 0, 1).frustration() < .7 * long_.frustration(), "the same decision, a calmer player");
        assertEquals(0, bench(FIERY, Status.BACKUP, 14, 0, 1).frustration(), "a backup expects this");
        assertTrue(long_.trust() < .55 && long_.contentment() < .5);
        Mind hurt = Mind.fresh(Status.STAR);
        for (int i = 0; i < 14; i++) hurt = hurt.match(0, false, 1, 6.7, 0, Status.STAR, FIERY);
        assertEquals(0, hurt.frustration(), "injured players do not blame the manager");
    }

    @Test void promisesAreRememberedWhetherKeptOrBroken() {
        var facts = new Talk.Facts(Status.REGULAR, 6.8, 1, 0, .8, 3);
        Mind unhappy = bench(FIERY, Status.REGULAR, 10, 0, 1);
        Mind promised = Talk.hold(Talk.Topic.PLAYING_TIME, Talk.Tone.PROMISE, unhappy, FIERY, facts, DAY).mind();
        assertTrue(promised.frustration() < unhappy.frustration() - .1, "a promise helps at first");
        assertThrows(IllegalArgumentException.class, () -> Talk.hold(Talk.Topic.PLAYING_TIME, Talk.Tone.PROMISE, promised, FIERY, facts, DAY));
        Mind kept = promised, broken = promised;
        for (int i = 0; i < 12; i++) { kept = kept.match(1, true, .8, 6.8, 0, Status.REGULAR, FIERY); broken = broken.match(0, true, .8, 6.8, 0, Status.REGULAR, FIERY); }
        assertEquals(0, kept.settle(DAY.plusDays(20), FIERY).result(), "not due yet");
        var k = kept.settle(DAY.plusDays(60), FIERY);
        var b = broken.settle(DAY.plusDays(60), FIERY);
        assertEquals(1, k.result());
        assertEquals(-1, b.result());
        assertTrue(k.mind().trust() > promised.trust() && b.mind().trust() < promised.trust() - .2);
        Mind again = Talk.hold(Talk.Topic.PLAYING_TIME, Talk.Tone.PROMISE, b.mind(), FIERY, facts, DAY.plusDays(80)).mind();
        assertTrue(b.mind().frustration() - again.frustration() < .5 * (unhappy.frustration() - promised.frustration()), "a second promise is hardly believed");
    }

    @Test void theSameWordsLandDifferently() {
        var poor = new Talk.Facts(Status.REGULAR, 6.1, 1, 0, .8, 3);
        Mind m = Mind.fresh(Status.REGULAR);
        var good = Talk.hold(Talk.Topic.FORM, Talk.Tone.FIRM, m, MODEL, poor, DAY);
        var bad = Talk.hold(Talk.Topic.FORM, Talk.Tone.FIRM, m, FIERY, poor, DAY);
        assertTrue(good.morale() > 0 && bad.morale() < 0, good + " / " + bad);
        assertTrue(good.reasons().contains("Sees it as a challenge") && bad.reasons().contains("Reacts badly to criticism"));
        var unfair = Talk.hold(Talk.Topic.FORM, Talk.Tone.FIRM, m, MODEL, new Talk.Facts(Status.REGULAR, 7.4, 1, 0, .8, 3), DAY);
        assertTrue(unfair.morale() < 0 && unfair.mind().trust() < m.trust(), "criticism without cause hurts even a model professional");
        var twice = Talk.hold(Talk.Topic.FORM, Talk.Tone.FIRM, good.mind(), MODEL, poor, DAY.plusDays(3));
        assertTrue(twice.morale() < .5 * good.morale(), "repeating it wears off");
        assertEquals(good, Talk.hold(Talk.Topic.FORM, Talk.Tone.FIRM, m, MODEL, poor, DAY), "no dice in conversations");
    }

    @Test void cohesionNeedsTimeAndSuffersFromTurnoverAndUnhappiness() {
        double settled = cohesion(team(36, .7)), unhappy = cohesion(team(36, .35));
        var rebuilt = new ArrayList<>(team(36, .7));
        for (int i = 0; i < 10; i++) { var p = rebuilt.get(i * 2); rebuilt.set(i * 2, person(100 + i, p.age(), p.ability(), p.personality(), p.mind(), .7, p.status(), 0, 0)); }
        System.out.printf("cohesion: settled %.2f, unhappy %.2f, ten signings %.2f%n", settled, unhappy, cohesion(rebuilt));
        assertTrue(settled > .65 && settled < .9);
        assertTrue(unhappy < settled - .06);
        assertTrue(cohesion(rebuilt) < settled - .10);
    }

    @Test void hierarchyFollowsCharacterExperienceAndStatus() {
        var l = new ArrayList<>(team(36, .7));
        l.add(person(50, 32, 75, MODEL, Mind.fresh(Status.IMPORTANT), .7, Status.IMPORTANT, 30, 60));
        l.add(person(51, 18, 60, MODEST, Mind.fresh(Status.PROSPECT), .7, Status.PROSPECT, 0, 6));
        var h = Squad.hierarchy(l, influence(l));
        assertEquals(Rank.TEAM_LEADER, h.get(50L));
        assertEquals(Rank.PROSPECT, h.get(51L));
        assertTrue(h.values().stream().filter(r -> r == Rank.TEAM_LEADER).count() <= 3);
    }

    @Test void relationshipsAreVariedAndMostlyNeutral() {
        var l = team(36, .7);
        var n = new EnumMap<Bond, Integer>(Bond.class);
        for (int i = 0; i < l.size(); i++) for (int j = i + 1; j < l.size(); j++) n.merge(Squad.bond(l.get(i), l.get(j), Squad.affinity(l.get(i), l.get(j), 0)), 1, Integer::sum);
        System.out.println("relationships " + n);
        assertTrue(n.getOrDefault(Bond.CLOSE_FRIENDS, 0) >= 5 && n.getOrDefault(Bond.CLOSE_FRIENDS, 0) < 80);
        assertTrue(n.get(Bond.NEUTRAL) > 80);
        assertEquals(Squad.affinity(l.get(3), l.get(9), 0), Squad.affinity(l.get(9), l.get(3), 0), 1e-12);
    }

    @Test void badRelationshipsNeedACause() {
        var l = team(36, .7);
        for (Person a : l) for (Person b : l) if (a != b) assertFalse(Set.of(Bond.POOR, Bond.RIVALRY).contains(Squad.bond(a, b, Squad.affinity(a, b, 0))), "nobody starts with an enemy");
        int bad = 0;
        for (Person a : l) {
            var angry = new Person(a.id(), a.name(), a.age(), a.nationality(), a.line(), a.ability(), FIERY, new Mind(.4, .8, .1, null, null), .4, a.status(), a.matches(), a.months(), a.known(), a.rating(), a.years());
            for (Person b : l) if (a != b && Squad.affinity(angry, b, 0) < -.22) bad++;
        }
        System.out.println("bad relationships if each player in turn is badly frustrated: " + bad);
        assertTrue(bad > 0 && bad < l.size() * 6);
        assertTrue(Squad.affinity(l.get(3), l.get(9), -.4) < Squad.affinity(l.get(3), l.get(9), 0), "arguments leave a mark");
    }

    @Test void eventsHaveCausesAndAreNotRepeated() {
        var calm = team(36, .7);
        int quiet = 0;
        var kinds = EnumSet.noneOf(Kind.class);
        for (int s = 0; s < 40; s++) quiet += Squad.week(calm, influence(calm), (a, b) -> Math.max(0, Squad.affinity(a, b, 0)), 0, Set.of(), new SplittableRandom(s)).size();
        assertEquals(0, quiet, "a content, settled squad makes no headlines");
        var tense = new ArrayList<>(calm);
        tense.set(8, person(9, 28, 73, FIERY, new Mind(.4, .7, .1, null, null), .4, Status.REGULAR, 5, 36));
        tense.set(23, person(24, 19, 60, FIERY, Mind.fresh(Status.PROSPECT), .7, Status.PROSPECT, 0, 12).withPlaying(0));
        for (int s = 0; s < 400; s++) for (var e : Squad.week(tense, influence(tense), (a, b) -> Squad.affinity(a, b, a.id() == 9 && b.id() == 10 ? -1 : 0), 0, Set.of(), new SplittableRandom(s))) kinds.add(e.kind());
        System.out.println("events in a tense squad " + kinds);
        assertTrue(kinds.containsAll(Set.of(Kind.WANTS_TO_PLAY, Kind.WANTS_LOAN, Kind.ARGUMENT)));
        int arguments = 0;
        for (int s = 0; s < 520; s++) arguments += (int) Squad.week(calm, influence(calm), (a, b) -> Squad.affinity(a, b, a.id() < 5 && b.id() < 5 ? -.5 : 0), 0, Set.of(), new SplittableRandom(s)).stream().filter(e -> e.kind() == Kind.ARGUMENT).count();
        System.out.printf("arguments a year with several bad relationships: %.1f%n", arguments / 10.0);
        assertTrue(arguments > 5 && arguments < 100, "arguments stay rare");
        var said = Set.of(Squad.key(Kind.WANTS_TO_PLAY, 9));
        for (int s = 0; s < 60; s++) assertTrue(Squad.week(tense, influence(tense), (a, b) -> 0, 0, said, new SplittableRandom(s)).stream().noneMatch(e -> e.kind() == Kind.WANTS_TO_PLAY));
    }

    @Test void theUserSeesOnlyWhatStaffHaveNoticed() {
        int early = 0, late = 0, wrong = 0;
        for (int i = 0; i < 200; i++) {
            var p = Personality.of(Attributes.flat(66, 12), i);
            var first = p.assess(.1, i);
            early += first.size();
            late += p.assess(1, i).size();
            if (first.contains("Ambitious") && p.ambition() < .6) wrong++;
        }
        assertTrue(early != late && wrong > 0, "first impressions can be wrong");
        for (int i = 0; i < 200; i++) { var p = Personality.of(Attributes.flat(66, 12), i); assertEquals(p.ambition() > .74, p.assess(1, i).contains("Ambitious")); }
    }
}
