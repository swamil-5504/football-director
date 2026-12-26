package director.world.youth;

import director.domain.*;
import director.world.squad.*;

import java.util.*;

/** Rules for young players and for the end of careers. Quality runs 0-1. */
public final class Academy {
    private Academy() {}

    /** Someone who has just joined. Names are chosen elsewhere. */
    public record Talent(int age, Position position, String foot, int height, double ability, double potential, Attributes attributes) {}

    private static final Position[] WANTED = {Position.GK, Position.CB, Position.CB, Position.LB, Position.RB, Position.DM, Position.CM, Position.CM, Position.AM, Position.LW, Position.RW, Position.ST, Position.ST};

    /** How good a new group will be: buildings, coaches and the pull of the club's name. */
    public static double quality(double facilities, double coaching, double standing) { return Math.clamp(.4 * facilities + .3 * coaching + .3 * standing, 0, 1); }

    public static Talent talent(double quality, int age, SplittableRandom r) {
        Position p = WANTED[r.nextInt(WANTED.length)];
        // Most never make it; now and then one stands out, more often at a good academy.
        double potential = Math.clamp(50 + 16 * quality + 8.5 * r.nextGaussian(), 40, 93);
        double ability = Math.max(30, potential - 9 - 6 * r.nextDouble() - 2.2 * (19 - age) - .35 * Math.max(0, potential - 65));
        int height = (p == Position.GK || p == Position.CB ? 187 : p == Position.ST ? 183 : 177) + r.nextInt(-6, 7);
        Attributes a = AttributeEstimator.estimate(ability, p, age, height, r.nextLong());
        return new Talent(age, p, p == Position.LB || p == Position.LW ? "LEFT" : r.nextDouble() < .8 ? "RIGHT" : "LEFT", height, Ability.in(a, p), Math.max(potential, Ability.in(a, p)), a);
    }

    /** What the youth coaches expect a player to become. They see more every year. */
    public static double judged(double ability, double potential, double coaching, double years, long seed) {
        double error = (1.05 - coaching) * 7 * Math.max(.25, 1 - .3 * years) * Math.clamp(new SplittableRandom(seed).nextGaussian(), -2, 2);
        return Math.clamp(potential + error, ability, 99);
    }

    /** Weekly wage a prospect asks for. @param fair usual wage for the present ability */
    public static int wage(int fair, double ability, double potential) { return (int) (Math.ceil(Math.max(250, fair * (.8 + .035 * Math.clamp(potential - ability - 8, 0, 25))) / 50) * 50); }

    /** @param level average of the club's best fourteen */
    public static boolean readyForFirstTeam(double ability, double potential, int age, double level) { return ability >= level - 9 || age >= 18 && potential >= level - 1 && ability >= level - 18; }

    /** Chance that a player ends the career in the coming summer. */
    public static double retires(int ageInSummer, boolean keeper, double ability, boolean withoutClub) {
        int years = ageInSummer - (keeper ? 36 : 33);
        double p = years < 0 ? 0 : Math.min(.95, .08 + .15 * years);
        if (ability >= 80) p *= .6;
        if (withoutClub) p = Math.max(p * 1.8, ageInSummer >= 30 ? .35 : ageInSummer >= 26 ? .15 : .05);
        return Math.min(.97, p);
    }
}
