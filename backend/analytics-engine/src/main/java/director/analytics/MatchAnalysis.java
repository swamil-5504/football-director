package director.analytics;

import director.match.*;

import java.util.*;

/** Turns a finished (or running) match's event stream into statistics. Nothing here is random. */
public final class MatchAnalysis {
    public final TeamStats[] teams = new TeamStats[2];
    public final Map<Long, PlayerStats> players = new LinkedHashMap<>();

    public record NetworkLink(long from, long to, int passes) {}

    public record TimelinePoint(double minute, double home, double away) {}

    private static final class P {
        int goals, assists, shots, sot, keyPasses, passes, completed, progP, progC, crosses, drib, dribOk, tackles, inter, clear, recov, aer, aerWon, fouls, fouled, yel, red, off, errors, saves, pressed, pressedOk;
        double xg, xa, prevented, threat;
        final int side;
        P(int side) { this.side = side; }
    }

    private final List<MatchEvent> ev;

    /** @param tracks players who took part; for a running match pass whatever is known so far */
    public MatchAnalysis(List<MatchEvent> events, double[] possessionSeconds, List<PlayerTrack> tracks) {
        ev = events;
        Map<Long, P> ps = new LinkedHashMap<>();
        for (PlayerTrack t : tracks) ps.put(t.player(), new P(t.side()));
        int[][] c = new int[2][40];
        double[][] d = new double[2][8];
        double[] lastWonHigh = {-99, -99}, lastWon = {-99, -99};
        int[] goals = new int[2];
        double[] onTargetXg = new double[2];

        for (MatchEvent e : ev) {
            int s = e.side();
            int[] k = c[s];
            P p = e.player() == 0 ? null : ps.computeIfAbsent(e.player(), x -> new P(s));
            boolean ok = e.outcome() == Outcome.SUCCESS;
            switch (e.type()) {
                case PASS, THROUGH_BALL, CROSS -> {
                    k[0]++; p.passes++;
                    p.threat += Threat.added(e);
                    if (e.pressure() >= .5) { p.pressed++; if (ok) p.pressedOk++; }
                    if (ok) { k[1]++; p.completed++; }
                    if (Math.hypot(e.endX() - e.x(), e.endY() - e.y()) > 32) k[2]++;
                    if (e.type() == EventType.CROSS) { k[3]++; p.crosses++; if (ok) k[4]++; }
                    if (e.type() == EventType.THROUGH_BALL) { k[5]++; if (ok) k[6]++; }
                    if (ok && progressive(e)) { k[7]++; p.progP++; }
                    if (ok) entries(e, k);
                    if (e.x() < 63) k[20]++;
                    if (e.x() < 40) { k[21]++; if (ok) k[22]++; }
                    if (e.x() > 70) k[23]++;
                    int lane = e.y() < 23 ? 24 : e.y() > 45 ? 26 : 25;
                    if (e.x() > 45) k[lane]++;
                    if (!ok && e.x() < 30 && e.outcome() == Outcome.INTERCEPTED) p.errors++;
                }
                case CARRY -> { p.threat += Threat.added(e); if (progressiveMove(e, 7)) { k[8]++; p.progC++; } entries(e, k); }
                case DRIBBLE -> { k[13]++; p.drib++; if (ok) { k[14]++; p.dribOk++; } else if (e.x() < 30) p.errors++; }
                case TACKLE -> { k[12]++; if (e.x() > 42) k[27]++; if (ok) { k[11]++; p.tackles++; } }
                case INTERCEPTION -> { k[15]++; p.inter++; if (e.x() > 42) k[27]++; }
                case CLEARANCE -> { k[16]++; p.clear++; }
                case AERIAL -> { k[17]++; p.aer++; if (ok) { k[18]++; p.aerWon++; } }
                case RECOVERY -> {
                    p.recov++; k[9]++;
                    lastWon[s] = e.second();
                    if (e.x() >= 65 && !"claim".equals(e.detail())) { k[10]++; lastWonHigh[s] = e.second(); }
                }
                case SHOT -> {
                    boolean goal = e.outcome() == Outcome.GOAL, on = goal || e.outcome() == Outcome.SAVED;
                    k[28]++; p.shots++; d[s][0] += e.xg(); p.xg += e.xg();
                    if (on) { k[29]++; p.sot++; }
                    if (e.outcome() == Outcome.BLOCKED) k[30]++;
                    if (e.xg() >= .3) k[31]++;
                    if (goal) { goals[s]++; p.goals++; }
                    if (e.other() != 0) { P h = ps.computeIfAbsent(e.other(), x -> new P(s)); h.keyPasses++; h.xa += e.xg(); if (goal) h.assists++; }
                    if (e.detail().startsWith("SET_PIECE") || e.detail().startsWith("DIRECT") || e.detail().startsWith("PENALTY")) d[s][1] += e.xg();
                    else if (e.second() - lastWon[s] < 12 && e.second() >= lastWon[s]) d[s][2] += e.xg();
                    if (e.second() - lastWonHigh[s] < 12 && e.second() >= lastWonHigh[s]) k[32]++;
                    if (on) onTargetXg[1 - s] += Math.min(.95, .13 + e.xg() * 1.15);
                }
                case SAVE -> { k[19]++; p.saves++; }
                case FOUL -> { k[33]++; p.fouls++; if (e.x() > 42) k[27]++; if (e.other() != 0) ps.computeIfAbsent(e.other(), x -> new P(1 - s)).fouled++; }
                case YELLOW_CARD -> { k[34]++; p.yel++; }
                case RED_CARD -> { k[35]++; p.red++; }
                case OFFSIDE -> { k[36]++; p.off++; }
                case CORNER -> k[37]++;
                default -> { }
            }
        }

        double live = Math.max(1, possessionSeconds[0] + possessionSeconds[1]);
        for (int s = 0; s < 2; s++) {
            int[] k = c[s], o = c[1 - s];
            final int side = s;
            double dist = tracks.stream().filter(t -> t.side() == side).mapToDouble(PlayerTrack::distanceKm).sum();
            double spr = tracks.stream().filter(t -> t.side() == side).mapToDouble(PlayerTrack::sprintKm).sum();
            double end = tracks.stream().filter(t -> t.side() == side && t.started()).mapToDouble(PlayerTrack::endCondition).average().orElse(0);
            double lanes = Math.max(1, k[24] + k[25] + k[26]);
            teams[s] = new TeamStats(goals[s], round(d[s][0], 2), k[28], k[29], k[30], k[31], round(100 * possessionSeconds[s] / live, 1), k[0], k[1], k[2], k[3], k[4], k[5], k[6],
                    k[7], k[8], k[38], k[39], k[9], k[10], k[32], round(o[20] / (double) Math.max(1, k[27]), 1), k[11], k[12], k[15], k[16], o[30], k[13], k[14], k[18], k[17], k[19],
                    k[33], k[34], k[35], k[36], k[37], round(d[s][1], 2), round(d[s][2], 2), round(dist, 1), round(spr, 1), round(end, 3),
                    round(100 * k[24] / lanes, 1), round(100 * k[25] / lanes, 1), round(100 * k[26] / lanes, 1),
                    round(100.0 * k[22] / Math.max(1, k[21]), 1), round(100.0 * k[23] / Math.max(1, k[23] + o[23]), 1));
        }

        Map<Long, PlayerTrack> tr = new HashMap<>();
        for (PlayerTrack t : tracks) tr.put(t.player(), t);
        long[] keeper = new long[2];
        for (PlayerTrack t : tracks) if (t.started() && t.avgX() < 16) keeper[t.side()] = t.player();
        for (var en : ps.entrySet()) {
            P p = en.getValue();
            PlayerTrack t = tr.get(en.getKey());
            if (t == null) continue;
            boolean gk = keeper[p.side] == en.getKey();
            double prevented = gk ? round(onTargetXg[p.side] - goals[1 - p.side], 2) : 0;
            double rating = rating(p, t, gk, prevented, goals[p.side], goals[1 - p.side]);
            players.put(en.getKey(), new PlayerStats(en.getKey(), p.side, t.started(), round(t.minutes(), 0), rating, p.goals, p.assists, round(p.xg, 2), round(p.xa, 2), p.shots, p.sot,
                    p.keyPasses, p.passes, p.completed, p.progP, p.progC, p.crosses, p.drib, p.dribOk, p.tackles, p.inter, p.clear, p.recov, p.aer, p.aerWon, p.fouls, p.fouled,
                    p.yel, p.red, p.off, p.errors, p.saves, gk ? goals[1 - p.side] : 0, prevented, round(t.distanceKm(), 2), round(t.sprintKm(), 2), round(t.endCondition(), 3),
                    round(t.avgX(), 1), round(t.avgY(), 1), round(p.threat, 3), p.pressed, p.pressedOk));
        }
    }

