package director.tactics;

import director.domain.Duty;
import director.domain.Role;
import director.domain.Tactic;
import director.domain.TacticSlot;
import director.domain.TeamInstructions;
import director.domain.TeamInstructions.*;

import java.util.List;

/**
 * A tactic compiled into numbers the match engine can use: where each slot wants to be for a phase and ball
 * position, and how the team weighs its choices. Pure and deterministic.
 *
 * <p>All coordinates are in the team's own attacking frame (x 0-105 towards the opponent goal, y 0-68 from its left).
 */
public final class TeamPlan {
    public static final double LENGTH = 105, WIDTH = 68, CENTRE = 34;

    public final Tactic tactic;
    public final TeamInstructions ti;
    private final RoleProfile[] roles = new RoleProfile[11];
    private final double[] depth = new double[11];
    private final double[] y = new double[11];
    private final double[] side = new double[11];
    /** Extra defensive spread for slots in a line with no wide players, so that narrow teams still cover the pitch. */
    private final double[] spread = new double[11];
    /** Extra height for a full-back or wing-back who has the whole flank to himself. */
    private final double[] flank = new double[11];

    // Team-level dials derived from the instructions.
    /** Metres-forward preference in passing: -1 short, 1 direct. */
    public final double directness;
    /** 0-1, 0.5 neutral. */
    public final double tempo;
    /** Multiplier on the perceived cost of losing the ball. */
    public final double caution;
    /** Metres the central striker of a deep, counterattacking team stays ahead of the block, ready for the first pass but no help in defence. */
    private final double outlet;
    /** Own-frame ball x below which the team starts to press. */
    public final double engageX;
    /** 0-1 share of full sprint used when closing down. */
    public final double pressIntensity;
    /** Players sent to the ball when pressing, beyond the first. */
    public final int extraPressers;
    /** 0-1 pull from the zone towards the nearest opponent. */
    public final double markingPull;
    /** Seconds of organised counter-pressing after losing the ball. */
    public final double counterPressSeconds;
    /** Seconds of direct running after winning the ball. */
    public final double counterSeconds;
    /** How much the team wants to go forward at once after winning the ball. */
    public final double drive;
    /** How close the line sits to the ball and how high it may go. */
    public final double lineGap, lineMax, blockLength;

    public TeamPlan(Tactic tactic) {
        this.tactic = tactic;
        this.ti = tactic.instructions();
        for (int i = 0; i < 11; i++) {
            TacticSlot s = tactic.slots().get(i);
            roles[i] = RoleProfile.of(s);
            depth[i] = Math.clamp((s.x() - 21) / 57, -.1, 1.1);
            y[i] = s.y();
            side[i] = Math.abs(s.y() - CENTRE) < 2 ? 0 : Math.signum(s.y() - CENTRE);
        }
        for (int i = 1; i < 11; i++) {
            double widest = 0;
            boolean winger = false;
            for (int j = 1; j < 11; j++) {
                if (Math.abs(depth[j] - depth[i]) < .16) widest = Math.max(widest, Math.abs(y[j] - CENTRE));
                if (j != i && side[j] == side[i] && Math.abs(y[j] - CENTRE) > 15 && depth[j] > depth[i] + .2) winger = true;
            }
            spread[i] = .42 * Math.clamp(1 - widest / 26, 0, 1);
            flank[i] = Math.abs(y[i] - CENTRE) > 20 && depth[i] < .6 && !winger ? 7 : 0;
        }
        directness = switch (ti.passing()) { case SHORT -> -1; case MIXED -> 0; case DIRECT -> 1; } + .1 * ti.mentality();
        tempo = Math.clamp(.5 + .17 * (ti.tempo() - 3) + .03 * ti.mentality(), 0, 1);
        caution = 1 - .13 * ti.mentality();
        outlet = ti.onWin() != OnWin.COUNTER ? 0 : switch (ti.block()) { case LOW -> 12; case MID, HIGH -> 0; };
        engageX = switch (ti.block()) { case LOW -> 62; case MID -> 68; case HIGH -> 84; };
        pressIntensity = .43 + .09 * ti.pressing();
        extraPressers = (ti.pressing() >= 4 ? 1 : 0) + (ti.triggerPress() ? 1 : 0);
        markingPull = switch (ti.marking()) { case ZONAL -> .3; case MIXED -> .5; case MAN -> .85; };
        counterPressSeconds = switch (ti.onLoss()) { case COUNTER_PRESS -> 6; case BALANCED -> 2.5; case REGROUP -> 0; };
        counterSeconds = switch (ti.onWin()) { case COUNTER -> ti.block() == Block.LOW ? 8.5 : 7; case BALANCED -> 6.5; case HOLD_SHAPE -> 0; };
        // Running at the opponent pays off with grass ahead: a side that wins the ball high up has little of it left.
        drive = ti.onWin() != OnWin.COUNTER ? 1 : switch (ti.block()) { case LOW -> 3; case MID -> 1.25; case HIGH -> 1; };
        double behaviour = switch (ti.lineBehaviour()) { case HOLD -> 0; case STEP_UP -> 3; case DROP_OFF -> -3; };
        lineMax = switch (ti.line()) { case DEEP -> 33; case STANDARD -> 40; case HIGH -> 47; } + behaviour + ti.mentality();
        lineGap = switch (ti.line()) { case DEEP -> 22; case STANDARD -> 19; case HIGH -> 16; } - behaviour * .5;
        blockLength = switch (ti.block()) { case LOW -> 19; case MID -> 27; case HIGH -> 32; };
    }

    public RoleProfile role(int slot) { return roles[slot]; }

