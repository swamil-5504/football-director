package director.analytics.scouting;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/** Writes a report from observed matches. It can be incomplete or wrong, and says how sure it is. */
public final class Scout {
    private Scout() {}

    public enum Confidence { LOW, MEDIUM, HIGH }

    /** @param level strength of the team they faced, compared with their own: positive = stronger */
    public record Seen(LocalDate date, Pattern pattern, double level) {}

    /**
     * @param measure what the claim is about, null for the formation
     * @param high    whether the claim is that it is high (or low)
     * @param matches how many of the analysed matches agree
     */
    public record Finding(String topic, String text, Confidence confidence, String evidence, String measure, boolean high, int matches) {}

    public record Suggestion(Move move, String title, String why, Confidence confidence) {}

    /** @param missing what the staff could not find out */
    public record Report(int matches, LocalDate latest, String formation, List<Finding> findings, List<Suggestion> suggestions, List<String> missing) {}

    /** Averages and spreads over the whole league: the yardstick for "often" and "rarely". */
    public record Norms(Map<String, double[]> of) {
        public static Norms from(Collection<Pattern> all) {
            Map<String, List<Double>> v = new HashMap<>();
            for (Pattern p : all) p.measures().forEach((k, x) -> v.computeIfAbsent(k, y -> new ArrayList<>()).add(x));
            Map<String, double[]> m = new HashMap<>();
            v.forEach((k, l) -> {
                double mean = l.stream().mapToDouble(x -> x).average().orElse(0);
                m.put(k, new double[]{mean, Math.sqrt(l.stream().mapToDouble(x -> (x - mean) * (x - mean)).average().orElse(0))});
            });
            return new Norms(m);
        }

        double z(String k, double v) { double[] n = of.get(k); return n == null || n[1] < 1e-6 ? 0 : (v - n[0]) / n[1]; }
        double mean(String k) { return of.getOrDefault(k, new double[2])[0]; }
    }

    /** @param skill analyst quality needed to notice it */
    private record Claim(String measure, String topic, String high, String low, String unit, double skill) {}

    private static final List<Claim> CLAIMS = List.of(
            new Claim("possession", "Attacking style", "They like to keep the ball", "They are happy without the ball", "% possession", 0),
            new Claim("longPasses", "Build-up", "They play direct, with many long passes", "They build patiently with short passes", "% long passes", 0),
            new Claim("pressing", "Pressing", "They press hard", "They press little and let opponents have the ball", null, 0),
            new Claim("defensiveHeight", "Defensive block", "They defend high up the pitch", "They defend deep in their own half", " m from their goal", .1),
            new Claim("keeperShort", "Build-up", "Their goalkeeper builds up short", "Their goalkeeper kicks long", "% short from the goalkeeper", .2),
            new Claim("buildLeft", "Build-up", "They build up mainly through their left", null, "% of build-up passes", .25), new Claim("buildRight", "Build-up", "They build up mainly through their right", null, "% of build-up passes", .25),
            new Claim("attackLeft", "Attacking channels", "They attack mostly down their left", null, "% of attacks", 0), new Claim("attackRight", "Attacking channels", "They attack mostly down their right", null, "% of attacks", 0),
            new Claim("attackCentre", "Attacking channels", "They attack mostly through the centre", "They avoid the centre and attack from wide", "% of attacks", .1),
            new Claim("halfSpaces", "Attacking channels", "They combine a lot between the wing and the centre", null, "% of final-third actions", .5),
            new Claim("crosses", "Attacking style", "They cross often", "They rarely cross", " crosses per 100 attacks", .1),
            new Claim("counterXg", "Transitions", "They are dangerous right after winning the ball", null, " xG per match", .2),
            new Claim("leftBackHeight", "Full-backs", "Their left-back pushes far forward, leaving space behind", "Their left-back stays deep", " m average position", .35),
            new Claim("rightBackHeight", "Full-backs", "Their right-back pushes far forward, leaving space behind", "Their right-back stays deep", " m average position", .35),
            new Claim("leftBackInside", "Full-backs", "Their left-back moves inside into midfield", null, " m from the touchline", .5), new Claim("rightBackInside", "Full-backs", "Their right-back moves inside into midfield", null, " m from the touchline", .5),
            new Claim("lineHeight", "Defensive line", "Their defenders hold a high line", "Their defenders sit deep", " m average position", .2),
            new Claim("setPieceXg", "Set pieces", "They are dangerous at set pieces", null, " xG per match", .1),
            new Claim("concededLeft", "Weaknesses", "Opponents often get into the box down their left", null, "% of entries", .25), new Claim("concededRight", "Weaknesses", "Opponents often get into the box down their right", null, "% of entries", .25),
            new Claim("concededCentre", "Weaknesses", "Opponents often get into the box through the centre", null, "% of entries", .25),
            new Claim("throughAgainst", "Weaknesses", "They are often caught by balls behind the defence", null, " per match", .2), new Claim("lossesAtBack", "Weaknesses", "They lose the ball a lot near their own goal", null, " per match", .2),
            new Claim("counterXgAgainst", "Weaknesses", "They are exposed when they lose the ball", null, " xG per match", .3), new Claim("setPieceXgAgainst", "Weaknesses", "They struggle to defend set pieces", null, " xG per match", .1),
            new Claim("crossesAgainst", "Weaknesses", "They let in many crosses", null, "% of entries", .3));

