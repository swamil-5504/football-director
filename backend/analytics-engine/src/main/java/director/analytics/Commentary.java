package director.analytics;

import director.match.*;

import java.util.*;

/** Words for real events. Wording varies by event number, so the same match always reads the same. */
public final class Commentary {
    public enum Level { KEY, HIGHLIGHT, DETAIL }

    public record Line(int seq, int period, double second, int side, Level level, EventType type, String text) {}

    private final Map<Long, String> names;
    private final String[] teams;
    private final int[] score = new int[2];

    public Commentary(Map<Long, String> names, String home, String away) { this.names = names; this.teams = new String[]{home, away}; }

    public List<Line> write(List<MatchEvent> events) {
        List<Line> out = new ArrayList<>();
        for (MatchEvent e : events) { Line l = line(e); if (l != null) out.add(l); }
        return out;
    }

    private String n(long id) {
        String s = names.getOrDefault(id, "?");
        int i = s.lastIndexOf(' ');
        return i < 0 ? s : s.substring(i + 1);
    }

    private static String pick(MatchEvent e, String... options) { return options[e.seq() % options.length]; }

    private static String zone(MatchEvent e) {
        double d = Math.hypot(105 - e.x(), 34 - e.y());
        return d < 7 ? "from point-blank range" : d < 12 ? "from close range" : e.x() > 88.5 && Math.abs(e.y() - 34) < 20 ? Math.abs(e.y() - 34) > 11 ? "from a tight angle" : "from inside the box" : d < 24 ? "from the edge of the area" : String.format("from %.0f metres", d);
    }

    private Line line(MatchEvent e) {
        String t = teams[e.side()], p = n(e.player()), o = n(e.other());
        return switch (e.type()) {
            case SHOT -> {
                boolean header = e.detail().contains("HEADER"), pen = e.detail().startsWith("PENALTY"), fk = e.detail().startsWith("DIRECT");
                String how = pen ? "from the spot" : fk ? "with the free kick" : (header ? "with a header " : "") + zone(e);
                String made = e.other() == 0 ? "" : e.detail().startsWith("THROUGH") ? " after " + o + "'s ball in behind" : e.detail().startsWith("CROSS") || e.detail().startsWith("SET") ? " from " + o + "'s delivery" : e.detail().startsWith("CUT") ? " from " + o + "'s cut-back" : ", set up by " + o;
                String q = e.xg() >= .3 && !pen ? " A big chance." : "";
                yield switch (e.outcome()) {
                    case GOAL -> { score[e.side()]++; yield of(e, Level.KEY, "GOAL! " + p + " scores for " + t + " " + how + made + ". " + teams[0] + " " + score[0] + "-" + score[1] + " " + teams[1] + "."); }
                    case SAVED -> of(e, pen || e.xg() >= .12 ? Level.KEY : Level.HIGHLIGHT, p + pick(e, " is denied by the goalkeeper ", " forces a save ", " brings a stop from the keeper ") + how + made + "." + q);
                    case BLOCKED -> of(e, Level.HIGHLIGHT, p + pick(e, " has a shot blocked ", " sees the effort charged down ") + how + made + ".");
                    case WOODWORK -> of(e, Level.KEY, p + " hits the woodwork " + how + made + "!" + q);
                    default -> of(e, pen || e.xg() >= .2 ? Level.KEY : Level.HIGHLIGHT, p + pick(e, " misses the target ", " puts it wide ", " cannot keep it down ") + how + made + "." + q);
                };
            }
            case YELLOW_CARD -> of(e, Level.HIGHLIGHT, p + " (" + t + ") is booked for a foul on " + o + ".");
            case RED_CARD -> of(e, Level.KEY, p + " is sent off" + (e.detail().startsWith("second") ? " for a second yellow card" : "") + "! " + t + " are a player down.");
            case PENALTY -> of(e, Level.KEY, "Penalty to " + t + ". " + p + " will take it.");
            case INJURY -> of(e, Level.HIGHLIGHT, p + " (" + t + ") is hurt.");
            case SUBSTITUTION -> of(e, Level.HIGHLIGHT, t + " change: " + p + " replaces " + o + (e.detail().equals("injury") ? ", who is injured" : "") + ".");
            case TACTICAL_CHANGE -> of(e, Level.HIGHLIGHT, t + " adjust: " + e.detail() + ".");
            case HALF_TIME -> of(e, Level.KEY, "Half-time: " + teams[0] + " " + score[0] + "-" + score[1] + " " + teams[1] + ".");
            case FULL_TIME -> of(e, Level.KEY, "Full-time: " + teams[0] + " " + score[0] + "-" + score[1] + " " + teams[1] + ".");
            case SHOOTOUT_KICK -> of(e, Level.KEY, p + (e.outcome() == Outcome.GOAL ? " scores" : " misses") + " in the shootout: " + e.detail() + ".");
            case CORNER -> of(e, Level.DETAIL, "Corner to " + t + ", taken by " + p + ".");
            case OFFSIDE -> of(e, Level.DETAIL, p + " is caught offside.");
            case FREE_KICK -> e.x() > 68 ? of(e, Level.DETAIL, "Free kick to " + t + " in a promising position.") : null;
            case THROUGH_BALL -> e.outcome() == Outcome.SUCCESS && e.endX() > 78 ? of(e, Level.DETAIL, p + pick(e, " slides a pass behind the defence for ", " finds the run of ") + o + ".") : null;
            case CROSS -> e.outcome() == Outcome.SUCCESS || e.detail().equals("set piece") ? null : of(e, Level.DETAIL, p + "'s cross is dealt with.");
            case RECOVERY -> e.x() >= 70 && !e.detail().equals("claim") ? of(e, Level.DETAIL, p + pick(e, " wins it back high up the pitch for ", " picks a pocket near the box for ") + t + ".") : null;
            case DRIBBLE -> e.outcome() == Outcome.SUCCESS && e.x() > 72 ? of(e, Level.DETAIL, p + pick(e, " goes past ", " leaves behind ", " beats ") + o + ".") : null;
            default -> null;
        };
    }

    private static Line of(MatchEvent e, Level l, String text) { return new Line(e.seq(), e.period(), e.second(), e.side(), l, e.type(), text); }
}