    public TacticSlot slot(int i) { return tactic.slots().get(i); }

    /** Height of the last line when the opponent has the ball at own-frame x. */
    public double defensiveLine(double ballX) {
        // Near their own box all teams defend it; how high they like to stand only shows further out.
        double gap = 19 + (lineGap - 19) * Math.clamp((ballX - 30) / 25, 0, 1);
        return Math.clamp(ballX - gap * Math.clamp(ballX / 45, .35, 1), 6, lineMax);
    }

    /** Distance from the last line to the forwards: long when pressing, compact once pushed back. */
    private double block(double ballX) { double deep = Math.min(blockLength, 23); return deep + (blockLength - deep) * Math.clamp((ballX - 30) / 30, 0, 1); }

    /** Target x for a slot. */
    public double targetX(int i, Phase phase, double bx) {
        RoleProfile r = roles[i];
        if (i == 0) return keeperX(phase, bx, r);
        double d = depth[i];
        double boldness = 1.2 * ti.mentality();
        return switch (phase) {
            case BUILD_UP -> {
                double back = Math.clamp(bx - 4, 9, 40);
                double length = 50 + (ti.playOutFromBack() ? -6 : 0) + 4 * directness;
                yield Math.clamp(back + d * length + r.buildDepth(), 6, 96);
            }
            case ATTACK -> {
                double back = Math.clamp(bx - 23, 15, lineMax + 13);
                double front = Math.clamp(bx + 24, 52, 98);
                yield Math.clamp(back + d * (front - back) + (r.attackDepth() + flank[i]) * Math.clamp((bx - 20) / 40, .2, 1) + boldness, 8, 99);
            }
            case COUNTER -> {
                double back = Math.clamp(bx - 26, 14, lineMax + 10);
                double front = Math.clamp(bx + 34, 58, 99);
                double go = tactic.slots().get(i).duty() == Duty.ATTACK ? 6 : 0;
                yield Math.clamp(back + d * (front - back) + r.attackDepth() * .4 + go + r.runs() * 6, 8, 99);
            }
            case DEFEND -> Math.clamp(defensiveLine(bx) + Math.max(0, d) * block(bx) + r.defendDepth() * Math.clamp(bx / 40, .2, 1) + (d > .8 && side[i] == 0 ? outlet : 0), 4, 80);
            case HIGH_PRESS -> Math.clamp(defensiveLine(bx) + Math.max(0, d) * (Math.max(bx - 4 - defensiveLine(bx), 30)) + r.defendDepth(), 6, 96);
        };
    }

    private double keeperX(Phase phase, double bx, RoleProfile r) {
        return switch (phase) {
            case BUILD_UP -> 5 + r.buildDepth();
            case ATTACK, COUNTER -> Math.min(9 + r.attackDepth() + (ti.line() == DefensiveLine.HIGH ? 5 : 0), bx);
            // The keeper covers the space behind the line, so a high line needs a high keeper.
            case DEFEND, HIGH_PRESS -> Math.clamp((defensiveLine(bx) - 12) * (.42 + .018 * r.attackDepth()), 1.2, 22);
        };
    }

    /** Target y for a slot. */
    public double targetY(int i, Phase phase, double bx, double by) {
        RoleProfile r = roles[i];
        if (i == 0) return CENTRE + (by - CENTRE) * .12;
        double off = y[i] - CENTRE;
        switch (phase) {
            case BUILD_UP, ATTACK, COUNTER -> {
                boolean attack = phase != Phase.BUILD_UP;
                double w = 1 + .08 * (ti.width() - 3);
                double wide = attack ? r.attackWide() : r.buildWide();
                if (attack && tactic.slots().get(i).role().line == Role.Line.WIDE_DEF) {
                    if (ti.overlap()) wide += 3;
                    if (ti.underlap()) wide -= 12;
                }
                if (attack && ti.overlap() && Math.abs(off) > 20 && depth[i] > .5) wide -= 6;
                if (attack && ti.underlap() && Math.abs(off) > 20 && depth[i] > .5) wide += 3;
                double t = CENTRE + off * w + side[i] * wide;
                double follow = Math.abs(off) > 20 ? .06 : .2;
                double focus = switch (ti.focus()) { case LEFT -> -3; case RIGHT -> 3; default -> 0; };
                return Math.clamp(t + (by - CENTRE) * follow + focus, 2, WIDTH - 2);
            }
            default -> {
                double w = .62 + spread[i] + .07 * (ti.defensiveWidth() - 3) + (bx < 30 ? -.06 : 0);
                double shift = .5;
                return Math.clamp(CENTRE + off * w + (by - CENTRE) * shift, 3, WIDTH - 3);
            }
        }
    }

    /** One displayed shape: average positions for a representative ball position. */
    public Shape shape(Phase phase) {
        double bx = switch (phase) { case BUILD_UP -> 16; case ATTACK -> 76; case COUNTER -> 48; case DEFEND -> 42; case HIGH_PRESS -> 88; };
        double[] xs = new double[11], ys = new double[11];
        for (int i = 0; i < 11; i++) { xs[i] = targetX(i, phase, bx); ys[i] = targetY(i, phase, bx, CENTRE); }
        return new Shape(phase, Shape.describe(xs), toPoints(xs, ys));
    }

    private static List<Shape.Point> toPoints(double[] xs, double[] ys) {
        var l = new java.util.ArrayList<Shape.Point>();
        for (int i = 0; i < 11; i++) l.add(new Shape.Point(Math.round(xs[i] * 10) / 10.0, Math.round(ys[i] * 10) / 10.0));
        return l;
    }
}
