package director.app.world;

import director.app.*;
import director.app.data.Names;
import director.app.model.Career;
import director.domain.*;
import director.tactics.understanding.RecruitmentFit;
import director.world.scout.Estimate;
import director.world.market.*;
import director.world.market.Registration.Rules;
import director.world.market.Rumour.Stage;
import director.world.market.Talks.Verdict;
import director.world.manager.*;
import director.world.people.*;
import director.world.squad.ManagerBrain.Philosophy;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/** Transfers, loans and contracts of every club. AI clubs follow the same rules and budgets as the user. */
@Service
public class MarketService {
    private final JdbcTemplate db;
    private final Json json;
    private final Sql sql;
    private final FinanceService money;
    private final RegistrationService registration;
    private final NewsService news;
    private final TrainingService training;

    private final StaffService staff;

    public MarketService(JdbcTemplate db, Json json, Sql sql, FinanceService money, RegistrationService registration, NewsService news, TrainingService training, StaffService staff) {
        this.db = db; this.json = json; this.sql = sql; this.money = money; this.registration = registration; this.news = news; this.training = training; this.staff = staff;
    }

    // ------------------------------------------------------------------ what everyone knows

    record P(long id, String name, int age, String nat, String nat2, LocalDate dob, List<Position> positions, double ability, double potential, int wage, long value, LocalDate until, Long club, Long parent, long agent, String listed, Contract terms,
             Attributes a, Personality q, Mind mind, LocalDate joined, int caps, double sellOn, Long sellOnClub) {
        Position pos() { return positions.getFirst(); }
        int line() { return switch (pos()) { case GK -> 0; case CB, LB, RB, LWB, RWB -> 1; case ST, LW, RW -> 3; default -> 2; }; }
        /** Part of the team, for finding gaps. */
        int part() { return switch (pos()) { case GK -> 0; case CB -> 1; case LB, RB, LWB, RWB -> 2; case DM, CM -> 3; case ST -> 5; default -> 4; }; }
        Long owner() { return parent != null ? parent : club; }
        double goals() { return line() == 3 ? .35 : line() == 2 ? .12 : .03; }
    }

    record K(long id, String name, double rep, RegistrationService.League league, Philosophy style, long balance, long budget, long wageBudget, double boss, Board.Identity self, Manager.Transfers taste, double youth) {
        /** How strongly the club and its manager prefer players who will still improve, 0-1. */
        double future() { return Math.clamp((self == null ? .4 : .5 * self.youth() + (self.recruitment() == Board.Recruitment.DEVELOP_AND_SELL ? .25 : 0)) + .3 * youth + (taste == Manager.Transfers.POTENTIAL ? .2 : taste == Manager.Transfers.READY_MADE ? -.2 : 0), 0, 1); }
        /** How much the price matters to them; 1 is normal. */
        double thrift() { return 1 + (taste == Manager.Transfers.BARGAINS ? .5 : 0) + (self != null && self.recruitment() == Board.Recruitment.VALUE ? .3 : 0) - (self != null && self.recruitment() == Board.Recruitment.STARS ? .3 : 0); }
    }

    /** How many of each part a squad wants, and how many of them start. */
    private static final int[] WANT = {2, 4, 4, 6, 5, 3}, START = {1, 2, 2, 3, 2, 1};

    private final class Book {
        final Career c;
        final Map<Long, P> players = new LinkedHashMap<>();
        final Map<Long, K> clubs = new LinkedHashMap<>();
        final Map<Long, List<P>> squads = new HashMap<>();
        final Map<Long, Agent> agents = new HashMap<>();
        final Map<String, Double> relations = new HashMap<>();
        final Map<Long, Long> wages = new HashMap<>();
        Map<Long, Double> shares;

        Book(Career c) {
            this.c = c;
            var leagues = registration.leagues(c);
            db.query("select k.id, k.name, k.reputation, f.balance, f.transfer_budget, f.wage_budget, s.philosophy, s.identity::text identity, m.convictions::text convictions, (select manager_reputation from seat where career_id = f.career_id and club_id = k.id) mine from club_finance f join club k on k.id = f.club_id join club_state s on s.career_id = f.career_id and s.club_id = k.id left join manager m on m.career_id = f.career_id and m.club_id = k.id where f.career_id = ? order by k.id", rs -> {
                long id = rs.getLong(1);
                Manager m = rs.getString("convictions") == null ? null : json.read(rs.getString("convictions"), Manager.class);
                double rep = c.human(id) && rs.getObject("mine") != null ? rs.getDouble("mine") : m == null ? 66 : m.reputation();
                if (leagues.containsKey(id)) clubs.put(id, new K(id, rs.getString(2), rs.getDouble(3), leagues.get(id), Philosophy.valueOf(c.at(id).map(Career.Seat::style).orElse(rs.getString(7))), rs.getLong(4), rs.getLong(5), rs.getLong(6), Math.clamp((rep - 52) / 28, 0, 1), rs.getString("identity") == null ? null : json.read(rs.getString("identity"), Board.Identity.class), m == null ? Manager.Transfers.BALANCED : m.transfers(), m == null ? .5 : m.youth()));
            }, c.id);
            db.query("select x.*, p.name, p.dob, p.nationality, p.nationality2, p.positions, p.caps, coalesce(x.joined, p.joined) since from career_player x join player p on p.id = x.player_id where x.career_id = ? and not x.retired order by x.ability desc, x.player_id", rs -> {
                Attributes a = json.attributes(rs.getString("attributes"));
                long id = rs.getLong("player_id");
                LocalDate dob = rs.getObject("dob", LocalDate.class);
                String mind = rs.getString("mind"), terms = rs.getString("terms");
                P p = new P(id, rs.getString("name"), Period.between(dob, c.today).getYears(), rs.getString("nationality"), rs.getString("nationality2"), dob, SquadService.positions(rs.getString("positions")), rs.getDouble("ability"), rs.getDouble("potential"), rs.getInt("wage"), rs.getLong("value"),
                        rs.getObject("contract_until", LocalDate.class), rs.getObject("club_id", Long.class), rs.getObject("parent_id", Long.class), rs.getLong("agent_id"), rs.getString("listed"), terms.equals("{}") ? null : json.read(terms, Contract.class), a, Personality.of(a, c.seed * 31 + id),
                        mind.equals("{}") ? new Mind(.6, 0, .5, null, null) : json.read(mind, Mind.class), rs.getObject("since", LocalDate.class), rs.getInt("caps"), rs.getDouble("sell_on"), rs.getObject("sell_on_club", Long.class));
                players.put(id, p);
                if (p.club != null) squads.computeIfAbsent(p.club, k -> new ArrayList<>()).add(p);
                if (p.owner() != null) wages.merge(p.owner(), (long) p.wage, Long::sum);
            }, c.id);
            db.query("select * from agent where career_id = ?", rs -> { agents.put(rs.getLong("id"), new Agent(rs.getLong("id"), rs.getString("name"), rs.getDouble("reputation"), rs.getDouble("skill"), rs.getDouble("greed"), Agent.Style.valueOf(rs.getString("style")))); }, c.id);
            db.query("select agent_id, club_id, relation from agent_club where career_id = ?", rs -> { relations.put(rs.getLong(1) + ":" + rs.getLong(2), rs.getDouble(3)); }, c.id);
        }

        P player(long id) { P p = players.get(id); if (p == null) throw ApiException.notFound("Player"); return p; }
        /** The squads stay sorted by ability. */
        void move(P p, long from, long to) {
            squads.getOrDefault(from, new ArrayList<>()).remove(p);
            var there = squads.computeIfAbsent(to, k -> new ArrayList<>());
            there.add(p);
            there.sort(Comparator.comparingDouble(P::ability).reversed().thenComparing(P::id));
        }
        List<P> squad(long club) { return squads.getOrDefault(club, List.of()); }
        Agent agent(P p) { return agents.getOrDefault(p.agent, Agent.NONE); }
        double relation(P p, long club) { return relations.getOrDefault(p.agent + ":" + club, 0.0); }

        /** What the player would expect to be at a club, whether or not they are there now. */
        Status role(P p, long club) {
            var others = squad(club).stream().filter(x -> x != p && (x.pos() == Position.GK) == (p.pos() == Position.GK)).toList();
            int rank = (int) others.stream().filter(x -> x.ability > p.ability).count();
            if (p.pos() == Position.GK) return rank == 0 ? Status.IMPORTANT : p.age <= 21 ? Status.PROSPECT : Status.BACKUP;
            double eleventh = others.size() > 10 ? others.get(10).ability : 60;
            return Status.expected(rank + 1, p.ability - eleventh, p.age, p.q);
        }

