package director.match;

import static director.domain.Attr.*;
import static director.match.Models.*;

import director.domain.*;
import director.match.Officials.Referee;
import director.match.Models.Chance;
import director.domain.TeamInstructions.*;
import director.tactics.setpieces.Routine;
import director.tactics.setpieces.Routine.Job;
import director.tactics.setpieces.Routine.Play;
import director.tactics.setpieces.SetPieceModel;
import director.tactics.setpieces.SetPiecePlan;
import director.tactics.setpieces.SetPiecePlan.Defence;
import director.tactics.understanding.Execution;
import director.tactics.Phase;
import director.tactics.RoleProfile;
import director.tactics.TeamPlan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;

/**
 * A spatial football match. Players move on a fixed half-second step towards targets supplied by the tactical engine;
 * the ball carrier's actions are events chosen by comparing expected values. The same inputs, seed and commands always
 * give the same match.
 *
 * <p>Usage: call {@link #advance} until {@link #finished()}, applying {@link Command}s in between if wanted.
 */
public final class MatchSimulation {
    private static final double DT = .5, L = 105, W = 68;
    private static final int MAX_SUBS = 5, MAX_WINDOWS = 3, MIN_PLAYERS = 7;

    // ------------------------------------------------------------------ state

    private final class Team {
        final TeamSheet sheet;
        final int side;
        TeamPlan plan;
        final List<Agent> on = new ArrayList<>(), all = new ArrayList<>();
        final List<MatchPlayer> bench;
        int subs, windows, goals, lastSubMinute = -99, baseMentality;
        double wonBallAt = -99, wonBallX = 50, lostBallAt = -99, familiarity, unsettled;

        Team(TeamSheet s, int side) {
            sheet = s;
            this.side = side;
            plan = new TeamPlan(s.tactic());
            baseMentality = s.tactic().instructions().mentality();
            bench = new ArrayList<>(s.bench());
            familiarity = s.familiarity();
            for (int i = 0; i < 11; i++) add(s.starters().get(i), i, true);
        }

        Agent add(MatchPlayer p, int slot, boolean starter) {
            Agent a = new Agent(p, side, slot, rng.nextGaussian() * .025, starter);
            a.suitability = p.position().familiarityWith(plan.slot(slot).position());
            a.execution = sheet.execution().get(p.id());
            if (unsettled > 0 && a.execution != null) a.execution = a.execution.unsettled(unsettled);
            on.add(a);
            all.add(a);
            return a;
        }

        double boost() {
            double home = side == 0 && !ctx.neutralVenue() ? (.055 + .004 * ctx.importance()) * (env == null ? 1 : env.homeLift()) : 0;
            return home + .05 * (familiarity - .8);
        }

        Agent keeper() { for (Agent a : on) if (a.slot == 0) return a; return on.getFirst(); }

        Agent find(long id) { for (Agent a : on) if (a.p.id() == id) return a; return null; }
    }

    private enum Kind { GROUND, LOFTED, THROUGH, CROSS }

    private static final class Flight {
        double x0, y0, x1, y1, total, left;
        Agent from, to;
        Kind kind;
        boolean offside, intercepted, chase, misplaced;
        double pressure, reachedX, reachedY;
    }

    private final MatchContext ctx;
    private final Environment env;
    private final Officials officials;
    private final SplittableRandom rng;
    private final Team[] team = new Team[2];
    private final List<MatchEvent> events = new ArrayList<>(2200);
    private final List<Command.Timed> commands = new ArrayList<>();
    private final double[] possession = new double[2];

    private int step, period = 1;
    private double clock, periodEnd = 45 * 60, stoppage, now;
    private boolean finished, extraPlayed;
    private int ntHome, ntAway, soHome = -1, soAway = -1, lastMinute = -1;

    private Agent owner;
    private int poss;
    private double ballX = 52.5, ballY = 34, decideIn, carryX, carryY, gotX, gotY;
    private boolean carrying, forcedShort;
    private Flight flight;
    private Agent assister;
    private Chance chance = Chance.OPEN_PLAY;
    private double chanceUntil;

    public MatchSimulation(TeamSheet home, TeamSheet away, MatchContext ctx) {
        this.ctx = ctx;
        env = ctx.environment();
        officials = ctx.officials();
        this.rng = new SplittableRandom(ctx.seed());
        team[0] = new Team(home, 0);
        team[1] = new Team(away, 1);
        refreshAll();
        if (env != null && !ctx.neutralVenue()) for (Agent a : team[1].on) a.energy = Math.max(.3, a.energy - env.jetLag(a.z(NATURAL_FITNESS)));
        kickOff(rng.nextInt(2), 0);
    }

    /** Runs a whole match. */
    public static MatchResult play(TeamSheet home, TeamSheet away, MatchContext ctx) { return replay(home, away, ctx, List.of()); }

    /** Runs a whole match, applying recorded commands at the steps where they were given. */
    public static MatchResult replay(TeamSheet home, TeamSheet away, MatchContext ctx, List<Command.Timed> script) {
        MatchSimulation m = resume(home, away, ctx, script, Integer.MAX_VALUE);
        return m.result();
    }

    /** Rebuilds a match in progress at a given step from its inputs and recorded commands. */
    public static MatchSimulation resume(TeamSheet home, TeamSheet away, MatchContext ctx, List<Command.Timed> script, int untilStep) {
        MatchSimulation m = new MatchSimulation(home, away, ctx);
        int next = 0;
        while (true) {
            while (next < script.size() && script.get(next).step() <= m.step) m.apply(script.get(next++).command());
            if (m.finished || m.step >= untilStep) return m;
            m.step();
        }
    }

    // ------------------------------------------------------------------ public view

    public boolean finished() { return finished; }
    public int steps() { return step; }
    public double clock() { return clock; }
    public int period() { return period; }
    public int possessionSide() { return poss; }
    /** Ball position in the attacking frame of the side in possession. */
    public double ballX() { return fx(poss, ballX); }
    public double ballY() { return fy(poss, ballY); }
    public int goals(int side) { return team[side].goals; }
    public List<MatchEvent> events() { return java.util.Collections.unmodifiableList(events); }
    public List<Command.Timed> commands() { return List.copyOf(commands); }
    public Tactic tactic(int side) { return team[side].plan.tactic; }
    public int substitutionsUsed(int side) { return team[side].subs; }
    public List<MatchPlayer> bench(int side) { return List.copyOf(team[side].bench); }

    /** A player currently on the pitch. */
    public record OnPitch(long id, String name, int shirt, int slot, double condition, int yellows, double x, double y) {}

    public List<OnPitch> onPitch(int side) {
        return team[side].on.stream().sorted(Comparator.comparingInt(a -> a.slot))
                .map(a -> new OnPitch(a.p.id(), a.p.name(), a.p.shirt(), a.slot, a.energy, a.yellows, fx(side, a.x), fy(side, a.y))).toList();
    }

    /** Advances until the match clock has moved on by the given seconds, the period changes or the match ends. */
    public void advance(double seconds) {
        double target = now + seconds;
        while (!finished && now < target) step();
    }

    /** Applies a manager decision now. Throws IllegalArgumentException if it is not allowed. */
    public void apply(Command c) {
        if (finished) throw new IllegalArgumentException("The match is over");
        Team t = team[c.side()];
        switch (c) {
            case Command.ChangeTactic ct -> {
                boolean sameShape = ct.tactic().slots().equals(t.plan.tactic.slots());
                t.plan = new TeamPlan(ct.tactic());
                t.baseMentality = ct.tactic().instructions().mentality();
                if (!sameShape) {
                    t.familiarity = Math.max(.4, t.familiarity - .12);
                    t.unsettled = 1 - (1 - t.unsettled) * .85;
                    for (Agent a : t.on) if (a.execution != null) a.execution = a.execution.unsettled(.15);
                }
                for (Agent a : t.on) a.suitability = a.p.position().familiarityWith(t.plan.slot(a.slot).position());
                emit(EventType.TACTICAL_CHANGE, Outcome.NONE, t.side, 0, 0, 52.5, 34, 0, 0, 0, 0, ct.tactic().formation());
            }
            case Command.Substitute s -> substitute(t, s.off(), s.on(), true);
        }
        commands.add(new Command.Timed(step, c));
        refreshAll();
    }

    public MatchResult result() {
        if (!finished) throw new IllegalStateException("The match is still being played");
        return soFar();
    }

    /** The record up to now, for live statistics. */
    public MatchResult soFar() {
        List<PlayerTrack> tracks = new ArrayList<>();
        for (Team t : team) for (Agent a : t.all) {
            int n = Math.max(1, a.samples);
            tracks.add(new PlayerTrack(a.p.id(), a.side, a.started, Math.min(a.minutes / 60, extraPlayed ? 120 : 90), a.distance / 1000, a.sprint / 1000, a.energy,
                    a.sumX / n, a.sumY / n, a.heat, a.injured, a.sentOff));
        }
        return new MatchResult(team[0].sheet.id(), team[1].sheet.id(), team[0].goals, team[1].goals, ntHome, ntAway, extraPlayed, soHome, soAway,
                List.copyOf(events), tracks, List.copyOf(commands), possession.clone());
    }

    // ------------------------------------------------------------------ frames and helpers

    private static double fx(int side, double x) { return side == 0 ? x : L - x; }
    private static double fy(int side, double y) { return side == 0 ? y : W - y; }

    private double rnd() { return rng.nextDouble(); }
    private boolean hit(double p) { return rng.nextDouble() < p; }
    private double gauss(double sd) { return rng.nextGaussian() * sd; }

    private void emit(EventType t, Outcome o, int side, long player, long other, double gx, double gy, double ex, double ey, double xg, double pr, String detail) {
        events.add(new MatchEvent(events.size(), period, clock, side, t, o, player, other, r(fx(side, gx)), r(fy(side, gy)), r(fx(side, ex)), r(fy(side, ey)),
                Math.round(xg * 1000) / 1000.0, Math.round(pr * 100) / 100.0, detail));
    }

    private void emit(EventType t, Outcome o, Agent a, Agent other, double ex, double ey, String detail) {
        emit(t, o, a.side, a.p.id(), other == null ? 0 : other.p.id(), a.x, a.y, ex, ey, 0, pressureOn(a), detail);
    }

    private static double r(double v) { return Math.round(v * 10) / 10.0; }

    /** Pressure 0-1 on a point from the opponents of a side. */
    private double pressureAt(int side, double x, double y) {
        double s = 0;
        for (Agent o : team[1 - side].on) {
            double dx = o.x - x, dy = o.y - y, d2 = dx * dx + dy * dy;
            if (d2 < 12.96) s += (1 - Math.sqrt(d2) / 3.6) * (o.beatenUntil > now ? .2 : 1);
        }
        return Math.min(1, env == null ? s : s * env.crowding());
    }

    private double pressureOn(Agent a) { return pressureAt(a.side, a.x, a.y); }

    /** Own-frame x of the second-last opponent: the offside line for the attacking side. */
    private double offsideLine(int side) {
        double last = 0, second = 0;
        for (Agent o : team[1 - side].on) {
            double x = fx(side, o.x);
            if (x > last) { second = last; last = x; } else if (x > second) second = x;
        }
        return Math.max(52.5, Math.max(second, fx(side, ballX)));
    }

    /** Value of a side having the ball at a point, given who is around. */
    private double valueAt(int side, double x, double y, double pressure) {
        double ox = fx(side, x), goalSide = 0;
        for (Agent o : team[1 - side].on) if (o.slot != 0 && fx(side, o.x) > ox - 1 && Math.abs(o.y - y) < 22) goalSide++;
        return threat(ox, fy(side, y)) * (1.08 - .55 * pressure) * (.8 + .75 * Math.exp(-goalSide / 1.6));
    }

    private double lossCost(int side, double x, double y) {
        double back = threat(fx(1 - side, x), fy(1 - side, y));
        double behind = 0;
        for (Agent m : team[side].on) if (fx(side, m.x) < fx(side, x) - 2) behind++;
        return team[side].plan.caution * (.0072 + 1.25 * back * (1.35 - .06 * behind));
    }

    private void refreshAll() { for (Team t : team) { double b = t.boost(); for (Agent a : t.on) a.refresh(b); } }

    // ------------------------------------------------------------------ main step

    private void step() {
        step++;
        if (clock >= periodEnd && flight == null && !(owner != null && fx(poss, ballX) > 80)) { endPeriod(); return; }
        if (clock >= periodEnd + 60) { endPeriod(); return; }
        tick(DT);
        possession[poss] += DT;
        move(DT, false);
        if (flight != null) {
            flight.left -= DT;
            double f = 1 - Math.max(0, flight.left) / Math.max(.01, flight.total);
            ballX = flight.x0 + (flight.x1 - flight.x0) * f;
            ballY = flight.y0 + (flight.y1 - flight.y0) * f;
            if (flight.left <= 0) land();
        } else {
            ballX = owner.x;
            ballY = owner.y;
            if (challenge()) return;
            decideIn -= DT;
            if (decideIn <= 0) decide();
        }
    }

