package director.lab;

import director.domain.*;
import director.match.*;

/** Average positions of both teams while the ball is in a zone, and one frozen example, in the attacker's frame. */
public final class Snapshot {
    public static void main(String[] a) {
        Tactic t = Formations.tactic("4-3-3", TeamInstructions.balanced());
        for (int zone : new int[]{25, 50, 72, 85}) {
            double[][] s = new double[22][2];
            int n = 0;
            StringBuilder example = new StringBuilder();
            for (int g = 0; g < 12; g++) {
                var m = new MatchSimulation(SimLab.squad(100, "A", t, 72, false), SimLab.squad(300, "B", t, 72, false), MatchContext.league(g));
                while (!m.finished()) {
                    m.advance(.5);
                    if (Math.abs(m.ballX() - zone) > 4) continue;
                    var att = m.onPitch(m.possessionSide());
                    var def = m.onPitch(1 - m.possessionSide());
                    if (att.size() < 11 || def.size() < 11) continue;
                    n++;
                    for (int i = 0; i < 11; i++) {
                        s[i][0] += att.get(i).x(); s[i][1] += att.get(i).y();
                        s[11 + i][0] += 105 - def.get(i).x(); s[11 + i][1] += 68 - def.get(i).y();
                    }
                    if (example.isEmpty() && g == 3) {
                        example.append(String.format("ball %.0f,%.0f ", m.ballX(), m.ballY()));
                        for (var p : att) example.append(String.format("a%d(%.0f,%.0f) ", p.slot(), p.x(), p.y()));
                        for (var p : def) example.append(String.format("d%d(%.0f,%.0f) ", p.slot(), 105 - p.x(), 68 - p.y()));
                    }
                }
            }
            System.out.printf("ball x~%d (%.0f s per match)%nATT ", zone, n / 24.0);
            for (int i = 0; i < 22; i++) { if (i == 11) System.out.print("\nDEF "); System.out.printf("%d(%.0f,%.0f) ", i % 11, s[i][0] / n, s[i][1] / n); }
            System.out.println("\nEX " + example);
        }
    }
}