        /** Share of the club's minutes this season, for players of any club. */
        double share(P p) {
            if (shares == null) {
                shares = new HashMap<>();
                Map<Long, List<LocalDate>> matches = new HashMap<>();
                db.query("select f.home_id, f.away_id, f.match_date from match_result r join fixture f on f.id = r.fixture_id join competition_season s on s.id = f.season_id where s.career_id = ? and s.season_year = ?", rs -> {
                    LocalDate day = rs.getObject(3, LocalDate.class);
                    for (int side = 1; side <= 2; side++) matches.computeIfAbsent(rs.getLong(side), k -> new ArrayList<>()).add(day);
                }, c.id, c.seasonYear);
                db.query("select m.player_id, x.club_id, x.joined, sum(m.minutes) from player_match m join competition_season s on s.id = m.season_id join career_player x on x.career_id = s.career_id and x.player_id = m.player_id and x.club_id = m.club_id where s.career_id = ? and s.season_year = ? group by m.player_id, x.club_id, x.joined", rs -> {
                    LocalDate joined = rs.getObject(3, LocalDate.class);
                    long possible = matches.getOrDefault(rs.getLong(2), List.of()).stream().filter(d -> joined == null || !d.isBefore(joined)).count();
                    shares.put(rs.getLong(1), rs.getDouble(4) / 90 / Math.max(1, possible));
                }, c.id, c.seasonYear);
            }
            return shares.getOrDefault(p.id, 0.0);
        }

        double years(P p) { return ChronoUnit.DAYS.between(c.today, p.until) / 365.0; }

        Motivation.View view(P p, K k, double weekly, Status role) {
            return Motivation.of(new Motivation.Player(p.q, p.age, p.ability, p.potential, p.nat, Talks.fairWage(p.ability), role(p, p.club == null ? k.id : p.club)), new Motivation.Club(k.rep, k.league.tier(), k.league.country(), k.boss, fit(k.style, p)), weekly, role);
        }

        /** The alternative to a move. Without a club almost any reasonable offer is welcome. */
        double stay(P p) {
            if (p.owner() == null || !clubs.containsKey(p.owner())) return -.15;
            Status s = role(p, p.owner());
            return view(p, clubs.get(p.owner()), p.wage, s).total() + Motivation.attachment(p.q, p.mind.trust(), p.mind.frustration(), p.joined == null ? 2 : ChronoUnit.DAYS.between(p.joined, c.today) / 365.0);
        }

        Contract demand(P p, K k, Status role) { return Talks.demand(new Motivation.Player(p.q, p.age, p.ability, p.potential, p.nat, Talks.fairWage(p.ability), role), agent(p), relation(p, k.id), p.wage, 1 + (k.rep - p.ability) / 25, p.line(), role); }

        Sale.Position sale(P p) {
            K k = clubs.get(p.owner());
            int cover = (int) squad(k.id).stream().filter(x -> x != p && x.part() == p.part() && x.ability > p.ability - 3).count();
            double need = Math.clamp(1 - k.balance / (wages.getOrDefault(k.id, 1L) * 15.0), 0, 1);
            return new Sale.Position(p.value, p.age, Math.max(0, years(p)), role(p, k.id), cover, p.listed.equals("SALE"), p.mind.frustration(), need, Math.max(0, k.league.rules().daysLeft(c.today)), p.terms == null ? null : p.terms.release());
        }

        /** Why the rules forbid this move, or empty. */
        Optional<String> forbidden(P p, K k, boolean loan) {
            Rules r = k.league.rules();
            if (p.club != null && !r.open(c.today)) return Optional.of("The transfer window is closed");
            K from = p.owner() == null ? null : clubs.get(p.owner());
            boolean abroad = from == null || !from.league.country().equals(k.league.country()), free = RegistrationService.homegrown(k.league.country(), p.nat, p.nat2, p.dob, null) || p.nat.equals("Ireland") || "Ireland".equals(p.nat2);
            if (r.permit() > 0 && abroad && !free) {
                int points = Registration.permitPoints(p.caps, from == null ? 60 : from.rep, from == null ? 2 : from.league.tier(), p.ability, p.age);
                if (points < r.permit()) return Optional.of(p.name + " would not get a work permit (" + points + " of " + r.permit() + " points)");
            }
            if (loan && r.loansIn() > 0 && squad(k.id).stream().filter(x -> x.parent != null).count() >= r.loansIn()) return Optional.of(k.name + " cannot take more players on loan");
            if (from != null) {
                Rules s = from.league.rules();
                String land = from.league.country();
                if (s.nationals() > 0 && RegistrationService.national(land, p.nat, p.nat2) && squad(from.id).stream().filter(x -> RegistrationService.national(land, x.nat, x.nat2)).count() <= s.nationals()) return Optional.of(from.name + " needs the player to keep enough players from " + land);
            }
            if (from != null && !c.human(from.id) && p.parent == null && squad(from.id).size() <= FEWEST) return Optional.of(from.name + " cannot spare anyone before they have signed a replacement");
            if (squad(k.id).size() >= 40) return Optional.of(k.name + " already has 40 players");
            return Optional.empty();
        }
    }

    /** Rival clubs keep at least this many players. */
    private static final int FEWEST = 20;

    /** 0-1: how the attributes match a way of playing. */
    static double fit(Philosophy s, P p) {
        if (p.pos() == Position.GK || s == Philosophy.BALANCED) return .7;
        List<Attr> l = switch (s) {
            case POSSESSION -> List.of(Attr.PASSING, Attr.FIRST_TOUCH, Attr.DECISIONS, Attr.COMPOSURE);
            case GEGENPRESS -> List.of(Attr.WORK_RATE, Attr.STAMINA, Attr.TEAMWORK, Attr.ACCELERATION);
            case COUNTER -> List.of(Attr.ACCELERATION, Attr.SPRINT_SPEED, Attr.ANTICIPATION, Attr.POSITIONING);
            case DIRECT -> List.of(Attr.STRENGTH, Attr.JUMPING, Attr.HEADING, Attr.WORK_RATE);
            default -> List.of(Attr.CROSSING, Attr.STAMINA, Attr.SPRINT_SPEED, Attr.DRIBBLING);
        };
        return Math.clamp(.7 + (l.stream().mapToInt(p.a::get).average().orElse(65) - p.ability) / 30, 0, 1);
    }

    // ------------------------------------------------------------------ start and calendar

    @Transactional
    public void begin(Career c) {
        if (db.queryForObject("select count(*) from club_finance where career_id = ?", Integer.class, c.id) > 0) return;
        money.begin(c);
        var r = new SplittableRandom(c.seed * 131 + 9);
        Set<String> used = new HashSet<>();
        for (int i = 0; i < 40; i++) db.update("insert into agent (career_id, name, reputation, skill, greed, style) values (?,?,?,?,?,?)", c.id, Names.next(Names.country(i), r, used), Math.round(1000 * Math.pow(r.nextDouble(), 1.3)) / 1000.0, Math.round(1000 * Math.clamp(.5 + .2 * r.nextGaussian(), 0, 1)) / 1000.0, Math.round(1000 * Math.clamp(.45 + .22 * r.nextGaussian(), 0, 1)) / 1000.0, Agent.Style.values()[r.nextInt(3)].name());
        // Better players gather around better-known agents. A few clubs know each agent well, for better or worse.
        Plans.hashed(db, () -> db.update("""
                update career_player x set agent_id = q.agent from (
                    select p.player_id, a.id agent from (select player_id, ntile(40) over (order by ability + 10 * abs(hashint8(player_id * 7 + ?)::numeric) / 2147483648) n from career_player where career_id = ?) p
                    join (select id, row_number() over (order by reputation, id) n from agent where career_id = ?) a on a.n = p.n) q where x.career_id = ? and x.player_id = q.player_id""", c.seed % 1000, c.id, c.id, c.id));
        db.update("insert into agent_club select ?, a.id, k.club_id, round((hashint8(a.id * 7919 + k.club_id + ?)::numeric / 2147483648 * 0.7), 3) from agent a cross join club_finance k where a.career_id = ? and k.career_id = ? and abs(hashint8(a.id * 104729 + k.club_id)::bigint) % 6 = 0", c.id, c.seed % 1000, c.id, c.id);
        registration.submit(c, clubs(c));
    }

    private List<Long> clubs(Career c) { return db.queryForList("select club_id from club_finance where career_id = ?", Long.class, c.id); }

    /** One day of business. Called after midnight, before the day's matches. */
    void day(Career c) {
        begin(c);
        money.payments(c);
        if (c.today.getDayOfMonth() == 1) { money.settle(c); values(c); loansChecked(c); }
        boolean open = registration.leagues(c).values().stream().map(RegistrationService.League::rules).distinct().anyMatch(r -> r.open(c.today));
        int busy = db.queryForObject("select count(*) from deal where career_id = ? and stage not in ('COMPLETED', 'COLLAPSED') and respond_on <= ?", Integer.class, c.id, c.today);
        boolean renewals = c.today.getDayOfMonth() == 1 && c.today.getMonthValue() != 7;
        if (!open && busy == 0 && !renewals) return;
        Book b = new Book(c);
        var r = new SplittableRandom(c.seed * 7_919 + c.today.toEpochDay());
        // Talks of a manager who is behind go on when that manager gets there.
        var behind = c.seats.stream().filter(s -> s.today().isBefore(c.world)).map(Career.Seat::clubId).collect(Collectors.toSet());
        if (busy > 0) { deals(b, r, d -> !behind.contains(d.buyer) && !behind.contains(d.seller)); b = new Book(c); }
        if (renewals) renew(b, r);
        // How many deals each club is already working on. A club only opens its own, so one count serves them all.
        Map<Long, Integer> working = new HashMap<>();
        if (open) db.query("select buyer, count(*) from deal where career_id = ? and " + OPEN + " group by buyer", rs -> { working.put(rs.getLong(1), rs.getInt(2)); }, c.id);
        if (open) for (K k : b.clubs.values()) if (!c.human(k.id) && k.league.rules().open(c.today) && Math.floorMod(k.id + c.today.toEpochDay(), 5) == 0) think(b, k, r, working.getOrDefault(k.id, 0));
        if (b.clubs.values().stream().map(k -> k.league.rules()).distinct().anyMatch(x -> x.daysLeft(c.today) == 0)) registration.submit(c, b.clubs.keySet());
    }