    /**
     * @param seen     the opponent's matches, newest first
     * @param quality  0-1 of the analysis staff
     * @param stronger whether we are clearly stronger than the opponent
     */
    public static Report write(List<Seen> seen, Norms norms, double quality, boolean stronger, LocalDate today, long seed) {
        int n = Math.min(seen.size(), 3 + (int) Math.round(7 * quality));
        List<Seen> used = seen.subList(0, n);
        List<String> missing = new ArrayList<>();
        if (n == 0) return new Report(0, null, null, List.of(), List.of(), List.of("They have not played yet, so nothing is known about how they play this season."));
        if (n < 4) missing.add("Only " + n + (n == 1 ? " match" : " matches") + " to go on. Their habits are not clear yet.");
        LocalDate latest = used.getFirst().date();
        long old = ChronoUnit.DAYS.between(latest, today);
        if (old > 28) missing.add("The latest information is " + old + " days old.");
        if (quality < .5) missing.add("Your analysts do not have the resources for detailed work on individual movements.");

        List<Finding> out = new ArrayList<>();
        Map<String, Long> shapes = used.stream().collect(Collectors.groupingBy(s -> s.pattern().formation(), Collectors.counting()));
        String main = shapes.entrySet().stream().max(Map.Entry.<String, Long>comparingByValue().thenComparing(e -> e.getKey().equals(used.getFirst().pattern().formation()) ? 1 : 0)).orElseThrow().getKey();
        int often = shapes.get(main).intValue();
        out.add(new Finding("Formation", "They normally line up in a " + main, n < 3 ? Confidence.LOW : often >= .75 * n && n >= 5 ? Confidence.HIGH : often >= .55 * n ? Confidence.MEDIUM : Confidence.LOW, often + " of " + n + " matches", null, true, often));
        shapes.forEach((f, k) -> {
            if (f.equals(main)) return;
            double level = used.stream().filter(s -> s.pattern().formation().equals(f)).mapToDouble(Seen::level).average().orElse(0);
            out.add(new Finding("Formation", "They may switch to a " + f + (level > 2 ? " against stronger teams" : level < -2 ? " against weaker teams" : ""), k >= 3 ? Confidence.MEDIUM : Confidence.LOW, k + " of " + n + " matches", null, true, k.intValue()));
        });
        if (n >= 4 && !used.get(0).pattern().formation().equals(main) && used.get(0).pattern().formation().equals(used.get(1).pattern().formation()))
            out.add(new Finding("Recent changes", "They have changed to a " + used.getFirst().pattern().formation() + " in their last two matches", Confidence.MEDIUM, "Before that mostly " + main, null, true, 2));

        var rng = new SplittableRandom(seed);
        Map<String, Double> strength = new HashMap<>();
        Map<String, Finding> by = new HashMap<>();
        for (Claim c : CLAIMS) {
            // Draw first, so that a better analyst sees the same match more clearly rather than a different one.
            double error = rng.nextGaussian();
            if (quality < c.skill) continue;
            double sum = 0, w = 0;
            int above = 0, have = 0;
            for (int i = 0; i < n; i++) {
                Double v = used.get(i).pattern().measures().get(c.measure);
                if (v == null) continue;
                double k = Math.pow(.88, i);
                sum += k * v;
                w += k;
                have++;
                if (norms.z(c.measure, v) > 0) above++;
            }
            if (have == 0) continue;
            double truth = sum / w, z = norms.z(c.measure, truth) + .9 * (1 - quality) * error / Math.sqrt(have);
            boolean high = z > 0;
            String text = high ? c.high : c.low;
            if (text == null || Math.abs(z) < .55) continue;
            int agree = high ? above : have - above;
            double steady = agree / (double) have;
            Confidence conf = have < 3 || steady < .6 ? Confidence.LOW : have >= 5 && steady >= .75 && Math.abs(z) > .7 ? Confidence.HIGH : Confidence.MEDIUM;
            String evidence = (c.unit == null ? "" : String.format(Locale.ROOT, "%." + (norms.mean(c.measure) < 5 ? 2 : 0) + "f%s, league average %." + (norms.mean(c.measure) < 5 ? 2 : 0) + "f; ", truth, c.unit, norms.mean(c.measure))) + "seen in " + agree + " of " + have + " matches";
            Finding f = new Finding(c.topic, text, conf, evidence, c.measure, high, agree);
            out.add(f);
            by.put(c.measure, f);
            strength.put(c.measure, z);
        }
        return new Report(n, latest, main, List.copyOf(out), suggest(by, strength, stronger), missing);
    }

