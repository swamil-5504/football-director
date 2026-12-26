package director.world.scout;

import director.world.scout.Brief.*;

import java.util.*;

/** The work of scouts, one week at a time. */
public final class Scouting {
    private Scouting() {}

    /** Players one scout can watch properly in a week. */
    public static final int WATCHED = 5;

    public record Sighting(long player, double knowledge) {}

    /**
     * Whom the scout watches this week. Scouts follow what they believe, not the hidden truth: they return to players who looked
     * right and also look at new ones, so a poor judge of players wastes weeks on the wrong ones.
     */
    public static List<Sighting> week(Brief b, List<Seen> market, double judging, double familiar, double level, int allLeagues, long seed) {
        var r = new SplittableRandom(seed);
        Map<Long, Double> appeal = new HashMap<>();
        List<Seen> fit = new ArrayList<>();
        for (Seen p : market) if (b.fits(p)) {
            fit.add(p);
            double freshness = 1 - p.knowledge();
            appeal.put(p.id(), score(b, p, judging, level, seedOf(p.id(), 0)) + 6 * freshness + 3 * r.nextGaussian() - (p.knowledge() > .88 ? 40 : 0));
        }
        fit.sort(Comparator.comparingDouble((Seen p) -> -appeal.get(p.id())).thenComparingLong(Seen::id));
        int n = Math.max(2, WATCHED - (b.breadth(allLeagues) - 1) / 2);
        return fit.stream().limit(n).filter(p -> p.knowledge() < Knowledge.MOST - .01).map(p -> new Sighting(p.id(), Knowledge.after(p.knowledge(), 7, judging, familiar))).toList();
    }

    /**
     * How well a player answers the brief as far as is known, about 0-100.
     *
     * @param level ability of the club's own first eleven
     */
    public static double score(Brief b, Seen p, double judging, double level, long seed) {
        double now = ability(p, judging, seed).middle(), later = potential(p, judging, seed).middle();
        // A club cannot use players far below it, and players far above it will not come.
        double reach = -1.5 * Math.max(0, now - level - 6);
        return Math.clamp(50 + reach + switch (b.priority()) {
            case READY_NOW -> 3.2 * (now - level) + .6 * (later - now);
            case POTENTIAL -> 2.2 * (later - level) + .4 * (now - level) - .6 * Math.max(0, p.age() - 21);
            case VALUE -> 2.4 * (now - level) + 1.0 * (later - now) - 9 * Math.log10(Math.max(1, p.value() / 1e6));
        }, 0, 100);
    }

    public static Estimate ability(Seen p, double judging, long seed) { return Estimate.of(p.ability(), p.knowledge(), judging, 8, seed); }

    /** The young are hardest to judge. */
    public static Estimate potential(Seen p, double judging, long seed) {
        double spread = p.age() <= 19 ? 14 : p.age() <= 23 ? 11 : p.age() <= 27 ? 8 : 6;
        return Estimate.of(p.potential(), p.knowledge(), judging, spread, seed * 31 + 17).atLeast(ability(p, judging, seed).middle());
    }

    public static long seedOf(long player, long career) { return player * 1_000_003 + career * 7919; }

    public enum Verdict { SIGN, WATCH, PASS }

    /** A scout only recommends a signing when enough is known. */
    public static Verdict verdict(double score, double knowledge) { return score >= 55 && knowledge >= .6 ? Verdict.SIGN : score >= 42 ? Verdict.WATCH : Verdict.PASS; }
}