    /** The talks of one manager on a day that the rest of the world has already seen. */
    void ownDay(Career c) {
        long club = c.clubId;
        if (db.queryForObject("select count(*) from deal where career_id = ? and " + OPEN + " and respond_on <= ? and (buyer = ? or seller = ?)", Integer.class, c.id, c.today, club, club) == 0) return;
        c.on(c.today, () -> deals(new Book(c), new SplittableRandom(c.seed * 7_919 + c.today.toEpochDay() + club), d -> d.buyer == club || Objects.equals(d.seller, club)));
    }

    /** Values follow ability and age. */
    private void values(Career c) {
        db.update("""
                update career_player x set value = (round((250000 * exp((x.ability * 0.7 + x.potential * 0.3 - 55) * 0.20) * case when age(?::date, p.dob) >= interval '31 years' then 0.35 when age(?::date, p.dob) >= interval '28 years' then 0.75 else 1 end)::numeric / 50000) * 50000)::bigint
                from player p where p.id = x.player_id and x.career_id = ?""", c.today, c.today, c.id);
    }

    /** 1 July: loans end, contracts run out, yearly clauses are paid and new budgets are set. Call when the new season exists. */
    void newSeason(Career c) {
        begin(c);
        // Finish everything the old season still owes at the old wages.
        money.settle(c);
        Book now = new Book(c);
        // Everyone is registered again below, once all squads are known.
        for (var l : openLoans(c, "l.until <= ?", c.today)) if (endLoan(now, l, true)) now = new Book(c);
        db.query("select n.club_id from competition_registration n join competition_season s on s.id = n.season_id join competition k on k.id = s.competition_id join competition_registration o on o.club_id = n.club_id join competition_season t on t.id = o.season_id join competition j on j.id = t.competition_id where s.career_id = ? and t.career_id = ? and s.season_year = ? and t.season_year = ? and k.type = 'LEAGUE' and j.type = 'LEAGUE' and k.tier < j.tier",
                (rs, i) -> rs.getLong(1), c.id, c.id, c.seasonYear, c.seasonYear - 1).forEach(k -> money.pay(c, k, "PROMOTION_BONUSES", -sum("select coalesce(sum((terms->>'promotion')::bigint), 0) from career_player where career_id = ? and club_id = ?", c.id, k), null, ""));
        for (long k : clubs(c)) money.pay(c, k, "LOYALTY_BONUSES", -sum("select coalesce(sum((terms->>'loyalty')::bigint), 0) from career_player where career_id = ? and club_id = ? and contract_until > ? and (joined is null or joined < ?)", c.id, k, c.today, c.today.minusMonths(6)), null, "");
        db.update("update career_player set wage = round(wage * (1 + (terms->>'rise')::numeric)), terms = jsonb_set(terms, '{wage}', to_jsonb(round(wage * (1 + (terms->>'rise')::numeric))::int)) where career_id = ? and contract_until > ? and (terms->>'rise')::numeric > 0 and (joined is null or joined < ?)", c.id, c.today, c.today.minusMonths(6));

        Book b = new Book(c);
        for (K k : b.clubs.values()) {
            int size = b.squad(k.id).size();
            // Weakest first, so that a small squad keeps its best.
            for (P p : b.squad(k.id).reversed()) if (!p.until.isAfter(c.today)) {
                boolean must = size <= (c.human(k.id) ? 16 : 22) || p.pos() == Position.GK && b.squad(k.id).stream().filter(x -> x.pos() == Position.GK && x.until.isAfter(c.today)).count() < 2;
                if (must) {
                    db.update("update career_player set contract_until = ? where career_id = ? and player_id = ?", LocalDate.of(c.today.getYear() + 1, 6, 30), c.id, p.id);
                    news.to(c, k.id, "CONTRACT", p.name + " stays one more year", "Your squad would have been too small, so the club used a one-year extension.", null, "player:" + p.id);
                    continue;
                }
                size--;
                leave(c, p);
                db.update("update career_player set club_id = null, shirt = null, joined = null, listed = 'NO', mind = '{}', terms = '{}', sell_on = 0, sell_on_club = null, registered = false where career_id = ? and player_id = ?", c.id, p.id);
                news.to(c, k.id, "CONTRACT", p.name + " leaves on a free transfer", "The contract ran out.", null, "player:" + p.id);
            }
        }
        values(c);
        money.newSeason(c);
        registration.submit(c, clubs(c));
    }

    private long sum(String q, Object... args) { return db.queryForObject(q, Long.class, args); }

    // ------------------------------------------------------------------ deals

    record D(long id, long player, Long seller, long buyer, String kind, String stage, Sale.Offer offer, Loan loan, Long asking, Contract demand, Contract terms, int rounds, double score, LocalDate created, LocalDate respondOn) {}

    private <T> T parsed(String s, Class<T> t) { return s == null ? null : json.read(s, t); }

    private List<D> find(Career c, String where, Object... args) {
        List<Object> a = new ArrayList<>(List.of(c.id));
        a.addAll(List.of(args));
        return db.query("select * from deal where career_id = ? and " + where + " order by id", (rs, i) -> new D(rs.getLong("id"), rs.getLong("player_id"), rs.getObject("seller", Long.class), rs.getLong("buyer"), rs.getString("kind"), rs.getString("stage"), parsed(rs.getString("offer"), Sale.Offer.class), parsed(rs.getString("loan"), Loan.class),
                rs.getObject("asking", Long.class), parsed(rs.getString("demand"), Contract.class), parsed(rs.getString("terms"), Contract.class), rs.getInt("rounds"), rs.getDouble("score"), rs.getObject("created", LocalDate.class), rs.getObject("respond_on", LocalDate.class)), a.toArray());
    }

    private static final String OPEN = "stage not in ('COMPLETED', 'COLLAPSED')";

    private void stage(Book b, D d, String to, int days, String reason, SplittableRandom r) {
        db.update("update deal set stage = ?, changed = ?, respond_on = ?, reason = ? where id = ?", to, b.c.today, b.c.today.plusDays(days), reason, d.id);
        if (to.equals("COUNTERED") || d.kind.equals("RENEWAL")) return;
        leak(b, d, Stage.valueOf(to), r);
    }

    private void leak(Book b, D d, Stage s, SplittableRandom r) {
        P p = b.player(d.player);
        double fame = Math.clamp((p.ability - 60) / 18, .05, 1);
        if (r == null) r = new SplittableRandom(b.c.seed + d.id * 31 + s.ordinal());
        String from = d.seller == null ? "the free market" : b.clubs.get(d.seller).name;
        Rumour.leak(s, p.name, b.clubs.get(d.buyer).name, from, d.offer == null ? 0 : d.offer.fee(), fame, r).ifPresent(x -> db.update("insert into rumour (career_id, day, deal_id, player_id, stage, title, body, certainty) values (?,?,?,?,?,?,?,?)", b.c.id, b.c.today, d.id, p.id, s.name(), d.kind.equals("LOAN") && s == Stage.COMPLETED ? x.title().replace(" sign ", " borrow ") : x.title(), x.body(), x.certainty()));
    }

    private void end(Book b, D d, String reason, SplittableRandom r) {
        stage(b, d, "COLLAPSED", 0, reason, r);
        for (Long k : Arrays.asList(d.buyer, d.seller)) news.to(b.c, k, "TRANSFER", "Talks over " + b.player(d.player).name + " have ended", reason, null, "deal:" + d.id);
        // Failed talks cool the relationship a little.
        if (d.stage.equals("NEGOTIATION")) relate(b, b.player(d.player), d.buyer, -.05);
    }

    private void relate(Book b, P p, long club, double change) {
        if (p.agent == 0) return;
        db.update("insert into agent_club values (?,?,?,?) on conflict (agent_id, club_id) do update set relation = greatest(-1, least(1, agent_club.relation + ?))", b.c.id, p.agent, club, change, change);
    }

