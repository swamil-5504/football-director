package director.world.squad;

import director.domain.Attr;
import director.domain.Attributes;
import director.match.MatchPlayer;
import director.match.TeamSheet;
import director.tactics.setpieces.Routine;
import director.tactics.setpieces.Routine.*;
import director.tactics.setpieces.SetPiecePlan;
import director.tactics.setpieces.SetPiecePlan.*;

import java.util.*;

/** Set-piece work any coaching staff does without being asked. */
public final class SetPiecePlanner {
    private SetPiecePlanner() {}

    /** Routines without jobs: they are filled in from the line-up on matchday. */
    public static SetPiecePlan basic(double familiarity) {
        return SetPiecePlan.of(List.of(new Routine("Near post", Play.NEAR_POST, Swing.IN, Map.of(), familiarity), new Routine("Far post", Play.FAR_POST, Swing.OUT, Map.of(), familiarity), new Routine("Crowd the middle", Play.CENTRAL, Swing.IN, Map.of(), familiarity)),
                List.of(new Routine("Shot at goal", Play.DIRECT, Swing.MIXED, Map.of(), familiarity), new Routine("Cross to the far post", Play.FAR_POST, Swing.IN, Map.of(), familiarity)), Defence.STANDARD);
    }

    /** Fills every gap with what suits the players on the pitch: jobs, takers, penalty takers and the armband. */
    public static TeamSheet ready(TeamSheet sheet, SetPiecePlan p) {
        List<Attributes> slots = sheet.starters().stream().map(MatchPlayer::attributes).toList();
        List<Long> takers = p.takers().isEmpty() ? best(sheet, SetPiecePlanner::corner) : p.takers(), free = p.freeKickTakers().isEmpty() ? best(sheet, SetPiecePlanner::corner) : p.freeKickTakers();
        List<Long> penalties = p.penaltyTakers().isEmpty() ? best(sheet, SetPiecePlanner::penalty) : p.penaltyTakers();
        List<Long> captains = p.captains().isEmpty() ? sheet.starters().stream().sorted(Comparator.comparingInt((MatchPlayer m) -> -m.attributes().get(Attr.LEADERSHIP)).thenComparing(MatchPlayer::id)).limit(3).map(MatchPlayer::id).toList() : p.captains();
        return sheet.withSetPieces(new SetPiecePlan(fill(p.corners(), slots), fill(p.freeKicks(), slots), p.defence(), takers, penalties, p.keeperHabit(), free, captains));
    }

    /** How well a player strikes corners and free kicks, 1-100. */
    public static double corner(Attributes a) { return (1.5 * a.get(Attr.SET_PIECES) + a.get(Attr.CROSSING) + a.get(Attr.TECHNIQUE)) / 3.5; }

    /** How good a player is from the spot, 1-100. */
    public static double penalty(Attributes a) { return (1.5 * a.get(Attr.PENALTIES) + a.get(Attr.COMPOSURE) + a.get(Attr.FINISHING)) / 3.5; }

    private static List<Routine> fill(List<Routine> l, List<Attributes> slots) { return l.stream().map(r -> r.jobs().isEmpty() ? Routine.assign(r.name(), r.play(), r.swing(), slots, r.familiarity()) : r).toList(); }

    private static List<Long> best(TeamSheet s, java.util.function.ToDoubleFunction<Attributes> f) {
        return s.starters().stream().skip(1).sorted(Comparator.comparingDouble(m -> -f.applyAsDouble(m.attributes()))).limit(4).map(MatchPlayer::id).toList();
    }
}