    private void tick(double dt) {
        now += dt;
        clock += dt;
        for (Team t : team) for (Agent a : t.on) a.minutes += dt;
        int minute = (int) (now / 60);
        if (minute != lastMinute) {
            lastMinute = minute;
            refreshAll();
            for (Team t : team) minuteDuties(t);
        }
    }

    // ------------------------------------------------------------------ movement

    /** Whether the team is still breaking after winning the ball. A break from deep has further to go, so it lasts longer. */
    private boolean breaking(Team t) { return now - t.wonBallAt < t.plan.counterSeconds * (1 + Math.clamp((45 - t.wonBallX) / 45, 0, 1)); }

    private Phase attackPhase(Team t, double bx) {
        if (breaking(t) && bx > 8 && bx < 85) return Phase.COUNTER;
        return bx < 38 ? Phase.BUILD_UP : Phase.ATTACK;
    }


    private void move(double dt, boolean dead) {
        Team att = team[poss], def = team[1 - poss];
        double focusX = flight != null ? flight.x1 : ballX, focusY = flight != null ? flight.y1 : ballY;
        moveAttack(att, focusX, focusY, dt, dead);
        moveDefence(def, focusX, focusY, dt, dead);
    }

    private void moveAttack(Team t, double gx, double gy, double dt, boolean dead) {
        int s = t.side;
        double bx = fx(s, gx), by = fy(s, gy);
        Phase ph = attackPhase(t, bx);
        double blend = ph == Phase.COUNTER ? 1 : Math.clamp((bx - 28) / 20, 0, 1);
        double line = offsideLine(s);
        for (Agent a : t.on) {
            if (a == owner && flight == null && !dead) { carry(a, t, dt); continue; }
            if (flight != null && !dead && a == flight.to && !flight.intercepted) { go(a, flight.x1, flight.y1, 1, dt); continue; }
            if (flight != null && !dead && flight.chase && a == flight.to) { go(a, flight.x1, flight.y1, 1, dt); continue; }
            RoleProfile role = t.plan.role(a.slot);
            double x, y, effort = .5;
            if (ph == Phase.COUNTER) {
                x = t.plan.targetX(a.slot, Phase.COUNTER, bx);
                y = t.plan.targetY(a.slot, Phase.COUNTER, bx, by);
                effort = (fx(s, a.x) > bx - 8 ? .88 : .7) - .25 * a.lapse(Execution::transition);
            } else {
                x = lerp(t.plan.targetX(a.slot, Phase.BUILD_UP, bx), t.plan.targetX(a.slot, Phase.ATTACK, bx), blend);
                y = lerp(t.plan.targetY(a.slot, Phase.BUILD_UP, bx, by), t.plan.targetY(a.slot, Phase.ATTACK, bx, by), blend);
            }
            if (a.slot != 0) {
                if (now > a.nextWander) {
                    double loose = (1 - role.discipline()) * 7 + 1.2 + (a.execution == null ? 3 * (1 - t.familiarity) : 3 * (1 - .8) + 9 * a.lapse(ph == Phase.BUILD_UP || bx < 45 ? Execution::buildUp : Execution::attack));
                    a.wanderX = gauss(loose * .7);
                    a.wanderY = gauss(loose);
                    a.nextWander = now + 4 + rnd() * 4;
                }
                x += a.wanderX;
                y += a.wanderY;
                // Playmakers come to the ball; everyone else keeps the shape.
                double dx = bx - x, dy = by - y, d = dist(dx, dy);
                if (role.magnet() > 0 && d > 12 && d < 40) { x += dx / d * 5 * role.magnet(); y += dy / d * 5 * role.magnet(); }
                // Look for a pocket away from the closest opponent.
                Agent near = nearest(1 - s, fxInv(s, x), fyInv(s, y));
                double ox = x - fx(s, near.x), oy = y - fy(s, near.y), od = dist(ox, oy);
                if (od < 5) {
                    double shift = (5 - od) * (.60 + .10 * Math.clamp(a.z(OFF_THE_BALL), -2, 2));
                    x += ox / (od + .1) * shift * .6;
                    y += oy / (od + .1) * shift;
                }
                if (!dead && bx > 18 && a.runUntil <= now && supporting(t, a, gx, gy)) {
                    if (now > a.nextSupport) { findPocket(t, a, gx, gy, fxInv(s, x), fyInv(s, y)); a.nextSupport = now + 1.1 + rnd() * .6; }
                    double w = .55 + .25 * Math.max(0, role.magnet()) + .06 * Math.clamp(a.z(TEAMWORK), -2, 2);
                    x = lerp(x, fx(s, a.supportX), w);
                    y = lerp(y, fy(s, a.supportY), w);
                    effort = .62;
                }
                runs(a, t, role, bx, line);
                if (a.runUntil > now) { x = a.runX; y = a.runY; effort = 1; }
                // Hold the offside line until the ball is played.
                double slack = .6 - .35 * Math.clamp(a.z(ANTICIPATION), -1.5, 1.5) + a.wanderX * .12;
                boolean released = flight != null;
                if (!released) x = Math.min(x, Math.max(line - .45 + slack, bx));
            }
            go(a, fxInv(s, Math.clamp(x, 1, 103)), fyInv(s, Math.clamp(y, 1, 67)), effort, dt);
        }
    }

