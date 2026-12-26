package director.tactics.understanding;

import static director.domain.Attr.*;

import director.domain.Attr;
import director.domain.Attributes;
import director.domain.Position;
import director.domain.Role;
import director.domain.TacticSlot;

import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Whether a player has the tools for a role.
 *
 * @param score    0-1 overall fit including position
 * @param ability  0-1 from the role's own attributes only
 * @param position 0-1 how natural the position is
 * @param gaps     role attributes below the standard asked for, most important first
 */
public record RoleSuitability(double score, double ability, double position, List<Gap> gaps) {
    public record Gap(Attr attribute, int value, int wanted, boolean essential) {}

    /** Essential attributes count three times as much as useful ones. */
    public record Needs(List<Attr> essential, List<Attr> useful) {}

    private static final Map<Role, Needs> NEEDS = new EnumMap<>(Role.class);

    private static List<Attr> l(Attr... a) { return List.of(a); }

    private static void r(Role r, List<Attr> essential, List<Attr> useful) { NEEDS.put(r, new Needs(essential, useful)); }

    static {
        r(Role.GOALKEEPER, l(REFLEXES, HANDLING, GK_POSITIONING), l(ONE_ON_ONES, AERIAL_REACH, COMMAND_OF_AREA, COMMUNICATION, CONCENTRATION));
        r(Role.SWEEPER_KEEPER, l(REFLEXES, ONE_ON_ONES, GK_POSITIONING, ANTICIPATION), l(HANDLING, DISTRIBUTION, ACCELERATION, DECISIONS, COMPOSURE));
        r(Role.BALL_PLAYING_GK, l(REFLEXES, DISTRIBUTION, GK_POSITIONING, COMPOSURE), l(HANDLING, PASSING, FIRST_TOUCH, DECISIONS, VISION));

        r(Role.CENTRE_BACK, l(MARKING, TACKLING, DEFENSIVE_AWARENESS, POSITIONING), l(HEADING, STRENGTH, JUMPING, CONCENTRATION, ANTICIPATION));
        r(Role.BALL_PLAYING_DEFENDER, l(PASSING, COMPOSURE, DEFENSIVE_AWARENESS, POSITIONING), l(MARKING, TACKLING, VISION, FIRST_TOUCH, DECISIONS, HEADING));
        r(Role.STOPPER, l(TACKLING, AGGRESSION, ANTICIPATION, STRENGTH), l(MARKING, HEADING, JUMPING, DEFENSIVE_AWARENESS, ACCELERATION));
        r(Role.COVER, l(ANTICIPATION, POSITIONING, DEFENSIVE_AWARENESS, SPRINT_SPEED), l(MARKING, TACKLING, CONCENTRATION, DECISIONS, ACCELERATION));
        r(Role.WIDE_CENTRE_BACK, l(DEFENSIVE_AWARENESS, TACKLING, STAMINA, PASSING), l(DRIBBLING, CROSSING, SPRINT_SPEED, MARKING, WORK_RATE));
        r(Role.FULL_BACK, l(DEFENSIVE_AWARENESS, TACKLING, STAMINA), l(MARKING, POSITIONING, CROSSING, SPRINT_SPEED, WORK_RATE, TEAMWORK));
        r(Role.WING_BACK, l(STAMINA, CROSSING, SPRINT_SPEED, WORK_RATE), l(DRIBBLING, ACCELERATION, TACKLING, OFF_THE_BALL, DEFENSIVE_AWARENESS));
        r(Role.INVERTED_FULL_BACK, l(PASSING, DECISIONS, POSITIONING, DEFENSIVE_AWARENESS), l(FIRST_TOUCH, ANTICIPATION, COMPOSURE, TACKLING, TEAMWORK, CONCENTRATION));
        r(Role.INVERTED_WING_BACK, l(PASSING, DECISIONS, FIRST_TOUCH, POSITIONING), l(VISION, STAMINA, TECHNIQUE, COMPOSURE, ANTICIPATION, DEFENSIVE_AWARENESS, TEAMWORK));

        r(Role.DEFENSIVE_MIDFIELDER, l(DEFENSIVE_AWARENESS, POSITIONING, TACKLING), l(ANTICIPATION, PASSING, DECISIONS, STAMINA, CONCENTRATION));
        r(Role.ANCHOR, l(POSITIONING, DEFENSIVE_AWARENESS, CONCENTRATION, ANTICIPATION), l(TACKLING, MARKING, STRENGTH, DECISIONS, TEAMWORK));
        r(Role.HALF_BACK, l(POSITIONING, DEFENSIVE_AWARENESS, DECISIONS, PASSING), l(MARKING, TACKLING, CONCENTRATION, ANTICIPATION, COMPOSURE, HEADING));
        r(Role.DEEP_LYING_PLAYMAKER, l(PASSING, VISION, DECISIONS, FIRST_TOUCH), l(TECHNIQUE, COMPOSURE, ANTICIPATION, TEAMWORK, POSITIONING));
        r(Role.REGISTA, l(PASSING, VISION, TECHNIQUE, FIRST_TOUCH), l(DECISIONS, COMPOSURE, OFF_THE_BALL, DRIBBLING, BALANCE));
        r(Role.SEGUNDO_VOLANTE, l(STAMINA, OFF_THE_BALL, TACKLING, WORK_RATE), l(FINISHING, LONG_SHOTS, PASSING, SPRINT_SPEED, DEFENSIVE_AWARENESS, ANTICIPATION));
        r(Role.BOX_TO_BOX, l(STAMINA, WORK_RATE, TACKLING, OFF_THE_BALL), l(PASSING, NATURAL_FITNESS, FINISHING, TEAMWORK, STRENGTH, DECISIONS));
        r(Role.BALL_WINNER, l(TACKLING, WORK_RATE, AGGRESSION, STAMINA), l(ANTICIPATION, DEFENSIVE_AWARENESS, TEAMWORK, STRENGTH, ACCELERATION));
        r(Role.MEZZALA, l(OFF_THE_BALL, PASSING, TECHNIQUE, DRIBBLING), l(VISION, STAMINA, DECISIONS, FIRST_TOUCH, LONG_SHOTS, ACCELERATION));
        r(Role.CARRILERO, l(STAMINA, POSITIONING, TEAMWORK, DEFENSIVE_AWARENESS), l(PASSING, TACKLING, DECISIONS, CONCENTRATION, WORK_RATE));
        r(Role.CENTRAL_MIDFIELDER, l(PASSING, DECISIONS, TEAMWORK), l(FIRST_TOUCH, STAMINA, TACKLING, WORK_RATE, POSITIONING, VISION));

        r(Role.ADVANCED_PLAYMAKER, l(VISION, PASSING, TECHNIQUE, FIRST_TOUCH), l(DECISIONS, COMPOSURE, DRIBBLING, OFF_THE_BALL, AGILITY));
        r(Role.ATTACKING_MIDFIELDER, l(FIRST_TOUCH, OFF_THE_BALL, PASSING, TECHNIQUE), l(LONG_SHOTS, FINISHING, DRIBBLING, DECISIONS, COMPOSURE));
        r(Role.TREQUARTISTA, l(TECHNIQUE, VISION, DRIBBLING, FIRST_TOUCH), l(PASSING, OFF_THE_BALL, COMPOSURE, FINISHING, BALANCE));
        r(Role.SHADOW_STRIKER, l(OFF_THE_BALL, FINISHING, ACCELERATION, ANTICIPATION), l(FIRST_TOUCH, COMPOSURE, WORK_RATE, DRIBBLING, STAMINA));
        r(Role.WINGER, l(CROSSING, DRIBBLING, ACCELERATION, SPRINT_SPEED), l(AGILITY, TECHNIQUE, STAMINA, OFF_THE_BALL, FIRST_TOUCH));
        r(Role.INSIDE_FORWARD, l(OFF_THE_BALL, FINISHING, DRIBBLING, ACCELERATION), l(FIRST_TOUCH, SPRINT_SPEED, COMPOSURE, TECHNIQUE, AGILITY));
        r(Role.INVERTED_WINGER, l(DRIBBLING, TECHNIQUE, PASSING, ACCELERATION), l(LONG_SHOTS, VISION, AGILITY, CROSSING, FIRST_TOUCH, DECISIONS));
        r(Role.WIDE_PLAYMAKER, l(VISION, PASSING, TECHNIQUE, FIRST_TOUCH), l(DECISIONS, DRIBBLING, COMPOSURE, CROSSING, TEAMWORK));

        r(Role.ADVANCED_FORWARD, l(FINISHING, OFF_THE_BALL, ACCELERATION, COMPOSURE), l(SPRINT_SPEED, FIRST_TOUCH, DRIBBLING, ANTICIPATION, TECHNIQUE));
        r(Role.PRESSING_FORWARD, l(WORK_RATE, STAMINA, AGGRESSION, TEAMWORK), l(FINISHING, ACCELERATION, ANTICIPATION, STRENGTH, DETERMINATION));
        r(Role.COMPLETE_FORWARD, l(FINISHING, FIRST_TOUCH, OFF_THE_BALL, STRENGTH), l(HEADING, PASSING, DRIBBLING, COMPOSURE, TECHNIQUE, ACCELERATION));
        r(Role.TARGET_FORWARD, l(STRENGTH, HEADING, JUMPING, FIRST_TOUCH), l(BALANCE, FINISHING, TEAMWORK, AGGRESSION, COMPOSURE));
        r(Role.DEEP_LYING_FORWARD, l(FIRST_TOUCH, PASSING, TECHNIQUE, DECISIONS), l(VISION, FINISHING, COMPOSURE, OFF_THE_BALL, STRENGTH, TEAMWORK));
        r(Role.FALSE_NINE, l(FIRST_TOUCH, PASSING, VISION, DRIBBLING), l(TECHNIQUE, OFF_THE_BALL, DECISIONS, FINISHING, AGILITY, COMPOSURE));
        r(Role.POACHER, l(FINISHING, OFF_THE_BALL, ANTICIPATION, COMPOSURE), l(ACCELERATION, FIRST_TOUCH, HEADING, CONCENTRATION));
    }

