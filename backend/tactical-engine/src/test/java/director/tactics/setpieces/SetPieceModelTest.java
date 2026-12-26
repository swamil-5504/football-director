package director.tactics.setpieces;

import static org.junit.jupiter.api.Assertions.*;

import director.domain.*;
import director.tactics.setpieces.Routine.*;
import director.tactics.setpieces.SetPieceModel.Situation;
import director.tactics.setpieces.SetPiecePlan.*;
import org.junit.jupiter.api.Test;

import java.util.*;

class SetPieceModelTest {
    static final Defence ZONAL = new Defence(Marking.ZONAL, 0, 1), MAN = new Defence(Marking.MAN, 0, 1);

    static Routine r(Play p, double familiarity) { return new Routine(p.name(), p, Swing.MIXED, Map.of(2, Job.BLOCK, 6, Job.BLOCK), familiarity); }

    static Situation facing(Defence d, double attack, double defence) { return new Situation(attack, defence, .3, .3, 0, d, .05); }

    static double contact(Play p, Defence d, double duel, double familiarity, int blockers) { return SetPieceModel.contact(p, Swing.MIXED, d, 0, duel, familiarity, 3, blockers); }

    @Test void qualityRehearsalAndMarkingAllMatter() {
        assertTrue(contact(Play.CENTRAL, ZONAL, 1, .5, 0) > contact(Play.CENTRAL, ZONAL, -1, .5, 0));
        assertTrue(contact(Play.CENTRAL, ZONAL, 0, .9, 0) > contact(Play.CENTRAL, ZONAL, 0, .1, 0));
        double man = contact(Play.CENTRAL, MAN, 0, .5, 2) - contact(Play.CENTRAL, MAN, 0, .5, 0), zone = contact(Play.CENTRAL, ZONAL, 0, .5, 2) - contact(Play.CENTRAL, ZONAL, 0, .5, 0);
        assertTrue(man > 3 * zone, "blocks beat man-marking: " + man + " v " + zone);
    }

    @Test void theBestRoutineDependsOnTheOpponent() {
        var all = List.of(r(Play.NEAR_POST, .6), r(Play.FAR_POST, .6), r(Play.EDGE_OF_BOX, .6), r(Play.SHORT, .6));
        assertEquals(Play.FAR_POST, best(all, facing(ZONAL, .5, .5)));
        assertEquals(Play.NEAR_POST, best(all, facing(MAN, .5, .5)));
        assertEquals(Play.EDGE_OF_BOX, best(all, facing(ZONAL, -2.5, 1.5)), "no point crossing to small players against giants");
    }

    static Play best(List<Routine> all, Situation s) { return Collections.max(all, Comparator.comparingDouble(x -> SetPieceModel.worth(x, s))).play(); }

    @Test void choiceFavoursTheBestButStaysVaried() {
        var all = List.of(r(Play.NEAR_POST, .6), r(Play.FAR_POST, .6));
        int far = 0;
        for (int i = 0; i < 1000; i++) if (SetPieceModel.choose(all, facing(ZONAL, .5, .5), (i + .5) / 1000).play() == Play.FAR_POST) far++;
        assertTrue(far > 550 && far < 980, "far post " + far);
    }

    @Test void postsAndOutletsAreTradeOffs() {
        Defence posts = new Defence(Marking.MIXED, 2, 0), none = new Defence(Marking.MIXED, 0, 0), outlets = new Defence(Marking.MIXED, 0, 3);
        assertTrue(contact(Play.CENTRAL, posts, 0, .5, 0) > contact(Play.CENTRAL, none, 0, .5, 0), "fewer players contest the ball");
        assertTrue(SetPieceModel.shotFactor(Play.CENTRAL, Swing.MIXED, 2) < SetPieceModel.shotFactor(Play.CENTRAL, Swing.MIXED, 0), "but the goal is smaller");
        assertTrue(contact(Play.CENTRAL, outlets, 0, .5, 0) > contact(Play.CENTRAL, none, 0, .5, 0));
    }

    @Test void penaltiesDependOnNerveAndTheGoalkeeper() {
        double calm = SetPieceModel.penalty(.77, 0, 1.2, 1, KeeperHabit.BALANCED), nervous = SetPieceModel.penalty(.77, 0, -1.2, 1, KeeperHabit.BALANCED);
        assertTrue(calm > nervous + .08);
        assertEquals(.77, SetPieceModel.penalty(.77, 0, -1.2, 0, KeeperHabit.BALANCED), 1e-9, "no pressure, no nerves");
        assertTrue(SetPieceModel.penalty(.77, 0, 1.2, 0, KeeperHabit.DIVES_EARLY) > .77);
        assertTrue(SetPieceModel.penalty(.77, 0, -1.2, 0, KeeperHabit.DIVES_EARLY) < .77);
        assertTrue(SetPieceModel.pressure(1, 90, 0) > SetPieceModel.pressure(.5, 20, 0));
        assertTrue(SetPieceModel.pressure(1, 90, 0) > SetPieceModel.pressure(1, 90, 4));
    }

    @Test void rehearsalHasDiminishingReturnsAndFades() {
        Routine a = r(Play.CENTRAL, .2), b = a.rehearsed(1, .7), c = b.rehearsed(1, .7);
        assertTrue(b.familiarity() > a.familiarity() && c.familiarity() - b.familiarity() < b.familiarity() - a.familiarity());
        assertTrue(c.faded(4).familiarity() < c.familiarity());
    }

    @Test void assigningGivesEveryoneASensibleJob() {
        var squad = new ArrayList<Attributes>();
        for (int i = 0; i < 11; i++) squad.add(Attributes.flat(60, 10).with(Attr.HEADING, 40 + 5 * i).with(Attr.JUMPING, 40 + 5 * i));
        for (Play p : Play.values()) {
            Routine x = Routine.assign("x", p, Swing.IN, squad, .5);
            assertEquals(10, x.jobs().size(), p.name());
            assertTrue(p.shot() || x.jobs().containsValue(x.mainRun()), p + " " + x.jobs());
        }
        assertEquals(Job.FAR_RUN, Routine.assign("x", Play.FAR_POST, Swing.IN, squad, .5).job(10), "best header attacks the ball");
    }

    @Test void invalidPlansAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> SetPiecePlan.of(List.of(r(Play.DIRECT, .5)), List.of(), Defence.STANDARD));
        assertThrows(IllegalArgumentException.class, () -> new Defence(Marking.MAN, 3, 0));
        assertThrows(IllegalArgumentException.class, () -> new Routine("x", Play.CENTRAL, Swing.IN, Map.of(0, Job.BLOCK), .5));
    }
}
