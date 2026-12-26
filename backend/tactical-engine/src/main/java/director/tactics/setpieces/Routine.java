package director.tactics.setpieces;

import director.domain.Attr;
import director.domain.Attributes;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * One rehearsed attacking set piece.
 *
 * @param jobs        tactic slot (1-10) to job; slots without one join the central runs
 * @param familiarity 0-1 how well the squad has rehearsed it
 */
public record Routine(String name, Play play, Swing swing, Map<Integer, Job> jobs, double familiarity) {
    public enum Play {
        NEAR_POST, FAR_POST, CENTRAL, EDGE_OF_BOX, SHORT,
        /** Free kicks only: a shot. */ DIRECT,
        /** Free kicks only: a runner steps over the ball before the shot. */ DUMMY;

        public boolean cross() { return this == NEAR_POST || this == FAR_POST || this == CENTRAL || this == EDGE_OF_BOX; }

        public boolean shot() { return this == DIRECT || this == DUMMY; }
    }

    public enum Swing { IN, OUT, MIXED }

    public enum Job { NEAR_RUN, FAR_RUN, CENTRAL_RUN, BLOCK, EDGE, SHORT_OPTION, STAY_BACK }

    public Routine {
        jobs = Map.copyOf(jobs);
        familiarity = Math.clamp(familiarity, 0, 1);
        for (int slot : jobs.keySet()) if (slot < 1 || slot > 10) throw new IllegalArgumentException(name + ": only outfield slots 1-10 can have a job, got " + slot);
        if (jobs.values().stream().filter(j -> j == Job.STAY_BACK).count() > 6) throw new IllegalArgumentException(name + ": nobody is left to attack the ball");
    }

    public Job job(int slot) { return jobs.getOrDefault(slot, Job.CENTRAL_RUN); }

    /** The run that attacks the ball in this routine. */
    public Job mainRun() {
        return switch (play) { case NEAR_POST -> Job.NEAR_RUN; case FAR_POST -> Job.FAR_RUN; case EDGE_OF_BOX -> Job.EDGE; case SHORT -> Job.SHORT_OPTION; default -> Job.CENTRAL_RUN; };
    }

    /** @param amount 1 = a full set-piece session on this routine; @param coaching 0-1 */
    public Routine rehearsed(double amount, double coaching) {
        double k = .16 * Math.max(0, amount) * (.6 + .8 * coaching);
        return new Routine(name, play, swing, jobs, 1 - (1 - familiarity) * Math.exp(-k));
    }

    /** Unused routines fade slowly. */
    public Routine faded(double weeks) { return new Routine(name, play, swing, jobs, familiarity * Math.exp(-.03 * Math.max(0, weeks))); }

    public static double aerial(Attributes a) { return .4 * a.get(Attr.HEADING) + .35 * a.get(Attr.JUMPING) + .25 * a.get(Attr.STRENGTH); }

    /** Gives each player a sensible job: the best headers attack the ball, the quickest poor headers stay back. */
    public static Routine assign(String name, Play play, Swing swing, List<Attributes> bySlot, double familiarity) {
        var free = new ArrayList<Integer>();
        for (int i = 1; i <= 10; i++) free.add(i);
        var jobs = new HashMap<Integer, Job>();
        give(jobs, free, Job.STAY_BACK, 2, i -> bySlot.get(i).get(Attr.SPRINT_SPEED) + bySlot.get(i).get(Attr.TACKLING) - 1.5 * aerial(bySlot.get(i)));
        give(jobs, free, Job.EDGE, play == Play.EDGE_OF_BOX ? 2 : 1, i -> bySlot.get(i).get(Attr.LONG_SHOTS) + bySlot.get(i).get(Attr.TECHNIQUE) - aerial(bySlot.get(i)));
        if (play == Play.SHORT) give(jobs, free, Job.SHORT_OPTION, 1, i -> bySlot.get(i).get(Attr.PASSING) + bySlot.get(i).get(Attr.CROSSING) - aerial(bySlot.get(i)));
        Job main = switch (play) { case NEAR_POST -> Job.NEAR_RUN; case FAR_POST -> Job.FAR_RUN; default -> Job.CENTRAL_RUN; };
        give(jobs, free, main, 3, i -> aerial(bySlot.get(i)));
        give(jobs, free, Job.BLOCK, 1, i -> bySlot.get(i).get(Attr.STRENGTH));
        if (main != Job.NEAR_RUN) give(jobs, free, Job.NEAR_RUN, 1, i -> aerial(bySlot.get(i)));
        if (main != Job.FAR_RUN) give(jobs, free, Job.FAR_RUN, 1, i -> aerial(bySlot.get(i)));
        for (int slot : free) jobs.put(slot, Job.CENTRAL_RUN);
        return new Routine(name, play, swing, jobs, familiarity);
    }

    private static void give(Map<Integer, Job> jobs, List<Integer> free, Job job, int n, java.util.function.ToDoubleFunction<Integer> value) {
        free.sort(Comparator.comparingDouble(i -> -value.applyAsDouble(i)));
        for (int i = 0; i < n && !free.isEmpty(); i++) jobs.put(free.removeFirst(), job);
    }
}
