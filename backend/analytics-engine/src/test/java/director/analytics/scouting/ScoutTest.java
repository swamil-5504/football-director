package director.analytics.scouting;

import static org.junit.jupiter.api.Assertions.*;

import director.analytics.scouting.Scout.*;
import director.domain.*;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.*;

class ScoutTest {
    static final LocalDate DAY = LocalDate.of(2026, 11, 1);
    static final List<String> KEYS = List.of("possession", "longPasses", "pressing", "attackLeft", "attackRight", "attackCentre", "concededLeft", "concededRight", "throughAgainst", "counterXg", "lossesAtBack", "crosses", "halfSpaces", "keeperShort");

    /** Everyone varies around 30 with a spread of 6; {@code shift} is a team's true habit. */
    static Pattern match(SplittableRandom r, String formation, Map<String, Double> shift) {
        Map<String, Double> m = new HashMap<>();
        for (String k : KEYS) m.put(k, 30 + 6 * r.nextGaussian() + shift.getOrDefault(k, 0.0));
        return new Pattern(formation, m);
    }

    static Norms norms() { var r = new SplittableRandom(1); var l = new ArrayList<Pattern>(); for (int i = 0; i < 400; i++) l.add(match(r, "4-4-2", Map.of())); return Norms.from(l); }

    static List<Seen> season(long seed, int n, Map<String, Double> habit) {
        var r = new SplittableRandom(seed);
        var l = new ArrayList<Seen>();
        for (int i = 0; i < n; i++) l.add(new Seen(DAY.minusDays(7L * i + 7), match(r, i % 5 == 4 ? "3-5-2" : "4-2-3-1", habit), i % 5 == 4 ? 5 : -1));
        return l;
    }

    static final Map<String, Double> HABIT = Map.of("concededRight", 8.0, "attackLeft", 8.0);

    /** Share of true habits found, minus false claims, averaged over many opponents. */
    static double[] accuracy(int matches, double quality) {
        double found = 0, wrong = 0;
        for (int i = 0; i < 200; i++) {
            var r = Scout.write(season(i, matches, HABIT), norms(), quality, false, DAY, i);
            for (var f : r.findings()) if (f.measure() != null) if (HABIT.containsKey(f.measure()) && f.high()) found += .5; else if (f.confidence() != Confidence.LOW) wrong++;
        }
        return new double[]{found / 200, wrong / 200};
    }

    @Test void moreMatchesAndBetterAnalystsGiveBetterReports() {
        double[] two = accuracy(2, .9), ten = accuracy(10, .9), poor = accuracy(10, .25);
        System.out.printf("habits found / false claims per report: 2 matches %.2f / %.2f, 10 matches %.2f / %.2f, weak analysts %.2f / %.2f%n", two[0], two[1], ten[0], ten[1], poor[0], poor[1]);
        assertTrue(ten[0] > .9 && ten[0] >= two[0]);
        assertTrue(poor[1] > ten[1] + .1 || poor[0] < ten[0] - .1);
        assertTrue(ten[1] < 1.5, "few false claims");
    }

    @Test void confidenceReflectsTheEvidence() {
        var few = Scout.write(season(3, 2, HABIT), norms(), .9, false, DAY, 3);
        assertTrue(few.findings().stream().allMatch(f -> f.confidence() == Confidence.LOW));
        assertFalse(few.missing().isEmpty());
        var many = Scout.write(season(3, 10, HABIT), norms(), 1, false, DAY, 3);
        assertEquals("They normally line up in a 4-2-3-1", many.findings().getFirst().text());
        assertEquals(Confidence.HIGH, many.findings().getFirst().confidence());
        assertTrue(many.findings().stream().anyMatch(f -> f.text().equals("They may switch to a 3-5-2 against stronger teams") && f.confidence() == Confidence.LOW));
        assertTrue(Scout.write(List.of(), norms(), 1, false, DAY, 3).missing().getFirst().contains("not played"));
        var stale = Scout.write(season(3, 10, HABIT), norms(), 1, false, DAY.plusDays(60), 3);
        assertTrue(stale.missing().stream().anyMatch(m -> m.contains("days old")));
        assertEquals(many, Scout.write(season(3, 10, HABIT), norms(), 1, false, DAY, 3));
    }