    private void deals(Book b, SplittableRandom r, java.util.function.Predicate<D> turn) {
        Career c = b.c;
        for (D d : find(c, OPEN + " and respond_on <= ?", c.today)) {
            if (!turn.test(d)) continue;
            P p = b.player(d.player);
            K buyer = b.clubs.get(d.buyer);
            boolean mine = c.human(d.buyer);
            if (!Objects.equals(p.owner(), d.seller)) { end(b, d, p.name + " has joined another club.", r); continue; }
            Optional<String> no = b.forbidden(p, buyer, d.kind.equals("LOAN"));
            if (no.isPresent()) { end(b, d, no.get() + ".", r); continue; }
            switch (d.stage) {
                case "OFFER" -> {
                    if (c.human(d.seller)) { end(b, d, buyer.name + " got no answer and looked elsewhere.", r); continue; }
                    if (d.kind.equals("LOAN")) {
                        String answer = lend(b, p, buyer, d.loan);
                        if (answer != null) end(b, d, answer, r); else agreed(b, d, p, buyer, r);
                        continue;
                    }
                    var x = Sale.answer(d.offer, b.sale(p));
                    if (x.verdict() == Verdict.ACCEPT) agreed(b, d, p, buyer, r);
                    else if (x.verdict() == Verdict.REJECT || d.rounds >= 4) end(b, d, x.reason(), r);
                    else {
                        db.update("update deal set asking = ?, rounds = rounds + 1 where id = ?", x.asking(), d.id);
                        stage(b, d, "COUNTERED", mine ? 10 : 1, x.reason(), r);
                        if (mine) news.to(c, d.buyer, "TRANSFER", b.clubs.get(d.seller).name + " want more for " + p.name, x.reason() + " They ask for about " + euros(x.asking()) + ".", null, "deal:" + d.id);
                    }
                }
                case "COUNTERED" -> {
                    if (mine) { end(b, d, "Your club did not improve the offer in time.", r); continue; }
                    boolean fromUser = c.human(d.seller);
                    // What the buyer is ready to pay: the going rate, or a little more for someone they really need.
                    double top = Math.min(buyer.budget, Sale.asking(b.sale(p)) * 1.12);
                    if (d.asking > top) { end(b, d, "The price is too high for " + buyer.name + ".", r); continue; }
                    db.update("update deal set offer = ?::jsonb where id = ?", json.write(new Sale.Offer(d.asking, 0, 0, 0, d.offer.sellOn())), d.id);
                    if (fromUser) agreed(b, d, p, buyer, r); else stage(b, d, "OFFER", 1, "", r);
                }
                case "NEGOTIATION" -> {
                    if (mine) { end(b, d, "Your club made no acceptable contract offer in time.", r); continue; }
                    var got = settleTerms(b, p, buyer, d.kind.equals("LOAN"));
                    if (got.terms == null) end(b, d, got.reason, r);
                    else { db.update("update deal set terms = ?::jsonb, score = ? where id = ?", json.write(got.terms), got.score, d.id); stage(b, d, "AGREEMENT", 2, "", r); }
                }
                default -> { }
            }
        }
        // Agreed players decide between everyone who reached this point.
        Map<Long, List<D>> ready = find(c, "stage = 'AGREEMENT' and respond_on <= ?", c.today).stream().filter(turn).collect(Collectors.groupingBy(D::player, TreeMap::new, Collectors.toList()));
        Map<Long, Long> spent = new HashMap<>();
        for (var e : ready.entrySet()) {
            var rivals = find(c, "player_id = ? and " + OPEN, e.getKey());
            D best = rivals.stream().filter(d -> d.stage.equals("AGREEMENT")).max(Comparator.comparingDouble(D::score)).orElseThrow();
            K k = b.clubs.get(best.buyer);
            long cost = best.offer == null ? best.loan == null ? 0 : best.loan.fee() : best.offer.fee();
            if (cost > k.budget - spent.getOrDefault(k.id, 0L)) { end(b, best, "The money is no longer there.", r); continue; }
            var no = b.forbidden(b.player(best.player), k, best.kind.equals("LOAN"));
            if (no.isPresent()) { end(b, best, no.get() + ".", r); continue; }
            spent.merge(k.id, cost, Long::sum);
            complete(b, best, r);
            for (D d : rivals) if (d.id != best.id) end(b, d, b.player(d.player).name + " chose " + k.name + (rivals.size() > 1 && d.stage.equals("AGREEMENT") ? " after comparing the offers." : "."), r);
        }
    }

    private void agreed(Book b, D d, P p, K buyer, SplittableRandom r) {
        boolean mine = b.c.human(d.buyer);
        db.update("update deal set demand = ?::jsonb, rounds = 0 where id = ?", json.write(b.demand(p, buyer, b.role(p, buyer.id))), d.id);
        stage(b, d, "NEGOTIATION", mine ? 14 : 1, "", r);
        if (mine) news.to(b.c, d.buyer, "TRANSFER", b.clubs.get(d.seller).name + " accept your offer for " + p.name, "You can now discuss terms with the player and " + b.agent(p).name() + ".", null, "deal:" + d.id);
        news.to(b.c, d.seller, "TRANSFER", buyer.name + " are talking to " + p.name, "The clubs have agreed. The player now decides.", null, "deal:" + d.id);
    }

    private record Got(Contract terms, double score, String reason) {}

    /** AI clubs start a little under the demand and move up while it is worth it. */
    private Got settleTerms(Book b, P p, K k, boolean loan) {
        Status role = b.role(p, k.id);
        double stay = b.stay(p);
        if (loan) {
            double v = b.view(p, k, p.wage, role).total() - stay;
            // A loan is not forever, so playing regularly counts most.
            return v + (role.share >= b.share(p) + .2 ? .35 : 0) > 0 ? new Got(Contract.plain(p.wage, 1, role), v, "") : new Got(null, 0, "The player does not want to go there on loan.");
        }
        Contract ask = b.demand(p, k, role), offer = ask.withWage((int) (ask.wage() * .92));
        long room = Math.max(k.wageBudget - b.wages.getOrDefault(k.id, 0L), 0);
        for (int i = 0; i < 6; i++) {
            if (offer.wage() > room) return new Got(null, 0, "The wage demands do not fit " + k.name + "'s budget.");
            var view = b.view(p, k, offer.weekly(role.share, p.goals()), role);
            var x = Talks.answer(offer, ask, view, stay, b.agent(p), b.relation(p, k.id), i, p.goals());
            if (x.verdict() == Verdict.ACCEPT) return new Got(offer, view.total(), "");
            if (x.verdict() == Verdict.REJECT || x.counter().wage() > ask.wage() * 1.1) return new Got(null, 0, x.reason());
            offer = x.counter();
        }
        return new Got(null, 0, "No agreement was found.");
    }

    /** Whether an AI club lends a player. @return the objection, or null if it agrees */
    private String lend(Book b, P p, K to, Loan l) {
        if (p.parent != null) return "The player is already on loan.";
        Status now = b.role(p, p.club);
        if (now.share > .4 && !p.listed.equals("LOAN")) return "The player is needed at the club.";
        if (l.wageShare() < Math.min(.5, .3 + (p.wage > 15000 ? .2 : 0))) return "The club wants a larger share of the wages to be paid.";
        if (l.option() != null && l.option() < Sale.asking(b.sale(p)) * 1.05) return "The buying option is too cheap.";
        if (p.age <= 22 && b.role(p, to.id).share < .3) return "The player would not play enough there to develop.";
        return null;
    }

    // ------------------------------------------------------------------ completing

    /** Removes traces at the old club that would otherwise point to someone who is gone. */
    private void leave(Career c, P p) {
        if (!c.human(p.club)) return;
        c.as(p.club, () -> forget(c, p));
    }

    private void forget(Career c, P p) {
        for (var t : db.query("select id, starters, bench from user_tactic where seat_id = ?", (rs, i) -> new Object[]{rs.getLong(1), rs.getArray(2).getArray(), rs.getArray(3).getArray()}, c.seat)) {
            Long[] xi = (Long[]) t[1], bench = (Long[]) t[2];
            db.update("update user_tactic set starters = ?, bench = ? where id = ?", Arrays.stream(xi).map(x -> Objects.equals(x, p.id) ? null : x).toArray(Long[]::new), Arrays.stream(bench).filter(x -> !Objects.equals(x, p.id)).toArray(Long[]::new), t[0]);
        }
        db.update("delete from tactic_understanding where player_id = ? and tactic_id in (select id from user_tactic where seat_id = ?)", p.id, c.seat);
        db.update("delete from bond where career_id = ? and (a = ? or b = ?)", c.id, p.id, p.id);
        training.upheaval(c, .02);
    }

    private int shirt(Career c, long club) {
        var used = new HashSet<>(db.queryForList("select shirt from career_player where career_id = ? and club_id = ? and shirt is not null", Integer.class, c.id, club));
        int n = 2;
        while (used.contains(n)) n++;
        return n;
    }

    private void arrive(Career c, P p, long club, Long parent, Status role) {
        leave(c, p);
        // A role promised in the contract is a promise like any other.
        Mind mind = new Mind(.6, 0, role.share, c.human(club) && role.share >= .3 ? new Mind.Promise(c.today.plusDays(120), role.share, 0, 0) : null, null);
        db.update("update career_player set club_id = ?, parent_id = ?, shirt = ?, joined = ?, mind = ?::jsonb, listed = 'NO', registered = false, morale = greatest(morale, 0.75) where career_id = ? and player_id = ?", club, parent, shirt(c, club), c.today, json.write(mind), c.id, p.id);
    }

