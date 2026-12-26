package director.world.market;

import static org.junit.jupiter.api.Assertions.*;

import director.world.market.Talks.Verdict;
import director.world.people.*;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.*;

class MarketTest {
    static Personality who(double ambition, double loyalty, double adaptability) { return new Personality(.5, ambition, .5, .5, .5, loyalty, adaptability, .5, .5, .5); }
    static Motivation.Player player(Personality q) { return new Motivation.Player(q, 26, 74, 76, "France", Talks.fairWage(74), Status.IMPORTANT); }
    static final Motivation.Club BIG = new Motivation.Club(82, 1, "England", .7, .8), SMALL = new Motivation.Club(66, 2, "England", .5, .6);
    static final Agent SOFT = new Agent(1, "Soft", .4, .2, .1, Agent.Style.FRIENDLY), HARD = new Agent(2, "Hard", .9, .95, .9, Agent.Style.TOUGH);

    @Test void theHighestWageDoesNotAlwaysWin() {
        double fair = Talks.fairWage(74);
        var ambitious = player(who(.95, .3, .8));
        var rich = Motivation.of(ambitious, SMALL, fair * 1.6, Status.IMPORTANT);
        var big = Motivation.of(ambitious, BIG, fair, Status.IMPORTANT);
        System.out.printf("ambitious player: small club at 1.6x wages %.2f, big club %.2f; objection: %s%n", rich.total(), big.total(), rich.worst().orElseThrow().text());
        assertTrue(big.total() > rich.total());
        var content = player(who(.05, .5, .8));
        assertTrue(Motivation.of(content, SMALL, fair * 1.6, Status.IMPORTANT).total() > Motivation.of(content, BIG, fair, Status.SQUAD).total(), "someone else decides differently");
        assertTrue(Motivation.of(player(who(.5, .5, .1)), BIG, fair, Status.REGULAR).total() < Motivation.of(player(who(.5, .5, .9)), BIG, fair, Status.REGULAR).total(), "moving abroad worries some");
        assertTrue(Motivation.attachment(who(.5, .9, .5), .8, 0, 5) > .25 && Motivation.attachment(who(.5, .5, .5), .4, .8, 1) < -.2);
    }

    /** Raises the offer by 6% each time until it ends. @return final wage or -1 */
    static int negotiate(Agent a, double relation, double start) {
        var p = player(who(.5, .5, .5));
        Contract ask = Talks.demand(p, a, relation, 12000, 1, 2, Status.IMPORTANT);
        double wage = ask.wage() * start;
        for (int i = 0; ; i++) {
            Contract offer = ask.withWage((int) wage);
            var x = Talks.answer(offer, ask, Motivation.of(p, BIG, offer.weekly(.74, .2), Status.IMPORTANT), .1, a, relation, i, .2);
            if (x.verdict() == Verdict.ACCEPT) return offer.wage();
            if (x.verdict() == Verdict.REJECT) return -1;
            assertTrue(x.counter().wage() <= ask.wage() * 1.15);
            wage = Math.max(wage * 1.06, x.counter().wage());
        }
    }

    @Test void agentsMatter() {
        int soft = negotiate(SOFT, .5, .8), hard = negotiate(HARD, -.5, .8);
        System.out.println("agreed wages: friendly agent " + soft + ", tough agent " + hard);
        assertTrue(soft > 0 && (hard == -1 || hard > soft * 1.05));
        assertEquals(-1, negotiate(HARD, -.5, .3) == -1 ? -1 : -2 + (negotiate(HARD, -.5, .3) > soft ? 1 : 0), "a very low start never pays off");
    }

    @Test void counterOffersAreAcceptedWhenMet() {
        var p = player(who(.6, .4, .6));
        for (Agent a : List.of(SOFT, HARD)) for (Status role : List.of(Status.IMPORTANT, Status.REGULAR)) {
            Contract ask = Talks.demand(p, a, 0, 15000, 1, 3, role), low = ask.withWage((int) (ask.wage() * .8));
            var first = Talks.answer(low, ask, Motivation.of(p, BIG, low.weekly(role.share, .4), role), 0, a, 0, 0, .4);
            assertEquals(Verdict.COUNTER, first.verdict(), first.reason());
            Contract c = first.counter();
            assertEquals(Verdict.ACCEPT, Talks.answer(c, ask, Motivation.of(p, BIG, c.weekly(role.share, .4), role), 0, a, 0, 1, .4).verdict());
        }
    }

    static Sale.Position seller(Status s, double years, int cover, double need) { return new Sale.Position(20_000_000, 25, years, s, cover, false, 0, need, 40, null); }

