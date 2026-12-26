package director.world.staff;

import director.world.training.Coach;

import java.util.*;
import java.util.random.RandomGenerator;

/** Someone who works behind the team. Skills run 0-1. */
public record Employee(long id, String name, int age, Role role, Map<Skill, Double> skills, double ambition) {

    public enum Skill { TECHNICAL, TACTICAL, PHYSICAL, MENTAL, GOALKEEPING, YOUTH, MEDICAL, JUDGING, ANALYSIS }

    public enum Role {
        ASSISTANT("Assistant manager", 1, Skill.TACTICAL, Skill.MENTAL), COACH("Coach", 3, Skill.TECHNICAL, Skill.TACTICAL), GOALKEEPING_COACH("Goalkeeping coach", 1, Skill.GOALKEEPING), FITNESS_COACH("Fitness coach", 1, Skill.PHYSICAL),
        YOUTH_COACH("Youth coach", 1, Skill.YOUTH), PHYSIO("Physiotherapist", 2, Skill.MEDICAL), SCOUT("Scout", 3, Skill.JUDGING), ANALYST("Analyst", 2, Skill.ANALYSIS);

        public final String label;
        /** Places in the staff. */
        public final int places;
        public final List<Skill> needs;

        Role(String label, int places, Skill... needs) { this.label = label; this.places = places; this.needs = List.of(needs); }

        boolean coaches() { return ordinal() <= YOUTH_COACH.ordinal(); }
    }

    public Employee { skills = Map.copyOf(skills); }

    public double at(Skill s) { return skills.getOrDefault(s, .1); }

    /** How good they are at their own job. */
    public double level() { return role.needs.stream().mapToDouble(this::at).average().orElse(.1); }

    /** Specialists are strong in their own field and ordinary elsewhere. @param level 0-1 usual for clubs that would employ them */
    public static Employee create(long id, String name, Role role, double level, RandomGenerator r) {
        double own = level - .02 + .07 * r.nextGaussian();
        Map<Skill, Double> m = new EnumMap<>(Skill.class);
        for (Skill s : Skill.values()) {
            boolean mine = role.needs.contains(s), related = role.coaches() && s.ordinal() <= Skill.YOUTH.ordinal();
            m.put(s, Math.clamp(mine ? own + .04 * r.nextGaussian() : related ? own - .18 + .08 * r.nextGaussian() : .15 + .08 * r.nextGaussian(), .05, .98));
        }
        return new Employee(id, name, (int) Math.clamp(46 + 9 * r.nextGaussian(), 27, 68), role, m, Math.clamp(.5 + .2 * r.nextGaussian(), 0, 1));
    }

    /** Usual weekly wage in euros. */
    public int fairWage() { return (int) (Math.round(200 * Math.exp(2.9 * level()) / 50) * 50); }

    public enum Verdict { ACCEPT, WANTS_MORE, REFUSES }

    public record Answer(Verdict verdict, int wage, String reason) {}

    /** @param club 0-1 standing of the club, @param mine whether they already work there */
    public Answer consider(int wage, int years, double club, boolean mine) {
        double step = level() - club;
        if (!mine && step > .15 + .15 * (1 - ambition)) return new Answer(Verdict.REFUSES, 0, "They want to work at a bigger club.");
        // A step up is worth something, a step down costs extra.
        double want = fairWage() * (1 + Math.clamp(step * (1 + ambition), -.12, .5)) * (years == 1 ? 1.05 : 1);
        int ask = (int) (Math.ceil(want / 50) * 50);
        return wage >= ask ? new Answer(Verdict.ACCEPT, wage, mine ? "They are happy to stay." : "They look forward to the job.") : new Answer(Verdict.WANTS_MORE, ask, "They expect a better wage.");
    }

    Coach coach() { return new Coach(id, name, at(Skill.TECHNICAL), at(Skill.TACTICAL), at(Skill.PHYSICAL), at(Skill.MENTAL), at(Skill.GOALKEEPING), at(Skill.YOUTH)); }
}