    private void complete(Book b, D d, SplittableRandom r) {
        Career c = b.c;
        P p = b.player(d.player);
        K to = b.clubs.get(d.buyer);
        Contract t = d.terms;
        if (d.kind.equals("LOAN")) {
            if (d.loan.fee() > 0) { money.pay(c, d.buyer, "LOAN_FEE", -d.loan.fee(), p.id, ""); money.pay(c, d.seller, "LOAN_FEE", d.loan.fee(), p.id, ""); money.budget(c, d.buyer, -d.loan.fee()); }
            arrive(c, p, d.buyer, d.seller, t.role());
            db.update("insert into loan (career_id, player_id, parent, club, since, until, terms) values (?,?,?,?,?,?,?::jsonb)", c.id, p.id, d.seller, d.buyer, c.today, d.loan.until(), json.write(d.loan));
        } else {
            transferMoney(b, p, d.seller, d.buyer, d.offer, t);
            arrive(c, p, d.buyer, null, t.role());
            sign(c, p, t, d.buyer, d.offer == null ? 0 : d.offer.sellOn(), d.seller);
        }
        stage(b, d, "COMPLETED", 0, "", r);
        relate(b, p, d.buyer, .08);
        registration.submit(c, d.seller == null ? List.of(d.buyer) : List.of(d.buyer, d.seller));
        if (Boolean.TRUE.equals(db.queryForObject("select bool_or(own_registration) from seat where career_id = ? and club_id = ?", Boolean.class, c.id, d.buyer))) news.to(c, d.buyer, "TRANSFER", p.name + " is not registered yet", "You manage the squad list yourself. Add the player before the window closes.", null, "player:" + p.id);
        news.to(c, d.buyer, "TRANSFER", p.name + " joins your club", d.kind.equals("LOAN") ? "On loan until " + NewsService.day(d.loan.until()) + "." : (d.offer == null ? "The player arrives without a fee" : "The fee is " + euros(d.offer.fee())) + ". The contract runs for " + t.years() + (t.years() == 1 ? " year." : " years."), null, "deal:" + d.id);
        news.to(c, d.seller, "TRANSFER", p.name + " joins " + to.name, d.kind.equals("LOAN") ? "On loan until " + NewsService.day(d.loan.until()) + "." : d.offer == null ? "The contract was ending, so there is no fee." : "The fee is " + euros(d.offer.fee()) + ".", null, "deal:" + d.id);
    }

    private void transferMoney(Book b, P p, Long seller, long buyer, Sale.Offer o, Contract t) {
        Career c = b.c;
        long agent = Math.round(b.agent(p).commission() * (o == null ? t.wage() * 52.0 : o.fee()));
        money.pay(c, buyer, "AGENT_FEE", -agent, p.id, b.agent(p).name());
        money.pay(c, buyer, "SIGNING_FEE", -t.signingFee(), p.id, "");
        if (o == null || seller == null) return;
        money.budget(c, buyer, -o.fee());
        money.pay(c, buyer, "TRANSFER_FEE", -o.first(), p.id, "");
        money.pay(c, seller, "TRANSFER_FEE", o.first(), p.id, "");
        for (int i = 1; i <= o.instalments(); i++) db.update("insert into payment_due (career_id, payer, receiver, player_id, amount, due, since) values (?,?,?,?,?,?,?)", c.id, buyer, seller, p.id, o.fee() / (o.instalments() + 1), c.today.plusYears(i), c.today);
        if (o.addOn() > 0) db.update("insert into payment_due (career_id, payer, receiver, player_id, amount, matches, since) values (?,?,?,?,?,?,?)", c.id, buyer, seller, p.id, o.addOn(), o.addOnMatches(), c.today);
        long share = p.sellOnClub == null ? 0 : Math.round(o.fee() * p.sellOn);
        if (share > 0) { money.pay(c, seller, "SELL_ON", -share, p.id, ""); money.pay(c, p.sellOnClub, "SELL_ON", share, p.id, ""); }
        money.budget(c, seller, Math.round((o.fee() - share) * .7));
    }

    private void sign(Career c, P p, Contract t, long club, double sellOn, Long seller) {
        int end = c.today.getYear() + t.years() - (c.today.getMonthValue() < 7 ? 1 : 0);
        db.update("update career_player set wage = ?, contract_until = ?, terms = ?::jsonb, sell_on = ?, sell_on_club = ? where career_id = ? and player_id = ?", t.wage(), LocalDate.of(end, 6, 30), json.write(t), sellOn, sellOn > 0 ? seller : null, c.id, p.id);
    }

    static String euros(long v) { return v >= 1_000_000 ? String.format(Locale.ROOT, "€%.1fm", v / 1e6) : "€" + Math.round(v / 1000.0) + "k"; }

    // ------------------------------------------------------------------ loans

    record L(long id, long player, long parent, long club, LocalDate since, Loan terms) {}

    private List<L> openLoans(Career c, String where, Object... args) {
        List<Object> a = new ArrayList<>(List.of(c.id));
        a.addAll(List.of(args));
        return db.query("select l.* from loan l where l.career_id = ? and l.ended is null and " + where + " order by l.id", (rs, i) -> new L(rs.getLong("id"), rs.getLong("player_id"), rs.getLong("parent"), rs.getLong("club"), rs.getObject("since", LocalDate.class), json.read(rs.getString("terms"), Loan.class)), a.toArray());
    }

    /** Keeps the book up to date when the player returns. @return whether the club bought the player instead, so that the book is out of date */
    private boolean endLoan(Book b, L l, boolean planned) {
        Career c = b.c;
        P p = b.player(l.player);
        K club = b.clubs.get(l.club), parent = b.clubs.get(l.parent);
        String outcome = "RETURNED";
        Long price = l.terms.option();
        if (planned && price != null && price <= club.budget || planned && l.terms.obligation()) {
            boolean wanted = l.terms.obligation() || !c.human(l.club) && b.role(p, l.club).share >= .55 && price <= Sale.asking(b.sale(p));
            var got = wanted ? settleTerms(b, p, club, false) : null;
            // An obligation was agreed by everyone in advance, so the player's present wage simply continues.
            Contract t = got != null && got.terms != null ? got.terms : l.terms.obligation() ? Contract.plain(p.wage, 3, b.role(p, l.club)) : null;
            if (t != null) {
                transferMoney(b, p, l.parent, l.club, Sale.Offer.cash(price), t);
                db.update("update career_player set parent_id = null where career_id = ? and player_id = ?", c.id, p.id);
                sign(c, p, t, l.club, 0, null);
                outcome = "BOUGHT";
            }
        }
        db.update("update loan set ended = ?, outcome = ? where id = ?", c.today, planned ? outcome : "RECALLED", l.id);
        if (!outcome.equals("BOUGHT")) {
            arrive(c, p, l.parent, null, b.role(p, l.parent));
            db.update("update career_player set mind = '{}' where career_id = ? and player_id = ?", c.id, p.id);
            b.move(p, l.club, l.parent);
        }
        if (!planned) registration.submit(c, List.of(l.parent, l.club));
        for (long k : new long[]{l.parent, l.club}) news.to(c, k, "TRANSFER", outcome.equals("BOUGHT") ? club.name + " buy " + p.name : p.name + " returns to " + parent.name, "The loan at " + club.name + " has ended.", null, "player:" + p.id);
        return outcome.equals("BOUGHT");
    }

    /** Monthly look at playing time. Owners call players back in a window if the agreement is not kept. */
    private void loansChecked(Career c) {
        var open = openLoans(c, "l.since < ?", c.today.minusDays(60));
        if (open.isEmpty()) return;
        Book b = new Book(c);
        for (L l : open) {
            P p = b.player(l.player);
            if (b.share(p) >= l.terms.minShare() * .7) continue;
            if (c.human(l.parent)) news.to(c, l.parent, "LOAN", p.name + " is hardly playing on loan", b.clubs.get(l.club).name + " agreed to " + Math.round(l.terms.minShare() * 100) + "% of the minutes. It is " + Math.round(b.share(p) * 100) + "% so far.", null, "player:" + p.id);
            else if (l.terms.recall() && b.clubs.get(l.parent).league.rules().open(c.today)) endLoan(b, l, false);
        }
    }

    @Transactional
    public void recall(Career c, long player) {
        L l = openLoans(c, "l.player_id = ? and l.parent = ?", player, c.clubId).stream().findFirst().orElseThrow(() -> ApiException.notFound("Loan"));
        if (!l.terms.recall()) throw ApiException.conflict("The loan has no recall clause");
        if (!registration.leagues(c).get(c.clubId).rules().open(c.today)) throw ApiException.conflict("A recall is only possible while the transfer window is open");
        endLoan(new Book(c), l, false);
    }

    // ------------------------------------------------------------------ AI clubs

