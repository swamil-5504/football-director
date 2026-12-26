package director.world.training;

import java.util.List;

/** Coaching abilities, 0-1. */
public record Coach(long id, String name, double technical, double tactical, double physical, double mental, double goalkeeping, double youth) {
    double at(SessionType.Category c, boolean keepers) {
        return switch (c) {
            case TECHNICAL -> technical; case TACTICAL, TEAM -> tactical; case PHYSICAL, RECOVERY -> physical;
            case SPECIALIST -> keepers ? goalkeeping : .5 * technical + .5 * mental;
        };
    }

    /** The best coach leads, the others help; nobody can replace a missing specialist. An empty staff is poor, not useless. */
    public static double quality(List<Coach> staff, SessionType type) {
        boolean keepers = type == SessionType.GOALKEEPING_WORK;
        double[] v = staff.stream().mapToDouble(c -> c.at(type.category, keepers)).sorted().toArray();
        if (v.length == 0) return .15;
        double best = v[v.length - 1], rest = 0;
        for (double x : v) rest += x / v.length;
        return .7 * best + .3 * rest;
    }

    public static double youth(List<Coach> staff) { return staff.stream().mapToDouble(Coach::youth).max().orElse(.15); }

    public static double mental(List<Coach> staff) { return staff.stream().mapToDouble(Coach::mental).max().orElse(.15); }
}