    public static MatchAnalysis of(MatchResult r) { return new MatchAnalysis(r.events(), r.possessionSeconds(), r.tracks()); }

    private static double rating(P p, PlayerTrack t, boolean gk, double prevented, int scored, int conceded) {
        double share = Math.min(1, t.minutes() / 90);
        double acc = p.passes > 8 ? (100.0 * p.completed / p.passes - 80) * .012 : 0;
        double v = 6.35 + p.goals * .95 + p.assists * .6 + (p.xg - p.goals) * -.10 + p.keyPasses * .10 + acc + p.progP * .035 + p.progC * .035 + p.dribOk * .06 - (p.drib - p.dribOk) * .04
                + p.tackles * .09 + p.inter * .08 + p.clear * .02 + p.aerWon * .035 - (p.aer - p.aerWon) * .03 + p.sot * .08
                - p.fouls * .05 + p.fouled * .03 - p.yel * .2 - p.red * 1.3 - p.errors * .10;
        v += share * (.10 * Math.clamp(scored - conceded, -3, 3));
        if (gk) v += .45 * prevented + .05 * p.saves + (conceded == 0 ? .35 : 0);
        else if (t.avgX() < 45 && share > .6) v += conceded == 0 ? .35 : -.08 * conceded;
        return round(Math.clamp(v, 3, 10), 1);
    }