    private void think(Book b, K k, SplittableRandom r, int working) {
        Career c = b.c;
        var squad = b.squad(k.id);
        // Players without a future at the club go on the list.
        List<Object[]> list = new ArrayList<>();
        for (P p : squad) if (p.listed.equals("NO") && p.parent == null) {
            Status s = b.role(p, k.id);
            if (p.age <= 21 && s.share <= .15 && b.share(p) < .1 && p.potential > p.ability + 2) list.add(new Object[]{"LOAN", c.id, p.id});
            else if (squad.size() > 27 && s == Status.BACKUP && p.age > 21 && p.pos() != Position.GK || p.mind.frustration() > .7) list.add(new Object[]{"SALE", c.id, p.id});
        }
        if (!list.isEmpty()) db.batchUpdate("update career_player set listed = ? where career_id = ? and player_id = ?", list);
        if (squad.size() >= 32 || working >= 2) return;
        double level = squad.stream().limit(14).mapToDouble(P::ability).average().orElse(65);
        int part = -1;
        double worst = .9;
        for (int i = 0; i < 6; i++) {
            int x = i;
            var here = squad.stream().filter(p -> p.part() == x).toList();
            double best = here.stream().limit(START[i]).mapToDouble(p -> p.ability - (p.age >= 32 ? 2.5 : 0) - (b.years(p) < .6 ? 1 : 0)).average().orElse(level - 12);
            // Weak starters or too few players.
            double need = Math.max(0, level - best) * .35 + Math.max(0, WANT[i] - here.size()) * .8 + .5 * r.nextDouble();
            if (need > worst) { worst = need; part = i; }
        }
        if (part < 0) return;
        int want = part;
        long wageRoom = k.wageBudget - b.wages.getOrDefault(k.id, 0L);
        double now = squad.stream().filter(p -> p.part() == want).limit(START[want]).mapToDouble(P::ability).min().orElse(level - 6);
        boolean thin = squad.stream().filter(p -> p.part() == want).count() < WANT[want];
        // Whoever turned them down lately is left alone, so that they move on to the next name.
        Set<Long> tried = new HashSet<>(db.queryForList("select player_id from deal where career_id = ? and buyer = ? and created > ?", Long.class, c.id, k.id, c.today.minusDays(120)));
        P best = null;
        double top = 0;
        boolean borrow = false;
        for (P p : b.players.values()) {
            if (p.part() != want || p.parent != null || tried.contains(p.id) || Objects.equals(p.club, k.id) || p.ability < now - (thin ? 4 : 0) || p.ability > level + 9 || p.wage > Math.max(wageRoom, 0) * 1.1 || p.joined != null && p.club != null && ChronoUnit.DAYS.between(p.joined, c.today) < 150 && p.joined.isAfter(c.today.minusYears(1))) continue;
            boolean loan = p.club != null && p.listed.equals("LOAN");
            long price = p.club == null || loan ? 0 : Sale.asking(b.sale(p));
            if (price > k.budget * .8) continue;
            double score = (p.ability - now) * .5 + (p.age <= 24 ? (.05 + .45 * k.future()) * (p.potential - p.ability) : p.age >= 31 ? -.8 * (p.age - 30) : 0) + 3 * (fit(k.style, p) - .7) - 3.0 * k.thrift() * price / Math.max(1, k.budget) + (p.listed.equals("NO") ? 0 : .8) + (p.club != null && !c.human(p.club) && b.clubs.get(p.club).league.country().equals(k.league.country()) ? .5 : 0) + (k.self != null && k.self.recruitment() == Board.Recruitment.LOCAL && p.nat.equals(k.league.country()) ? 1.2 : 0) + 1.5 * r.nextDouble();
            if (score <= top) continue;
            // Expensive questions last: would the player come at all, and is it allowed?
            Status role = b.role(p, k.id);
            if (b.view(p, k, Talks.fairWage(p.ability), role).total() < b.stay(p) - .1 && !loan || b.forbidden(p, k, loan).isPresent() || loan && role.share < .3) continue;
            best = p; top = score; borrow = loan;
        }
        if (best == null) return;
        P p = best;
        long asking = p.club == null || borrow ? 0 : Sale.asking(b.sale(p)), fee = Math.round(asking * (.78 + .22 * r.nextDouble()) / 25_000) * 25_000;
        Loan loan = borrow ? new Loan(0, p.wage > 15000 ? .6 : 1, .4, endOfSeason(c), true, null, false, "Regular senior football") : null;
        D d = open(c, p, k.id, p.club == null ? "FREE" : borrow ? "LOAN" : "TRANSFER", p.club == null || borrow ? null : new Sale.Offer(fee, fee > k.budget / 3 ? 1 : 0, 0, 0, p.age <= 21 ? .1 : 0), loan, c.human(p.club) ? 7 : 2);
        news.to(c, p.club, "TRANSFER", k.name + (borrow ? " want to borrow " : " make an offer for ") + p.name, loan != null ? "They would pay " + Math.round(loan.wageShare() * 100) + "% of the wages and expect the player to feature regularly." : "They offer " + euros(fee) + ". You have a week to answer.", null, "player:" + p.id);
        if (p.club == null) agreedFree(b, d, p, k, r);
        else leak(b, d, r.nextInt(3) == 0 ? Stage.MONITORING : Stage.OFFER, r);
    }

    private static LocalDate endOfSeason(Career c) { return LocalDate.of(c.today.getMonthValue() >= 7 ? c.today.getYear() + 1 : c.today.getYear(), 6, 30); }

    private D open(Career c, P p, long buyer, String kind, Sale.Offer o, Loan l, int days) {
        long id = db.queryForObject("insert into deal (career_id, player_id, seller, buyer, kind, stage, offer, loan, created, changed, respond_on) values (?,?,?,?,?,'OFFER',?::jsonb,?::jsonb,?,?,?) returning id", Long.class, c.id, p.id, p.owner(), buyer, kind, o == null ? null : json.write(o), l == null ? null : json.write(l), c.today, c.today, c.today.plusDays(days));
        return find(c, "id = ?", id).getFirst();
    }

    private void agreedFree(Book b, D d, P p, K k, SplittableRandom r) {
        db.update("update deal set demand = ?::jsonb where id = ?", json.write(b.demand(p, k, b.role(p, k.id))), d.id);
        stage(b, d, "NEGOTIATION", b.c.human(d.buyer) ? 14 : 1, "", r);
    }

    /** From January clubs extend with players they want to keep. */
    private void renew(Book b, SplittableRandom r) {
        for (K k : b.clubs.values()) if (!b.c.human(k.id)) for (P p : b.squad(k.id)) {
            double years = b.years(p);
            if (p.parent != null || years > 1.05 || years < 0) continue;
            Status s = b.role(p, k.id);
            if (s.share < .3 && !(p.age <= 22 && p.potential > p.ability + 3) || p.age >= 35 || r.nextDouble() > (years < .55 ? .45 : .15)) continue;
            Contract ask = b.demand(p, k, s);
            if (b.wages.getOrDefault(k.id, 0L) - p.wage + ask.wage() > k.wageBudget * 1.05) continue;
            var view = b.view(p, k, ask.weekly(s.share, p.goals()), s);
            // Someone who has outgrown the club, or is unhappy, lets the contract run down.
            if (view.total() + Motivation.attachment(p.q, p.mind.trust(), p.mind.frustration(), 2) < .05) continue;
            money.pay(b.c, k.id, "SIGNING_FEE", -ask.signingFee(), p.id, "");
            sign(b.c, p, ask, k.id, p.sellOn, p.sellOnClub);
            b.wages.merge(k.id, (long) ask.wage() - p.wage, Long::sum);
        }
    }

    // ------------------------------------------------------------------ the user's desk

    public record Person(long id, String name, int age, String positions, String nationality, Long clubId, String club, double ability, double potential, int wage, long value, LocalDate contractUntil, String listed, Estimate abilityRange, Estimate potentialRange, double knowledge) {}

    private Person person(Book b, P p) { return person(b, p, staff.judge(b.c)); }

    private static StaffService.Judged judged(P p, StaffService.Judge j) { return j.of(p.id, p.club, p.parent, p.ability, p.potential, p.age); }

    private Person person(Book b, P p, StaffService.Judge j) {
        var seen = judged(p, j);
        return new Person(p.id, p.name, p.age, p.positions.stream().map(Enum::name).collect(Collectors.joining(",")), p.nat, p.club, p.club == null ? "Free agent" : b.clubs.get(p.club).name, seen.ability().middle(), seen.potential().middle(), p.wage, p.value, p.until, p.listed, seen.ability(), seen.potential(), seen.knowledge());
    }

    public record Deal(long id, Person player, boolean buying, String kind, String stage, String other, Sale.Offer offer, Loan loan, Long asking, Contract demand, Contract terms, LocalDate created, LocalDate answerBy, String reason) {}

    public record View(boolean windowOpen, int windowDays, long balance, long transferBudget, long wageBudget, long wages, List<Deal> deals, List<Map<String, Object>> loans, List<Map<String, Object>> rumours) {}

