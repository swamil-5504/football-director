package director.match;

import java.util.ArrayList;
import java.util.List;

/** What the referee did, taken only from recorded events. Arrays are home then away. */
public record OfficiatingReport(int[] fouls, int[] advantages, int[] yellows, int[] reds, int[] penaltiesWon, int[] offsides, List<Review> reviews, List<Integer> addedMinutes) {
    /** @param side the side the decision was about */
    public record Review(int minute, int side, boolean overturned, String decision) {}

    public static OfficiatingReport of(List<MatchEvent> events) {
        int[][] n = new int[6][2];
        var reviews = new ArrayList<Review>();
        var added = new ArrayList<Integer>();
        for (MatchEvent e : events) {
            switch (e.type()) {
                case FOUL -> { n[0][e.side()]++; if (e.detail().equals("advantage")) n[1][1 - e.side()]++; }
                case YELLOW_CARD -> n[2][e.side()]++;
                case RED_CARD -> n[3][e.side()]++;
                case PENALTY -> n[4][e.side()]++;
                case OFFSIDE -> n[5][e.side()]++;
                case VAR_REVIEW -> reviews.add(new Review(e.minute(), e.side(), e.outcome() == Outcome.SUCCESS, e.detail()));
                case ADDED_TIME -> added.add(Integer.parseInt(e.detail()));
                default -> { }
            }
        }
        return new OfficiatingReport(n[0], n[1], n[2], n[3], n[4], n[5], List.copyOf(reviews), List.copyOf(added));
    }
}
