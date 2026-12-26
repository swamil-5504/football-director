package director.world.media;

import static org.junit.jupiter.api.Assertions.*;

import director.world.media.Press.*;
import director.world.people.Personality;
import org.junit.jupiter.api.Test;

import java.util.*;

class MediaTest {
    static final Supporters.Match BAD_DAY = new Supporters.Match(.55, 0, -1, 1.2, 0, .5), GOOD_DAY = new Supporters.Match(.55, 1, 1, 1.6, 0, .5);

    @Test void oneResultChangesLittleAndASeasonChangesMuch() {
        var one = Supporters.NEUTRAL.after(BAD_DAY);
        assertTrue(Math.abs(one.mood() - .55) < .03);
        var s = Supporters.NEUTRAL;
        for (int i = 0; i < 20; i++) s = s.after(BAD_DAY);
        var g = Supporters.NEUTRAL;
        for (int i = 0; i < 20; i++) g = g.after(GOOD_DAY);
        System.out.printf("mood after 1 defeat %.3f, 20 defeats %.2f (%s), 20 wins %.2f (%s)%n", one.mood(), s.mood(), s.words(), g.mood(), g.words());
        assertTrue(s.mood() < .35 && g.mood() > .65);
    }

    @Test void expectationsAndRivalriesDecideWhatAResultMeans() {
        double favourite = Supporters.NEUTRAL.after(new Supporters.Match(.8, 1 / 3.0, 0, 1.4, 0, .5)).mood(), outsider = Supporters.NEUTRAL.after(new Supporters.Match(.15, 1 / 3.0, 0, 1.4, 0, .5)).mood();
        assertTrue(outsider > .55 && favourite < .55, "the same draw pleases one and disappoints the other");
        double derby = Supporters.NEUTRAL.after(new Supporters.Match(.5, 0, -1, 1.4, 1, .5)).mood(), normal = Supporters.NEUTRAL.after(new Supporters.Match(.5, 0, -1, 1.4, 0, .5)).mood();
        assertTrue(.55 - derby > 1.8 * (.55 - normal));
        assertEquals("Revierderby", Rivalries.between("S04", "BVB").orElseThrow().name());
        assertEquals(0, Rivalries.strength("ARS", "FCB", 0));
        assertTrue(Rivalries.strength("ARS", "FCB", 9) <= .4);
        assertEquals(Rivalries.KNOWN.size(), Rivalries.KNOWN.stream().map(x -> x.a().compareTo(x.b()) < 0 ? x.a() + x.b() : x.b() + x.a()).distinct().count());
    }

    @Test void pricesAndYouthMatterOverMonths() {
        var dear = new Supporters(.55, .55, 1.4);
        for (int i = 0; i < 9; i++) dear = dear.month(0, 0, .08, .5);
        assertTrue(dear.mood() < .45 && dear.demand() < .93);
        var kids = Supporters.NEUTRAL.month(0, 0, .3, 1);
        assertTrue(kids.mood() > Supporters.NEUTRAL.month(0, 0, .3, 0).mood());
    }

    static final List<Journalist> ROOM = List.of(new Journalist(1, "A", "P", .9, Topic.TACTICS, Manner.ANALYTICAL, 0), new Journalist(2, "B", "Q", .4, Topic.TRANSFER, Manner.SENSATIONAL, 0), new Journalist(3, "C", "R", .6, Topic.MATCH, Manner.SOBER, 0));

    @Test void questionsFollowFactsAndInterests() {
        var facts = List.of(new Fact(Topic.MATCH, .3, 0, null, null, "You play Everton.", "fixture:1"), new Fact(Topic.TRANSFER, .9, -1, 7L, "X", "X wants to leave.", "deal:4"), new Fact(Topic.TRANSFER, .5, -1, 8L, "Y", "Y is linked with a move.", "deal:5"), new Fact(Topic.TACTICS, .6, 0, null, null, "You changed to a back three.", "fixture:1"));
        var q = Press.questions(facts, ROOM, 4, new SplittableRandom(1));
        q.forEach(x -> System.out.println("question " + x));
        assertEquals(3, q.size(), "one question per topic, none invented");
        assertEquals("deal:4", q.getFirst().source());
        assertEquals(2, q.getFirst().journalist());
        assertTrue(Press.questions(List.of(), ROOM, 4, new SplittableRandom(1)).isEmpty());
    }

    static Personality who(double professional, double determined, double calm) { return new Personality(professional, .5, determined, .5, calm, .5, .5, .5, .5, .5); }

    @Test void theSameAnswerWorksDifferently() {
        var q = new Question(0, 1, Topic.CRITICISM, "", 7L, -1, "x");
        assertTrue(Press.answer(q, Tone.HONEST, who(.9, .5, .5), .5, 0).trust() > 0 && Press.answer(q, Tone.HONEST, who(.2, .5, .5), .5, 0).trust() < 0);
        assertTrue(Press.answer(q, Tone.CRITICAL, who(.5, .9, .9), .5, 0).trust() > Press.answer(q, Tone.CRITICAL, who(.5, .1, .1), .5, 0).trust());
        assertTrue(Press.answer(q, Tone.MOTIVATIONAL, null, .8, 0).supporters() > 0 && Press.answer(q, Tone.MOTIVATIONAL, null, .2, 0).supporters() < 0);
        assertTrue(Press.answer(q, Tone.CALM, null, .5, 4).squad() < Press.answer(q, Tone.CALM, null, .5, 0).squad() / 2);
        for (Tone t : Tone.values()) for (Topic p : Topic.values()) for (double mood : new double[]{-1, 1}) for (Personality w : Arrays.asList(null, who(.1, .1, .1), who(.9, .9, .9))) {
            var e = Press.answer(new Question(0, 1, p, "", null, mood, "x"), t, w, .5, 0);
            assertTrue(Math.abs(e.squad()) <= .02 && Math.abs(e.trust()) <= .09 && Math.abs(e.supporters()) <= .02 && Math.abs(e.board()) <= .01, "no answer decides a season: " + e);
        }
    }
}
