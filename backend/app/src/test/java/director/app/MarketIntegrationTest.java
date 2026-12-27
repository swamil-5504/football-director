package director.app;

import static org.junit.jupiter.api.Assertions.*;

import director.app.match.LiveMatchService;
import director.app.model.Career;
import director.app.world.*;
import director.world.market.*;
import director.world.market.Talks.Verdict;
import director.world.people.Status;

import org.junit.jupiter.api.*;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.*;

/** A transfer window in a real career: the user buys, sells and lends while every other club does business too. */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class MarketIntegrationTest {
    static ConfigurableApplicationContext app;
    static JdbcTemplate db;
    static MarketService market;
    static long career;

    @BeforeAll static void start() {
        app = SpringApplication.run(DirectorApplication.class, "--spring.datasource.url=" + TestDb.fresh("football_test_market"), "--server.port=0");
        db = app.getBean(JdbcTemplate.class);
        market = app.getBean(MarketService.class);
        career = app.getBean(CareerService.class).create("Market", "Test", "England", "BALANCED", db.queryForObject("select id from club where code = 'ARS'", Long.class), 5L).id;
    }

    @AfterAll static void stop() { if (app != null) app.close(); }

    static Career c() { return app.getBean(CareerService.class).get(career); }

    /** One day; the user's match is played if there is one. */
    static void day() {
        Long f = app.getBean(WorldService.class).advance(career, WorldService.Step.DAY).userFixture();
        if (f != null) app.getBean(LiveMatchService.class).instant(career, f);
    }

    static MarketService.Deal deal(long id) { return market.view(c()).deals().stream().filter(d -> d.id() == id).findFirst().orElseThrow(); }

    static void noMoneyAppears() {
        assertEquals(0, db.queryForObject("select count(*) from club_finance f where career_id = ? and balance <> (select sum(amount) from ledger l where l.career_id = f.career_id and l.club_id = f.club_id)", Integer.class, career), "balances match the ledger");
        assertEquals(0L, db.queryForObject("select coalesce(sum(amount), 0) from ledger where career_id = ? and kind in ('TRANSFER_FEE', 'LOAN_FEE', 'INSTALMENT', 'ADD_ON', 'SELL_ON')", Long.class, career), "what one club pays another receives");
    }

    @Test @Order(1) void theUserSignsAPlayer() {
        var v = market.view(c());
        assertTrue(v.windowOpen() && v.transferBudget() > 10_000_000 && v.wageBudget() > v.wages(), v.toString());
        assertTrue(app.getBean(RegistrationService.class).view(c()).problems().isEmpty());
        long target = market.search(c(), new MarketService.Search(null, null, null, 27, 70.0, null, v.transferBudget() / 3, false, false)).stream().map(MarketService.Person::id)
                .filter(id -> { var a = market.assess(c(), id); return a.obstacle() == null && a.interest().equals("Keen") && a.priceHigh() != null && a.priceHigh() < v.transferBudget() / 2; }).findFirst().orElseThrow();
        var a = market.assess(c(), target);
        assertEquals(a, market.assess(c(), target), "asking again reveals nothing new");
        System.out.println("target " + a.player().name() + " (" + a.player().club() + "), value " + a.player().value() + ", estimate " + a.priceLow() + "-" + a.priceHigh() + ", agent " + a.agent() + " " + a.agentStyle() + ", role " + a.role() + ", thoughts " + a.thoughts() + ", adapts in " + a.fit().adaptationWeeks());
        assertThrows(ApiException.class, () -> market.bid(c(), target, Sale.Offer.cash(v.transferBudget() * 2), null));

        long id = market.bid(c(), target, Sale.Offer.cash(a.priceLow() * 8 / 10), null);
        day();
        var d = deal(id);
        System.out.println("after a low offer: " + d.stage() + " asking " + d.asking() + " " + d.reason());
        if (d.stage().equals("COLLAPSED")) id = market.bid(c(), target, Sale.Offer.cash(a.priceHigh() * 12 / 10), null);
        else if (d.stage().equals("COUNTERED")) assertEquals(id, market.bid(c(), target, Sale.Offer.cash(d.asking()), null));
        long deal = id;
        if (!deal(deal).stage().equals("NEGOTIATION")) day();
        assertEquals("NEGOTIATION", deal(deal).stage(), deal(deal).reason());
        Contract ask = deal(deal).demand(), offer = ask.withWage(ask.wage() * 8 / 10);
        var answer = market.terms(c(), deal, offer);
        System.out.println("asks " + ask + "; answer to 80%: " + answer);
        if (answer.verdict() == Verdict.COUNTER) { offer = answer.counter(); answer = market.terms(c(), deal, offer); }
        assertEquals(Verdict.ACCEPT, answer.verdict(), answer.reason());
        long fee = deal(deal).offer().fee();
        for (int i = 0; i < 4 && !deal(deal).stage().equals("COMPLETED"); i++) day();
        assertEquals("COMPLETED", deal(deal).stage(), deal(deal).reason());
        var row = db.queryForMap("select club_id, wage, contract_until, joined, registered, shirt, mind->'promise' is not null promised from career_player where career_id = ? and player_id = ?", career, target);
        System.out.println("signed: " + row);
        assertEquals(c().clubId, row.get("club_id"));
        assertEquals(offer.wage(), row.get("wage"));
        assertEquals(true, row.get("registered"));
        assertEquals(-fee, db.queryForObject("select amount from ledger where career_id = ? and club_id = ? and player_id = ? and kind = 'TRANSFER_FEE'", Long.class, career, c().clubId, target));
        assertTrue(app.getBean(PeopleService.class).view(c()).players().stream().anyMatch(p -> p.id() == target), "a new face in the dressing room");
        assertEquals(1, app.getBean(SquadService.class).squad(career, c().clubId, c().today).stream().filter(p -> p.id() == target).count());
        noMoneyAppears();
    }

    @Test @Order(2) void theUserRenewsSellsAndLends() {
        var squad = app.getBean(SquadService.class).squad(career, c().clubId, c().today);
        long star = db.queryForObject("select player_id from career_player where career_id = ? and club_id = ? order by ability desc limit 1", Long.class, career, c().clubId);
        var want = market.renewalDemand(c(), star);
        var answer = market.renew(c(), star, want.demand());
        for (int i = 0; i < 3 && answer.verdict() == Verdict.COUNTER; i++) answer = market.renew(c(), star, answer.counter());
        System.out.println("renewal with the best player: " + answer + " via " + want.agent());
        if (answer.verdict() == Verdict.ACCEPT) assertEquals(LocalDate.of(c().today.getYear() + want.demand().years(), 6, 30), db.queryForObject("select contract_until from career_player where career_id = ? and player_id = ?", LocalDate.class, career, star));

        // Put several players up for sale and accept the first offer that comes in.
        db.queryForList("select player_id from career_player where career_id = ? and club_id = ? and parent_id is null order by ability desc offset 6 limit 8", Long.class, career, c().clubId).forEach(id -> market.list(c(), id, "SALE"));
        MarketService.Deal in = null;
        while (c().today.isBefore(LocalDate.of(2026, 8, 28)) && in == null) {
            day();
            in = market.view(c()).deals().stream().filter(d -> !d.buying() && d.stage().equals("OFFER") && d.kind().equals("TRANSFER")).findFirst().orElse(null);
        }
        assertNotNull(in, "somebody wants one of eight good players on the list");
        long id = in.id(), sold = in.player().id(), before = market.view(c()).balance();
        System.out.println("offer for " + in.player().name() + " by " + in.other() + ": " + in.offer());
        assertThrows(ApiException.class, () -> market.reply(c(), id, MarketService.Reply.COUNTER, 1L));
        market.reply(c(), id, MarketService.Reply.ACCEPT, null);
        for (int i = 0; i < 6 && !Set.of("COMPLETED", "COLLAPSED").contains(deal(id).stage()); i++) day();
        System.out.println("sale: " + deal(id).stage() + " " + deal(id).reason() + ", balance " + before + " -> " + market.view(c()).balance());
        if (deal(id).stage().equals("COMPLETED")) {
            assertEquals(in.offer().first(), db.queryForObject("select amount from ledger where career_id = ? and club_id = ? and player_id = ? and kind = 'TRANSFER_FEE'", Long.class, career, c().clubId, sold));
            assertFalse(Arrays.asList(db.queryForObject("select starters from user_tactic where career_id = ? and active", (rs, i) -> (Long[]) rs.getArray(1).getArray(), career)).contains(sold), "the line-up no longer names a sold player");
            assertEquals(squad.size() - 1, app.getBean(SquadService.class).squad(career, c().clubId, c().today).size());
        }
        noMoneyAppears();
    }

    @Test @Order(5) void searchGivesTheBestMatchesAndTheWholeTransferList() {
        var best = market.search(c(), new MarketService.Search(null, null, null, null, null, null, null, false, false));
        assertEquals(100, best.size());
        for (int i = 1; i < best.size(); i++) assertTrue(best.get(i - 1).ability() >= best.get(i).ability(), "in the order the user sees");
        assertTrue(best.getLast().ability() > db.queryForObject("select avg(ability) from career_player where career_id = ?", Double.class, career));
        db.update("update career_player set listed = 'SALE' where career_id = ? and player_id in (select player_id from career_player where career_id = ? and club_id <> ? and parent_id is null and listed = 'NO' order by player_id limit 150)", career, career, c().clubId);
        var listed = market.search(c(), new MarketService.Search(null, null, null, null, null, null, null, true, false));
        assertEquals(db.queryForObject("select count(*) from career_player where career_id = ? and listed <> 'NO' and coalesce(parent_id, club_id, 0) <> ?", Integer.class, career, c().clubId), listed.size());
        for (int i = 1; i < listed.size(); i++) assertTrue(listed.get(i - 1).ability() >= listed.get(i).ability());
    }

    static List<MarketService.Person> find(String text, Set<director.domain.Position> positions, Integer maxWage, LocalDate contractBefore, String on, MarketService.Order order) {
        return market.search(c(), new MarketService.Search(text, positions, null, null, null, null, null, maxWage, contractBefore, false, on, false, order));
    }

    @Test @Order(6) void searchFiltersAndOrdersEverybodyNotOnlyTheBest() {
        long id = market.search(c(), new MarketService.Search(null, null, null, null, null, null, null, false, false)).getFirst().id();
        db.update("update player set name = 'Žéno Testø' where id = ?", id);
        assertEquals(List.of(id), find(" zeno testo", Set.of(), null, null, null, MarketService.Order.ABILITY).stream().map(MarketService.Person::id).toList(), "accents do not matter");
        var club = find("chelsea", Set.of(), null, null, null, MarketService.Order.ABILITY);
        assertTrue(club.size() > 15 && club.stream().anyMatch(p -> p.club().equals("Chelsea")));
        var wide = find(null, Set.of(director.domain.Position.LB, director.domain.Position.RB), null, null, null, MarketService.Order.ABILITY);
        assertTrue(!wide.isEmpty() && wide.stream().allMatch(p -> List.of(p.positions().split(",")).contains("LB") || List.of(p.positions().split(",")).contains("RB")));
        var cheap = find(null, Set.of(), null, null, null, MarketService.Order.CHEAPEST);
        assertEquals(db.queryForObject("select min(value) from career_player where career_id = ? and coalesce(parent_id, club_id, 0) <> ?", Long.class, career, c().clubId), cheap.getFirst().value(), "the cheapest of all players");
        LocalDate soon = c().today.plusYears(1);
        assertTrue(find(null, Set.of(), 5000, soon, null, MarketService.Order.CONTRACT).stream().allMatch(p -> p.wage() <= 5000 && p.clubId() != null && p.contractUntil().isBefore(soon)));
        assertTrue(find(null, Set.of(), null, null, "LOAN", MarketService.Order.YOUNGEST).stream().allMatch(p -> p.listed().equals("LOAN")));
    }

    @Test @Order(3) void otherClubsDoSensibleBusiness() {
        while (!c().today.isAfter(LocalDate.of(2026, 9, 3))) day();
        db.queryForList("select kind, stage, count(*) n, round(avg((offer->>'fee')::numeric)/1e6, 2) avg_fee, round(max((offer->>'fee')::numeric)/1e6, 1) max_fee from deal where career_id = ? group by 1, 2 order by 1, 2", career).forEach(x -> System.out.println("deals " + x));
        db.queryForList("select reason, count(*) n from deal where career_id = ? and stage = 'COLLAPSED' group by regexp_replace(reason, '^.*(chose|work permit|budget|needs the player).*$', '\\1'), reason order by 2 desc limit 12", career).forEach(x -> System.out.println("collapsed " + x));
        db.queryForList("select p.name, s.name seller, k.name buyer, d.offer->>'fee' fee, d.kind, x.ability, x.wage from deal d join player p on p.id = d.player_id left join club s on s.id = d.seller join club k on k.id = d.buyer join career_player x on x.player_id = p.id and x.career_id = d.career_id where d.career_id = ? and stage = 'COMPLETED' order by (offer->>'fee')::bigint desc nulls last limit 8", career).forEach(x -> System.out.println("transfer " + x));
        db.queryForList("select stage, title, body from rumour where career_id = ? order by id desc limit 6", career).forEach(x -> System.out.println("rumour " + x));
        int done = db.queryForObject("select count(*) from deal where career_id = ? and stage = 'COMPLETED'", Integer.class, career);
        double perClub = done / db.queryForObject("select count(*)::float from club", Double.class);
        assertTrue(perClub >= .13 && perClub <= 1.8, done + " deals in the last weeks of the window");
        var size = db.queryForMap("select min(n) lo, max(n) hi from (select count(*) n from career_player where career_id = ? and club_id is not null group by club_id) q", career);
        System.out.println("squad sizes " + size);
        assertTrue(((Number) size.get("lo")).intValue() >= 18 && ((Number) size.get("hi")).intValue() <= 40);
        assertEquals(0, db.queryForObject("select count(*) from club_finance where career_id = ? and balance < 0", Integer.class, career), "nobody spends money they do not have");
        assertTrue(db.queryForObject("select count(distinct player_id) from deal where career_id = ? and stage = 'COLLAPSED' and reason like '%chose%'", Integer.class, career) >= 1, "clubs compete for the same players");
        assertEquals(0, db.queryForObject("select count(*) from rumour r left join deal d on d.id = r.deal_id where r.career_id = ? and d.id is null", Integer.class, career), "no rumour without a real deal");
        assertEquals(0, db.queryForObject("select count(*) from (select x.club_id from career_player x join player p on p.id = x.player_id join club k on k.id = x.club_id where x.career_id = ? and x.registered and k.country = 'England' and p.dob <= date '2004-07-01' group by 1 having count(*) > 25) q", Integer.class, career), "English lists stay within the limit");
        assertThrows(ApiException.class, () -> market.bid(c(), db.queryForObject("select player_id from career_player where career_id = ? and club_id <> ? limit 1", Long.class, career, c().clubId), Sale.Offer.cash(1_000_000), null), "the window is closed");
        assertThrows(ApiException.class, () -> app.getBean(RegistrationService.class).choose(c(), List.of()));
        noMoneyAppears();
    }

    @Test @Order(4) void clubsExtendContracts() {
        // Jump to the winter window instead of playing the autumn.
        db.update("update fixture set status = 'CANCELLED' where status = 'SCHEDULED' and season_id in (select id from competition_season where career_id = ?)", career);
        int ending = db.queryForObject("select count(*) from career_player where career_id = ? and contract_until = date '2027-06-30'", Integer.class, career);
        System.out.println("contracts ending next summer after renewals so far: " + ending);
        db.update("with x as (update career set today = date '2026-12-31' where id = ? returning id, today) update seat s set today = x.today from x where s.career_id = x.id", career);
        for (int i = 0; i < 40; i++) app.getBean(WorldService.class).advance(career, WorldService.Step.DAY);
        System.out.println("winter window deals " + db.queryForObject("select count(*) from deal where career_id = ? and stage = 'COMPLETED' and changed > date '2026-12-31'", Integer.class, career) + ", contracts still ending in 2027 " + db.queryForObject("select count(*) from career_player where career_id = ? and contract_until = date '2027-06-30'", Integer.class, career));
        assertTrue(db.queryForObject("select count(*) from career_player where career_id = ? and contract_until = date '2027-06-30'", Integer.class, career) < ending, "clubs extend with players they want to keep");
        noMoneyAppears();
    }
}