    private static List<Suggestion> suggest(Map<String, Finding> f, Map<String, Double> z, boolean stronger) {
        record Option(Move move, String measure, boolean high, String why) {}
        List<Option> options = List.of(
                // Their right side is attacked from our left.
                new Option(Move.ATTACK_LEFT, "concededRight", true, "Their right side lets opponents into the box."), new Option(Move.ATTACK_LEFT, "rightBackHeight", true, "Their right-back leaves space behind when going forward."),
                new Option(Move.ATTACK_RIGHT, "concededLeft", true, "Their left side lets opponents into the box."), new Option(Move.ATTACK_RIGHT, "leftBackHeight", true, "Their left-back leaves space behind when going forward."),
                new Option(Move.RUN_BEHIND, "throughAgainst", true, "Balls behind their defence often work."), new Option(Move.RUN_BEHIND, "lineHeight", true, "Their high line leaves space behind it."),
                new Option(Move.PRESS_BUILD_UP, "lossesAtBack", true, "They give the ball away near their own goal."), new Option(Move.PRESS_BUILD_UP, "keeperShort", true, "They insist on building from the goalkeeper."),
                new Option(Move.GO_LONGER, "pressing", true, "They press hard, so playing over the press avoids risky passes."), new Option(Move.GUARD_COUNTERS, "counterXg", true, "They create a lot right after winning the ball."),
                new Option(Move.STAY_NARROW, "attackCentre", true, "Most of their attacks come through the centre."), new Option(Move.DEFEND_WIDE, "crosses", true, "They rely on crosses."), new Option(Move.CROSS_EARLY, "crossesAgainst", true, "They allow many crosses."));
        Map<Move, Suggestion> best = new LinkedHashMap<>();
        Map<Move, Double> score = new HashMap<>();
        for (Option o : options) {
            Finding x = f.get(o.measure);
            if (x == null || x.high() != o.high) continue;
            double s = Math.abs(z.get(o.measure)) * (x.confidence() == Confidence.HIGH ? 1 : x.confidence() == Confidence.MEDIUM ? .7 : .35);
            // A stronger team can afford to press; a weaker one should worry more about counters.
            if (o.move == Move.PRESS_BUILD_UP) s *= stronger ? 1.25 : .8;
            if (o.move == Move.GUARD_COUNTERS && !stronger) s *= 1.25;
            if (s > score.getOrDefault(o.move, .35)) { score.put(o.move, s); best.put(o.move, new Suggestion(o.move, o.move.label, o.why + " (" + x.evidence() + ")", x.confidence())); }
        }
        List<Suggestion> l = new ArrayList<>();
        best.values().stream().sorted(Comparator.comparingDouble(s -> -score.get(s.move()))).forEach(s -> { if (l.size() < 4 && l.stream().noneMatch(x -> x.move().clashes(s.move()))) l.add(s); });
        return l;
    }

