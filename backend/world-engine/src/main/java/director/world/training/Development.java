package director.world.training;

import director.domain.Attr;
import director.domain.Attributes;
import director.domain.Position;
import director.tactics.understanding.RoleSuitability;
import director.world.squad.Ability;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** How attributes change. Growth needs age, room to improve, work and matches together; it comes in fractions of a point. */
final class Development {
    private Development() {}

    /** Points per day an attribute gains from full-time, well-coached work at the best age with plenty of room. */
    private static final double PACE = .042;

    static double ageFactor(int age, Attr.Group g) {
        double[] peak = switch (g) { case PHYSICAL -> new double[]{17, 23, 28}; case TECHNICAL -> new double[]{17, 24, 31}; default -> new double[]{18, 27, 34}; };
        if (age <= peak[0]) return 1;
        if (age <= peak[1]) return 1 - .45 * (age - peak[0]) / (peak[1] - peak[0]);
        return Math.max(0, .55 * (1 - (age - peak[1]) / (peak[2] - peak[1])));
    }

    /** Points per day lost to age, softened by staying fit. */
    static double decline(int age, Attr a, double fitness) {
        double from = a.group == Attr.Group.PHYSICAL ? 30 : a.group == Attr.Group.TECHNICAL ? 33 : 35;
        if (a == Attr.NATURAL_FITNESS) from = 32;
        return age <= from ? 0 : Math.min(.012, .0022 * (age - from)) * (1.3 - .6 * fitness);
    }

    /** Share of the day's work that reached each attribute; everything gets a little from being a professional. */
    static Map<Attr, Double> work(List<Session> sessions, List<Coach> staff, Position p, DevelopmentPlan plan) {
        var w = new EnumMap<Attr, Double>(Attr.class);
        boolean keeper = p == Position.GK;
        for (Session s : sessions) {
            if (s.type().category == SessionType.Category.RECOVERY) continue;
            if (s.type() == SessionType.GOALKEEPING_WORK && !keeper) continue;
            double q = s.dose() * (.45 + .9 * Coach.quality(staff, s.type()));
            for (Attr a : s.type().attributes) w.merge(a, q * 2.2 / s.type().attributes.size() * (.6 + .1 * s.type().attributes.size()), Double::sum);
            for (Attr a : Ability.keyAttributes(p)) w.merge(a, q * .16, Double::sum);
            if (s.type() == SessionType.INDIVIDUAL_WORK && plan.aims() > 0) {
                double share = q * 2.4 / plan.aims();
                for (Attr a : plan.attributes()) w.merge(a, share / plan.attributes().size(), Double::sum);
                if (plan.role() != null) for (Attr a : RoleSuitability.needs(plan.role()).essential()) w.merge(a, share / RoleSuitability.needs(plan.role()).essential().size(), Double::sum);
            }
        }
        return w;
    }

    record Change(Attributes attributes, Map<Attr, Double> progress) {}

    static Change day(Trainee t, Map<Attr, Double> work, double matchShare, List<Coach> staff, DevelopmentPlan plan) {
        double ability = Ability.in(t.attributes(), t.position()), room = t.potential() - ability;
        double open = Math.clamp(room / 12, 0, 1.25);
        double fitness = Math.clamp((t.attributes().get(Attr.NATURAL_FITNESS) - 30) / 60.0, 0, 1);
        double personal = (.5 + .8 * t.professionalism() + (plan.mentor() ? .12 : 0)) * (t.age() < 21 ? .75 + .5 * Coach.youth(staff) : 1);
        // Tired or injured players gain little, and players need matches to turn training into ability.
        double body = t.injured() ? .1 : Math.clamp(1.15 - 1.8 * t.workload().fatigue(), .2, 1);
        var progress = new EnumMap<Attr, Double>(Attr.class);
        progress.putAll(t.progress());
        Attributes at = t.attributes();
        for (Attr a : Attr.values()) {
            if (a.group == Attr.Group.GOALKEEPING && t.position() != Position.GK) continue;
            double done = work.getOrDefault(a, 0.0) + 1.3 * matchShare * (Ability.keyAttributes(t.position()).contains(a) ? 1 : .3);
            // The last points of an attribute are the hardest.
            double v = PACE * done * ageFactor(t.age(), a.group) * open * personal * body * Math.clamp((100 - at.get(a)) / 35.0, .15, 1.1);
            if (a.group == Attr.Group.MENTAL) v *= .7 + .5 * Coach.mental(staff);
            v -= decline(t.age(), a, fitness);
            double p = progress.getOrDefault(a, 0.0) + v;
            if (p >= 1 || p <= -1) { at = at.with(a, at.get(a) + (int) p); p -= (int) p; }
            if (p != 0) progress.put(a, p); else progress.remove(a);
        }
        return new Change(at, progress);
    }
}
