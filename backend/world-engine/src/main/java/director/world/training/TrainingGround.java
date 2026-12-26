package director.world.training;

import director.domain.Position;
import director.tactics.understanding.*;
import director.tactics.understanding.Understanding.Lesson;
import director.tactics.understanding.Understanding.Source;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.random.RandomGenerator;

/** Runs one day of training or match recovery for one player. The caller supplies the randomness, so results can be repeated. */
public final class TrainingGround {
    private TrainingGround() {}

    /**
     * @param tactic            how demanding the club's tactic is to learn
     * @param familiarTeammates 0-1 how settled the squad is
     */
    public record Club(List<Coach> staff, Complexity tactic, double familiarTeammates) {
        public Club { staff = List.copyOf(staff); }
    }

    /**
     * @param attended  0-1 share of the team sessions completed
     * @param load      physical load of the day, match included
     * @param injuredIn the session that caused an injury, or null
     * @param bonding   contribution to team cohesion, 0-1
     */
    public record Outcome(Trainee player, double attended, double load, SessionType injuredIn, double bonding) {}

    /** @param matchMinutes minutes played today; the condition after a match comes from the match engine, so no fatigue is added for them here */
    public static Outcome day(Trainee t, List<Session> sessions, int matchMinutes, DevelopmentPlan plan, Club club, RandomGenerator rng) {
        // Coaches hold back players who are exhausted, freshly returned or on a rest plan.
        Workload w = t.workload();
        double hold = 1 - plan.rest();
        if (w.fatigue() > .25) hold *= .5;
        if (w.daysSinceInjury() < 10) hold *= .6;
        var done = new ArrayList<Session>();
        double recovery = 0, planned = 0, attended = 0;
        for (Session s : sessions) {
            boolean light = s.type().load == 0;
            planned += s.minutes();
            if (s.type().category == SessionType.Category.RECOVERY) { recovery = Math.max(recovery, s.type() == SessionType.REST ? .5 : Math.min(1, s.minutes() / 60.0)); attended += s.minutes(); continue; }
            if (t.injured() && !light) { recovery = Math.max(recovery, .6); continue; }
            Session mine = light ? s : s.scaled(hold);
            if (!light && hold < .35) { recovery = Math.max(recovery, .6); continue; }
            // Goalkeepers train apart during outfield technical work.
            if (t.position() == Position.GK && s.type().category == SessionType.Category.TECHNICAL) mine = new Session(SessionType.GOALKEEPING_WORK, mine.minutes(), mine.intensity());
            done.add(mine);
            attended += s.minutes() * (light ? 1 : Math.min(1, hold));
        }

        double load = 0, bonding = 0;
        SessionType hurt = null;
        for (Session s : done) {
            load += s.load();
            bonding += s.type().bonding() * s.minutes() / 60.0;
            if (hurt == null && rng.nextDouble() < w.injuryRisk(s.load() * s.type().risk, t.attributes(), t.age())) hurt = s.type();
        }

        Understanding u = t.understanding().faded(1);
        Learner who = Learner.of(t.attributes());
        for (Session s : done) {
            if (s.type().areas.isEmpty()) continue;
            var focus = new EnumMap<Area, Double>(Area.class);
            for (Area a : s.type().areas) focus.put(a, 1.0 / s.type().areas.size());
            u = u.learn(new Lesson(s.type() == SessionType.TACTICAL_MEETING ? Source.MEETING : Source.TRAINING, focus, s.dose(), Coach.quality(club.staff(), s.type()), club.familiarTeammates()), who, club.tactic());
        }
        double matchShare = Math.min(1, matchMinutes / 90.0);
        if (matchMinutes > 0) u = u.learn(Lesson.general(Source.MATCH, matchShare, .5, club.familiarTeammates()), who, club.tactic());

        var change = Development.day(t, Development.work(done, club.staff(), t.position(), plan), matchShare, club.staff(), plan);

        // Slow personal projects, only through individual sessions.
        double own = done.stream().filter(s -> s.type() == SessionType.INDIVIDUAL_WORK).mapToDouble(Session::dose).sum() / Math.max(1, plan.aims());
        double learn = own * (.6 + .5 * who.intelligence()) * (t.age() < 24 ? 1.2 : t.age() > 30 ? .7 : 1);
        Map<Position, Double> positions = new HashMap<>(t.positionWork());
        if (plan.newPosition() != null && plan.newPosition() != t.position()) {
            double start = t.position().familiarityWith(plan.newPosition()), now = Math.max(start, positions.getOrDefault(plan.newPosition(), start));
            positions.put(plan.newPosition(), Math.min(1, now + (1 - now) * (.045 * learn + .015 * matchShare)));
        }
        double foot = plan.weakFoot() ? t.weakFoot() + (1 - t.weakFoot()) * .008 * learn : t.weakFoot();
        double trait = plan.trait() == null ? 0 : Math.min(1, t.traitWork() + .035 * learn);

        // The match engine has already charged the match to the player's condition; only the load history needs it.
        Workload after = w.day(load, recovery, t.attributes(), t.age());
        if (matchMinutes > 0) after = new Workload(after.acute() + .25 * matchShare, after.chronic() + .069 * matchShare, after.condition(), after.daysSinceInjury(), after.pastInjuries());
        if (hurt != null) after = after.injured();
        return new Outcome(new Trainee(t.id(), t.age(), t.position(), change.attributes(), t.potential(), t.professionalism(), after, u, change.progress(), positions, foot, trait, t.injured() || hurt != null),
                planned == 0 ? 1 : attended / planned, load + matchShare, hurt, Math.min(1, bonding));
    }
}
