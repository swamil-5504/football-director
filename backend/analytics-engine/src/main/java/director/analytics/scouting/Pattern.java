package director.analytics.scouting;

import director.analytics.*;
import director.domain.*;
import director.match.*;

import java.util.*;

/**
 * What someone watching the match could write down about one team. Observed only: the team's instructions are never recorded.
 *
 * @param measures left and right are always the observed team's own
 */
public record Pattern(String formation, Map<String, Double> measures) {
    public double get(String k) { return measures.getOrDefault(k, 0.0); }

    public static Pattern of(MatchAnalysis a, List<MatchEvent> events, List<PlayerTrack> tracks, TeamSheet sheet, int side) {
        TeamStats me = a.teams[side], them = a.teams[1 - side];
        double[] build = new double[3], attack = new double[3], conceded = new double[3];
        double half = 0, last = 0, keeperShort = 0, keeper = 0, height = 0, actions = 0, lost = 0, crossed = 0, inside = 0;
        long gk = sheet.starters().getFirst().id();
        for (MatchEvent e : events) {
            boolean pass = e.type() == EventType.PASS || e.type() == EventType.THROUGH_BALL || e.type() == EventType.CROSS, ok = e.outcome() == Outcome.SUCCESS, moved = pass && ok || e.type() == EventType.CARRY;
            int lane = e.y() < 23 ? 0 : e.y() > 45 ? 2 : 1;
            if (e.side() == side) {
                if (pass && e.x() < 50 && e.player() != gk) build[lane]++;
                if (pass && e.player() == gk) { keeper++; if (Math.hypot(e.endX() - e.x(), e.endY() - e.y()) < 32) keeperShort++; }
                if (pass && !ok && e.x() < 38) lost++;
                if (moved && e.endX() > 70) { last++; double off = Math.abs(e.endY() - 34); if (off > 9 && off < 20) half++; }
                if (moved && e.endX() > 63) attack[e.endY() < 23 ? 0 : e.endY() > 45 ? 2 : 1]++;
                if (e.type() == EventType.TACKLE || e.type() == EventType.INTERCEPTION || e.type() == EventType.FOUL) { height += e.x(); actions++; }
            } else if (moved && box(e.endX(), e.endY()) && !box(e.x(), e.y())) {
                // Their left meets our right.
                conceded[2 - lane]++;
                inside++;
                if (e.type() == EventType.CROSS) crossed++;
            }
        }
        Map<String, Double> m = new TreeMap<>();
        share(m, "build", build);
        share(m, "attack", attack);
        share(m, "conceded", conceded);
        m.put("halfSpaces", pct(half, last));
        m.put("keeperShort", pct(keeperShort, keeper));
        m.put("longPasses", pct(me.longPasses(), me.passes()));
        m.put("crosses", pct(me.crosses(), Math.max(1, me.finalThirdEntries())));
        m.put("defensiveHeight", actions == 0 ? 40 : height / actions);
        // The number itself is very uneven between teams, so compare its logarithm.
        m.put("pressing", -Math.log(Math.max(1, me.ppda())));
        m.put("lossesAtBack", lost);
        m.put("possession", me.possession());
        m.put("counterXg", me.counterXg());
        m.put("setPieceXg", me.setPieceXg());
        m.put("xg", me.xg());
        m.put("counterXgAgainst", them.counterXg());
        m.put("setPieceXgAgainst", them.setPieceXg());
        m.put("throughAgainst", (double) them.throughBallsCompleted());
        m.put("crossesAgainst", pct(crossed, inside));
        m.put("xgAgainst", them.xg());
        m.put("goals", (double) me.goals());
        m.put("goalsAgainst", (double) them.goals());

        Map<Long, PlayerTrack> at = new HashMap<>();
        for (PlayerTrack t : tracks) if (t.side() == side) at.put(t.player(), t);
        double line = 0, n = 0;
        for (int i = 1; i < 11; i++) {
            PlayerTrack t = at.get(sheet.starters().get(i).id());
            if (t == null || t.minutes() < 30) continue;
            switch (sheet.tactic().slots().get(i).position()) {
                case CB -> { line += t.avgX(); n++; }
                case LB, LWB -> { m.put("leftBackHeight", t.avgX()); m.put("leftBackInside", t.avgY()); }
                case RB, RWB -> { m.put("rightBackHeight", t.avgX()); m.put("rightBackInside", 68 - t.avgY()); }
                default -> { }
            }
        }
        if (n > 0) m.put("lineHeight", line / n);
        m.replaceAll((k, v) -> Math.round(v * 100) / 100.0);
        return new Pattern(sheet.tactic().formation(), m);
    }

    private static boolean box(double x, double y) { return x >= 88.5 && Math.abs(y - 34) <= 20.2; }

    private static double pct(double a, double b) { return b == 0 ? 0 : 100 * a / b; }

    private static void share(Map<String, Double> m, String k, double[] v) {
        double n = v[0] + v[1] + v[2];
        m.put(k + "Left", pct(v[0], n)); m.put(k + "Centre", pct(v[1], n)); m.put(k + "Right", pct(v[2], n));
    }
}