    // ------------------------------------------------------------------ afterwards

    public enum Verdict { RIGHT, WRONG, UNCLEAR }

    public record Checked(Finding finding, Verdict verdict, String actual) {}

    /** @param helped true, false, or null if one match cannot tell */
    public record Used(Move move, String result, Boolean helped) {}

    public record Review(List<Checked> findings, List<Used> moves, String summary) {}

    /** @param ours our pattern in this match, @param usual our average pattern before it */
    public static Review review(Report r, Pattern theirs, Pattern ours, Map<String, Double> usual, Norms norms, Collection<Move> moves) {
        List<Checked> l = new ArrayList<>();
        for (Finding f : r.findings()) {
            if (f.measure() == null) {
                if (!f.topic().equals("Formation") || !f.text().startsWith("They normally")) continue;
                l.add(new Checked(f, theirs.formation().equals(r.formation()) ? Verdict.RIGHT : Verdict.WRONG, "They played a " + theirs.formation()));
                continue;
            }
            Double v = theirs.measures().get(f.measure());
            if (v == null) continue;
            double z = norms.z(f.measure(), v) * (f.high() ? 1 : -1);
            l.add(new Checked(f, z > .25 ? Verdict.RIGHT : z < -.25 ? Verdict.WRONG : Verdict.UNCLEAR, f.measure().equals("pressing") ? String.format(Locale.ROOT, "They allowed %.1f passes per defensive action", Math.exp(-v)) : String.format(Locale.ROOT, "%.1f in this match, league average %.1f", v, norms.mean(f.measure()))));
        }
        List<Used> used = new ArrayList<>();
        for (Move m : moves) {
            double now = ours.get(m.measure), was = usual.getOrDefault(m.measure, norms.mean(m.measure)), sd = Math.max(1e-6, norms.of().getOrDefault(m.measure, new double[]{0, 1})[1]), d = (now - was) / sd;
            boolean defensive = m == Move.GUARD_COUNTERS || m == Move.STAY_NARROW || m == Move.DEFEND_WIDE;
            double good = defensive ? -d : d;
            // Doing it more is not the same as profiting from it.
            double chances = (ours.get("xg") - usual.getOrDefault("xg", norms.mean("xg")));
            boolean clear = Math.abs(good) > .4;
            used.add(new Used(m, defensive ? good > .4 ? "They got less from it than your opponents usually do." : good < -.4 ? "It did not stop them." : "It made little visible difference."
                    : good > .4 ? "You did it more than usual" + (chances > .3 ? " and created more chances." : chances < -.3 ? ", but created fewer chances." : ", without a clear effect on your chances.") : good < -.4 ? "It hardly showed in your play." : "It made little visible difference.",
                    !clear ? null : defensive ? (Boolean) (good > 0) : good < 0 ? Boolean.FALSE : Math.abs(chances) < .3 ? null : (Boolean) (chances > 0)));
        }
        long right = l.stream().filter(c -> c.verdict() == Verdict.RIGHT).count(), wrong = l.stream().filter(c -> c.verdict() == Verdict.WRONG).count();
        return new Review(l, used, l.isEmpty() ? "There was no analysis to check." : right + " of " + l.size() + " observations held true and " + wrong + " did not.");
    }
}
