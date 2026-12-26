package director.world.people;

import director.domain.Attr;
import director.domain.Attributes;

import java.util.*;

/**
 * Underlying character, 0-1 each. Never shown to the user directly; see {@link #assess}. Where the game already has an
 * attribute (leadership, determination, aggression, composure) that decides; the rest is fixed for life by the seed.
 */
public record Personality(double professionalism, double ambition, double determination, double leadership, double temperament, double loyalty,
                          double adaptability, double sociability, double pressure, double discipline) {

    /** Average in everything. */
    public static final Personality ORDINARY = new Personality(.5, .5, .5, .5, .5, .5, .5, .5, .5, .5);

    public static Personality of(Attributes a, long seed) {
        var r = new SplittableRandom(seed * 0x9E3779B97F4A7C15L + 77);
        double work = unit(a, Attr.WORK_RATE), fire = unit(a, Attr.AGGRESSION);
        double professional = mix(.5 * work + .5 * unit(a, Attr.TEAMWORK), r);
        double calm = mix(1 - .7 * fire, r);
        return new Personality(professional, mix(.5, r), unit(a, Attr.DETERMINATION), unit(a, Attr.LEADERSHIP), calm, mix(.5, r), mix(.5, r), mix(.5, r), unit(a, Attr.COMPOSURE), Math.clamp(.5 * professional + .5 * calm, 0, 1));
    }

    private static double unit(Attributes a, Attr x) { return Math.clamp((a.get(x) - 35) / 55.0, 0, 1); }

    private static double mix(double known, SplittableRandom r) { return Math.clamp(.5 * known + .5 * Math.clamp(.5 + .22 * r.nextGaussian(), 0, 1), 0, 1); }

    private double[] all() { return new double[]{professionalism, ambition, determination, leadership, temperament, loyalty, adaptability, sociability, pressure, discipline}; }

    private static final String[][] WORDS = {{"Can be careless about his work", "Very professional"}, {"Content with his level", "Ambitious"}, {"Gives up when things go wrong", "Very determined"}, {"Follows others", "A natural leader"}, {"Short-tempered", "Even-tempered"},
            {"Always looking for the next move", "Loyal"}, {"Slow to settle in new surroundings", "Adapts quickly"}, {"Keeps to himself", "Popular and outgoing"}, {"Struggles under pressure", "Calm under pressure"}, {"Discipline can be a problem", "Well disciplined"}};

    /**
     * What the staff believe. Early impressions are few and can be wrong; time and good judges improve them.
     *
     * @param known 0-1 how well the staff know the player
     */
    public List<String> assess(double known, long seed) {
        var r = new SplittableRandom(seed);
        List<String> out = new ArrayList<>();
        double[] v = all();
        double blur = .28 * (1 - known), clear = .24;
        for (int i = 0; i < v.length; i++) {
            double seen = v[i] - .5 + blur * r.nextGaussian();
            boolean noticed = r.nextDouble() < .35 + .65 * known;
            if (noticed && Math.abs(seen) > clear) out.add(WORDS[i][seen > 0 ? 1 : 0].replace("his ", "their ").replace("himself", "themselves"));
        }
        return out;
    }
}
