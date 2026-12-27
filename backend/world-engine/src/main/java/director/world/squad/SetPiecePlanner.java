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

    /** Fills every gap with what suits the players on the pitch: jobs, takers, penalty takers and the armband. Named players come first; when none of them plays, the best in the line-up do it. */
    public static TeamSheet ready(TeamSheet sheet, SetPiecePlan p) {
        List<Attributes> slots = sheet.starters().stream().map(MatchPlayer::attributes).toList();
        List<Long> takers = then(p.takers(), best(sheet, SetPiecePlanner::corner)), free = then(p.freeKickTakers(), best(sheet, SetPiecePlanner::corner));
        List<Long> penalties = then(p.penaltyTakers(), best(sheet, SetPiecePlanner::penalty));
        List<Long> captains = then(p.captains(), sheet.starters().stream().sorted(Comparator.comparingInt((MatchPlayer m) -> -m.attributes().get(Attr.LEADERSHIP)).thenComparing(MatchPlayer::id)).map(MatchPlayer::id).toList());
        return sheet.withSetPieces(new SetPiecePlan(fill(p.corners(), slots), fill(p.freeKicks(), slots), p.defence(), takers, penalties, p.keeperHabit(), free, captains));
    }

    private static List<Long> then(List<Long> named, List<Long> others) { return java.util.stream.Stream.concat(named.stream(), others.stream()).distinct().toList(); }

    /** How well a player strikes corners and free kicks, 1-100. */
    public static double corner(Attributes a) { return (1.5 * a.get(Attr.SET_PIECES) + a.get(Attr.CROSSING) + a.get(Attr.TECHNIQUE)) / 3.5; }

    /** How good a player is from the spot, 1-100. */
    public static double penalty(Attributes a) { return (1.5 * a.get(Attr.PENALTIES) + a.get(Attr.COMPOSURE) + a.get(Attr.FINISHING)) / 3.5; }

    private static List<Routine> fill(List<Routine> l, List<Attributes> slots) { return l.stream().map(r -> r.jobs().isEmpty() ? Routine.assign(r.name(), r.play(), r.swing(), slots, r.familiarity()) : r).toList(); }

    private static List<Long> best(TeamSheet s, java.util.function.ToDoubleFunction<Attributes> f) {
        return s.starters().stream().skip(1).sorted(Comparator.comparingDouble(m -> -f.applyAsDouble(m.attributes()))).limit(4).map(MatchPlayer::id).toList();
    }
}
