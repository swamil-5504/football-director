package director.world.squad;

import director.domain.*;

import java.util.*;

/**
 * Estimates attributes for players whose sources do not provide them. Deterministic per player, and always stored
 * and shown as estimates: these are not verified data.
 */
public final class AttributeEstimator {
    private AttributeEstimator() {}

    /** Steps in the strength of the top divisions, after UEFA's country ranking. */
    private static final Set<String> BIG = Set.of("Germany", "Spain", "Italy", "France"), STRONG = Set.of("Netherlands", "Portugal", "Belgium", "Turkey");

    /**
     * Rough current ability from public signals: how widely documented a player is, international caps, age and
     * the level of the club.
     */
    public static double ability(int wikiLinks, int caps, int age, int tier, String country) {
        int step = country.equals("England") ? 0 : BIG.contains(country) ? 1 : STRONG.contains(country) ? 2 : 3;
        double fame = Math.log(1 + wikiLinks);
        double v = 53 + 6.0 * fame + Math.min(3, caps / 25.0);
        v += tier == 1 ? new double[]{1.5, .5, -2, -4}[step] : step == 0 ? -1 : -2;
        if (age > 31) v -= (age - 31) * 1.1; // fame outlasts legs
        if (age < 20) v -= (20 - age) * 1.2;
        double floor = tier == 1 ? new double[]{64, 64, 60.5, 57.5}[step] : 58;
        return Math.clamp(v < floor ? floor - (floor - v) * .35 : v, 50, 89);
    }

    public static double potential(double ability, int age, long seed) {
        if (age >= 28) return ability;
        var r = new SplittableRandom(seed ^ 0x5DEECE66DL);
        return Math.clamp(ability + (28 - age) * (.55 + .35 * r.nextDouble()) + r.nextGaussian(), ability, 95);
    }

    public static Attributes estimate(double ability, Position pos, int age, Integer heightCm, long seed) {
        var r = new SplittableRandom(seed * 0x9E3779B97F4A7C15L + 17);
        Map<Attr, Double> raw = new EnumMap<>(Attr.class);
        for (Attr a : Attr.values()) raw.put(a, ability + bias(pos, a) + r.nextGaussian() * 4.5);
        // A player type: some are quick and direct, some technical, some physical.
        double pace = r.nextGaussian() * 4, craft = r.nextGaussian() * 3, engine = r.nextGaussian() * 3;
        double old = Math.max(0, age - 30) * 1.3, young = Math.max(0, 22 - age) * 1.2;
        shift(raw, pace - old, Attr.ACCELERATION, Attr.SPRINT_SPEED, Attr.AGILITY);
        shift(raw, craft, Attr.TECHNIQUE, Attr.FIRST_TOUCH, Attr.VISION, Attr.PASSING, Attr.DRIBBLING);
        shift(raw, engine - old * .8, Attr.STAMINA, Attr.WORK_RATE, Attr.NATURAL_FITNESS);
        shift(raw, old * .5 - young, Attr.DECISIONS, Attr.ANTICIPATION, Attr.COMPOSURE, Attr.CONCENTRATION, Attr.POSITIONING, Attr.LEADERSHIP);
        if (heightCm != null) {
            double h = (heightCm - 182) * .7;
            shift(raw, h, Attr.HEADING, Attr.JUMPING, Attr.AERIAL_REACH);
            shift(raw, h * .4, Attr.STRENGTH);
            shift(raw, -h * .35, Attr.AGILITY, Attr.BALANCE);
        }
        Map<Attr, Integer> m = round(raw);
        // Re-centre so that the position rating equals the ability asked for.
        for (int i = 0; i < 3; i++) {
            double off = ability - Ability.in(Attributes.of(m), pos);
            for (Attr a : raw.keySet()) if (pos == Position.GK == (a.group == Attr.Group.GOALKEEPING) || a.group == Attr.Group.MENTAL) raw.merge(a, off, Double::sum);
            m = round(raw);
        }
        return Attributes.of(m);
    }

    private static void shift(Map<Attr, Double> m, double by, Attr... attrs) { for (Attr a : attrs) m.merge(a, by, Double::sum); }

    private static Map<Attr, Integer> round(Map<Attr, Double> raw) {
        Map<Attr, Integer> m = new EnumMap<>(Attr.class);
        raw.forEach((k, v) -> m.put(k, (int) Math.round(Math.clamp(v, 5, 97))));
        return m;
    }

    /** How a position's typical attributes differ from the player's overall level. */
    public static int bias(Position pos, Attr a) {
        if (a.group == Attr.Group.GOALKEEPING) return pos == Position.GK ? 0 : -60;
        if (pos == Position.GK) return a.group == Attr.Group.PHYSICAL ? -10 : a.group == Attr.Group.MENTAL && a != Attr.OFF_THE_BALL && a != Attr.WORK_RATE ? -2 : a == Attr.PASSING || a == Attr.FIRST_TOUCH ? -18 : -45;
        double d = pos.depth();
        return switch (a) {
            case TACKLING, MARKING, DEFENSIVE_AWARENESS -> d < 1 ? 4 : d < 2 ? 3 : d < 3 ? -6 : -28;
            case POSITIONING -> d < 2 ? 3 : d < 3 ? -3 : -20;
            case FINISHING -> d < 1 ? -32 : d < 2 ? -20 : d < 3 ? -9 : d < 4 ? 0 : 6;
            case LONG_SHOTS -> d < 1 ? -25 : d < 3 ? -4 : 0;
            case DRIBBLING, OFF_THE_BALL -> pos == Position.CB ? -22 : d < 2 ? -8 : d < 3 ? -2 : 4;
            case CROSSING -> pos == Position.CB || pos == Position.ST ? -20 : pos.lane() != 0 ? 3 : -6;
            case PASSING, VISION, TECHNIQUE, FIRST_TOUCH -> pos == Position.CB ? -8 : d < 1 ? -4 : d < 4 ? 4 : -2;
            case HEADING, STRENGTH, JUMPING -> pos == Position.CB ? 7 : pos == Position.ST ? 1 : -10;
            case ACCELERATION, SPRINT_SPEED, AGILITY -> pos == Position.CB ? -8 : pos.lane() != 0 ? 5 : 0;
            case SET_PIECES, PENALTIES -> -10;
            case LEADERSHIP -> -6;
            default -> 0;
        };
    }
}