    @Test void suggestionsFollowTheEvidenceAndNeverContradict() {
        for (int i = 0; i < 60; i++) {
            var r = Scout.write(season(i, 10, HABIT), norms(), 1, false, DAY, i);
            if (i == 0) r.suggestions().forEach(s -> System.out.println("suggestion: " + s));
            for (var a : r.suggestions()) for (var b : r.suggestions()) assertFalse(a.move().clashes(b.move()));
            for (var a : r.suggestions()) for (var b : Answer.to(r, Formations.tactic("4-3-3", TeamInstructions.balanced()))) assertFalse(b.move() != null && a.move().clashes(b.move()));
            assertTrue(r.suggestions().stream().noneMatch(s -> s.move() == Move.ATTACK_RIGHT) || i > 0);
        }
        assertEquals(Move.ATTACK_LEFT, Scout.write(season(0, 10, Map.of("concededRight", 12.0)), norms(), 1, false, DAY, 0).suggestions().getFirst().move(), "their right is our left");
    }

    @Test void everyMoveChangesRealInstructions() {
        Tactic t = Formations.tactic("4-3-3", TeamInstructions.balanced());
        for (Move m : Move.values()) assertNotEquals(t.instructions(), m.apply(t).instructions(), m.name());
        assertEquals(TeamInstructions.Focus.LEFT, Move.ATTACK_LEFT.apply(t).instructions().focus());
    }

    @Test void answersSayWhetherTheTacticAlreadyDoesIt() {
        Tactic t = Formations.tactic("4-4-2", TeamInstructions.balanced());
        var r = new Report(6, DAY, "4-3-3", List.of(
                new Finding("Formation", "They normally line up in a 4-3-3", Confidence.HIGH, "", null, true, 6),
                new Finding("Weaknesses", "", Confidence.HIGH, "", "concededRight", true, 6),
                new Finding("Attacking channels", "", Confidence.HIGH, "", "attackLeft", true, 6),
                new Finding("Attacking style", "", Confidence.HIGH, "", "crosses", false, 6)), List.of(), List.of());
        var before = Answer.to(r, t);
        assertEquals(false, before.get(0).doing(), "two midfielders against three");
        assertEquals(Move.ATTACK_LEFT, before.get(1).move(), "their right is our left");
        assertEquals(false, before.get(1).doing());
        assertTrue(before.get(2).now().startsWith("Your right-back"), "their left attacks our right");
        assertNull(before.get(3).doing());
        assertEquals(true, Answer.to(r, Formations.tactic("4-3-3", Move.ATTACK_LEFT.apply(t).instructions())).get(1).doing());
        assertEquals(true, Answer.to(r, Formations.tactic("4-3-3", t.instructions())).get(0).doing());
        for (Move m : Move.values()) assertFalse(m.doneBy(t.instructions()), m.name());
    }

    @Test void theReviewAdmitsMistakes() {
        var r = Scout.write(season(3, 10, HABIT), norms(), 1, false, DAY, 3);
        var same = match(new SplittableRandom(5), "4-2-3-1", HABIT);
        var opposite = match(new SplittableRandom(5), "3-5-2", Map.of("concededRight", -20.0, "attackLeft", -20.0));
        var good = Scout.review(r, same, same, Map.of(), norms(), List.of());
        var bad = Scout.review(r, opposite, same, Map.of("attackLeft", 25.0, "xg", 1.0), norms(), List.of(Move.ATTACK_LEFT));
        System.out.println("review: " + bad.summary() + " " + bad.moves());
        assertEquals(Verdict.RIGHT, good.findings().getFirst().verdict());
        assertTrue(bad.findings().stream().filter(f -> f.verdict() == Verdict.WRONG).count() >= 3);
        assertTrue(bad.moves().getFirst().result().startsWith("You did it more than usual"));
    }
}
