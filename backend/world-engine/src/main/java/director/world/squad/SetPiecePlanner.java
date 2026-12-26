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

    /** Fills every gap with what suits the players on the pitch: jobs, takers and penalty takers. */
    public static TeamSheet ready(TeamSheet sheet, SetPiecePlan p) {
        List<Attributes> slots = sheet.starters().stream().map(MatchPlayer::attributes).toList();
        List<Long> takers = p.takers().isEmpty() ? best(sheet, a -> 1.5 * a.get(Attr.SET_PIECES) + a.get(Attr.CROSSING) + a.get(Attr.TECHNIQUE)) : p.takers();
        List<Long> penalties = p.penaltyTakers().isEmpty() ? best(sheet, a -> 1.5 * a.get(Attr.PENALTIES) + a.get(Attr.COMPOSURE) + a.get(Attr.FINISHING)) : p.penaltyTakers();
        return sheet.withSetPieces(new SetPiecePlan(fill(p.corners(), slots), fill(p.freeKicks(), slots), p.defence(), takers, penalties, p.keeperHabit()));
    }

    private static List<Routine> fill(List<Routine> l, List<Attributes> slots) { return l.stream().map(r -> r.jobs().isEmpty() ? Routine.assign(r.name(), r.play(), r.swing(), slots, r.familiarity()) : r).toList(); }

    private static List<Long> best(TeamSheet s, java.util.function.ToDoubleFunction<Attributes> f) {
        return s.starters().stream().skip(1).sorted(Comparator.comparingDouble(m -> -f.applyAsDouble(m.attributes()))).limit(4).map(MatchPlayer::id).toList();
    }
}
