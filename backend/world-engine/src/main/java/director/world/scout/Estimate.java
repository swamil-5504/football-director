package director.world.scout;

import java.util.SplittableRandom;

/**
 * What a club believes about a number it cannot see. The true value usually lies inside the range, not always in its middle,
 * and the range narrows as the club learns more.
 */
public record Estimate(double low, double high) {
    public enum Confidence { LOW, MODERATE, HIGH, CERTAIN }

    public double middle() { return (low + high) / 2; }

    public static Estimate exactly(double v) { return new Estimate(v, v); }

    /**
     * @param knowledge 0-1, see {@link Knowledge}
     * @param judging   0-1 quality of the scouts
     * @param spread    half the width of the range when nothing is known
     * @param seed      the same club always errs in the same direction about the same player
     */
    public static Estimate of(double truth, double knowledge, double judging, double spread, long seed) {
        if (knowledge >= 1) return exactly(truth);
        double half = spread * (1 - knowledge) * (1.25 - .5 * judging);
        // The mistake stays within the range nine times in ten.
        double miss = Math.clamp(new SplittableRandom(seed).nextGaussian() * .6, -1.6, 1.6) * half;
        double mid = Math.clamp(truth + miss, 1, 99);
        return new Estimate(Math.clamp(Math.round(mid - half), 1, 99), Math.clamp(Math.round(mid + half), 1, 99));
    }

    /** Never below a floor, for potential that cannot be less than present ability. */
    public Estimate atLeast(double floor) { return new Estimate(Math.max(low, Math.round(floor)), Math.max(high, Math.round(floor))); }

    public static Confidence confidence(double knowledge) { return knowledge >= 1 ? Confidence.CERTAIN : knowledge >= .75 ? Confidence.HIGH : knowledge >= .45 ? Confidence.MODERATE : Confidence.LOW; }
}
