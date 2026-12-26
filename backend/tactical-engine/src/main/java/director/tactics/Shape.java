package director.tactics;

import java.util.Arrays;
import java.util.List;

/** A team shape in one phase, with its label (such as 2-3-5) read from the positions rather than declared. */
public record Shape(Phase phase, String label, List<Point> points) {
    public record Point(double x, double y) {}

    /** Splits the ten outfielders into the three or four lines with the least spread. */
    static String describe(double[] xs) {
        double[] v = Arrays.copyOfRange(xs, 1, 11);
        Arrays.sort(v);
        String best = "";
        double bestCost = Double.MAX_VALUE;
        for (int a = 1; a <= 8; a++) for (int b = a + 1; b <= 9; b++) {
            double c3 = var(v, 0, a) + var(v, a, b) + var(v, b, 10);
            if (a <= 5 && c3 < bestCost) { bestCost = c3; best = a + "-" + (b - a) + "-" + (10 - b); }
            for (int c = b + 1; c <= 9; c++) {
                // A fourth line must clearly explain the picture better before it is used.
                double c4 = (var(v, 0, a) + var(v, a, b) + var(v, b, c) + var(v, c, 10)) * 1.5 + 45;
                if (a <= 5 && c4 < bestCost) { bestCost = c4; best = a + "-" + (b - a) + "-" + (c - b) + "-" + (10 - c); }
            }
        }
        return best;
    }

    private static double var(double[] v, int from, int to) {
        double m = 0;
        for (int i = from; i < to; i++) m += v[i];
        m /= to - from;
        double s = 0;
        for (int i = from; i < to; i++) s += (v[i] - m) * (v[i] - m);
        return s;
    }
}
