package director.tactics;

import director.domain.Duty;
import director.domain.PlayerInstruction;
import director.domain.Role;
import director.domain.TacticSlot;

/**
 * What a role means on the pitch. Depths are metres forward (+) or back (-) from the shape position; widths are
 * metres towards the touchline (+) or the centre (-). Weights are centred on 0 (typical) or run 0-1 where noted.
 */
public record RoleProfile(
        double buildDepth, double buildWide, double attackDepth, double attackWide, double defendDepth,
        double risk, double dribble, double shoot, double cross,
        /* 0-1: how strictly the slot is held */ double discipline,
        /* 0-1: frequency of runs beyond the defence */ double runs,
        /* -1..1 */ double press,
        /* -1..1: how much play goes through this player */ double magnet,
        /* 0-1: willingness to receive long balls in the air */ double target) {

    private static RoleProfile p(double bd, double bw, double ad, double aw, double dd, double risk, double drib, double shoot, double cross,
                                 double disc, double runs, double press, double magnet, double target) {
        return new RoleProfile(bd, bw, ad, aw, dd, risk, drib, shoot, cross, disc, runs, press, magnet, target);
    }

    private static RoleProfile base(Role r) {
        return switch (r) {
            //                         bD   bW   aD   aW   dD  risk  drib shoot cross disc  runs press magnet target
            case GOALKEEPER -> p(0, 0, 0, 0, 0, -.3, -1, -1, -1, 1, 0, -1, -.3, 0);
            case SWEEPER_KEEPER -> p(4, 0, 9, 0, 0, 0, -1, -1, -1, .9, 0, -.6, -.1, 0);
            case BALL_PLAYING_GK -> p(3, 0, 5, 0, 0, .3, -1, -1, -1, .9, 0, -.8, .2, 0);

            case CENTRE_BACK -> p(0, 2, 0, 0, 0, -.4, -.8, -.8, -.8, .95, 0, -.4, -.1, .1);
            case BALL_PLAYING_DEFENDER -> p(1, 3, 2, 0, 0, .4, -.3, -.7, -.7, .9, 0, -.4, .3, .1);
            case STOPPER -> p(0, 1, 2, 0, 3, -.4, -.8, -.8, -.8, .8, 0, .4, -.1, .2);
            case COVER -> p(-1, 1, -2, 0, -3, -.4, -.8, -.8, -.8, .95, 0, -.8, -.1, .1);
            case WIDE_CENTRE_BACK -> p(3, 6, 14, 8, 0, .1, .1, -.6, .3, .7, .1, -.2, .1, .1);

            case FULL_BACK -> p(6, 2, 13, 2, 0, -.1, -.1, -.6, .3, .8, .1, 0, 0, 0);
            case WING_BACK -> p(12, 3, 24, 4, 0, .1, .3, -.4, .7, .6, .3, .2, .1, 0);
            case INVERTED_FULL_BACK -> p(0, -6, 3, -9, 0, 0, -.4, -.6, -.6, .85, 0, 0, .1, 0);
            case INVERTED_WING_BACK -> p(13, -14, 18, -13, 0, .2, .1, -.1, -.3, .7, .1, .1, .3, 0);

            case DEFENSIVE_MIDFIELDER -> p(0, 0, 0, 0, 0, -.1, -.3, -.4, -.5, .85, 0, .1, .1, 0);
            case ANCHOR -> p(-2, 0, -5, 0, -1, -.4, -.6, -.7, -.7, .98, 0, -.2, 0, 0);
            case HALF_BACK -> p(-15, 0, -12, 0, -2, -.1, -.5, -.7, -.7, .95, 0, -.1, .1, 0);
            case DEEP_LYING_PLAYMAKER -> p(-3, 0, -3, 0, 0, .5, -.2, -.2, -.3, .8, 0, -.4, .9, 0);
            case REGISTA -> p(-1, 0, 2, 0, 0, .8, 0, .1, -.2, .35, 0, .1, 1, 0);
            case SEGUNDO_VOLANTE -> p(0, 0, 16, 0, 0, 0, .1, .4, -.3, .5, .45, .2, 0, 0);
            case BOX_TO_BOX -> p(0, 0, 9, 0, -2, 0, .1, .2, -.1, .45, .35, .3, 0, .1);
            case BALL_WINNER -> p(0, 0, -1, 0, 1, -.4, -.4, -.4, -.5, .5, .05, 1, -.4, 0);
            case MEZZALA -> p(3, 4, 13, 8, 0, .3, .4, .3, .2, .35, .3, 0, .2, 0);
            case CARRILERO -> p(0, 4, 2, 6, 0, -.2, -.3, -.4, -.1, .85, 0, .2, 0, 0);
            case CENTRAL_MIDFIELDER -> p(0, 0, 4, 0, 0, 0, -.1, 0, -.2, .7, .1, 0, 0, 0);

            case ADVANCED_PLAYMAKER -> p(-4, -3, -1, -3, 0, .6, .3, 0, 0, .5, .1, -.3, .9, 0);
            case ATTACKING_MIDFIELDER -> p(0, 0, 4, 0, 0, .2, .3, .4, -.1, .5, .35, .1, .2, 0);
            case TREQUARTISTA -> p(-5, 0, 2, 0, 9, .9, .7, .3, .2, .05, .3, -.9, .9, 0);
            case SHADOW_STRIKER -> p(2, 0, 11, 0, 0, 0, .3, .6, -.4, .5, .75, .5, -.2, .1);
            case WINGER -> p(2, 4, 6, 4, -2, .1, .7, -.1, .9, .65, .4, 0, .1, 0);
            case INSIDE_FORWARD -> p(3, -2, 10, -12, 0, .1, .6, .7, -.3, .5, .75, .1, 0, 0);
            case INVERTED_WINGER -> p(0, 2, 5, -4, -1, .3, .7, .4, .2, .55, .35, 0, .2, 0);
            case WIDE_PLAYMAKER -> p(-5, -4, -1, -9, -1, .6, .3, 0, .2, .4, .1, -.2, .9, 0);

            case ADVANCED_FORWARD -> p(2, 0, 6, 0, 0, 0, .4, .7, -.3, .5, .95, .2, -.2, .3);
            case PRESSING_FORWARD -> p(0, 0, 3, 0, -2, -.2, .1, .3, -.2, .6, .6, 1, -.2, .3);
            case COMPLETE_FORWARD -> p(-2, 0, 3, 0, 0, .2, .4, .5, .1, .4, .6, .1, .2, .6);
            case TARGET_FORWARD -> p(0, 0, 3, 0, 0, -.2, -.5, .3, -.5, .8, .2, -.1, .3, 1);
            case DEEP_LYING_FORWARD -> p(-8, 0, -4, 0, -2, .4, .2, .3, 0, .55, .25, 0, .5, .4);
            case FALSE_NINE -> p(-14, 0, -11, 0, -2, .6, .6, .4, -.1, .25, .2, .1, .7, 0);
            case POACHER -> p(4, 0, 9, 0, 3, -.4, -.3, 1, -.8, .75, 1, -.5, -.6, .2);
        };
    }

    /** Combines the role with duty and individual instructions. */
    public static RoleProfile of(TacticSlot slot) {
        RoleProfile b = base(slot.role());
        double bd = b.buildDepth, bw = b.buildWide, ad = b.attackDepth, aw = b.attackWide, dd = b.defendDepth, risk = b.risk, drib = b.dribble,
                shoot = b.shoot, cross = b.cross, disc = b.discipline, runs = b.runs, press = b.press, magnet = b.magnet;
        if (!slot.isGoalkeeper()) {
            if (slot.duty() == Duty.ATTACK) { ad += 5; bd += 2; runs += .2; risk += .1; shoot += .15; disc -= .1; dd += 2; }
            if (slot.duty() == Duty.DEFEND) { ad -= 5; bd -= 1; runs -= .3; risk -= .15; shoot -= .2; disc += .1; dd -= 1; }
        }
        for (PlayerInstruction i : slot.instructions()) {
            switch (i) {
                case STAY_WIDER -> { aw += 7; bw += 5; }
                case MOVE_INTO_CHANNELS -> { runs += .2; disc -= .15; aw += slot.y() > 20 && slot.y() < 48 ? 5 : -5; }
                case ROAM -> disc -= .35;
                case HOLD_POSITION -> { disc += .35; runs -= .3; }
                case GET_FORWARD -> { ad += 7; runs += .25; }
                case STAY_BACK -> { ad -= 9; runs = 0; }
                case MORE_RISK -> risk += .45;
                case SHOOT_MORE -> shoot += .5;
                case DRIBBLE_MORE -> drib += .5;
                case CROSS_MORE -> cross += .5;
                case PRESS_MORE -> press += .6;
                case TACKLE_HARDER, MARK_TIGHTER -> { /* read directly by the match engine */ }
            }
        }
        return new RoleProfile(bd, bw, ad, aw, dd, risk, drib, shoot, cross, Math.clamp(disc, 0, 1), Math.clamp(runs, 0, 1.2),
                Math.clamp(press, -1, 1.5), Math.clamp(magnet, -1, 1), b.target);
    }
}