    @Transactional
    public View view(Career c) {
        begin(c);
        Book b = new Book(c);
        K me = b.clubs.get(c.clubId);
        List<Deal> deals = new ArrayList<>();
        Map<Long, String> reasons = new HashMap<>();
        db.query("select id, reason from deal where career_id = ? and (buyer = ? or seller = ?)", rs -> { reasons.put(rs.getLong(1), rs.getString(2)); }, c.id, c.clubId, c.clubId);
        for (D d : find(c, "(buyer = ? or seller = ?) and (" + OPEN + " or changed > ?)", c.clubId, c.clubId, c.today.minusDays(60))) {
            // Deals for players who have retired since are history.
            if (!b.players.containsKey(d.player)) continue;
            boolean buying = d.buyer == c.clubId;
            Long other = buying ? d.seller : (Long) d.buyer;
            deals.add(new Deal(d.id, person(b, b.player(d.player)), buying, d.kind, d.stage, other == null ? null : b.clubs.get(other).name, d.offer, d.loan, d.asking, buying ? d.demand : null, d.terms, d.created, d.respondOn, reasons.get(d.id)));
        }
        return new View(me.league.rules().open(c.today), me.league.rules().daysLeft(c.today), me.balance, me.budget, me.wageBudget, b.wages.getOrDefault(me.id, 0L), deals.reversed(),
                sql.rows("select l.player_id, p.name, k.name club, o.name parent, l.since, l.until, l.terms from loan l join player p on p.id = l.player_id join club k on k.id = l.club join club o on o.id = l.parent where l.career_id = ? and l.ended is null and (l.parent = ? or l.club = ?)", c.id, c.clubId, c.clubId),
                sql.rows("select r.day, r.stage, r.player_id, r.title, r.body, r.certainty from rumour r where r.career_id = ? order by r.id desc limit 40", c.id));
    }

    public List<Map<String, Object>> ledger(Career c) { return sql.rows("select l.day, l.kind, l.amount, l.player_id, p.name player, l.note from ledger l left join player p on p.id = l.player_id where l.career_id = ? and l.club_id = ? order by l.id desc limit 200", c.id, c.clubId); }

    /** What to put first. It decides who is among the 100 that are given, not only their order. */
    public enum Order {
        ABILITY(Comparator.comparingDouble(Person::ability).reversed()), POTENTIAL(Comparator.comparingDouble(Person::potential).reversed()), CHEAPEST(Comparator.comparingLong(Person::value)), DEAREST(Comparator.comparingLong(Person::value).reversed()),
        YOUNGEST(Comparator.comparingInt(Person::age)), WAGE(Comparator.comparingInt(Person::wage)), CONTRACT(Comparator.comparing(Person::contractUntil, Comparator.nullsLast(Comparator.naturalOrder())));
        final Comparator<Person> by;
        Order(Comparator<Person> by) { this.by = by.thenComparing(Comparator.comparingDouble(Person::ability).reversed()).thenComparing(Person::id); }
    }

    /**
     * Every condition is optional.
     *
     * @param text      part of the name, club or nationality; accents do not matter
     * @param positions any of these is enough
     * @param listed    everyone on a list, for sale or for loan
     * @param on        only this list, SALE or LOAN
     */
    public record Search(String text, Set<Position> positions, Integer minAge, Integer maxAge, Double minAbility, Double minPotential, Long maxValue, Integer maxWage, LocalDate contractBefore, boolean listed, String on, boolean free, Order order) {
        public Search(String text, Position position, Integer minAge, Integer maxAge, Double minAbility, Double minPotential, Long maxValue, boolean listed, boolean free) { this(text, position == null ? Set.of() : Set.of(position), minAge, maxAge, minAbility, minPotential, maxValue, null, null, listed, null, free, Order.ABILITY); }
    }