    static boolean progressive(MatchEvent e) { return progressiveMove(e, 10); }

    private static boolean progressiveMove(MatchEvent e, double min) {
        if (e.endX() < 42) return false;
        double a = Math.hypot(105 - e.x(), 34 - e.y()), b = Math.hypot(105 - e.endX(), 34 - e.endY());
        return a - b >= min && b <= a * .78 || inBox(e.endX(), e.endY()) && !inBox(e.x(), e.y());
    }

    static boolean inBox(double x, double y) { return x >= 88.5 && Math.abs(y - 34) <= 20.2; }

    private static void entries(MatchEvent e, int[] k) {
        if (e.x() < 70 && e.endX() >= 70) k[38]++;
        if (!inBox(e.x(), e.y()) && inBox(e.endX(), e.endY())) k[39]++;
    }

    /** Completed passes between pairs, for the passing network. */
    public List<NetworkLink> network(int side, int minimum) {
        Map<String, int[]> m = new LinkedHashMap<>();
        Map<String, long[]> ids = new HashMap<>();
        for (MatchEvent e : ev) {
            if (e.side() != side || e.outcome() != Outcome.SUCCESS || e.type() != EventType.PASS && e.type() != EventType.THROUGH_BALL && e.type() != EventType.CROSS) continue;
            String key = e.player() + ">" + e.other();
            m.computeIfAbsent(key, x -> new int[1])[0]++;
            ids.putIfAbsent(key, new long[]{e.player(), e.other()});
        }
        return m.entrySet().stream().filter(x -> x.getValue()[0] >= minimum).map(x -> new NetworkLink(ids.get(x.getKey())[0], ids.get(x.getKey())[1], x.getValue()[0])).toList();
    }

    /** Cumulative xG by minute. */
    public List<TimelinePoint> xgTimeline() {
        List<TimelinePoint> l = new ArrayList<>();
        double h = 0, a = 0;
        l.add(new TimelinePoint(0, 0, 0));
        for (MatchEvent e : ev) if (e.type() == EventType.SHOT) {
            if (e.side() == 0) h += e.xg(); else a += e.xg();
            l.add(new TimelinePoint(round(e.second() / 60, 1), round(h, 2), round(a, 2)));
        }
        return l;
    }

    /** Net attacking threat per minute bucket: positive is home. Built from shots and entries near goal. */
    public List<Double> momentum(int bucketMinutes) {
        int last = ev.isEmpty() ? 0 : (int) (ev.getLast().second() / 60);
        double[] v = new double[last / bucketMinutes + 1];
        for (MatchEvent e : ev) {
            double w = switch (e.type()) {
                case SHOT -> .5 + 3 * e.xg();
                case PASS, CROSS, THROUGH_BALL, CARRY -> e.outcome() == Outcome.SUCCESS ? inBox(e.endX(), e.endY()) ? .35 : e.endX() > 70 ? .06 : 0 : 0;
                case CORNER -> .3;
                default -> 0;
            };
            v[Math.min(v.length - 1, (int) (e.second() / 60) / bucketMinutes)] += e.side() == 0 ? w : -w;
        }
        return Arrays.stream(v).mapToObj(x -> round(x, 2)).toList();
    }

    static double round(double v, int dp) { double m = Math.pow(10, dp); return Math.round(v * m) / m; }
}
