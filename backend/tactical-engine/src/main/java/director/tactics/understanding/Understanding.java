package director.tactics.understanding;

import director.domain.Tactic;
import director.domain.TacticSlot;
import director.domain.TeamInstructions;

import java.util.Arrays;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/** How well one player knows the current tactic, 0-1 per area. Immutable: every change returns a new value. */
public final class Understanding {
    private static final Area[] AREAS = Area.values();
    private final double[] level;

    private Understanding(double[] level) { this.level = level; }

    public static Understanding uniform(double v) {
        double[] l = new double[AREAS.length];
        Arrays.fill(l, Math.clamp(v, 0, 1));
        return new Understanding(l);
    }

    /** Areas missing from the map count as unknown (0). */
    public static Understanding of(Map<Area, Double> levels) {
        double[] l = new double[AREAS.length];
        levels.forEach((a, v) -> l[a.ordinal()] = Math.clamp(v, 0, 1));
        return new Understanding(l);
    }

    public double level(Area a) { return level[a.ordinal()]; }

    public double average() { return Arrays.stream(level).average().orElse(0); }

    public Map<Area, Double> asMap() {
        var m = new EnumMap<Area, Double>(Area.class);
        for (Area a : AREAS) m.put(a, level(a));
        return m;
    }

    // ------------------------------------------------------------------ learning

    /** How the knowledge is gained. Rates are per full session or per ninety minutes. */
    public enum Source {
        TRAINING(.050), MEETING(.022), MATCH(.060);
        final double rate;
        Source(double rate) { this.rate = rate; }
    }

    /**
     * @param focus               share of the work spent on each area, normally adding up to about 1
     * @param amount              1 = a full session or a full match
     * @param coaching            0-1 tactical coaching quality
     * @param familiarTeammates   0-1 how settled the players around this one are
     */
    public record Lesson(Source source, Map<Area, Double> focus, double amount, double coaching, double familiarTeammates) {
        public Lesson { focus = Map.copyOf(focus); }

        /** Work spread evenly over the tactic, as in a match. */
        public static Lesson general(Source source, double amount, double coaching, double familiarTeammates) {
            var m = new EnumMap<Area, Double>(Area.class);
            for (Area a : AREAS) m.put(a, 1.0 / AREAS.length);
            return new Lesson(source, m, amount, coaching, familiarTeammates);
        }
    }

    /** Learns with diminishing returns: the closer to complete knowledge, the slower. Complex tactics take longer. */
    public Understanding learn(Lesson lesson, Learner who, Complexity complexity) {
        double[] l = level.clone();
        double personal = .55 + .60 * who.intelligence() + .25 * who.application();
        double setting = (.6 + .8 * lesson.coaching()) * (.8 + .4 * lesson.familiarTeammates());
        for (Area a : AREAS) {
            double focus = lesson.focus().getOrDefault(a, 0.0) * AREAS.length;
            if (focus <= 0 || lesson.amount() <= 0) continue;
            // Repetition on one theme helps, but ten times the focus is not ten times the learning.
            double dose = lesson.source().rate * Math.pow(focus, .6) * lesson.amount();
            double k = dose * personal * setting / (1 + .8 * complexity.of(a));
            l[a.ordinal()] = 1 - (1 - l[a.ordinal()]) * Math.exp(-k);
        }
        return new Understanding(l);
    }

    // ------------------------------------------------------------------ losing it

    private Understanding keep(Map<Area, Double> share) {
        double[] l = level.clone();
        share.forEach((a, s) -> l[a.ordinal()] *= Math.clamp(s, 0, 1));
        return new Understanding(l);
    }

    private static final class Retention {
        final EnumMap<Area, Double> m = new EnumMap<>(Area.class);
        void lose(double share, Area... areas) { for (Area a : areas) m.merge(a, 1 - share, (x, y) -> x * y); }
    }

