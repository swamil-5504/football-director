package director.world.training;

import static director.world.training.SessionType.*;

import director.tactics.understanding.Area;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Builds a training plan around the fixtures: recover after a match, load in the middle, sharpen before the next. */
public final class Microcycle {
    private Microcycle() {}

    /** @param travelKm the journey to the match, 0 at home */
    public record Fixture(LocalDate date, double travelKm) {}

    public enum Facility { GYM, INDOOR_PITCH, RECOVERY_SUITE }

    /** @param note why the day looks as it does */
    public record Day(LocalDate date, boolean match, List<Session> sessions, String note) {
        public Day { sessions = List.copyOf(sessions); }

        public double load() { return sessions.stream().mapToDouble(Session::load).sum(); }
    }

    /**
     * @param last       most recent match, or null
     * @param fixtures   upcoming matches in date order
     * @param condition  squad average 0-1
     * @param weakest    areas of the tactic the squad knows least, worst first; may be empty
     */
    public static List<Day> plan(LocalDate from, int days, LocalDate last, List<Fixture> fixtures, double condition, List<Area> weakest, Set<Facility> facilities) {
        var out = new ArrayList<Day>();
        double ease = condition >= .90 ? 1 : condition >= .80 ? .85 : .65;
        for (int i = 0; i < days; i++) {
            LocalDate d = from.plusDays(i);
            LocalDate before = last;
            Fixture next = null;
            double lastTravel = 0;
            boolean match = false;
            for (Fixture f : fixtures) {
                if (f.date().equals(d)) match = true;
                if (f.date().isBefore(d) && (before == null || f.date().isAfter(before))) { before = f.date(); lastTravel = f.travelKm(); }
                if (f.date().isAfter(d) && next == null) next = f;
            }
            if (match) { out.add(new Day(d, true, List.of(), "Matchday")); continue; }
            // Rotation follows the date, so a plan made today and one made last week agree about tomorrow.
            int turn = (int) Math.floorMod(d.toEpochDay(), 420L);
            long since = before == null ? 28 + turn % 21 : ChronoUnit.DAYS.between(before, d), until = next == null ? 99 : ChronoUnit.DAYS.between(d, next.date());
            long gap = since + until;
            var s = new ArrayList<Session>();
            String note;
            if (since == 1) {
                s.add(new Session(RECOVERY, facilities.contains(Facility.RECOVERY_SUITE) ? 75 : 50, .2));
                note = "Recovery after the match";
            } else if (until == 1) {
                s.add(new Session(SET_PIECE_PRACTICE, 35, .5));
                s.add(new Session(TEAM_SHAPE, 30, .4));
                note = next.travelKm() > 300 ? "Set pieces and shape, then travel" : "Set pieces and shape before the match";
            } else if (since == 2 && (gap <= 4 || lastTravel > 1500)) {
                s.add(new Session(RECOVERY, 45, .2));
                s.add(new Session(TACTICAL_MEETING, 30, .5));
                note = gap <= 4 ? "Two matches close together: recovery and video only" : "Recovery after a long journey";
            } else if (until == 2) {
                s.add(new Session(OPPONENT_PREPARATION, 60, .55 * ease));
                s.add(new Session(TACTICAL_MEETING, 30, .5));
                note = "Preparing for the opponent";
            } else if (since == 2) {
                s.add(new Session(INDIVIDUAL_WORK, 45, .5));
                s.add(new Session(RECOVERY, 30, .2));
                note = "Individual review and recovery";
            } else if (since >= 4 && until >= 4 && since % 7 == 6) {
                s.add(new Session(REST, 0, 0));
                note = "Day off";
            } else if (until == 3 || until > 7 && since % 3 == 0) {
                s.add(new Session(facilities.contains(Facility.GYM) ? CONDITIONING : ENDURANCE, 40, .8 * ease));
                s.add(new Session(turn % 2 == 0 ? BALL_RETENTION : SHOOTING, 45, .75 * ease));
                s.add(new Session(INDIVIDUAL_WORK, 25, .6));
                note = "High intensity: physical and technical";
            } else {
                s.add(new Session(tactical(weakest, 2 * turn), 65, .7 * ease));
                s.add(new Session(tactical(weakest, 2 * turn + 1), 35, .55 * ease));
                s.add(new Session(INDIVIDUAL_WORK, 20, .5));
                note = "Tactical work" + (weakest.isEmpty() ? "" : " on what the squad knows least");
            }
            if (ease < 1 && s.stream().anyMatch(x -> x.load() > .2)) note += ", lighter because the squad is tired";
            out.add(new Day(d, false, s, note));
        }
        return out;
    }

    private static final SessionType[] ROUND = {BUILD_UP_PLAY, MID_BLOCK, POSITIONAL_PLAY, DEFENSIVE_TRANSITIONS, HIGH_PRESS, ATTACKING_TRANSITIONS};

    /** The session that best covers the squad's weak areas, varying from one to the next. */
    static SessionType tactical(List<Area> weakest, int n) {
        if (weakest.isEmpty()) return ROUND[n % ROUND.length];
        Area a = weakest.get(n % Math.min(3, weakest.size()));
        for (SessionType t : EnumSet.range(BUILD_UP_PLAY, COUNTER_ATTACKING)) if (t.areas.getFirst() == a) return t;
        for (SessionType t : EnumSet.range(BUILD_UP_PLAY, COUNTER_ATTACKING)) if (t.areas.contains(a)) return t;
        return ROUND[n % ROUND.length];
    }
}