    private static String plain(String s) { return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).replace('ø', 'o').replace('ł', 'l').replace('đ', 'd').replace('ı', 'i').replace("ß", "ss").replace("æ", "ae"); }

    /** The first 100 matches by what our scouts believe; the transfer list is given in full. */
    public List<Person> search(Career c, Search s) {
        Book b = new Book(c);
        var j = staff.judge(c);
        String text = s.text == null ? "" : plain(s.text.strip());
        return b.players.values().stream().filter(p -> !Objects.equals(p.owner(), c.clubId)
                && (s.positions.isEmpty() || p.positions.stream().anyMatch(s.positions::contains)) && (s.minAge == null || p.age >= s.minAge) && (s.maxAge == null || p.age <= s.maxAge)
                && (s.maxValue == null || p.value <= s.maxValue) && (s.maxWage == null || p.wage <= s.maxWage) && (s.contractBefore == null || p.club != null && p.until != null && p.until.isBefore(s.contractBefore))
                && (!s.listed || !p.listed.equals("NO")) && (s.on == null || p.listed.equals(s.on)) && (!s.free || p.club == null)
                && (text.isEmpty() || plain(p.name).contains(text) || plain(p.nat).contains(text) || p.club != null && plain(b.clubs.get(p.club).name).contains(text)))
                .map(p -> person(b, p, j)).filter(p -> (s.minAbility == null || p.ability >= s.minAbility) && (s.minPotential == null || p.potential >= s.minPotential))
                .sorted(s.order.by).limit(s.listed ? Long.MAX_VALUE : 100).toList();
    }

    /**
     * What the staff can say about a target before any contact.
     *
     * @param priceLow  and high: an estimate, not the club's real price
     */
    public record Assessment(Person player, Long priceLow, Long priceHigh, String agent, String agentStyle, String agentRelation, Status role, int wageEstimate, List<Motivation.Reason> thoughts, String interest, RecruitmentFit fit, String obstacle) {}

    public Assessment assess(Career c, long player) {
        Book b = new Book(c);
        P p = b.player(player);
        if (Objects.equals(p.owner(), c.clubId)) throw ApiException.invalid("That player already belongs to your club");
        K me = b.clubs.get(c.clubId);
        Status role = b.role(p, me.id);
        Contract ask = b.demand(p, me, role);
        var view = b.view(p, me, ask.weekly(role.share, p.goals()), role);
        double edge = view.total() - b.stay(p), rel = b.relation(p, me.id);
        // The estimate is off by a fixed amount per player, so asking again does not reveal more.
        double err = 1 + .15 * new SplittableRandom(c.seed + p.id * 13).nextGaussian();
        Long low = null, high = null;
        if (p.owner() != null) { long x = Math.round(Sale.asking(b.sale(p)) * err); low = Math.round(x * .85); high = Math.round(x * 1.2); }
        return new Assessment(person(b, p), low, high, b.agent(p).name(), b.agent(p).style().name(), rel > .25 ? "Good" : rel < -.25 ? "Poor" : "Neutral", role, ask.wage(), view.reasons().stream().filter(x -> Math.abs(x.value()) > .03).toList(),
                edge > .15 ? "Keen" : edge > -.05 ? "Open to it" : edge > -.25 ? "Hesitant" : "Not interested", training.recruit(c, p.a, p.positions, p.ability, judged(p, staff.judge(c)).potential().middle()), b.forbidden(p, me, false).orElse(null));
    }

    private D owned(Career c, long id) { return find(c, "id = ? and (buyer = ? or seller = ?)", id, c.clubId, c.clubId).stream().findFirst().orElseThrow(() -> ApiException.notFound("Deal")); }

    /** Makes or improves an offer. Free agents need neither a fee nor a loan and go straight to contract talks. */
    @Transactional
    public long bid(Career c, long player, Sale.Offer offer, Loan loan) {
        begin(c);
        Book b = new Book(c);
        P p = b.player(player);
        K me = b.clubs.get(c.clubId);
        if (Objects.equals(p.owner(), c.clubId)) throw ApiException.invalid("That player already belongs to your club");
        if (p.parent != null) throw ApiException.conflict("The player is on loan elsewhere; wait until the loan ends");
        b.forbidden(p, me, loan != null).ifPresent(x -> { throw ApiException.conflict(x); });
        var old = find(c, "player_id = ? and buyer = ? and " + OPEN, player, c.clubId).stream().findFirst().orElse(null);
        if (p.club == null) {
            if (old != null) throw ApiException.conflict("You are already talking to this player");
            D d = open(c, p, c.clubId, "FREE", null, null, 14);
            agreedFree(b, d, p, me, null);
            return d.id;
        }
        if (offer == null == (loan == null)) throw ApiException.invalid("Offer either a fee or a loan");
        if (loan != null && (!loan.until().isAfter(c.today) || loan.until().isAfter(c.today.plusYears(2)))) throw ApiException.invalid("A loan ends within two years");
        long cost = offer != null ? offer.fee() : loan.fee();
        if (cost > me.budget) throw ApiException.conflict("That is more than your transfer budget of " + euros(me.budget));
        if (old != null) {
            if (!old.stage.equals("COUNTERED") && !old.stage.equals("OFFER")) throw ApiException.conflict("The clubs have already agreed");
            db.update("update deal set offer = ?::jsonb, loan = ?::jsonb, kind = ?, stage = 'OFFER', changed = ?, respond_on = ? where id = ?", offer == null ? null : json.write(offer), loan == null ? null : json.write(loan), loan == null ? "TRANSFER" : "LOAN", c.today, c.today.plusDays(c.human(p.owner()) ? 7 : 1), old.id);
            asked(b, p, me, offer, true);
            return old.id;
        }
        D d = open(c, p, c.clubId, loan == null ? "TRANSFER" : "LOAN", offer, loan, c.human(p.owner()) ? 7 : 1);
        asked(b, p, me, offer, false);
        leak(b, d, Stage.OFFER, null);
        return d.id;
    }

    /** Another human owns the player and has a week to answer. */
    private void asked(Book b, P p, K buyer, Sale.Offer o, boolean again) {
        news.to(b.c, p.owner(), "TRANSFER", buyer.name + (o == null ? " want to borrow " : again ? " improve their offer for " : " make an offer for ") + p.name, (o == null ? "The terms are under Transfers." : "They offer " + euros(o.fee()) + ".") + " You have a week to answer.", null, "player:" + p.id);
    }

    /** Offers a contract to a player whose club has agreed, or to a free agent. */
    @Transactional
    public Talks.Answer terms(Career c, long deal, Contract offer) {
        D d = owned(c, deal);
        if (d.buyer != c.clubId || !d.stage.equals("NEGOTIATION")) throw ApiException.conflict("There is nothing to negotiate with the player at this point");
        Book b = new Book(c);
        P p = b.player(d.player);
        K me = b.clubs.get(c.clubId);
        if (d.kind.equals("LOAN")) offer = Contract.plain(p.wage, 1, offer == null ? b.role(p, me.id) : offer.role());
        if (offer == null) throw ApiException.invalid("A contract offer is needed");
        double paid = d.kind.equals("LOAN") ? offer.wage() * d.loan.wageShare() : offer.wage();
        if (b.wages.getOrDefault(me.id, 0L) + paid > me.wageBudget) throw ApiException.conflict("The wages do not fit your budget");
        var view = b.view(p, me, offer.weekly(offer.role().share, p.goals()), offer.role());
        Talks.Answer a;
        if (d.kind.equals("LOAN")) a = settleTerms(b, p, me, true).terms != null || offer.role().share >= b.share(p) + .2 && view.total() - b.stay(p) > -.4 ? new Talks.Answer(Verdict.ACCEPT, null, "The player wants to play.") : new Talks.Answer(Verdict.REJECT, null, "The player does not want to move on loan.");
        else a = Talks.answer(offer, d.demand, view, b.stay(p), b.agent(p), b.relation(p, me.id), d.rounds, p.goals());
        db.update("update deal set rounds = rounds + 1 where id = ?", d.id);
        if (a.verdict() == Verdict.REJECT) end(b, d, a.reason(), null);
        if (a.verdict() == Verdict.ACCEPT) {
            db.update("update deal set terms = ?::jsonb, score = ? where id = ?", json.write(offer), view.total(), d.id);
            // Other clubs may still be talking to the player; the decision follows shortly.
            boolean rivals = !find(c, "player_id = ? and buyer <> ? and stage in ('NEGOTIATION', 'AGREEMENT')", p.id, c.clubId).isEmpty();
            stage(b, d, "AGREEMENT", rivals ? 3 : 1, "", null);
        }
        return a;
    }

    public enum Reply { ACCEPT, REJECT, COUNTER }

    /** Answers an offer for one of the user's players. */
    @Transactional
    public void reply(Career c, long deal, Reply reply, Long asking) {
        D d = owned(c, deal);
        if (!Objects.equals(d.seller, c.clubId) || !d.stage.equals("OFFER")) throw ApiException.conflict("This offer is not waiting for your answer");
        Book b = new Book(c);
        P p = b.player(d.player);
        Long release = p.terms == null ? null : p.terms.release();
        if (reply != Reply.ACCEPT && release != null && d.offer != null && d.offer.fee() >= release) throw ApiException.conflict("The offer meets the release clause, so the player may talk to the club");
        switch (reply) {
            case ACCEPT -> { b.forbidden(p, b.clubs.get(d.buyer), d.loan != null).ifPresent(x -> { throw ApiException.conflict(x); }); agreed(b, d, p, b.clubs.get(d.buyer), null); }
            case REJECT -> {
                stage(b, d, "COLLAPSED", 0, c.human(d.buyer) ? b.clubs.get(d.seller).name + " said no." : "Your club said no.", null);
                news.to(c, d.buyer, "TRANSFER", b.clubs.get(d.seller).name + " refuse your offer for " + p.name, "The talks have ended.", null, "deal:" + d.id);
                // A player who would have liked to go remembers it.
                double keen = b.view(p, b.clubs.get(d.buyer), Talks.fairWage(p.ability), b.role(p, d.buyer)).total() - b.stay(p);
                if (keen > .15 && p.mind.trust() > 0) db.update("update career_player set mind = jsonb_set(mind, '{trust}', to_jsonb(greatest(0, ? - 0.06)::numeric)), morale = greatest(0, morale - 0.05) where career_id = ? and player_id = ? and mind ?? 'trust'", p.mind.trust(), c.id, p.id);
            }
            case COUNTER -> {
                if (d.loan != null) throw ApiException.invalid("A loan request can only be accepted or refused");
                if (asking == null || asking <= d.offer.fee()) throw ApiException.invalid("Ask for more than the offer");
                db.update("update deal set asking = ? where id = ?", asking, d.id);
                stage(b, d, "COUNTERED", c.human(d.buyer) ? 10 : 1, "", null);
                news.to(c, d.buyer, "TRANSFER", b.clubs.get(d.seller).name + " want more for " + p.name, "They ask for about " + euros(asking) + ".", null, "deal:" + d.id);
            }
        }
    }

    @Transactional
    public void withdraw(Career c, long deal) {
        D d = owned(c, deal);
        if (d.buyer != c.clubId || Set.of("COMPLETED", "COLLAPSED").contains(d.stage)) throw ApiException.conflict("There is nothing to withdraw");
        Book b = new Book(c);
        stage(b, d, "COLLAPSED", 0, d.seller != null && c.human(d.seller) ? b.clubs.get(d.buyer).name + " withdrew." : "Your club withdrew.", null);
        if (d.seller != null) news.to(c, d.seller, "TRANSFER", b.clubs.get(d.buyer).name + " withdraw from the talks over " + b.player(d.player).name, "The player stays.", null, "deal:" + d.id);
        // Pulling out after a handshake is remembered.
        relate(b, b.player(d.player), c.clubId, d.stage.equals("AGREEMENT") ? -.25 : -.03);
    }

    @Transactional
    public void list(Career c, long player, String listed) {
        if (!Set.of("NO", "SALE", "LOAN").contains(listed)) throw ApiException.invalid("Choose NO, SALE or LOAN");
        if (db.update("update career_player set listed = ? where career_id = ? and player_id = ? and club_id = ? and parent_id is null", listed, c.id, player, c.clubId) == 0) throw ApiException.notFound("Player");
    }

    public record Renewal(Contract demand, String agent, int offersLeft) {}

    private D renewal(Career c, long player) { return find(c, "player_id = ? and kind = 'RENEWAL' and changed > ?", player, c.today.minusDays(60)).stream().reduce((x, y) -> y).orElse(null); }

    private P mine(Book b, long player) {
        P p = b.player(player);
        if (!Objects.equals(p.owner(), b.c.clubId)) throw ApiException.notFound("Player");
        return p;
    }

    public Renewal renewalDemand(Career c, long player) {
        Book b = new Book(c);
        P p = mine(b, player);
        D d = renewal(c, player);
        return new Renewal(b.demand(p, b.clubs.get(c.clubId), b.role(p, c.clubId)), b.agent(p).name(), d != null && d.stage.equals("COLLAPSED") ? 0 : b.agent(p).patience(b.relation(p, c.clubId)) - (d == null || d.stage.equals("COMPLETED") ? 0 : d.rounds));
    }

    /** Extends or improves a contract. After a breakdown the agent will not talk for two months. */
    @Transactional
    public Talks.Answer renew(Career c, long player, Contract offer) {
        Book b = new Book(c);
        P p = mine(b, player);
        K me = b.clubs.get(c.clubId);
        D d = renewal(c, player);
        if (d != null && d.stage.equals("COLLAPSED")) throw ApiException.conflict(b.agent(p).name() + " does not want to talk again before " + d.respondOn.plusDays(60));
        if (b.wages.getOrDefault(me.id, 0L) - p.wage + offer.wage() > me.wageBudget) throw ApiException.conflict("The wages do not fit your budget");
        if (d == null || d.stage.equals("COMPLETED")) d = open(c, p, c.clubId, "RENEWAL", null, null, 60);
        var view = b.view(p, me, offer.weekly(offer.role().share, p.goals()), offer.role());
        // Compared with letting the contract run down; trust and frustration decide how attractive staying is.
        double pull = Motivation.attachment(p.q, p.mind.trust(), p.mind.frustration(), 2);
        var a = Talks.answer(offer, b.demand(p, me, b.role(p, me.id)), view, -pull, b.agent(p), b.relation(p, me.id), d.rounds, p.goals());
        db.update("update deal set rounds = rounds + 1, stage = ?, changed = ?, terms = ?::jsonb, reason = ? where id = ?", a.verdict() == Verdict.ACCEPT ? "COMPLETED" : a.verdict() == Verdict.REJECT ? "COLLAPSED" : "NEGOTIATION", c.today, json.write(offer), a.reason(), d.id);
        if (a.verdict() == Verdict.REJECT) db.update("update deal set respond_on = ? where id = ?", c.today, d.id);
        if (a.verdict() == Verdict.ACCEPT) {
            money.pay(c, me.id, "SIGNING_FEE", -offer.signingFee(), p.id, "");
            sign(c, p, offer, me.id, p.sellOn, p.sellOnClub);
            relate(b, p, me.id, .06);
            news.add(c, "CONTRACT", p.name + " signs a new contract", "It runs for " + offer.years() + (offer.years() == 1 ? " more year." : " more years."), null, "player:" + p.id);
        }
        return a;
    }
}