    @Test void sellersWeighMoreThanTheFee() {
        long star = Sale.asking(seller(Status.STAR, 3, 0, 0)), spare = Sale.asking(seller(Status.SQUAD, 3, 3, 0)), ending = Sale.asking(seller(Status.STAR, .4, 0, 0)), poor = Sale.asking(seller(Status.STAR, 3, 0, 1));
        System.out.printf("asking price for a 20m player: star %d, spare %d, star with contract ending %d, club in need %d%n", star, spare, ending, poor);
        assertTrue(star > spare * 1.5 && ending < star * .5 && poor < star);
        var s = seller(Status.REGULAR, 3, 1, 0);
        long ask = Sale.asking(s);
        assertEquals(Verdict.ACCEPT, Sale.answer(Sale.Offer.cash(ask), s).verdict());
        assertEquals(Verdict.COUNTER, Sale.answer(new Sale.Offer(ask, 4, 0, 0, 0), s).verdict(), "the same fee over five years is worth less");
        assertEquals(Verdict.ACCEPT, Sale.answer(new Sale.Offer(ask * 9 / 10, 0, ask / 4, 20, .1), s).verdict(), "add-ons can close the gap");
        assertEquals(Verdict.REJECT, Sale.answer(Sale.Offer.cash(ask / 3), s).verdict());
        assertEquals(Verdict.ACCEPT, Sale.answer(Sale.Offer.cash(12_000_000), new Sale.Position(20_000_000, 25, 3, Status.STAR, 0, false, 0, 0, 40, 12_000_000L)).verdict(), "a release clause cannot be refused");
        var o = new Sale.Offer(10_000_001, 3, 0, 0, 0);
        assertEquals(o.fee(), o.first() + 3 * (o.fee() / 4), "no cent is lost in instalments");
    }

    @Test void registrationFollowsEachCompetition() {
        var english = new Registration.Rules(25, 21, 17, 0, 0, 15, 0, Registration.Rules.NONE.windows());
        var german = new Registration.Rules(0, 0, 0, 8, 12, 0, 0, Registration.Rules.NONE.windows());
        List<Registration.Person> l = new ArrayList<>();
        for (int i = 0; i < 32; i++) l.add(new Registration.Person(i, "P" + i, i < 4 ? 19 : 26, i % 3 == 0, i % 4 == 0, 80 - i * .5, i == 30 || i == 31));
        assertEquals(2, Registration.problems(english, l).size());
        var best = Registration.best(english, l);
        assertTrue(Registration.problems(english, best).isEmpty());
        assertTrue(best.stream().filter(Registration.Person::keeper).count() == 2 && best.stream().filter(p -> p.age() == 19).count() == 4);
        assertEquals(List.of("Only 8 players from the country; at least 12 are needed"), Registration.problems(german, l));
        assertTrue(english.open(LocalDate.of(2026, 9, 1)) && !english.open(LocalDate.of(2026, 9, 2)) && english.open(LocalDate.of(2027, 1, 15)));
        assertEquals(1, english.daysLeft(LocalDate.of(2026, 8, 31)));
        assertTrue(Registration.permitPoints(50, 78, 1, 78, 26) >= 15 && Registration.permitPoints(0, 60, 2, 62, 25) < 15);
    }

    @Test void rumoursAreVagueAndSometimesMissing() {
        var r = new SplittableRandom(4);
        int early = 0, offers = 0, unnamed = 0, exact = 0;
        for (int i = 0; i < 2000; i++) {
            if (Rumour.leak(Rumour.Stage.MONITORING, "X", "Buyer", "Seller", 0, .8, r).isPresent()) early++;
            var s = Rumour.leak(Rumour.Stage.OFFER, "X", "Buyer", "Seller", 23_400_000, .8, r);
            if (s.isEmpty()) continue;
            offers++;
            if (!s.get().title().contains("Buyer")) unnamed++;
            if (s.get().body().contains("23m")) exact++;
        }
        System.out.printf("leaks per 2000: monitoring %d, offers %d, without the club's name %d, right amount %d%n", early, offers, unnamed, exact);
        assertTrue(early < offers / 2 && unnamed > 50 && exact < offers / 4);
        assertEquals("€25m", Rumour.about(24_900_000));
        assertEquals("€1.5m", Rumour.about(1_400_000));
    }

    @Test void contractsMustMakeSense() {
        assertThrows(IllegalArgumentException.class, () -> Contract.plain(50, 2, Status.SQUAD));
        assertThrows(IllegalArgumentException.class, () -> new Contract(1000, 2, Status.SQUAD, 0, 5000, 0, 0, 0, 0, 0, 0, null));
        var plain = Contract.plain(10000, 3, Status.REGULAR);
        assertTrue(new Contract(10000, 3, Status.REGULAR, 200_000, 500, 1000, 500, 0, 0, 0, .05, null).weekly(.6, .4) > plain.weekly(.6, .4) * 1.1);
    }
}