    /**
     * Knowledge left after moving from one tactic and slot to another. Only the areas that changed suffer, and a small
     * adjustment costs far less than a new system.
     */
    public Understanding after(Tactic from, int fromSlot, Tactic to, int toSlot) {
        var r = new Retention();
        double moved = 0;
        for (int i = 1; i < 11; i++) {
            TacticSlot a = from.slots().get(i), b = to.slots().get(i);
            moved += Math.min(1, Math.hypot(a.x() - b.x(), a.y() - b.y()) / 25);
        }
        double shape = moved / 10;
        r.lose(.75 * Math.sqrt(shape), Area.FORMATION);
        r.lose(.55 * Math.sqrt(shape), Area.DEFENSIVE_SHAPE, Area.ATTACKING_SHAPE, Area.ROTATIONS);
        r.lose(.30 * Math.sqrt(shape), Area.DEFENSIVE_LINE, Area.BUILD_UP, Area.PRESSING_TRIGGERS, Area.TRANSITIONS, Area.COUNTER_ATTACK);

        TeamInstructions a = from.instructions(), b = to.instructions();
        r.lose(.05 * changes(a.passing(), b.passing(), a.playOutFromBack(), b.playOutFromBack(), a.distribution(), b.distribution(), a.distributeQuickly(), b.distributeQuickly())
                + .02 * Math.abs(a.tempo() - b.tempo()), Area.BUILD_UP);
        r.lose(.05 * changes(a.focus(), b.focus(), a.overlap(), b.overlap(), a.underlap(), b.underlap(), a.earlyCrosses(), b.earlyCrosses(), a.workBallIntoBox(), b.workBallIntoBox())
                + .02 * Math.abs(a.width() - b.width()), Area.ATTACKING_SHAPE, Area.ROTATIONS);
        r.lose(.10 * changes(a.block(), b.block(), a.triggerPress(), b.triggerPress(), a.preventShortGk(), b.preventShortGk(), a.trap(), b.trap()) + .04 * Math.abs(a.pressing() - b.pressing()), Area.PRESSING_TRIGGERS);
        r.lose(.12 * changes(a.line(), b.line(), a.lineBehaviour(), b.lineBehaviour()), Area.DEFENSIVE_LINE);
        r.lose(.10 * changes(a.block(), b.block(), a.marking(), b.marking()) + .03 * Math.abs(a.defensiveWidth() - b.defensiveWidth()), Area.DEFENSIVE_SHAPE);
        r.lose(.15 * changes(a.onLoss(), b.onLoss(), a.onWin(), b.onWin()), Area.TRANSITIONS);
        r.lose(.15 * changes(a.onWin(), b.onWin(), a.passIntoSpace(), b.passIntoSpace()), Area.COUNTER_ATTACK);

        TacticSlot s = from.slots().get(fromSlot), t = to.slots().get(toSlot);
        if (s.position() != t.position()) {
            double far = 1 - s.position().familiarityWith(t.position());
            r.lose(.15 + .5 * far, Area.FORMATION, Area.DEFENSIVE_SHAPE, Area.ATTACKING_SHAPE);
            r.lose(.10 + .4 * far, Area.PRESSING_TRIGGERS, Area.BUILD_UP, Area.ROTATIONS, Area.DEFENSIVE_LINE);
        }
        if (s.role() != t.role()) r.lose(.18, Area.ATTACKING_SHAPE, Area.BUILD_UP, Area.ROTATIONS);
        if (s.duty() != t.duty()) r.lose(.06, Area.ATTACKING_SHAPE, Area.TRANSITIONS);
        long orders = t.instructions().stream().filter(i -> !s.instructions().contains(i)).count() + s.instructions().stream().filter(i -> !t.instructions().contains(i)).count();
        if (orders > 0) r.lose(Math.min(.2, .04 * orders), Area.ROTATIONS, Area.ATTACKING_SHAPE);
        return keep(r.m);
    }

    private static int changes(Object... pairs) {
        int n = 0;
        for (int i = 0; i < pairs.length; i += 2) if (!Objects.equals(pairs[i], pairs[i + 1])) n++;
        return n;
    }

    /** Without repetition even a settled team slowly forgets, so knowledge levels off instead of becoming perfect. */
    public Understanding faded(double days) {
        double[] l = level.clone();
        for (int i = 0; i < l.length; i++) l[i] *= Math.pow(1 - .0035, days);
        return new Understanding(l);
    }

    /** Automatic movements depend on knowing each other, so turnover hurts those most. {@code share} is the part of the usual eleven that left. */
    public Understanding afterTeammatesLeft(double share) {
        double s = Math.clamp(share, 0, 1);
        var r = new Retention();
        r.lose(.50 * s, Area.ROTATIONS, Area.PRESSING_TRIGGERS, Area.DEFENSIVE_LINE);
        r.lose(.30 * s, Area.BUILD_UP, Area.TRANSITIONS, Area.DEFENSIVE_SHAPE, Area.ATTACKING_SHAPE, Area.COUNTER_ATTACK, Area.SET_PIECES);
        return keep(r.m);
    }

    /** A new manager explains even a similar tactic in their own way. Apply {@link #after} as well if the tactic changes. */
    public Understanding afterNewManager() {
        var r = new Retention();
        r.lose(.15, Area.FORMATION);
        r.lose(.30, Area.DEFENSIVE_SHAPE, Area.ATTACKING_SHAPE, Area.BUILD_UP, Area.COUNTER_ATTACK, Area.TRANSITIONS, Area.DEFENSIVE_LINE);
        r.lose(.40, Area.PRESSING_TRIGGERS, Area.ROTATIONS, Area.SET_PIECES);
        return keep(r.m);
    }

    /** What a transferred player brings: knowledge of the old tactic, as far as it carries over, without the new teammates. */
    public Understanding afterTransfer(Tactic old, int oldSlot, Tactic now, int slot) {
        return after(old, oldSlot, now, slot).afterNewManager().afterTeammatesLeft(1);
    }
}