    private static double fxInv(int s, double x) { return fx(s, x); }
    private static double fyInv(int s, double y) { return fy(s, y); }
    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }

    /** Whether a player is one of the three closest to the ball and so responsible for giving a short option. */
    private boolean supporting(Team t, Agent a, double gx, double gy) {
        double d = dist(a.x - gx, a.y - gy);
        if (d > 27) return false;
        int closer = 0;
        for (Agent m : t.on) if (m != a && m != owner && !m.keeper() && !(flight != null && m == flight.to) && dist(m.x - gx, m.y - gy) < d) closer++;
        return closer < 3;
    }

    private final Agent[] close = new Agent[11];

    /** Finds a spot 9-14 m from the ball with an open lane, not far from where the shape wants the player. */
    private void findPocket(Team t, Agent a, double gx, double gy, double shapeX, double shapeY) {
        double best = -1e9;
        double base = Math.atan2(a.y - gy, a.x - gx);
        // Opponents further away than this cannot affect any candidate spot.
        int near = 0;
        for (Agent o : team[1 - t.side].on) { double ex = o.x - gx, ey = o.y - gy; if (ex * ex + ey * ey < 480) close[near++] = o; }
        for (int i = -3; i <= 3; i++) for (int k = 0; k < 2; k++) {
            double ang = base + i * .38, len = 9 + 5 * k;
            double px = Math.clamp(gx + Math.cos(ang) * len, 2, 103), py = Math.clamp(gy + Math.sin(ang) * len, 2, 66);
            double lane = 9, space = 9;
            for (int q = 0; q < near; q++) {
                Agent o = close[q];
                double f = Math.clamp(((o.x - gx) * (px - gx) + (o.y - gy) * (py - gy)) / (len * len), 0, 1);
                lane = Math.min(lane, dist(gx + (px - gx) * f - o.x, gy + (py - gy) * f - o.y) + (f < .2 ? 1.5 : 0));
                space = Math.min(space, dist(px - o.x, py - o.y));
            }
            double crowd = 0;
            for (Agent m : t.on) if (m != a && m != owner) crowd += Math.max(0, 8 - dist(m.x - px, m.y - py));
            double score = 1.3 * Math.min(lane, 5) + Math.min(space, 7) - .16 * dist(px - shapeX, py - shapeY) - .45 * crowd - .05 * dist(px - a.x, py - a.y)
                    + .05 * (fx(t.side, px) - fx(t.side, gx));
            if (score > best) { best = score; a.supportX = px; a.supportY = py; }
        }
    }

    /** Forward runs beyond the defence, timed to the ball carrier being able to pass. */
    private void runs(Agent a, Team t, RoleProfile role, double bx, double line) {
        if (now < a.nextRunCheck || a.runUntil > now) return;
        a.nextRunCheck = now + 1.5 + rnd() * 1.5;
        double ax = fx(a.side, a.x);
        boolean early = breaking(t) && t.plan.drive > 1;
        if (ax < bx - 12 || bx < (early ? 12 : 25) || line - ax > (early ? 36 : 28)) return;
        double p = role.runs() * (.30 + .06 * Math.clamp(a.z(OFF_THE_BALL), -2, 2)) * (.65 + .35 * a.energy) * (t.plan.ti.passIntoSpace() ? 1.35 : 1) * (early ? 1.5 : 1);
        if (hit(p)) {
            a.runUntil = now + 2.2 + rnd();
            a.runX = Math.min(101, Math.max(ax, line) + 10);
            double ay = fy(a.side, a.y);
            a.runY = Math.clamp(ay + (34 - ay) * .3 + gauss(4), 6, 62);
        }
    }

    private final Agent[] pressers = new Agent[5];

    private void moveDefence(Team t, double gx, double gy, double dt, boolean dead) {
        int s = t.side;
        TeamPlan plan = t.plan;
        double bx = fx(s, gx), by = fy(s, gy);
        boolean counterPress = now - t.lostBallAt < plan.counterPressSeconds;
        boolean high = bx > 62 && (plan.ti.block() == Block.HIGH || counterPress);
        Phase ph = high ? Phase.HIGH_PRESS : Phase.DEFEND;
        int n = 0;
        if (!dead) {
            boolean engage = bx < plan.engageX || counterPress || bx < 36;
            if (engage) {
                boolean trigger = plan.ti.triggerPress() && (by < 11 || by > 57 || flight != null && flight.pressure > .4);
                // Teams hunt in twos and threes high up; closer to their own goal a second man leaving the block opens a hole.
                n = 1;
                // The touchline is an extra defender: an ordinary press doubles up there, an intense one everywhere.
                boolean wide = by < 18 || by > 50;
                if (bx > 48) n += (plan.ti.pressing() >= 4 || plan.ti.pressing() == 3 && wide ? 1 : 0) + (trigger ? 1 : 0) + (counterPress && plan.counterPressSeconds > 3 ? 1 : 0);
                if (bx < 25) n = Math.max(n, 2);
                n = Math.min(n, 3);
            }
            choosePressers(t, gx, gy, n);
        }
        // With no pressure on the ball a pass in behind is coming, so the back line gives ground.
        boolean exposed = !dead && owner != null && flight == null && plan.defensiveLine(bx) > 30 && pressureOn(owner) < .2;
        for (Agent a : t.on) {
            if (flight != null && !dead && a == flight.to) { go(a, flight.x1, flight.y1, 1, dt); continue; }
            RoleProfile role = plan.role(a.slot);
            double x = plan.targetX(a.slot, ph, bx), y = plan.targetY(a.slot, ph, bx, by), effort = .52;
            if (a.slot == 0) { keeperPosition(a, s, x, bx, by, dt); continue; }
            int idx = -1;
            for (int i = 0; i < n; i++) if (pressers[i] == a) idx = i;
            if (idx == 0) {
                double lead = .35;
                double cx = owner != null && flight == null ? gx + owner.vx * lead : gx, cy = owner != null && flight == null ? gy + owner.vy * lead : gy;
                double go = Math.clamp(plan.pressIntensity + .07 * role.press() + .04 * a.z(WORK_RATE) + (bx < 38 ? .35 : 0) + (counterPress ? .15 : 0) - .35 * a.lapse(Execution::pressing), .4, 1);
                double ox = fxInv(s, 0) - cx, oy = 34 - cy, od = Math.max(1, dist(ox, oy));
                double stand = 1.5 - .1 * a.z(AGGRESSION);
                go(a, cx + ox / od * stand, cy + oy / od * stand, go, dt, true);
                continue;
            }
            if (idx > 0) {
                // Supporting pressers block the nearest outlets rather than all chasing the ball.
                Agent out = outlet(1 - s, gx, gy, idx);
                if (out != null) {
                    go(a, lerp(gx, out.x, .72), lerp(gy, out.y, .72), Math.min(1, plan.pressIntensity + .05), dt, true);
                    continue;
                }
            }
            if (exposed && plan.slot(a.slot).x() < 32) x -= 5;
            x += a.wanderX * (.25 + .9 * a.lapse(Execution::defence));
            y += a.wanderY * .9 * a.lapse(Execution::defence);
            effort -= .22 * a.lapse(counterPress ? Execution::transition : Execution::defence);
            // A trap closes one side of the pitch and leaves the other open.
            if (plan.ti.trap() == Trap.OUTSIDE) y += (34 - y) * .14;
            if (plan.ti.trap() == Trap.INSIDE) y += Math.signum(y - 34) * 2.5;
            Agent mark = markFor(a, 1 - s, fxInv(s, x), fyInv(s, y), plan.ti.marking() == Marking.MAN ? 17 : 11);
            if (mark != null) {
                double mx = fx(s, mark.x), my = fy(s, mark.y);
                double pull = plan.markingPull + .05 * a.z(MARKING);
                if (plan.slot(a.slot).instructions().contains(PlayerInstruction.MARK_TIGHTER)) pull += .2;
                boolean running = mark.runUntil > now;
                double gdx = -mx, gdy = 34 - my, gd = dist(gdx, gdy);
                double away = dist(mx - bx, my - by);
                double gap = 2.3 + Math.max(0, away - 7) * .17 + (plan.ti.marking() == Marking.MAN ? -.6 : 0);
                if (mx < 25) gap = Math.min(gap, 1.3);
                gap = Math.clamp(gap, 1, 7.5);
                double px = mx + gdx / gd * gap, py = my + gdy / gd * gap;
                if (mx < x + 6 || plan.ti.marking() == Marking.MAN) {
                    double danger = bx < 35 ? .28 : 0;
                    double q = Math.clamp(pull + danger + (running ? .25 : 0), 0, .95);
                    x = lerp(x, px, q * (running ? 1 : .75));
                    y = lerp(y, py, q);
                }
                if (running) effort = .88 + .05 * Math.clamp(a.z(ANTICIPATION), -2, 2);
            }
            boolean wrongSide = fx(s, a.x) > x + 4;
            if (wrongSide) effort = Math.max(effort, (now - t.lostBallAt < 7 ? .92 : .66) + .05 * a.z(WORK_RATE) + (plan.ti.onLoss() == OnLoss.REGROUP ? .12 : 0));
            go(a, fxInv(s, Math.clamp(x, 1, 100)), fyInv(s, Math.clamp(y, 1, 67)), effort, dt);
        }
    }

    private void keeperPosition(Agent k, int s, double x, double bx, double by, double dt) {
        double d = dist(bx, by - 34);
        double out = Math.clamp(Math.min(x, d * .45), .8, 24);
        double ty = 34 + (by - 34) / Math.max(d, 1) * out;
        go(k, fxInv(s, out), fyInv(s, ty), d < 35 ? .7 : .4, dt);
    }

    private void choosePressers(Team t, double gx, double gy, int n) {
        for (int i = 0; i < n; i++) {
            Agent best = null;
            double bt = Double.MAX_VALUE;
            for (Agent a : t.on) {
                if (a.slot == 0 || a.beatenUntil > now) continue;
                boolean used = false;
                for (int j = 0; j < i; j++) used |= pressers[j] == a;
                if (used) continue;
                double v = a.timeTo(gx, gy) - .3 * t.plan.role(a.slot).press() + 1.2 * a.lapse(Execution::pressing);
                // Prefer someone who is already goal-side of the ball.
                if (fx(t.side, a.x) > fx(t.side, gx) + 1) v += .5;
                if (v < bt) { bt = v; best = a; }
            }
            pressers[i] = best;
        }
    }

    private Agent outlet(int side, double gx, double gy, int rank) {
        Agent a1 = null, a2 = null, a3 = null;
        double d1 = 1e9, d2 = 1e9, d3 = 1e9;
        for (Agent a : team[side].on) {
            if (a == owner || a.slot == 0) continue;
            double d = dist(a.x - gx, a.y - gy);
            if (d < d1) { d3 = d2; a3 = a2; d2 = d1; a2 = a1; d1 = d; a1 = a; } else if (d < d2) { d3 = d2; a3 = a2; d2 = d; a2 = a; } else if (d < d3) { d3 = d; a3 = a; }
        }
        Agent r = rank == 1 ? a1 : rank == 2 ? a2 : a3;
        return r != null && dist(r.x - gx, r.y - gy) < 24 ? r : null;
    }

    private Agent markFor(Agent me, int side, double x, double y, double radius) {
        Agent best = null;
        double bd = radius;
        for (Agent a : team[side].on) {
            if (a.slot == 0) continue;
            double d = dist(a.x - x, a.y - y) - (a.runUntil > now ? 2.5 : 0);
            if (d < bd) { bd = d; best = a; }
        }
        return best;
    }

    private Agent nearest(int side, double x, double y) {
        Agent best = null;
        double bd = 1e9;
        for (Agent a : team[side].on) {
            double dx = a.x - x, dy = a.y - y, d = dx * dx + dy * dy;
            if (d < bd) { bd = d; best = a; }
        }
        return best;
    }

    /** Moves towards a point. Effort is the share of top speed used when far away. */
    private void go(Agent a, double tx, double ty, double effort, double dt) { go(a, tx, ty, effort, dt, false); }

    /** @param chase closing down an opponent, which is done at the chosen effort instead of easing into place */
    private void go(Agent a, double tx, double ty, double effort, double dt, boolean chase) {
        double dx = tx - a.x, dy = ty - a.y, d = dist(dx, dy);
        // Small corrections are walked and nobody chases the last metre of a position: this is what keeps distances human.
        double share = effort >= .8 ? effort : chase ? Math.min(effort, .25 + d * .09) : d < 1.6 ? 0 : Math.min(effort, .06 + d * .028);
        if (a.beatenUntil > now) share *= .35;
        double v = a.topSpeed * share * (share > .6 && a.vx * dx + a.vy * dy < 4 ? a.quickness : 1);
        if (env != null) v *= 1 - env.slip(a.z(BALANCE));
        double stepLen = Math.min(d, v * dt);
        if (d > .25) {
            a.vx = dx / d * stepLen / dt;
            a.vy = dy / d * stepLen / dt;
            a.x += dx / d * stepLen;
            a.y += dy / d * stepLen;
        } else { stepLen = 0; a.vx = a.vy = 0; }
        double used = stepLen / dt / a.topSpeed;
        a.distance += stepLen;
        if (used > .78) a.sprint += stepLen;
        a.energy = Math.max(.2, a.energy - energyCost(used, a.z(STAMINA), env == null && ctx.weather() == MatchContext.Weather.HEAT) * (env == null ? 1 : env.effort(a.z(NATURAL_FITNESS), a.side == 0 && !ctx.neutralVenue())) * dt);
        if ((step & 7) == 0) sample(a, 1);
    }

    private void sample(Agent a, int weight) {
        double x = Math.clamp(fx(a.side, a.x), 0, 104.9), y = Math.clamp(fy(a.side, a.y), 0, 67.9);
        a.sumX += x;
        a.sumY += y;
        a.samples++;
        a.heat[(int) (y / W * PlayerTrack.ROWS) * PlayerTrack.COLS + (int) (x / L * PlayerTrack.COLS)] += weight;
    }

    private void carry(Agent a, Team t, double dt) {
        if (!carrying) { go(a, a.x, a.y, .1, dt); return; }
        double pace = breaking(t) ? .75 : .55 + .1 * t.plan.tempo;
        go(a, carryX, carryY, pace, dt);
        a.x = Math.clamp(a.x, .5, L - .5);
        a.y = Math.clamp(a.y, .5, W - .5);
    }

    // ------------------------------------------------------------------ duels on the ground

    private boolean challenge() {
        Agent a = owner;
        if (a.keeper() && inOwnBox(a)) return false;
        for (Agent d : team[1 - a.side].on) {
            if (d.beatenUntil > now || d.keeper() && !inOwnBox(d)) continue;
            double dist = dist(d.x - a.x, d.y - a.y);
            if (dist > 2.1) continue;
            Team dt = team[d.side];
            boolean hard = dt.plan.slot(d.slot).instructions().contains(PlayerInstruction.TACKLE_HARDER);
            double hazard = .135 + .010 * dt.plan.ti.pressing() + .03 * d.z(AGGRESSION) + (hard ? .12 : 0) - (d.yellows > 0 ? .08 : 0) - (carrying ? .06 : 0);
            if (!hit(hazard * DT)) continue;
            double zd = .45 * d.z(TACKLING) + .2 * d.z(ANTICIPATION) + .15 * d.z(STRENGTH) + .1 * d.z(DEFENSIVE_AWARENESS) + .1 * d.z(AGILITY);
            double za = .4 * a.z(DRIBBLING) + .15 * a.z(BALANCE) + .15 * a.z(AGILITY) + .15 * a.z(FIRST_TOUCH) + .15 * a.z(STRENGTH);
            if (carrying) za += .1 * a.z(ACCELERATION);
            double nearGoal = fx(a.side, a.x);
            boolean box = nearGoal > 88.5 && Math.abs(a.y - 34) < 20.2;
            double foul = (.17 + .025 * d.z(AGGRESSION) - .03 * zd + (hard ? .07 : 0)) * ctx.strictness() * (box ? .09 : 1) * (d.side == 0 && !ctx.neutralVenue() ? .95 : 1);
            if (officials != null) {
                Boolean stopped = judge(d, a, box, foul / ctx.strictness() / (d.side == 0 && !ctx.neutralVenue() ? .95 : 1));
                if (stopped != null) return stopped;
            } else if (hit(foul)) { foul(d, a, box); return true; }
            if (hit(tackle(zd, za) + (carrying ? .08 : 0))) {
                // Without a dribble the ball is as often lost to a heavy touch as to a clean tackle.
                if (!carrying && hit(.55)) { loose(a.x + gauss(2.5), a.y + gauss(2.5), .7); return true; }
                emit(EventType.TACKLE, Outcome.SUCCESS, d, a, d.x, d.y, carrying ? "dribble" : "");
                if (carrying) emit(EventType.DRIBBLE, Outcome.FAIL, a, d, a.x, a.y, "");
                if (hit(.22)) out(a.x, a.y, 1 - a.side); else if (hit(.72)) take(d, "tackle"); else loose(a.x + gauss(4), a.y + gauss(4), .8);
                return true;
            }
            d.beatenUntil = now + 1.6;
            if (carrying) emit(EventType.DRIBBLE, Outcome.SUCCESS, a, d, a.x, a.y, "");
            else emit(EventType.TACKLE, Outcome.FAIL, d, a, d.x, d.y, "");
            injuryRisk(a, .0011);
            return false;
        }
        return false;
    }

    private static boolean inOwnBox(Agent a) { return fx(a.side, a.x) < 16.5 && Math.abs(a.y - 34) < 20.2; }

    private void foul(Agent d, Agent a, boolean box) {
        double x = a.x, y = a.y;
        emit(EventType.FOUL, Outcome.NONE, d, a, d.x, d.y, box ? "penalty" : "");
        book(d, a, x, y);
        injuryRisk(a, .011);
        if (box) { penalty(a.side); return; }
        freeKick(a.side, x, y);
    }

    /** Decides whether contact is a foul, and what follows. Null means play on as if nothing happened; otherwise whether play stopped. */
    private Boolean judge(Agent d, Agent a, boolean box, double contact) {
        Referee r = officials.referee();
        // An inexperienced referee gives one today and waves the same one away tomorrow, for either side.
        double line = Math.exp(gauss(r.wobble()));
        if (box) {
            boolean real = hit(contact * r.penalties() * line / .9), given = real ? hit(r.sees()) : hit(r.imagines());
            if (!real && !given) return null;
            if (officials.var() && real != given) {
                boolean fixed = hit(Officials.VAR_CORRECTS);
                stoppage += 80;
                emit(EventType.VAR_REVIEW, fixed ? Outcome.SUCCESS : Outcome.FAIL, a, d, a.x, a.y, real ? fixed ? "penalty given" : "no penalty stands" : fixed ? "penalty cancelled" : "penalty stands");
                if (fixed) given = real;
            } else if (officials.var() && given && hit(.35)) {
                stoppage += 45;
                emit(EventType.VAR_REVIEW, Outcome.FAIL, a, d, a.x, a.y, "penalty confirmed");
            }
            if (!given) return null;
            foul(d, a, true);
            return true;
        }
        if (!hit(contact * r.foulDetection() * line)) return null;
        double goalward = fx(a.side, a.x);
        if (goalward > 50 && pressureOn(a) < .75 && hit(r.advantage() * (goalward > 70 ? .5 : .3))) {
            emit(EventType.FOUL, Outcome.NONE, d, a, d.x, d.y, "advantage");
            d.beatenUntil = now + 1.6;
            book(d, a, a.x, a.y);
            return false;
        }
        foul(d, a, false);
        return true;
    }

    private void book(Agent d, Agent a, double x, double y) {
        double strict = officials == null ? ctx.strictness() : 1 / officials.referee().cardThreshold();
        double goalward = fx(a.side, x);
        boolean lastMan = goalward > 60 && goalSide(1 - a.side, x) <= 1 && Math.abs(y - 34) < 18;
        double card = (.115 + .02 * d.z(AGGRESSION) + (carrying ? .05 : 0) + (goalward > 65 ? .05 : 0)) * strict * (d.yellows > 0 ? .45 : 1);
        if (lastMan && hit(.16) || hit(.0025 * strict)) sendOff(d, "straight");
        else if (hit(card)) {
            d.yellows++;
            emit(EventType.YELLOW_CARD, Outcome.NONE, d, a, d.x, d.y, "");
            if (d.yellows == 2) sendOff(d, "second yellow");
        }
    }

    private int goalSide(int defSide, double x) {
        int n = 0;
        for (Agent o : team[defSide].on) if (o.slot != 0 && fx(defSide, o.x) < fx(defSide, x)) n++;
        return n;
    }

    private void sendOff(Agent a, String why) {
        if (team[a.side].on.size() <= MIN_PLAYERS) return; // the laws would abandon the match; the referee manages it instead
        emit(EventType.RED_CARD, Outcome.NONE, a, null, a.x, a.y, why);
        a.sentOff = true;
        Team t = team[a.side];
        t.on.remove(a);
        if (a.slot == 0) emergencyKeeper(t);
    }

    private void emergencyKeeper(Team t) {
        Agent sacrifice = t.on.stream().max(Comparator.comparingDouble(x -> t.plan.slot(x.slot).x())).orElseThrow();
        MatchPlayer gk = t.bench.stream().filter(p -> p.position() == Position.GK).findFirst().orElse(null);
        if (gk != null && t.subs < MAX_SUBS) substitute(t, sacrifice.p.id(), gk.id(), false);
        Agent k = gk != null && t.find(gk.id()) != null ? t.find(gk.id()) : sacrifice;
        k.slot = 0;
        k.suitability = k.p.position().familiarityWith(Position.GK);
        refreshAll();
    }

    private void injuryRisk(Agent a, double base) {
        double p = base * (1.6 - .008 * a.p.attributes().get(NATURAL_FITNESS)) * (1 + 2.2 * Math.max(0, .75 - a.energy));
        if (a.injured || a.offPitch || a.sentOff || !hit(p)) return;
        a.injured = true; // without a replacement the player carries on at reduced capacity
        emit(EventType.INJURY, Outcome.NONE, a, null, a.x, a.y, "");
        stoppage += 60;
        Team t = team[a.side];
        if (t.subs < MAX_SUBS && !t.bench.isEmpty()) {
            MatchPlayer in = bestFor(t, a.slot);
            substitute(t, a.p.id(), in.id(), false);
        }
    }

    // ------------------------------------------------------------------ choosing what to do

    private static final double KEEP = .0105;

    private void decide() {
        Agent a = owner;
        Team t = team[a.side];
        int s = a.side;
        TeamInstructions ti = t.plan.ti;
        RoleProfile role = t.plan.role(a.slot);
        double ax = fx(s, a.x), ay = fy(s, a.y), pr = pressureOn(a);
        boolean counter = breaking(t);
        double line = offsideLine(s);
        double judgement = .6 * a.z(DECISIONS) + .4 * a.z(VISION);
        double temp = .0030 * (1.25 - .18 * Math.clamp(judgement, -2, 2)) * (1 + .5 * pr * (1 - .25 * Math.clamp(a.z(COMPOSURE), -2, 2)));
        double noise = .0028 * (1.2 - .22 * Math.clamp(judgement, -2, 2));
        // Players who do not know the patterns see the right option later and less often.
        double unsure = 1 + 1.1 * a.lapse(ax < 45 ? Execution::buildUp : Execution::attack);
        temp *= unsure;
        noise *= unsure;
        double lossWeight = 1 - .3 * role.risk();

        double best = -1e9;
        int bestType = 0; // 0 hold, 1 pass, 2 carry, 3 shoot, 4 clear
        Agent bestTo = null;
        Kind bestKind = null;
        double bestX = a.x, bestY = a.y;

        // Passes
        for (Agent m : t.on) {
            if (m == a) continue;
            double mx = fx(s, m.x), my = fy(s, m.y), d = dist(m.x - a.x, m.y - a.y);
            if (d < 4 || d > 62) continue;
            if (m.keeper() && ax > 48) continue;
            boolean seemsOffside = mx > line + .25 + gauss(.8) && mx > 52.5 && !forcedShort;
            if (seemsOffside) continue;
            for (Kind k : Kind.values()) {
                if (forcedShort && (k != Kind.GROUND || d > 24)) continue;
                double tx = m.x, ty = m.y;
                switch (k) {
                    case GROUND -> { if (d > 38) continue; double T = d / 15; tx += m.vx * T * .8; ty += m.vy * T * .8; if (!m.keeper() && fx(s, tx) > line + 1 && line < 97) continue; /* that is a through ball */ }
                    case LOFTED -> { if (d < 20) continue; double T = d / 17; tx += m.vx * T * .6; ty += m.vy * T * .6; }
                    case THROUGH -> {
                        if (mx < line - 9 || mx < 45 || d > 42 || line > 97 || m.keeper()) continue;
                        double lead = Math.min(m.runUntil > now ? 13 : 8, 100 - mx);
                        if (lead < 3) continue;
                        tx = fxInv(s, mx + lead);
                        ty = fyInv(s, Math.clamp(my + (34 - my) * .18, 3, 65));
                    }
                    case CROSS -> {
                        if (ax < 74 || Math.abs(ay - 34) < 13 || mx < 90 || Math.abs(my - 34) > 13) continue;
                        tx = fxInv(s, Math.min(100, mx + 1.5));
                    }
                }
                tx = Math.clamp(tx, 1.5, L - 1.5);
                ty = Math.clamp(ty, 1.5, W - 1.5);
                double p = passChance(a, m, tx, ty, k, pr);
                double near = pressureAt(s, tx, ty);
                double v = valueAt(s, tx, ty, near);
                double gain = fx(s, tx) - ax;
                double u = p * (v + KEEP) - (1 - p) * lossCost(s, tx, ty) * lossWeight;
                u += (t.plan.directness < 0 ? .000012 : .000032) * gain * t.plan.directness;
                if (t.plan.directness < 0) u -= Math.max(0, d - 20) * .00006;
                if (counter) u += .00006 * t.plan.drive * gain;
                u += .0016 * t.plan.role(m.slot).magnet();
                double tyo = fy(s, ty);
                u += switch (ti.focus()) {
                    case CENTRE -> Math.abs(tyo - 34) < 13 ? .0016 : -.0006;
                    case LEFT -> tyo < 23 ? .0019 : -.0006;
                    case RIGHT -> tyo > 45 ? .0019 : -.0006;
                    default -> 0;
                };
                if (k == Kind.THROUGH) u += -.0064 + .003 * role.risk() + (ti.passIntoSpace() ? .0018 : 0);
                if (k == Kind.CROSS) u += .023 + .005 * role.cross() + (ti.earlyCrosses() ? .007 : 0) - (ti.workBallIntoBox() ? .008 : 0);
                if (k == Kind.LOFTED) {
                    u += .0035 * t.plan.role(m.slot).target() - .0012;
                    if (ti.playOutFromBack() && ax < 35) u -= .006;
                    if (t.plan.directness > .5 && gain > 20) u += .0022;
                }
                if (a.keeper()) u += distribution(ti, t.plan.slot(m.slot), k, d);
                u += gauss(noise) - temp * Math.log(-Math.log(rnd() + 1e-12)) * .55;
                if (u > best) { best = u; bestType = 1; bestTo = m; bestKind = k; bestX = tx; bestY = ty; }
            }
        }

        // Carrying the ball into space
        if (!forcedShort && !a.keeper()) {
            for (int i = -2; i <= 2; i++) {
                double ang = i * .62 + (ax > 80 ? Math.atan2(34 - ay, 108 - ax) : 0);
                double len = 7 + (counter ? 3 : 0);
                double tx = ax + Math.cos(ang) * len, ty = ay + Math.sin(ang) * len;
                if (tx > 103 || ty < 1.5 || ty > 66.5) continue;
                double gx = fxInv(s, tx), gy = fyInv(s, ty);
                double clear = pressureAt(s, gx, gy), mid = pressureAt(s, (gx + a.x) / 2, (gy + a.y) / 2);
                double trouble = Math.min(1, .55 * clear + .6 * mid + .15 * pr);
                double p = sigmoid(2.9 - 4.3 * trouble + .55 * (.6 * a.z(DRIBBLING) + .2 * a.z(AGILITY) + .2 * a.z(ACCELERATION)));
                double u = p * (valueAt(s, gx, gy, clear * .8) + KEEP) - (1 - p) * lossCost(s, gx, gy) * lossWeight;
                u += .0018 * role.dribble() - .0070 + (counter ? .0012 * t.plan.drive : 0) + (clear + mid < .05 && ax < 62 && i == 0 ? .0050 : 0);
                // Running at an opponent is a specialist's choice; most players look for a pass first.
                u -= .0240 * trouble * Math.exp(-.35 * a.z(DRIBBLING) - .5 * role.dribble());
                u += gauss(noise) - temp * Math.log(-Math.log(rnd() + 1e-12)) * .55;
                if (u > best) { best = u; bestType = 2; bestX = gx; bestY = gy; }
            }
        }

        // Shooting
        double dGoal = goalDistance(ax, ay);
        if (dGoal < 34 && !forcedShort) {
            double xg = shotXg(a, false, pr);
            double skill = dGoal > 19 ? a.z(LONG_SHOTS) : a.z(FINISHING);
            double u = xg * (1.02 + .06 * skill) + .019 + .0050 * role.shoot() - (dGoal > 18 ? ti.workBallIntoBox() ? .013 : 0 : 0) - Math.max(0, dGoal - 24) * .0018;
            u += gauss(noise) - temp * Math.log(-Math.log(rnd() + 1e-12)) * .55;
            if (u > best) { best = u; bestType = 3; }
        }

        // Clearing the danger
        if (ax < 32 && pr > .35) {
            double u = .002 - (ti.playOutFromBack() ? .008 : 0) + (ti.playOutFromBack() ? 0 : .002) + .004 * (pr - .35) - .001 * role.risk() + gauss(noise);
            if (u > best) { best = u; bestType = 4; }
        }

        forcedShort = false;
        switch (bestType) {
            case 1 -> pass(a, bestTo, bestX, bestY, bestKind, pr);
            case 2 -> { carrying = true; carryX = bestX; carryY = bestY; decideIn = .8 + rnd() * .8; }
            case 3 -> shoot(a, false, pr);
            case 4 -> clearance(a, pr);
            default -> { carrying = false; decideIn = .5; }
        }
    }

    private double distribution(TeamInstructions ti, TacticSlot to, Kind k, double d) {
        double u = switch (ti.distribution()) {
            case MIXED -> 0;
            case CENTRE_BACKS -> to.role().line == Role.Line.CENTRE_DEF ? .007 : 0;
            case FULL_BACKS -> to.role().line == Role.Line.WIDE_DEF ? .007 : 0;
            case TARGET_FORWARD -> to.role().line == Role.Line.STRIKER && k == Kind.LOFTED ? .016 : -.002;
        };
        if (ti.playOutFromBack() && d < 32) u += .003;
        return u + (k == Kind.LOFTED ? .0045 : 0);
    }

    // ------------------------------------------------------------------ passing

    private double passSkill(Agent a, Kind k) {
        if (a.keeper()) return .8 * a.z(DISTRIBUTION) + .2 * a.z(COMPOSURE) + .1;
        return switch (k) {
            case CROSS -> .65 * a.z(CROSSING) + .35 * a.z(TECHNIQUE);
            case THROUGH -> .45 * a.z(PASSING) + .4 * a.z(VISION) + .15 * a.z(TECHNIQUE);
            default -> .55 * a.z(PASSING) + .15 * a.z(VISION) + .2 * a.z(TECHNIQUE) + .1 * a.z(DECISIONS);
        };
    }

    private double execution(Agent a, double tx, double ty, Kind k, double pressure) {
        double d = dist(tx - a.x, ty - a.y);
        double sp = dist(a.vx, a.vy);
        double awkward = sp < 1 ? 0 : (1 - (a.vx * (tx - a.x) + a.vy * (ty - a.y)) / (sp * Math.max(d, .1))) / 2 * Math.min(1, sp / 6);
        double p = passExecution(passSkill(a, k), d, pressure, awkward, k == Kind.LOFTED || k == Kind.CROSS, k == Kind.CROSS);
        if (env != null) p = Math.max(.02, p - env.passLoss(k == Kind.LOFTED || k == Kind.CROSS, d, a.z(TECHNIQUE)));
        else if (ctx.weather() == MatchContext.Weather.RAIN) p -= .012;
        else if (ctx.weather() == MatchContext.Weather.WIND && k != Kind.GROUND) p -= .04;
        // A ball into space must be weighted as well as aimed, which is hardest with an opponent on top of you.
        if (k == Kind.THROUGH || k == Kind.LOFTED && fx(a.side, tx) > offsideLine(a.side) + 1) p *= throughWeight(passSkill(a, k), pressure);
        return p;
    }

    private static double flightTime(double d, Kind k) {
        return switch (k) { case GROUND -> .1 + d / (12.5 + d * .20); case THROUGH -> .15 + d / (10 + d * .18); case LOFTED -> .7 + d / 21; case CROSS -> .45 + d / 21; };
    }

    private double cutX, cutY, cutT;

    /** Chance that defender o cuts out a ball from a to a point; remembers where. */
    private double cutOut(Agent a, Agent o, double tx, double ty, double T, Kind k, double receiverTime) {
        double dx = tx - a.x, dy = ty - a.y, len2 = dx * dx + dy * dy;
        double f = ((o.x - a.x) * dx + (o.y - a.y) * dy) / Math.max(len2, .01);
        if (f < -.05) return 0;
        boolean air = k == Kind.LOFTED || k == Kind.CROSS;
        double best = 9, bf = 1;
        double react = .58 - .06 * Math.clamp(o.z(ANTICIPATION), -2, 2) + (o.beatenUntil > now ? 1 : 0);
        for (int i = 0; i < 3; i++) {
            double g = i == 2 ? 1 : i == 0 ? f : (f + 1) / 2;
            if (g < .12 || g > 1) continue;
            if (air && g < .85) continue;
            double px = a.x + dx * g, py = a.y + dy * g;
            double reach = o.keeper() && inOwnBox(o) ? 1.9 : 1.0;
            double dist = Math.max(0, dist(px - o.x, py - o.y) - reach);
            double t = react + dist / (o.topSpeed * (.72 + .02 * Math.min(dist, 12)));
            double ball = T * g;
            if (g > .97) ball = Math.max(ball, receiverTime) + (air ? .15 : .05);
            double m = t - ball;
            if (m < best) { best = m; bf = g; }
        }
        cutX = a.x + dx * bf;
        cutY = a.y + dy * bf;
        cutT = Math.max(.2, T * bf);
        double skill = o.keeper() ? o.z(COMMAND_OF_AREA) : .4 * o.z(ANTICIPATION) + .35 * o.z(POSITIONING) + .25 * o.z(CONCENTRATION);
        return best > 1.2 ? 0 : interception(best, skill) * (air && !o.keeper() ? .75 : 1);
    }

    /** Overall chance that a pass finds its man, as a good reader of the game would judge it. */
    private double passChance(Agent a, Agent m, double tx, double ty, Kind k, double pressure) {
        double d = dist(tx - a.x, ty - a.y), T = flightTime(d, k), rt = m.timeTo(tx, ty);
        double p = execution(a, tx, ty, k, pressure);
        for (Agent o : team[1 - a.side].on) {
            if (p < .04) break;
            p *= 1 - cutOut(a, o, tx, ty, T, k, rt);
        }
        if (rt > T + .9) p *= Math.exp(-(rt - T - .9) * 1.1);
        return p * control(.6 * m.z(FIRST_TOUCH) + .4 * m.z(TECHNIQUE), pressureAt(a.side, tx, ty) * .8, k == Kind.LOFTED || k == Kind.CROSS);
    }

    private void pass(Agent a, Agent m, double tx, double ty, Kind k, double pr) {
        recordCarry(a);
        double d = dist(tx - a.x, ty - a.y), T = flightTime(d, k), rt = m.timeTo(tx, ty);
        Flight f = new Flight();
        f.from = a;
        f.to = m;
        f.kind = k;
        f.x0 = a.x;
        f.y0 = a.y;
        f.pressure = pr;
        f.offside = fx(a.side, m.x) > offsideLine(a.side) + .15 && !forcedShort;
        f.x1 = tx;
        f.y1 = ty;
        f.total = f.left = T;
        Agent cutter = null;
        double cx = 0, cy = 0, ct = 0;
        for (Agent o : team[1 - a.side].on) {
            double c = cutOut(a, o, tx, ty, T, k, rt);
            if (c > 0 && hit(c) && (cutter == null || cutT < ct)) { cutter = o; cx = cutX; cy = cutY; ct = cutT; }
        }
        boolean good = hit(execution(a, tx, ty, k, pr));
        if (cutter != null) {
            f.intercepted = true;
            f.to = cutter;
            f.x1 = cx;
            f.y1 = cy;
            f.total = f.left = ct;
        } else if (!good) {
            double miss = 3 + d * .16;
            f.x1 = tx + gauss(miss) + (tx - a.x) / Math.max(d, 1) * miss * .5;
            f.y1 = ty + gauss(miss);
            f.misplaced = true;
        }
        f.reachedX = tx;
        f.reachedY = ty;
        flight = f;
        carrying = false;
    }

    private void passEvent(Flight f, Outcome o, double ex, double ey) {
        EventType type = switch (f.kind) { case CROSS -> EventType.CROSS; case THROUGH -> EventType.THROUGH_BALL; default -> EventType.PASS; };
        String detail = f.kind == Kind.LOFTED ? Math.abs(ey - f.y0) > 32 ? "switch" : "long" : "";
        emit(type, o, f.from.side, f.from.p.id(), f.to == null ? 0 : f.to.p.id(), f.x0, f.y0, ex, ey, 0, f.pressure, detail);
    }

    private void land() {
        Flight f = flight;
        flight = null;
        if (f.chase) { take(f.to, "loose"); return; }
        int s = f.from.side;
        double ex = f.x1, ey = f.y1;
        if (f.intercepted) {
            passEvent(f, Outcome.INTERCEPTED, ex, ey);
            Agent o = f.to;
            if (o.keeper()) { place(o, ex, ey); emit(EventType.RECOVERY, Outcome.SUCCESS, o, f.from, ex, ey, "claim"); take(o, "claim"); return; }
            boolean headed = f.kind == Kind.LOFTED || f.kind == Kind.CROSS;
            place(o, ex, ey);
            if (headed) {
                emit(EventType.AERIAL, Outcome.SUCCESS, o, f.from, ex, ey, "defensive");
                if (fx(o.side, ex) < 20 && hit(f.kind == Kind.CROSS ? .30 : .14)) { emit(EventType.CLEARANCE, Outcome.SUCCESS, o, null, ex, ey, "behind"); ballY = ey; corner(s); return; }
                if (fx(o.side, ex) < 24 && hit(.8) || hit(.3)) { clearHeader(o); return; }
            } else {
                // Reading the lane is an interception; beating the receiver to the ball is a duel won.
                if (dist(ex - f.reachedX, ey - f.reachedY) > 2.5) emit(EventType.INTERCEPTION, Outcome.SUCCESS, o, f.from, ex, ey, "");
                if (hit(.13)) { out(ex, ey, s); return; }
                if (hit(.14)) { loose(ex + gauss(5), ey + gauss(5), .6); return; }
            }
            take(o, "interception");
            return;
        }
        if (ex <= 0 || ex >= L || ey <= 0 || ey >= W) {
            passEvent(f, Outcome.OUT, Math.clamp(ex, 0, L), Math.clamp(ey, 0, W));
            out(ex, ey, 1 - s);
            return;
        }
        Agent m = f.to;
        double gap = dist(m.x - ex, m.y - ey);
        if (f.misplaced && gap > 2 || gap > 3.5) {
            Agent w = quickest(ex, ey);
            passEvent(f, w.side == s ? Outcome.SUCCESS : Outcome.FAIL, ex, ey);
            if (w.side == s && f.offside && w == m) { offside(m); return; }
            loose(ex, ey, 0);
            return;
        }
        if (f.offside) {
            if (officials == null || !hit(officials.missedFlag())) { passEvent(f, Outcome.FAIL, ex, ey); offside(m); return; }
            unflagged = s;
            unflaggedUntil = now + 12;
        }
        place(m, ex, ey);
        boolean air = f.kind == Kind.LOFTED || f.kind == Kind.CROSS;
        double pr = pressureOn(m);
        if (air) {
            Agent d = nearest(1 - s, ex, ey);
            if (d.keeper() && inOwnBox(d) && dist(d.x - ex, d.y - ey) < 3) { passEvent(f, Outcome.INTERCEPTED, ex, ey); emit(EventType.RECOVERY, Outcome.SUCCESS, d, f.from, ex, ey, "claim"); take(d, "claim"); return; }
            if (!d.keeper() && dist(d.x - ex, d.y - ey) < 2.6) {
                double za = aerialSkill(m), zd = aerialSkill(d) + .2 * d.z(POSITIONING);
                if (!hit(aerial(za, zd))) {
                    passEvent(f, Outcome.FAIL, ex, ey);
                    emit(EventType.AERIAL, Outcome.SUCCESS, d, m, ex, ey, "defensive");
                    emit(EventType.AERIAL, Outcome.FAIL, m, d, ex, ey, "");
                    clearHeader(d);
                    return;
                }
                emit(EventType.AERIAL, Outcome.SUCCESS, m, d, ex, ey, "");
                emit(EventType.AERIAL, Outcome.FAIL, d, m, ex, ey, "defensive");
            }
        }
        double ox = fx(s, ex), oy = fy(s, ey);
        boolean inBox = ox > 88.5 && Math.abs(oy - 34) < 20;
        if (f.kind == Kind.CROSS && inBox) {
            passEvent(f, Outcome.SUCCESS, ex, ey);
            receive(m, f, Chance.CROSS);
            boolean header = hit(.62);
            if (goalDistance(ox, oy) < 17 && hit(.86)) { shoot(m, header, pr); return; }
        } else {
            if (!hit(control(.6 * m.z(FIRST_TOUCH) + .4 * m.z(TECHNIQUE), pr, air) - (env == null ? 0 : env.controlLoss(m.z(FIRST_TOUCH))))) {
                passEvent(f, Outcome.FAIL, ex, ey);
                loose(ex + gauss(2.5), ey + gauss(2.5), .3);
                return;
            }
            passEvent(f, Outcome.SUCCESS, ex, ey);
            double fromX = fx(s, f.x0), fromY = fy(s, f.y0);
            boolean cutBack = inBox && fromX > 92 && Math.abs(fromY - 34) > 8 && fromX > ox;
            receive(m, f, f.kind == Kind.THROUGH ? Chance.THROUGH_BALL : cutBack ? Chance.CUT_BACK : Chance.OPEN_PLAY);
        }
        m.runUntil = -1;
    }

    private static double aerialSkill(Agent a) {
        return a.keeper() ? a.z(AERIAL_REACH) + .8 : .4 * a.z(HEADING) + .35 * a.z(JUMPING) + .25 * a.z(STRENGTH);
    }

    private void receive(Agent m, Flight f, Chance c) {
        own(m);
        assister = f.from;
        chance = c;
        chanceUntil = now + 4;
    }

    private void place(Agent a, double x, double y) { a.x = Math.clamp(x, .5, L - .5); a.y = Math.clamp(y, .5, W - .5); }

    private void own(Agent a) {
        owner = a;
        flight = null;
        poss = a.side;
        ballX = a.x;
        ballY = a.y;
        gotX = a.x;
        gotY = a.y;
        carrying = false;
        Team t = team[a.side];
        double pr = pressureOn(a);
        boolean counter = breaking(t);
        double hold = (.35 + 1.75 * (1 - t.plan.tempo)) * (.6 + rnd() * .8) * (1 - .3 * pr) * (counter ? .55 : 1);
        if (a.keeper()) hold = t.plan.ti.distributeQuickly() ? 1.5 : 4 + rnd() * 4;
        if (fx(a.side, a.x) > 86) hold *= .5;
        decideIn = hold;
    }

    /** A change (or continuation) of possession by winning the ball. */
    private void take(Agent a, String how) {
        boolean turnover = a.side != poss;
        if (turnover) { team[a.side].wonBallAt = now; team[a.side].wonBallX = fx(a.side, a.x); team[1 - a.side].lostBallAt = now; assister = null; chance = Chance.OPEN_PLAY; chanceUntil = 0; }
        own(a);
        if (turnover && !how.equals("claim")) emit(EventType.RECOVERY, Outcome.SUCCESS, a, null, a.x, a.y, how);
    }

    private Agent quickest(double x, double y) {
        Agent best = null;
        double bt = 1e9;
        for (Team t : team) for (Agent a : t.on) {
            if (a.keeper() && dist(a.x - x, a.y - y) > 14) continue;
            double v = a.timeTo(x, y) + (a.beatenUntil > now ? 1 : 0) - .05 * a.z(ANTICIPATION);
            if (v < bt) { bt = v; best = a; }
        }
        return best;
    }

    /** Ball running free: the quickest player gets there. */
    private void loose(double x, double y, double delay) {
        if (x <= 0 || x >= L || y <= 0 || y >= W) { out(x, y, 1 - poss); return; }
        Agent w = quickest(x, y);
        Flight f = new Flight();
        f.chase = true;
        f.from = w;
        f.to = w;
        f.kind = Kind.GROUND;
        f.x0 = ballX;
        f.y0 = ballY;
        f.x1 = x;
        f.y1 = y;
        f.total = f.left = Math.max(delay, w.timeTo(x, y)) + .1;
        flight = f;
        carrying = false;
    }

    private void recordCarry(Agent a) {
        if (dist(a.x - gotX, a.y - gotY) > 5) emit(EventType.CARRY, Outcome.SUCCESS, a.side, a.p.id(), 0, gotX, gotY, a.x, a.y, 0, 0, "");
        gotX = a.x;
        gotY = a.y;
    }

    private void clearance(Agent a, double pr) {
        emit(EventType.CLEARANCE, Outcome.SUCCESS, a, null, a.x, a.y, "");
        kickClear(a, 38, 14);
    }

    private void clearHeader(Agent a) {
        emit(EventType.CLEARANCE, Outcome.SUCCESS, a, null, a.x, a.y, "header");
        poss = 1 - a.side; // it is still a contest until someone controls it
        kickClear(a, 17, 9);
    }

    private void kickClear(Agent a, double length, double spread) {
        double x = fx(a.side, a.x) + length * (.6 + rnd() * .6), y = fy(a.side, a.y) + Math.signum(fy(a.side, a.y) - 34 + .01) * 5 + gauss(spread);
        double gx = fxInv(a.side, x), gy = fyInv(a.side, y);
        ballX = a.x;
        ballY = a.y;
        if (y <= 0 || y >= W) { throwIn(1 - a.side, Math.clamp(gx, 1, 104), y <= 0 ^ a.side == 1 ? 0 : W); return; }
        loose(gx, gy, length / 20 + .5);
    }

    /** The side that profited from an offside nobody flagged, while a goal from it could still be reviewed. */
    private int unflagged = -1;
    private double unflaggedUntil;

    private void offside(Agent m) {
        emit(EventType.OFFSIDE, Outcome.NONE, m, null, m.x, m.y, "");
        freeKick(1 - m.side, m.x, m.y);
    }

    // ------------------------------------------------------------------ shooting

    private double shotXg(Agent a, boolean header, double pr) {
        double x = fx(a.side, a.x), y = fy(a.side, a.y);
        Agent k = team[1 - a.side].keeper();
        double kx = fx(a.side, k.x), ky = fy(a.side, k.y);
        double out = Math.clamp((Math.abs(lineOffset(x, y, kx, ky)) - 1.2) / 5, 0, 1);
        Chance c = now < chanceUntil ? chance : Chance.OPEN_PLAY;
        return xg(x, y, header, pr, blockers(a, x, y), out, c);
    }

    /** Distance of a point from the line between the ball and the centre of the goal. */
    private static double lineOffset(double x, double y, double px, double py) {
        double dx = 105 - x, dy = 34 - y, len = Math.max(.5, dist(dx, dy));
        return ((px - x) * dy - (py - y) * dx) / len;
    }

    private double blockers(Agent a, double x, double y) {
        double n = 0, d = goalDistance(x, y);
        for (Agent o : team[1 - a.side].on) {
            if (o.keeper()) continue;
            double ox = fx(a.side, o.x), oy = fy(a.side, o.y);
            double along = dist(ox - x, oy - y);
            if (ox < x + .2 || along > d) continue;
            double off = Math.abs(lineOffset(x, y, ox, oy)), cone = .9 + 2.6 * along / d;
            if (off < cone) n += 1 - .5 * off / cone;
        }
        return n;
    }

    private void shoot(Agent a, boolean header, double pr) {
        recordCarry(a);
        double x = fx(a.side, a.x), y = fy(a.side, a.y);
        double xg = shotXg(a, header, pr);
        double block = 1 - Math.exp(-.24 * blockers(a, x, y) * (header ? .5 : 1));
        Chance c = now < chanceUntil ? chance : Chance.OPEN_PLAY;
        resolveShot(a, xg, block, header, c, pr);
    }

    private void resolveShot(Agent a, double xg, double block, boolean header, Chance c, double pr) {
        Team t = team[a.side], o = team[1 - a.side];
        Agent k = o.keeper();
        double x = fx(a.side, a.x), y = fy(a.side, a.y), d = goalDistance(x, y);
        double skill = header ? .6 * a.z(HEADING) + .2 * a.z(COMPOSURE) + .2 * a.z(STRENGTH)
                : (d > 19 ? .6 * a.z(LONG_SHOTS) : .6 * a.z(FINISHING)) + .2 * a.z(TECHNIQUE) + .2 * a.z(COMPOSURE);
        double gk = d < 13 ? .4 * k.z(REFLEXES) + .4 * k.z(ONE_ON_ONES) + .2 * k.z(GK_POSITIONING) : .4 * k.z(REFLEXES) + .4 * k.z(GK_POSITIONING) + .2 * k.z(HANDLING);
        double goal = goalChance(xg, skill, gk);
        double onTarget = Math.clamp(.47 + .05 * skill - .006 * (d - 12) - (header ? .06 : 0) - .08 * pr, .2, .8);
        double unblocked = Math.max(1 - block, Math.min(1, goal / .85 / onTarget));
        Agent helper = assister != null && assister.side == a.side && assister != a ? assister : null;
        Outcome out;
        if (!hit(unblocked)) out = Outcome.BLOCKED;
        else if (hit(Math.min(1, Math.max(onTarget, goal / unblocked)))) out = hit(Math.min(.98, goal / unblocked / Math.max(onTarget, goal / unblocked))) ? Outcome.GOAL : Outcome.SAVED;
        else out = hit(.03) ? Outcome.WOODWORK : Outcome.OFF_TARGET;
        if (out == Outcome.GOAL && officials != null && officials.var() && unflagged == a.side && now < unflaggedUntil) {
            boolean fixed = hit(Officials.VAR_CORRECTS);
            stoppage += 90;
            emit(EventType.VAR_REVIEW, fixed ? Outcome.SUCCESS : Outcome.FAIL, a, null, a.x, a.y, fixed ? "goal disallowed for offside" : "goal stands");
            unflagged = -1;
            if (fixed) { offside(a); return; }
        }
        String detail = c.name() + (header ? ",HEADER" : "");
        double gy = 34 + (out == Outcome.OFF_TARGET ? Math.signum(gauss(1)) * (4 + rnd() * 5) : gauss(1.8));
        emit(EventType.SHOT, out, a.side, a.p.id(), helper == null ? 0 : helper.p.id(), a.x, a.y, fxInv(a.side, 105), fyInv(a.side, gy), xg, pr, detail);
        ballX = a.x;
        ballY = a.y;
        assister = null;
        chance = Chance.OPEN_PLAY;
        switch (out) {
            case GOAL -> goal(t);
            case SAVED -> {
                emit(EventType.SAVE, Outcome.SUCCESS, k.side, k.p.id(), a.p.id(), k.x, k.y, k.x, k.y, xg, 0, "");
                double hold = sigmoid(.35 + .5 * k.z(HANDLING) - 2 * xg);
                if (hit(hold)) { place(k, fxInv(a.side, 103), k.y); take(k, "claim"); }
                else if (hit(.55)) corner(a.side);
                else rebound(a.side);
            }
            case BLOCKED -> { if (hit(.5)) corner(a.side); else { double lx = x - 1 + gauss(5), ly = y + gauss(6); loose(fxInv(a.side, Math.min(lx, 104)), fyInv(a.side, ly), .5); } }
            case WOODWORK -> { if (hit(.5)) rebound(a.side); else goalKick(1 - a.side); }
            default -> { if (hit(.12)) corner(a.side); else goalKick(1 - a.side); }
        }
    }

    private void rebound(int side) {
        loose(fxInv(side, 105 - 3 - rnd() * 9), fyInv(side, 34 + gauss(7)), .4);
        chance = Chance.REBOUND;
        chanceUntil = now + 2.5;
    }

    private void goal(Team t) {
        t.goals++;
        kickOff(1 - t.side, 55);
    }

    // ------------------------------------------------------------------ restarts

    /** Time passes with the ball dead: players get back into position and catch their breath. */
    private void dead(double seconds, int side, double x, double y) {
        flight = null;
        owner = null;
        carrying = false;
        assister = null;
        chance = Chance.OPEN_PLAY;
        if (poss != side) { team[side].wonBallAt = -99; team[1 - side].lostBallAt = -99; }
        poss = side;
        ballX = Math.clamp(x, .5, L - .5);
        ballY = Math.clamp(y, .5, W - .5);
        team[side].wonBallAt = -99;
        for (Team t : team) for (Agent a : t.on) { a.runUntil = -1; a.beatenUntil = -1; }
        for (double left = seconds; left > 0; left -= 2) {
            tick(Math.min(2, left));
            move(Math.min(2, left), true);
        }
        for (Team t : team) for (Agent a : t.on) a.energy = Math.min(a.p.condition(), a.energy + .0000060 * seconds * (1 + .1 * a.z(NATURAL_FITNESS)));
    }

    private void start(Agent a, double x, double y) {
        place(a, x, y);
        own(a);
        decideIn = .3;
    }

    private Agent taker(int side, double x, double y) {
        Agent best = null;
        double bd = 1e9;
        for (Agent a : team[side].on) {
            if (a.keeper()) continue;
            double d = dist(a.x - x, a.y - y);
            if (d < bd) { bd = d; best = a; }
        }
        return best;
    }

    private void kickOff(int side, double delay) {
        dead(delay, side, 52.5, 34);
        for (Team t : team) for (Agent a : t.on) {
            TacticSlot sl = t.plan.slot(a.slot);
            a.x = fxInv(t.side, a.slot == 0 ? 4 : Math.min(51, 8 + sl.x() * .55));
            a.y = fyInv(t.side, sl.y());
        }
        Agent a = taker(side, 52.5, 34);
        emit(EventType.KICK_OFF, Outcome.NONE, side, a.p.id(), 0, 52.5, 34, 52.5, 34, 0, 0, "");
        start(a, 52.5, 34);
        forcedShort = true;
    }

    /** Ball out of play, restart to a side. Decides between throw-in, corner and goal kick. */
    private void out(double x, double y, int to) {
        if (x <= 0 || x >= L) {
            boolean ownEnd = fx(to, x) <= 0;
            if (ownEnd) { goalKick(to); return; }
            corner(to);
            return;
        }
        throwIn(to, x, y < 34 ? 0 : W);
    }

    private void throwIn(int side, double x, double y) {
        dead(14 + rnd() * 10, side, x, y);
        Agent a = taker(side, x, y);
        emit(EventType.THROW_IN, Outcome.NONE, side, a.p.id(), 0, x, y, x, y, 0, 0, "");
        start(a, x, y);
        forcedShort = true;
    }

    private void goalKick(int side) {
        boolean quick = team[side].plan.ti.distributeQuickly();
        dead(quick ? 15 : 26 + rnd() * 10, side, fxInv(side, 5.5), 34);
        if (team[1 - side].plan.ti.preventShortGk()) blockShortOptions(1 - side);
        Agent k = team[side].keeper();
        emit(EventType.GOAL_KICK, Outcome.NONE, side, k.p.id(), 0, fxInv(side, 5.5), 34, 0, 34, 0, 0, "");
        start(k, fxInv(side, 5.5), 34);
    }

    /** The two or three most advanced players step onto the nearest short options before the goal kick. */
    private void blockShortOptions(int side) {
        Team t = team[side];
        List<Agent> forwards = t.on.stream().filter(a -> !a.keeper()).sorted(Comparator.comparingDouble(a -> -t.plan.slot(a.slot).x())).limit(3).toList();
        List<Agent> outlets = team[1 - side].on.stream().filter(a -> !a.keeper()).sorted(Comparator.comparingDouble(a -> fx(1 - side, a.x))).limit(3).toList();
        for (int i = 0; i < Math.min(forwards.size(), outlets.size()); i++) place(forwards.get(i), outlets.get(i).x + (side == 0 ? -2.2 : 2.2), outlets.get(i).y);
    }

    private void freeKick(int side, double x, double y) {
        double ox = fx(side, x), oy = fy(side, y), d = goalDistance(ox, oy);
        dead(d < 40 ? 45 : 28, side, x, y);
        Agent k = bestSetPiece(side, setPieces(side) == null ? List.of() : setPieces(side).freeKickTakers());
        if (setPieces(side) != null && ox > 68) {
            boolean shootable = d < 29 && Math.abs(oy - 34) < 17;
            double direct = shootable ? Math.clamp(xg(ox, oy, false, 0, 2.6, 0, Chance.DIRECT_FREE_KICK) * (1 + .12 * k.z(SET_PIECES)), .01, .15) : 0;
            Routine r = routine(k, setPieces(side).freeKicks(), shootable, direct);
            if (r != null) {
                place(k, x, y);
                emit(EventType.FREE_KICK, Outcome.NONE, k, null, x, y, r.name());
                if (r.play().shot()) {
                    owner = k;
                    resolveShot(k, Math.clamp(direct * (r.play() == Play.DUMMY ? SetPieceModel.dummy(r.familiarity()) : 1), .01, .18), .27, false, Chance.DIRECT_FREE_KICK, 0);
                } else rehearsed(k, r, .85);
                return;
            }
        }
        if (d < 29 && Math.abs(oy - 34) < 17 && hit(.62)) {
            place(k, x, y);
            emit(EventType.FREE_KICK, Outcome.NONE, k, null, x, y, "direct");
            double xg = xg(ox, oy, false, 0, 2.6, 0, Chance.DIRECT_FREE_KICK) ;
            owner = k;
            resolveShot(k, Math.clamp(xg * (1 + .12 * k.z(SET_PIECES)), .01, .15), .27, false, Chance.DIRECT_FREE_KICK, 0);
            return;
        }
        if (ox > 68) {
            place(k, x, y);
            emit(EventType.FREE_KICK, Outcome.NONE, k, null, x, y, "delivery");
            if (setPieces(1 - side) != null) rehearsed(k, UNPLANNED, .85); else delivery(k, .85);
            return;
        }
        Agent a = taker(side, x, y);
        start(a, x, y);
        emit(EventType.FREE_KICK, Outcome.NONE, a, null, x, y, "");
    }

    private Agent bestSetPiece(int side, List<Long> named) {
        Agent chosen = preferred(side, named);
        if (chosen != null) return chosen;
        return team[side].on.stream().filter(a -> !a.keeper()).max(Comparator.comparingInt(a -> 2 * a.p.attributes().get(SET_PIECES) + a.p.attributes().get(CROSSING))).orElseThrow();
    }

    private void corner(int side) {
        double cy = ballY < 34 ? .5 : W - .5;
        dead(32 + rnd() * 10, side, fxInv(side, 104.5), cy);
        Agent k = bestSetPiece(side, setPieces(side) == null ? List.of() : setPieces(side).takers());
        place(k, fxInv(side, 104.5), cy);
        Routine r = setPieces(side) == null ? null : routine(k, setPieces(side).corners(), false, 0);
        emit(EventType.CORNER, Outcome.NONE, k, null, k.x, k.y, r == null ? "" : r.name());
        if (r != null) { rehearsed(k, r, 1); return; }
        // An unplanned corner against a side with its own way of defending still meets that defence.
        if (setPieces(1 - side) != null) { rehearsed(k, UNPLANNED, 1); return; }
        delivery(k, 1);
    }

    private static final Routine UNPLANNED = new Routine("", Play.CENTRAL, Routine.Swing.MIXED, java.util.Map.of(1, Job.STAY_BACK, 4, Job.STAY_BACK, 5, Job.EDGE), .5);

    /** A set-piece ball into a crowded box. */
    private void delivery(Agent k, double quality) {
        int s = k.side;
        List<Agent> att = new ArrayList<>(team[s].on), def = new ArrayList<>(team[1 - s].on);
        att.removeIf(a -> a == k || a.keeper());
        def.removeIf(Agent::keeper);
        att.sort(Comparator.comparingDouble(a -> -aerialSkill(a)));
        def.sort(Comparator.comparingDouble(a -> -aerialSkill(a)));
        for (int i = 0; i < att.size(); i++) {
            Agent a = att.get(i);
            if (i < 5) place(a, fxInv(s, 95 + rnd() * 6), 34 + gauss(5));
            else if (i < 7) place(a, fxInv(s, 84 + rnd() * 4), 34 + gauss(9));
            else place(a, fxInv(s, 56 + rnd() * 8), 34 + gauss(10));
        }
        for (int i = 0; i < def.size(); i++) {
            Agent a = def.get(i);
            if (i < 8) place(a, fxInv(s, 97 + rnd() * 6), 34 + gauss(5)); else place(a, fxInv(s, 78 + rnd() * 8), 34 + gauss(9));
        }
        Agent gk = team[1 - s].keeper();
        place(gk, fxInv(s, 103.5), 34);
        double del = (.5 * k.z(SET_PIECES) + .5 * k.z(CROSSING)) * quality;
        Agent target = att.get(Math.min(att.size() - 1, (int) (Math.abs(gauss(1)) * 2.2)));
        Agent marker = def.get(Math.min(def.size() - 1, (int) (Math.abs(gauss(1)) * 2.2)));
        double tx = fxInv(s, 96 + rnd() * 5), ty = 34 + gauss(4);
        if (hit(Math.clamp(.13 + .04 * gk.z(COMMAND_OF_AREA) + .03 * gk.z(AERIAL_REACH), .04, .28))) {
            emit(EventType.CROSS, Outcome.INTERCEPTED, k, gk, tx, ty, "set piece");
            emit(EventType.RECOVERY, Outcome.SUCCESS, gk, k, gk.x, gk.y, "claim");
            take(gk, "claim");
            return;
        }
        double p = sigmoid(-.50 + .35 * del + .5 * (aerialSkill(target) - aerialSkill(marker)));
        if (hit(p)) {
            emit(EventType.CROSS, Outcome.SUCCESS, k, target, tx, ty, "set piece");
            place(target, tx, ty);
            emit(EventType.AERIAL, Outcome.SUCCESS, target, marker, tx, ty, "");
            emit(EventType.AERIAL, Outcome.FAIL, marker, target, tx, ty, "defensive");
            poss = s;
            owner = target;
            assister = k;
            double pr = .45 + rnd() * .3;
            boolean header = hit(.8);
            if (hit(.80)) resolveShot(target, xg(fx(s, tx), fy(s, ty), header, pr, 1.2, 0, Chance.SET_PIECE), .22, header, Chance.SET_PIECE, pr);
            else loose(tx + gauss(5), ty + gauss(5), .5);
        } else {
            emit(EventType.CROSS, Outcome.FAIL, k, marker, tx, ty, "set piece");
            place(marker, tx, ty);
            emit(EventType.AERIAL, Outcome.SUCCESS, marker, target, tx, ty, "defensive");
            if (hit(.13)) { emit(EventType.CLEARANCE, Outcome.SUCCESS, marker, null, tx, ty, "header"); ballY = ty; corner(s); }
            else clearHeader(marker);
        }
    }

    // ------------------------------------------------------------------ rehearsed set pieces

    private SetPiecePlan setPieces(int side) { return team[side].sheet.setPieces(); }

    /** How a side defends set pieces when it has not said. */
    private Defence setPieceDefence(int side) { return setPieces(side) == null ? Defence.STANDARD : setPieces(side).defence(); }

    /** Whoever wears the armband now: the first of the named captains still on the pitch. */
    private Agent captain(int side) {
        if (setPieces(side) != null) for (long id : setPieces(side).captains()) { Agent a = team[side].find(id); if (a != null) return a; }
        return null;
    }

    private Agent preferred(int side, List<Long> ids) {
        for (long id : ids) { Agent a = team[side].find(id); if (a != null && !a.keeper()) return a; }
        return null;
    }

    private static double top(List<Agent> l, int n, java.util.function.ToDoubleFunction<Agent> f) {
        return l.stream().mapToDouble(f).boxed().sorted(Comparator.reverseOrder()).limit(n).mapToDouble(v -> v).average().orElse(-3);
    }

    /** The routine for this dead ball, or null if the side has none that fits. */
    private Routine routine(Agent k, List<Routine> all, boolean shootable, double directXg) {
        List<Routine> usable = all.stream().filter(r -> shootable || !r.play().shot()).toList();
        if (usable.isEmpty()) return null;
        List<Agent> att = outfield(k.side, k), def = outfield(1 - k.side, null);
        if (att.isEmpty() || def.isEmpty()) return null;
        Agent gk = team[1 - k.side].keeper();
        return SetPieceModel.choose(usable, new SetPieceModel.Situation(top(att, 4, MatchSimulation::aerialSkill), top(def, 5, MatchSimulation::aerialSkill), deliverySkill(k),
                top(att, 1, MatchSimulation::edgeSkill), command(gk), setPieceDefence(1 - k.side), directXg), rnd());
    }

    private List<Agent> outfield(int side, Agent except) { return new ArrayList<>(team[side].on.stream().filter(a -> !a.keeper() && a != except).toList()); }

    private static double deliverySkill(Agent k) { return .5 * k.z(SET_PIECES) + .5 * k.z(CROSSING); }

    private static double edgeSkill(Agent a) { return .5 * a.z(LONG_SHOTS) + .3 * a.z(TECHNIQUE) + .2 * a.z(FIRST_TOUCH); }

    private static double command(Agent gk) { return .6 * gk.z(COMMAND_OF_AREA) + .4 * gk.z(AERIAL_REACH); }

    /** Puts everyone where the routine and the defence want them. The kicker is already at the ball. */
    private void lineUp(Agent k, Routine r, Defence d, List<Agent> att, List<Agent> def) {
        int s = k.side;
        double near = Math.signum(fy(s, k.y) - 34 + .01);
        for (Agent a : att) {
            switch (r.job(a.slot)) {
                case NEAR_RUN -> place(a, fxInv(s, 98 + rnd() * 2), fyInv(s, 34 + near * 6 + gauss(1.5)));
                case FAR_RUN -> place(a, fxInv(s, 97 + rnd() * 3), fyInv(s, 34 - near * 7 + gauss(1.5)));
                case CENTRAL_RUN -> place(a, fxInv(s, 95 + rnd() * 4), 34 + gauss(2.5));
                case BLOCK -> place(a, fxInv(s, 99 + rnd() * 2), 34 + gauss(3));
                case EDGE -> place(a, fxInv(s, 85 + rnd() * 3), 34 + gauss(6));
                case SHORT_OPTION -> place(a, fxInv(s, Math.min(95, fx(s, k.x) - 8)), fyInv(s, 34 + near * 22));
                case STAY_BACK -> place(a, fxInv(s, 54 + rnd() * 5), 34 + gauss(9));
            }
        }
        // The slowest in the air guard the posts, the quickest wait upfield, everyone else defends the box.
        List<Agent> rest = new ArrayList<>(def);
        rest.sort(Comparator.comparingDouble(a -> -a.z(SPRINT_SPEED) - a.z(ACCELERATION) + aerialSkill(a)));
        for (int i = 0; i < d.outlets() && !rest.isEmpty(); i++) place(rest.removeFirst(), fxInv(s, 60 + rnd() * 5), i == 0 ? 34 + gauss(6) : i == 1 ? 14 : 54);
        rest.sort(Comparator.comparingDouble(MatchSimulation::aerialSkill));
        for (int i = 0; i < d.onPosts() && !rest.isEmpty(); i++) place(rest.removeFirst(), fxInv(s, 104), fyInv(s, 34 + (i == 0 ? near : -near) * 3.3));
        for (Agent a : rest) place(a, fxInv(s, 98 + rnd() * 4), 34 + gauss(5));
        def.retainAll(rest);
        place(team[1 - s].keeper(), fxInv(s, 103.5), 34);
    }

    private void rehearsed(Agent k, Routine r, double quality) {
        int s = k.side;
        Defence d = setPieceDefence(1 - s);
        List<Agent> att = outfield(s, k), def = outfield(1 - s, null);
        lineUp(k, r, d, att, def);
        if (r.play() == Play.SHORT) { shortSetPiece(k, r, att); return; }
        List<Agent> runners = new ArrayList<>(att.stream().filter(a -> r.job(a.slot) == r.mainRun()).toList());
        if (runners.isEmpty()) runners = new ArrayList<>(att);
        if (def.isEmpty()) def = outfield(1 - s, null);
        boolean edge = r.play() == Play.EDGE_OF_BOX;
        java.util.function.ToDoubleFunction<Agent> skill = edge ? MatchSimulation::edgeSkill : MatchSimulation::aerialSkill;
        runners.sort(Comparator.comparingDouble(a -> -skill.applyAsDouble(a)));
        def.sort(Comparator.comparingDouble(a -> -aerialSkill(a)));
        // The first choice gets the ball more often the better the routine is known.
        int pick = 0;
        while (pick < runners.size() - 1 && hit(.55 - .25 * r.familiarity())) pick++;
        Agent target = runners.get(pick);
        int m = switch (d.marking()) {
            case MAN -> pick;                                      // best header takes best header
            case ZONAL -> r.play() == Play.FAR_POST ? 2 : 0;       // the strongest hold the middle and near zones
            case MIXED -> Math.min(1, pick) + (hit(.4) ? 1 : 0);
        };
        Agent marker = def.get(Math.min(def.size() - 1, edge ? def.size() / 2 : m)), gk = team[1 - s].keeper();
        double near = Math.signum(fy(s, k.y) - 34 + .01);
        double ox = switch (r.play()) { case NEAR_POST -> 99.5; case FAR_POST -> 98.5; case EDGE_OF_BOX -> 87; default -> 97.5; } + gauss(1);
        double oy = 34 + switch (r.play()) { case NEAR_POST -> near * 4.5; case FAR_POST -> -near * 5; default -> 0; } + gauss(edge ? 4 : 1.5);
        double tx = fxInv(s, ox), ty = fyInv(s, oy);
        if (hit(SetPieceModel.claim(r.play(), r.swing(), command(gk)))) {
            emit(EventType.CROSS, Outcome.INTERCEPTED, k, gk, tx, ty, "set piece");
            emit(EventType.RECOVERY, Outcome.SUCCESS, gk, k, gk.x, gk.y, "claim");
            take(gk, "claim");
            return;
        }
        int blockers = (int) att.stream().filter(a -> r.job(a.slot) == Job.BLOCK).count();
        double duel = skill.applyAsDouble(target) - (edge ? .5 * marker.z(ANTICIPATION) + .5 * marker.z(ACCELERATION) : aerialSkill(marker));
        if (hit(SetPieceModel.contact(r.play(), r.swing(), d, deliverySkill(k) * quality, duel, r.familiarity(), runners.size(), blockers))) {
            emit(EventType.CROSS, Outcome.SUCCESS, k, target, tx, ty, "set piece");
            place(target, tx, ty);
            if (!edge) {
                emit(EventType.AERIAL, Outcome.SUCCESS, target, marker, tx, ty, "");
                emit(EventType.AERIAL, Outcome.FAIL, marker, target, tx, ty, "defensive");
            }
            poss = s;
            owner = target;
            assister = k;
            double pr = (edge ? .25 : .45) + rnd() * .3;
            boolean header = !edge && hit(.8);
            if (hit(.80)) {
                double q = xg(ox, oy, header, pr, edge ? 2.4 : 1.2, 0, Chance.SET_PIECE) * SetPieceModel.shotFactor(r.play(), r.swing(), d.onPosts());
                resolveShot(target, q, edge ? .32 : .22, header, Chance.SET_PIECE, pr);
            } else loose(tx + gauss(5), ty + gauss(5), .5);
            return;
        }
        emit(EventType.CROSS, Outcome.FAIL, k, marker, tx, ty, "set piece");
        place(marker, tx, ty);
        if (!edge) emit(EventType.AERIAL, Outcome.SUCCESS, marker, target, tx, ty, "defensive");
        if (hit(.13)) { emit(EventType.CLEARANCE, Outcome.SUCCESS, marker, null, tx, ty, "header"); ballY = ty; corner(s); }
        else clearHeader(marker);
    }

    /** Plays it short and lets the normal simulation carry on with the box full. */
    private void shortSetPiece(Agent k, Routine r, List<Agent> att) {
        Agent m = att.stream().filter(a -> r.job(a.slot) == Job.SHORT_OPTION).findFirst().orElseGet(() -> att.stream().min(Comparator.comparingDouble(a -> Math.hypot(a.x - k.x, a.y - k.y))).orElseThrow());
        if (r.job(m.slot) != Job.SHORT_OPTION) place(m, fxInv(k.side, Math.min(95, fx(k.side, k.x) - 8)), fyInv(k.side, fy(k.side, k.y) < 34 ? 12 : 56));
        ballX = k.x;
        ballY = k.y;
        if (hit(.02 + .16 * (1 - r.familiarity()))) {
            Agent d = nearest(1 - k.side, m.x, m.y);
            emit(EventType.PASS, Outcome.INTERCEPTED, k, d, m.x, m.y, "short set piece");
            place(d, m.x, m.y);
            take(d, "interception");
            return;
        }
        emit(EventType.PASS, Outcome.SUCCESS, k, m, m.x, m.y, "short set piece");
        own(m);
        assister = k;
    }

    private double penaltyChance(Agent k, Agent gk, double base, double pressure) {
        if (setPieces(k.side) == null && setPieces(gk.side) == null) return base;
        var habit = setPieces(gk.side) == null ? SetPiecePlan.KeeperHabit.BALANCED : setPieces(gk.side).keeperHabit();
        Agent captain = captain(k.side);
        return SetPieceModel.penalty(base, k.z(PENALTIES), k.z(COMPOSURE), captain == null ? pressure : SetPieceModel.calmed(pressure, captain.p.attributes().get(LEADERSHIP)), habit);
    }

    private void penalty(int side) {
        dead(75, side, fxInv(side, 94), 34);
        stoppage += 30;
        Agent k = team[side].on.stream().filter(a -> !a.keeper()).max(Comparator.comparingInt(a -> 2 * a.p.attributes().get(PENALTIES) + a.p.attributes().get(COMPOSURE))).orElseThrow();
        if (setPieces(side) != null) { Agent named = preferred(side, setPieces(side).penaltyTakers()); if (named != null) k = named; }
        Agent gk = team[1 - side].keeper();
        place(k, fxInv(side, 94), 34);
        place(gk, fxInv(side, 104.8), 34);
        emit(EventType.PENALTY, Outcome.NONE, k, gk, k.x, k.y, "");
        double p = Models.penalty(.6 * k.z(PENALTIES) + .4 * k.z(COMPOSURE), .6 * gk.z(REFLEXES) + .4 * gk.z(ONE_ON_ONES));
        p = penaltyChance(k, gk, p, SetPieceModel.pressure(ctx.importance(), clock / 60, team[side].goals - team[1 - side].goals));
        Outcome o = hit(p) ? Outcome.GOAL : hit(.7) ? Outcome.SAVED : Outcome.OFF_TARGET;
        emit(EventType.SHOT, o, side, k.p.id(), 0, k.x, k.y, fxInv(side, 105), 34 + gauss(2), .77, 0, Chance.PENALTY.name());
        owner = k;
        ballX = k.x;
        switch (o) {
            case GOAL -> goal(team[side]);
            case SAVED -> { emit(EventType.SAVE, Outcome.SUCCESS, gk.side, gk.p.id(), k.p.id(), gk.x, gk.y, gk.x, gk.y, .77, 0, "penalty"); if (hit(.5)) rebound(side); else corner(side); }
            default -> goalKick(1 - side);
        }
    }

    // ------------------------------------------------------------------ periods

    private void endPeriod() {
        if (period % 2 == 1 && stoppageDue()) return;
        if (period % 2 == 0 && stoppageDue()) return;
        switch (period) {
            case 1, 3 -> {
                emit(EventType.HALF_TIME, Outcome.NONE, 0, 0, 0, 52.5, 34, 52.5, 34, 0, 0, "");
                boolean first = period == 1;
                period++;
                clock = first ? 45 * 60 : 105 * 60;
                periodEnd = first ? 90 * 60 : 120 * 60;
                added = false;
                for (Team t : team) for (Agent a : t.on) a.energy = Math.min(a.p.condition(), a.energy + (first ? .035 : .01));
                for (Team t : team) if (t.sheet.autoManaged()) reviewTactics(t, true);
                kickOff(rng.nextInt(2), 0);
            }
            case 2 -> {
                ntHome = team[0].goals;
                ntAway = team[1].goals;
                boolean level = ntHome + ctx.aggregateHome() == ntAway + ctx.aggregateAway();
                if (level && ctx.extraTimeIfLevel()) {
                    extraPlayed = true;
                    period = 3;
                    clock = 90 * 60;
                    periodEnd = 105 * 60;
                    added = false;
                    for (Team t : team) for (Agent a : t.on) a.energy = Math.min(a.p.condition(), a.energy + .02);
                    kickOff(rng.nextInt(2), 0);
                } else finish(level);
            }
            default -> finish(team[0].goals + ctx.aggregateHome() == team[1].goals + ctx.aggregateAway());
        }
    }

    private boolean added;

    /** Adds time for stoppages once per half. */
    private boolean stoppageDue() {
        if (added) return false;
        added = true;
        double extra = (period == 1 ? 60 : period == 2 ? 150 : 30) + stoppage * .8 + rnd() * 60;
        stoppage = 0;
        if (officials != null) {
            extra = Math.min(600, extra * officials.referee().addedTime());
            emit(EventType.ADDED_TIME, Outcome.NONE, 0, 0, 0, 52.5, 34, 52.5, 34, 0, 0, Long.toString(Math.max(1, Math.round(extra / 60))));
        }
        periodEnd += Math.min(600, extra);
        return true;
    }

    private void finish(boolean level) {
        if (level && ctx.penaltiesIfLevel()) shootout();
        emit(EventType.FULL_TIME, Outcome.NONE, 0, 0, 0, 52.5, 34, 52.5, 34, 0, 0, "");
        finished = true;
    }

    private void shootout() {
        int[] score = new int[2];
        List<List<Agent>> order = new ArrayList<>();
        for (Team t : team) order.add(t.on.stream().sorted(Comparator.comparingInt(a -> -a.p.attributes().get(PENALTIES) - a.p.attributes().get(COMPOSURE))).toList());
        int first = rng.nextInt(2);
        for (int round = 0; ; round++) {
            for (int i = 0; i < 2; i++) {
                int s = (first + i) % 2;
                Agent k = order.get(s).get(round % order.get(s).size()), gk = team[1 - s].keeper();
                boolean in = hit(penaltyChance(k, gk, Models.penalty(.6 * k.z(PENALTIES) + .4 * k.z(COMPOSURE), .6 * gk.z(REFLEXES) + .4 * gk.z(ONE_ON_ONES)) - .02, Math.min(1, .5 + .1 * round)));
                if (in) score[s]++;
                emit(EventType.SHOOTOUT_KICK, in ? Outcome.GOAL : Outcome.SAVED, s, k.p.id(), gk.p.id(), fxInv(s, 94), 34, fxInv(s, 105), 34, 0, 0, score[0] + "-" + score[1]);
                if (round < 5) {
                    int leftS = 5 - round - 1, leftO = 5 - round - (i == 0 ? 0 : 1);
                    if (score[s] > score[1 - s] + leftO || score[1 - s] > score[s] + leftS) { soHome = score[0]; soAway = score[1]; return; }
                }
            }
            if (round >= 4 && score[0] != score[1]) { soHome = score[0]; soAway = score[1]; return; }
        }
    }

    // ------------------------------------------------------------------ the bench

    private void minuteDuties(Team t) {
        for (int i = t.on.size() - 1; i >= 0; i--) if (i < t.on.size()) injuryRisk(t.on.get(i), .000095);
        if (!t.sheet.autoManaged()) return;
        int m = (int) (clock / 60);
        if (m >= 55 && m % 5 == 0) reviewTactics(t, false);
        if (m >= 57 && m - t.lastSubMinute >= 9 && t.subs < MAX_SUBS && t.windows < MAX_WINDOWS && !t.bench.isEmpty()) freshLegs(t, m);
    }

    /** Chasing teams take risks and leading teams protect what they have, more so as time runs out. */
    private void reviewTactics(Team t, boolean halfTime) {
        int lead = t.goals - team[1 - t.side].goals;
        double late = Math.clamp((clock / 60 - 45) / 45, 0, 1);
        int shift = lead == 0 ? 0 : lead < 0 ? (late > .8 ? 2 : late > .45 ? 1 : 0) : (late > .8 ? -2 : late > .4 && lead < 3 ? -1 : 0);
        int target = Math.clamp(t.baseMentality + shift, -2, 2);
        if (target != t.plan.ti.mentality()) {
            t.plan = new TeamPlan(t.plan.tactic.with(t.plan.ti.withMentality(target)));
            emit(EventType.TACTICAL_CHANGE, Outcome.NONE, t.side, 0, 0, 52.5, 34, 0, 0, 0, 0, target > t.baseMentality ? "more attacking" : target < t.baseMentality ? "more cautious" : "back to plan");
        }
    }

    private void freshLegs(Team t, int minute) {
        int made = 0;
        List<Agent> tired = t.on.stream().filter(a -> !a.keeper()).sorted(Comparator.comparingDouble(a -> a.energy - (a.yellows > 0 ? .06 : 0))).toList();
        for (Agent a : tired) {
            if (made == 2 || t.subs >= MAX_SUBS || t.bench.isEmpty()) break;
            MatchPlayer in = bestFor(t, a.slot);
            Position pos = t.plan.slot(a.slot).position();
            if (in.position() == Position.GK) continue;
            double stay = Bench.value(a.p, pos) / (.7 + .3 * a.p.condition()) * (.55 + .45 * a.energy), come = Bench.value(in, pos);
            if (come > stay * (minute > 72 ? .90 : .97)) { substitute(t, a.p.id(), in.id(), false); made++; }
        }
        if (made > 0) t.windows++;
    }

    private MatchPlayer bestFor(Team t, int slot) {
        Position pos = t.plan.slot(slot).position();
        return t.bench.stream().max(Comparator.comparingDouble((MatchPlayer p) -> Bench.value(p, pos)).thenComparingLong(MatchPlayer::id)).orElseThrow();
    }

    private void substitute(Team t, long offId, long onId, boolean manual) {
        Agent off = t.find(offId);
        MatchPlayer in = t.bench.stream().filter(p -> p.id() == onId).findFirst().orElse(null);
        if (off == null) throw new IllegalArgumentException("That player is not on the pitch");
        if (in == null) throw new IllegalArgumentException("That player is not on the bench");
        if (t.subs >= MAX_SUBS) throw new IllegalArgumentException("All " + MAX_SUBS + " substitutions have been used");
        t.on.remove(off);
        off.offPitch = true;
        t.bench.remove(in);
        Agent a = t.add(in, off.slot, false);
        place(a, off.x, off.y); // the player leaving may have run off the pitch
        a.refresh(t.boost());
        t.subs++;
        t.lastSubMinute = (int) (clock / 60);
        stoppage += 25;
        emit(EventType.SUBSTITUTION, Outcome.NONE, t.side, in.id(), offId, a.x, a.y, a.x, a.y, 0, 0, off.injured ? "injury" : "");
        if (owner == off) owner = a;
        if (flight != null) { if (flight.to == off) flight.to = a; if (flight.from == off) flight.from = a; }
        if (assister == off) assister = null;
    }
}
