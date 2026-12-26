package director.world.training;

import static director.domain.Attr.*;
import static director.tactics.understanding.Area.*;

import director.domain.Attr;
import director.tactics.understanding.Area;

import java.util.List;

/** What can be trained. Load is relative to a full match (1) for an hour at full intensity; risk is relative to ordinary training. */
public enum SessionType {
    PASSING_DRILLS(Category.TECHNICAL, .40, .8, l(PASSING, VISION, TECHNIQUE), t()),
    FIRST_TOUCH_DRILLS(Category.TECHNICAL, .35, .7, l(FIRST_TOUCH, TECHNIQUE, BALANCE), t()),
    SHOOTING(Category.TECHNICAL, .45, 1.1, l(FINISHING, LONG_SHOTS, COMPOSURE), t()),
    CROSSING_DRILLS(Category.TECHNICAL, .45, 1, l(CROSSING, TECHNIQUE, HEADING), t()),
    DRIBBLING_DRILLS(Category.TECHNICAL, .50, 1.2, l(DRIBBLING, AGILITY, BALANCE), t()),
    BALL_RETENTION(Category.TECHNICAL, .55, 1, l(FIRST_TOUCH, PASSING, DECISIONS, COMPOSURE), t(BUILD_UP)),

    BUILD_UP_PLAY(Category.TACTICAL, .40, .7, l(PASSING, DECISIONS, COMPOSURE), t(BUILD_UP, FORMATION)),
    HIGH_PRESS(Category.TACTICAL, .70, 1.3, l(WORK_RATE, ANTICIPATION, TEAMWORK), t(PRESSING_TRIGGERS, DEFENSIVE_LINE)),
    MID_BLOCK(Category.TACTICAL, .45, .8, l(POSITIONING, CONCENTRATION, TEAMWORK), t(DEFENSIVE_SHAPE, FORMATION)),
    LOW_BLOCK(Category.TACTICAL, .40, .8, l(MARKING, POSITIONING, DEFENSIVE_AWARENESS), t(DEFENSIVE_SHAPE, DEFENSIVE_LINE)),
    DEFENSIVE_TRANSITIONS(Category.TACTICAL, .65, 1.2, l(ANTICIPATION, WORK_RATE, TACKLING), t(TRANSITIONS, PRESSING_TRIGGERS)),
    ATTACKING_TRANSITIONS(Category.TACTICAL, .60, 1.2, l(OFF_THE_BALL, DECISIONS, VISION), t(TRANSITIONS, COUNTER_ATTACK)),
    POSITIONAL_PLAY(Category.TACTICAL, .45, .8, l(OFF_THE_BALL, DECISIONS, FIRST_TOUCH), t(ROTATIONS, ATTACKING_SHAPE)),
    COUNTER_ATTACKING(Category.TACTICAL, .60, 1.2, l(OFF_THE_BALL, PASSING, ANTICIPATION), t(COUNTER_ATTACK, TRANSITIONS)),

    STRENGTH_WORK(Category.PHYSICAL, .55, 1, l(STRENGTH, JUMPING, BALANCE), t()),
    SPEED_WORK(Category.PHYSICAL, .60, 1.8, l(SPRINT_SPEED, ACCELERATION), t()),
    ENDURANCE(Category.PHYSICAL, .80, 1.2, l(STAMINA, NATURAL_FITNESS, WORK_RATE), t()),
    AGILITY_WORK(Category.PHYSICAL, .50, 1.3, l(AGILITY, BALANCE, ACCELERATION), t()),
    CONDITIONING(Category.PHYSICAL, .70, 1.1, l(STAMINA, STRENGTH, NATURAL_FITNESS), t()),

    TEAM_BUILDING(Category.TEAM, .10, .2, l(TEAMWORK), t()),
    TEAM_SHAPE(Category.TEAM, .35, .6, l(TEAMWORK, POSITIONING, CONCENTRATION), t(FORMATION, DEFENSIVE_SHAPE, ATTACKING_SHAPE)),
    OPPONENT_PREPARATION(Category.TEAM, .30, .6, l(DECISIONS, ANTICIPATION), t(DEFENSIVE_SHAPE, PRESSING_TRIGGERS, BUILD_UP)),
    TACTICAL_MEETING(Category.TEAM, 0, 0, l(), t(FORMATION, DEFENSIVE_SHAPE, ATTACKING_SHAPE, PRESSING_TRIGGERS, DEFENSIVE_LINE, BUILD_UP, COUNTER_ATTACK, ROTATIONS, TRANSITIONS)),

    GOALKEEPING_WORK(Category.SPECIALIST, .45, .9, l(REFLEXES, HANDLING, GK_POSITIONING, ONE_ON_ONES, AERIAL_REACH, COMMAND_OF_AREA), t()),
    SET_PIECE_PRACTICE(Category.SPECIALIST, .25, .6, l(Attr.SET_PIECES, PENALTIES, HEADING), t(Area.SET_PIECES)),
    INDIVIDUAL_WORK(Category.SPECIALIST, .35, .7, l(), t()),

    RECOVERY(Category.RECOVERY, 0, 0, l(), t()),
    REST(Category.RECOVERY, 0, 0, l(), t());

    public enum Category { TECHNICAL, TACTICAL, PHYSICAL, TEAM, SPECIALIST, RECOVERY }

    public final Category category;
    public final double load, risk;
    public final List<Attr> attributes;
    public final List<Area> areas;

    SessionType(Category category, double load, double risk, List<Attr> attributes, List<Area> areas) {
        this.category = category; this.load = load; this.risk = risk; this.attributes = attributes; this.areas = areas;
    }

    private static List<Attr> l(Attr... a) { return List.of(a); }

    private static List<Area> t(Area... a) { return List.of(a); }

    /** Tactical and technical worth, 0-1, for display. */
    public double tacticalValue() { return Math.min(1, areas.size() / 3.0) * (category == Category.TACTICAL ? 1 : .7); }

    public double technicalValue() { return category == Category.TECHNICAL ? 1 : category == Category.SPECIALIST && this != SET_PIECE_PRACTICE ? .7 : attributes.isEmpty() ? 0 : .3; }

    /** How much it brings a group together, 0-1. */
    double bonding() { return this == TEAM_BUILDING ? 1 : category == Category.TEAM ? .4 : category == Category.TACTICAL ? .3 : .1; }
}
