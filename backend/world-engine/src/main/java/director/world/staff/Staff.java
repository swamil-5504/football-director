package director.world.staff;

import director.world.staff.Employee.*;
import director.world.training.*;

import java.util.*;

/** What a group of people can do together. */
public record Staff(List<Employee> people) {
    public Staff { people = List.copyOf(people); }

    /** For clubs whose staff are not known by name, by the standing of the club. */
    public static double usual(double reputation) { return Math.clamp((reputation - 50) / 38, .1, .95); }

    /** Those who lead training. Without any, the players train with little guidance. */
    public List<Coach> coaches() { return people.stream().filter(p -> p.role().coaches()).map(Employee::coach).toList(); }

    private double team(Role role, Skill skill) {
        double[] v = people.stream().filter(p -> p.role() == role).mapToDouble(p -> p.at(skill)).toArray();
        if (v.length == 0) return .1;
        // The best one leads. More people help, a little.
        return Math.clamp(.8 * Arrays.stream(v).max().orElseThrow() + .2 * Arrays.stream(v).sum() / role.places, 0, 1);
    }

    public double medical() { return team(Role.PHYSIO, Skill.MEDICAL); }

    public double analysis() { return team(Role.ANALYST, Skill.ANALYSIS); }

    public double judging() { return team(Role.SCOUT, Skill.JUDGING); }

    /**
     * Days by which an absence changes per day of treatment: up to a fifth faster with excellent physiotherapists, a little slower without.
     *
     * @return positive if players come back earlier
     */
    public double treatment() { return Math.clamp(.4 * (medical() - .5), -.15, .2); }

    /** What scouts believe a player can become. Good scouts are close; the same scouts always say the same. */
    public double potential(double ability, double potential, int age, long seed) {
        double error = (1 - judging()) * (age <= 19 ? 7 : age <= 23 ? 5 : 2.5) * Math.clamp(new SplittableRandom(seed).nextGaussian(), -2, 2);
        return Math.clamp(potential + error, ability, 99);
    }

    public record Area(String name, double quality, double usual, String effect) {}

    /** @param usual level of a club of this standing */
    public List<Area> areas(double usual) {
        var c = coaches();
        return List.of(new Area("Technical training", Coach.quality(c, SessionType.PASSING_DRILLS), usual, "How much players learn from technical sessions"), new Area("Tactical training", Coach.quality(c, SessionType.BUILD_UP_PLAY), usual, "How quickly the team understands your tactic"),
                new Area("Physical training", Coach.quality(c, SessionType.STRENGTH_WORK), usual, "How much players gain from physical sessions"), new Area("Goalkeeping", Coach.quality(c, SessionType.GOALKEEPING_WORK), usual, "Development of goalkeepers"),
                new Area("Young players", Coach.youth(c), usual, "Development of players under 22"), new Area("Medical care", medical(), usual, "How quickly injured players return"),
                new Area("Opposition analysis", analysis(), usual, "How much your reports reveal and how reliable they are"), new Area("Scouting", judging(), usual, "How closely scouts judge a player's potential"));
    }

    /** What the assistant would change first, with the reason; empty if nothing stands out. */
    public Optional<String> advice(double usual) {
        for (Role r : Role.values()) if (people.stream().noneMatch(p -> p.role() == r)) return Optional.of("You have no " + r.label.toLowerCase() + ".");
        return areas(usual).stream().filter(a -> a.quality < usual - .08).min(Comparator.comparingDouble(a -> a.quality - usual)).map(a -> a.name + " is below the level of similar clubs.");
    }
}
