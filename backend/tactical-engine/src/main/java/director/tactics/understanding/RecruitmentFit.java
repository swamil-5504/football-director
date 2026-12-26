package director.tactics.understanding;

import director.domain.Attributes;
import director.domain.Position;
import director.domain.Tactic;

import java.util.List;
import java.util.OptionalInt;

/**
 * How a transfer target would fit one slot of the club's tactic.
 *
 * @param familiarity     0-1 understanding on arrival
 * @param adaptationWeeks normal weeks until settled in the tactic, empty if not within a year
 * @param contribution    suitability compared with the player now in the slot, positive is better
 * @param styleMatch      0-1 how reliably the target would execute this tactic once settled
 */
public record RecruitmentFit(RoleSuitability current, RoleSuitability potential, double familiarity, OptionalInt adaptationWeeks,
                             List<RoleSuitability.Gap> gaps, double contribution, double styleMatch) {
    public static final double SETTLED = .75;

    public static RecruitmentFit of(Attributes now, Attributes potential, Position natural, Understanding onArrival, Tactic tactic, int slot,
                                    RoleSuitability incumbent, int standard, double coaching) {
        var s = tactic.slots().get(slot);
        Complexity c = Complexity.of(tactic, 0);
        Learner who = Learner.of(now);
        RoleSuitability fit = RoleSuitability.of(now, natural, s, standard);
        Understanding u = onArrival;
        int weeks = 0;
        while (u.average() < SETTLED && weeks < 52) { u = week(u, who, c, coaching, Math.min(1, weeks / 20.0)); weeks++; }
        double settled = 0;
        for (Area a : Area.values()) settled += Execution.reliability(Understanding.uniform(.9), who, c, a) / Area.values().length;
        return new RecruitmentFit(fit, RoleSuitability.of(potential, natural, s, standard), onArrival.average(),
                u.average() >= SETTLED ? OptionalInt.of(weeks) : OptionalInt.empty(), fit.gaps(), fit.score() - incumbent.score(), settled * (.5 + .5 * fit.score()));
    }

    /** A normal week: two tactical sessions, one meeting, one match. */
    public static Understanding week(Understanding u, Learner who, Complexity c, double coaching, double familiarTeammates) {
        for (int i = 0; i < 2; i++) u = u.learn(Understanding.Lesson.general(Understanding.Source.TRAINING, 1, coaching, familiarTeammates), who, c);
        u = u.learn(Understanding.Lesson.general(Understanding.Source.MEETING, 1, coaching, familiarTeammates), who, c);
        return u.learn(Understanding.Lesson.general(Understanding.Source.MATCH, 1, coaching, familiarTeammates), who, c);
    }
}
