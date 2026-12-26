package director.analytics;

import director.domain.*;
import director.domain.TeamInstructions.*;
import director.match.*;

import java.util.*;

/**
 * Explains a match from one team's side. Every sentence is triggered by a measured quantity and quotes it; nothing is
 * chosen at random. Typical values come from the simulation lab's averages for evenly matched teams.
 */
public final class Insights {
    private Insights() {}

    public enum Tone { GOOD, BAD, NEUTRAL }

    /** @param weight how strongly the evidence departs from the norm; used only for ordering */
    public record Insight(Tone tone, String title, String text, double weight) {}

    public static List<Insight> explain(MatchAnalysis a, List<MatchEvent> events, int side, Tactic mine, String us, String them, Map<Long, String> names) {
        TeamStats m = a.teams[side], o = a.teams[1 - side];
        TeamInstructions ti = mine.instructions();
        List<Insight> out = new ArrayList<>();

        // The result against the chances
        double xgd = m.xg() - o.xg();
        int gd = m.goals() - o.goals();
        String line = f("%.2f xG to %.2f", m.xg(), o.xg());
        if (gd > 0 && xgd > .4) add(out, Tone.GOOD, "Deserved win", f("%s created the better chances (%s) and converted them.", us, line), 5);
        else if (gd > 0 && xgd < -.4) add(out, Tone.NEUTRAL, "Won against the balance of chances", f("%s won despite conceding the better openings (%s). Finishing and goalkeeping, not control, decided it.", us, line), 5);
        else if (gd < 0 && xgd > .4) add(out, Tone.BAD, "Lost despite the better chances", f("%s had enough to win (%s) but scored %d from %d shots.", us, line, m.goals(), m.shots()), 5);
        else if (gd < 0 && xgd < -.4) add(out, Tone.BAD, "Beaten on merit", f("%s were second best where it matters: %s.", us, line), 5);
        else if (gd == 0) add(out, Tone.NEUTRAL, "Level match", f("Chances finished %s.", line), 4);
        else add(out, gd > 0 ? Tone.GOOD : Tone.BAD, gd > 0 ? "Fine margins, right side" : "Fine margins, wrong side", f("Little separated the teams on chances (%s).", line), 4.5);

        // Building from the back against their press
        long[] deepLost = losses(events, side, 0, 40), midLost = losses(events, side, 40, 70);
        if (o.highTurnovers() >= 13) add(out, Tone.BAD, "Caught by the press", f("%s won the ball %d times within 40 m of your goal and shot %d times from those regains. You completed %.0f%% of passes in your own third%s.", them, o.highTurnovers(), o.highTurnoverShots(),
                m.buildUpCompletion(), ti.playOutFromBack() ? ", and playing out from the back kept inviting it" : ""), (o.highTurnovers() - 9) / 3.0);
        if (o.ppda() < 9 && m.buildUpCompletion() > 90 && m.passes() > 250) add(out, Tone.GOOD, "Played through the press", f("%s pressed hard (PPDA %.1f) but you still completed %.0f%% in your own third.", them, o.ppda(), m.buildUpCompletion()), 2);

        // Progression: where it got stuck
        if (m.passes() > 200 && m.finalThirdEntries() < 15 && m.possession() > 48) add(out, Tone.BAD, "Possession without progress", f("%.0f%% possession produced only %d entries into the final third and %d into the box. %d of your passes between the 40 m and 70 m marks were cut out.", m.possession(), m.finalThirdEntries(), m.boxEntries(), midLost[0]), (17 - m.finalThirdEntries()) / 3.0);
        double wide = m.leftShare() + m.rightShare();
        double[] lane = laneSuccess(events, side);
        if (lane[1] < 70 && m.centreShare() > 28) add(out, Tone.BAD, "Blocked through the middle", f("Only %.0f%% of your forward-half passes from central areas found a team-mate, against %.0f%% from wide. Their midfield closed the central lanes%s.", lane[1], (lane[0] + lane[2]) / 2, wide > 62 ? ", so play was forced to the flanks" : ""), (74 - lane[1]) / 5);
        if (lane[1] > 82 && m.boxEntries() > 11) add(out, Tone.GOOD, "Found the centre", f("%.0f%% of central passes in the forward half were completed, feeding %d box entries.", lane[1], m.boxEntries()), (lane[1] - 78) / 4);
        if (Math.abs(m.leftShare() - m.rightShare()) > 14) {
            boolean left = m.leftShare() > m.rightShare();
            add(out, Tone.NEUTRAL, "Lopsided to the " + (left ? "left" : "right"), f("%.0f%% of your play in the forward half came down the %s, only %.0f%% down the other side.", Math.max(m.leftShare(), m.rightShare()), left ? "left" : "right", Math.min(m.leftShare(), m.rightShare())), 1.5);
        }

        // Space in behind
        if (o.throughBallsCompleted() >= 7) add(out, Tone.BAD, "Exposed in behind", f("%s completed %d of %d balls behind your defence%s.", them, o.throughBallsCompleted(), o.throughBalls(),
                ti.line() == DefensiveLine.HIGH ? ". The high line left space that your pressure on the ball did not protect" : ""), (o.throughBallsCompleted() - 4) / 2.0);
        else if (ti.line() == DefensiveLine.HIGH && o.offsides() >= 3) add(out, Tone.GOOD, "The high line held", f("%d offsides and only %d completed balls in behind.", o.offsides(), o.throughBallsCompleted()), 1.8);
        if (m.throughBallsCompleted() >= 7) add(out, Tone.GOOD, "Runs behind paid off", f("%d of %d through balls reached a runner.", m.throughBallsCompleted(), m.throughBalls()), (m.throughBallsCompleted() - 4) / 2.0);

        // Transitions
        if (o.counterXg() > .9) add(out, Tone.BAD, "Hurt on turnovers", f("%.2f of their %.2f xG came within seconds of winning the ball back.%s", o.counterXg(), o.xg(), ti.onLoss() == OnLoss.REGROUP ? "" : " Regrouping, or holding a midfielder back, would leave fewer gaps."), o.counterXg() * 1.8);
        if (m.counterXg() > .9) add(out, Tone.GOOD, "Dangerous in transition", f("%.2f of your %.2f xG came within seconds of a regain.", m.counterXg(), m.xg()), m.counterXg() * 1.6);

        // Your own press and what it cost
        if (ti.pressing() >= 4 || ti.block() == Block.HIGH) {
            if (m.highTurnovers() >= 12) add(out, Tone.GOOD, "The press worked", f("You won it back high %d times (PPDA %.1f), leading to %d shots.", m.highTurnovers(), m.ppda(), m.highTurnoverShots()), (m.highTurnovers() - 9) / 3.0);
            else add(out, Tone.BAD, "The press was bypassed", f("Despite the intensity you won the ball high only %d times, and %s completed %.0f%% in their own third.", m.highTurnovers(), them, o.buildUpCompletion()), 2);
            if (m.endCondition() < o.endCondition() - .05) add(out, Tone.BAD, "It cost your legs", f("Your starters finished at %.0f%% condition on average, theirs at %.0f%%.", 100 * m.endCondition(), 100 * o.endCondition()), 100 * (o.endCondition() - m.endCondition()) / 4);
        }
        if (ti.block() == Block.LOW && o.shots() > 0) {
            boolean ok = o.xgPerShot() < .10;
            add(out, ok ? Tone.GOOD : Tone.BAD, ok ? "The low block held" : "The low block was opened", f("%s had %.0f%% of the ball and %d shots, worth %.2f xG each.", them, o.possession(), o.shots(), o.xgPerShot()), ok ? 2.2 : 2.6);
        }

        // Shot selection, set pieces, air, discipline
        if (m.shots() >= 8 && m.xgPerShot() < .075) add(out, Tone.BAD, "Settled for poor shots", f("%d shots averaged just %.2f xG. %s", m.shots(), m.xgPerShot(), ti.workBallIntoBox() ? "They were hurried even with instructions to be patient." : "Working the ball into the box would raise that."), 2);
        if (o.setPieceXg() > .55) add(out, Tone.BAD, "Set pieces conceded", f("%.2f xG against from dead balls, including %d corners.", o.setPieceXg(), o.corners()), o.setPieceXg() * 2.5);
        if (m.setPieceXg() > .55) add(out, Tone.GOOD, "Set-piece threat", f("%.2f of your xG came from dead balls.", m.setPieceXg()), m.setPieceXg() * 2.3);
        int duels = m.aerialsWon() + o.aerialsWon();
        if (duels > 24 && m.aerialsWon() < .4 * duels) add(out, Tone.BAD, "Second best in the air", f("You won %d of %d aerial duels.", m.aerialsWon(), duels), 1.6);
        if (m.reds() > 0) events.stream().filter(e -> e.type() == EventType.RED_CARD && e.side() == side).findFirst().ifPresent(e -> add(out, Tone.BAD, "Down to ten", f("%s was sent off after %d minutes.", names.getOrDefault(e.player(), "A player"), e.minute()), 4 + (90 - Math.min(90, e.minute())) / 30.0));
        if (o.reds() > 0) add(out, Tone.GOOD, "Extra player", f("%s finished with fewer players after a red card.", them), 3.5);

        // The keeper
        for (PlayerStats p : a.players.values()) if (Math.abs(p.goalsPrevented()) >= .9) {
            boolean ours = p.side() == side, good = p.goalsPrevented() > 0;
            add(out, ours == good ? Tone.GOOD : Tone.BAD, good ? "Goalkeeper made the difference" : "Goalkeeper beaten too easily", f("%s %s about %.1f goals compared with the quality of shots faced.", names.getOrDefault(p.player(), "The goalkeeper"), good ? "saved" : "conceded", Math.abs(p.goalsPrevented())), 2 + Math.abs(p.goalsPrevented()));
        }
        out.sort(Comparator.comparingDouble((Insight i) -> -i.weight));
        return out.size() > 7 ? List.copyOf(out.subList(0, 7)) : List.copyOf(out);
    }

    private static void add(List<Insight> l, Tone t, String title, String text, double w) { l.add(new Insight(t, title, text, w)); }

    private static String f(String s, Object... a) { return String.format(Locale.ROOT, s, a); }

    private static boolean isPass(MatchEvent e) { return e.type() == EventType.PASS || e.type() == EventType.THROUGH_BALL || e.type() == EventType.CROSS; }

    private static long[] losses(List<MatchEvent> ev, int side, double from, double to) {
        return new long[]{ev.stream().filter(e -> e.side() == side && isPass(e) && e.x() >= from && e.x() < to && e.outcome() == Outcome.INTERCEPTED).count()};
    }

    /** Completion percentage in the forward half from the left, centre and right. */
    private static double[] laneSuccess(List<MatchEvent> ev, int side) {
        double[] ok = new double[3], n = new double[3];
        for (MatchEvent e : ev) if (e.side() == side && isPass(e) && e.x() > 45) { int l = e.y() < 23 ? 0 : e.y() > 45 ? 2 : 1; n[l]++; if (e.outcome() == Outcome.SUCCESS) ok[l]++; }
        for (int i = 0; i < 3; i++) ok[i] = n[i] == 0 ? 75 : 100 * ok[i] / n[i];
        return ok;
    }
}