    public static Needs needs(Role r) { return NEEDS.get(r); }

    /** @param standard the attribute level this team should expect, e.g. the squad's or division's average for the role */
    public static RoleSuitability of(Attributes a, Position natural, TacticSlot slot, int standard) {
        Needs n = NEEDS.get(slot.role());
        double sum = 0, weight = 0, worst = 100;
        for (Attr x : n.essential()) { sum += 3 * a.get(x); weight += 3; worst = Math.min(worst, a.get(x)); }
        for (Attr x : n.useful()) { sum += a.get(x); weight++; }
        // One missing essential cannot be fully covered by excellence elsewhere.
        double ability = Learner.scale(.75 * sum / weight + .25 * worst);
        double position = natural.familiarityWith(slot.position());
        var gaps = new java.util.ArrayList<Gap>();
        for (Attr x : n.essential()) if (a.get(x) < standard) gaps.add(new Gap(x, a.get(x), standard, true));
        for (Attr x : n.useful()) if (a.get(x) < standard - 5) gaps.add(new Gap(x, a.get(x), standard - 5, false));
        gaps.sort(Comparator.comparing(Gap::essential).reversed().thenComparing(g -> g.value() - g.wanted()));
        return new RoleSuitability(ability * (.6 + .4 * position), ability, position, List.copyOf(gaps));
    }
}
