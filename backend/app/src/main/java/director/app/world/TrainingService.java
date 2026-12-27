package director.app.world;

import director.app.ApiException;
import director.app.Json;
import director.app.model.*;
import director.app.model.Repositories.Tactics;
import director.domain.*;
import director.tactics.understanding.*;
import director.world.people.Mind;
import director.world.squad.*;
import director.world.training.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.core.type.TypeReference;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Period;
import java.util.*;

/**
 * Connects the training rules to a career. The user's club trains day by day; other clubs develop by the same rules in
 * monthly blocks, so nobody grows or ages differently.
 */
@Service
public class TrainingService {
    private static final TypeReference<List<Session>> SESSIONS = new TypeReference<>() {};
    private static final TypeReference<Map<Area, Double>> LEVELS = new TypeReference<>() {};
    /** Knowledge of a player who has never worked on the tactic. */
    private static final double STRANGER = .3;
    /** Knowledge of a settled squad under a manager whose training is not simulated day by day. */
    private static final int HORIZON = 7;
    /** Sessions between two training reports, about two ordinary weeks. In one week hardly anyone moves enough to notice. */
    static final int REPORT = 50;

    private final JdbcTemplate db;
    private final Json json;
    private final SquadService squads;
    private final Tactics tactics;
    private final NewsService news;
    private final SetPieceService setPieces;

    private final StaffService people;

    public TrainingService(JdbcTemplate db, Json json, SquadService squads, Tactics tactics, NewsService news, SetPieceService setPieces, StaffService people) { this.db = db; this.json = json; this.squads = squads; this.tactics = tactics; this.news = news; this.setPieces = setPieces; this.people = people; }

    /** The stored document. Null fields mean the default. */
    public record State(Double acute, Double chronic, Integer sinceInjury, Integer pastInjuries, Map<Attr, Double> progress, Map<Position, Double> positions, DevelopmentPlan plan) {
        Workload workload(double condition) {
            Workload d = Workload.settled();
            return new Workload(acute == null ? d.acute() : acute, chronic == null ? d.chronic() : chronic, condition, sinceInjury == null ? d.daysSinceInjury() : sinceInjury, pastInjuries == null ? 0 : pastInjuries);
        }

        DevelopmentPlan planned() { return plan == null ? DevelopmentPlan.NONE : plan; }

        static State of(Trainee t, DevelopmentPlan plan) {
            var w = t.workload();
            return new State(w.acute(), w.chronic(), w.daysSinceInjury(), w.pastInjuries(), t.progress(), t.positionWork(), plan);
        }
    }

    private record Member(Trainee trainee, State state, long club, String name, List<Position> positions, double morale, double ability) {
        /** The rating with the points still being worked on, so that a week of training can be seen. */
        double rating() { return exact(ability, trainee); }
    }

    static double exact(double ability, Trainee t) {
        double now = Ability.in(t.attributes(), t.position());
        return ability + t.progress().entrySet().stream().mapToDouble(e -> e.getValue() * (Ability.in(t.attributes().with(e.getKey(), Math.min(100, t.attributes().get(e.getKey()) + 1)), t.position()) - now)).sum();
    }

    /** A learned position counts as natural from here on. */
    static final double LEARNED = .92;

    // ------------------------------------------------------------------ reading

    private List<Member> members(Career c, String where, Map<Long, Understanding> known) {
        return db.query("select cp.*, p.name, p.positions, p.dob from career_player cp join player p on p.id = cp.player_id where cp.career_id = ? and " + where + " order by cp.player_id", (rs, i) -> {
            State s = json.read(rs.getString("training"), State.class);
            Attributes a = json.attributes(rs.getString("attributes"));
            var until = rs.getDate("injured_until");
            boolean hurt = until != null && until.toLocalDate().isAfter(c.today.minusDays(1));
            long id = rs.getLong("player_id");
            Workload w = s.workload(rs.getDouble("condition"));
            // An injury from a match is noticed here; the count of days back in training starts after it heals.
            if (hurt && w.daysSinceInjury() > 0) w = w.injured();
            var positions = SquadService.positions(rs.getString("positions"));
            var t = new Trainee(id, Period.between(rs.getDate("dob").toLocalDate(), c.today).getYears(), positions.getFirst(), a, rs.getDouble("potential"), Learner.of(a).application(), w,
                    known.getOrDefault(id, Understanding.uniform(STRANGER)), s.progress() == null ? Map.of() : s.progress(), s.positions() == null ? Map.of() : s.positions(), 0, 0, hurt);
            return new Member(t, s, rs.getLong("club_id"), rs.getString("name"), positions, rs.getDouble("morale"), rs.getDouble("ability"));
        }, c.id, c.clubId == -1 ? c.humans() : new Long[]{c.clubId});
    }

    private List<Member> mine(Career c, UserTactic t) { return members(c, "cp.club_id = any(?)", understanding(t.id)); }

    public Map<Long, Understanding> understanding(long tacticId) {
        Map<Long, Understanding> m = new HashMap<>();
        db.query("select player_id, levels from tactic_understanding where tactic_id = ?", rs -> { m.put(rs.getLong(1), Understanding.of(json.read(rs.getString(2), LEVELS))); }, tacticId);
        return m;
    }

    /** Staff of the other clubs are not known by name. Their level follows the club's standing. */
    static List<Coach> staff(double reputation) {
        double q = Math.clamp((reputation - 50) / 38, .1, .95);
        return List.of(new Coach(1, "Coaching team", q, q, q, q, q, q));
    }

    private Map<Long, Double> reputations() {
        Map<Long, Double> m = new HashMap<>();
        db.query("select id, reputation from club", rs -> { m.put(rs.getLong(1), rs.getDouble(2)); });
        return m;
    }

    /** 0-1: how well the dressing room works together, including what team sessions add. */
    private double cohesion(Career c) { return db.queryForObject("select least(1, cohesion + bonding) from seat where id = ?", Double.class, c.seat); }

    private Map<Long, Mind> minds(Career c) {
        Map<Long, Mind> m = new HashMap<>();
        db.query("select player_id, mind from career_player where career_id = ? and club_id = ? and mind <> '{}'", rs -> { m.put(rs.getLong(1), json.read(rs.getString(2), Mind.class)); }, c.id, c.clubId);
        return m;
    }

    // ------------------------------------------------------------------ the plan

    /** @param chosen whether the manager replaced the coaches' plan */
    public record Planned(LocalDate date, boolean match, List<Session> sessions, String note, boolean chosen, double load) {}

    private List<Planned> plan(Career c, LocalDate from, int days, List<Member> squad) {
        List<Microcycle.Fixture> next = db.query("select match_date from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.match_date between ? and ? and f.status <> 'CANCELLED' and (f.home_id = ? or f.away_id = ?) order by 1",
                (rs, i) -> new Microcycle.Fixture(rs.getDate(1).toLocalDate(), 0), c.id, from, from.plusDays(days + 14L), c.clubId, c.clubId);
        LocalDate last = db.queryForObject("select max(match_date) from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.match_date < ? and f.status = 'COMPLETED' and (f.home_id = ? or f.away_id = ?)", LocalDate.class, c.id, from, c.clubId, c.clubId);
        double condition = squad.stream().filter(m -> !m.trainee.injured()).mapToDouble(m -> m.trainee.workload().condition()).average().orElse(1);
        List<Area> weakest = new ArrayList<>(List.of(Area.values()));
        weakest.remove(Area.SET_PIECES); // practised the day before every match
        Map<Area, Double> know = levels(squad);
        weakest.sort(Comparator.comparingDouble(know::get));
        Map<LocalDate, List<Session>> chosen = new HashMap<>();
        db.query("select day, sessions from training_choice where seat_id = ? and day between ? and ?", rs -> { chosen.put(rs.getDate(1).toLocalDate(), json.read(rs.getString(2), SESSIONS)); }, c.seat, from, from.plusDays(days));
        return Microcycle.plan(from, days, last, next, condition, weakest, EnumSet.allOf(Microcycle.Facility.class)).stream().map(d -> {
            var own = d.match() ? null : chosen.get(d.date());
            return own == null ? new Planned(d.date(), d.match(), d.sessions(), d.note(), false, d.load())
                    : new Planned(d.date(), false, own, "Your plan", true, own.stream().mapToDouble(Session::load).sum());
        }).toList();
    }

    private static Map<Area, Double> levels(List<Member> squad) {
        Map<Area, Double> m = new EnumMap<>(Area.class);
        for (Area a : Area.values()) m.put(a, squad.stream().mapToDouble(p -> p.trainee.understanding().level(a)).average().orElse(0));
        return m;
    }

    // ------------------------------------------------------------------ time passing

    /** Trains or recovers on the day that has just ended. Call after {@code c.today} has moved on. */
    void dayEnded(Career c) {
        LocalDate day = c.today.minusDays(1);
        UserTactic t = squads.active(c);
        List<Member> squad = mine(c, t);
        var sessions = plan(c, day, 1, squad).getFirst().sessions();
        Map<Long, Integer> minutes = new HashMap<>();
        db.query("select m.player_id, m.minutes from player_match m join fixture f on f.id = m.fixture_id join competition_season s on s.id = m.season_id where s.career_id = ? and m.club_id = ? and f.match_date = ?", rs -> { minutes.put(rs.getLong(1), rs.getInt(2)); }, c.id, c.clubId, day);
        var club = new TrainingGround.Club(people.staff(c).coaches(), Complexity.of(squads.read(t), 0), cohesion(c));
        List<Object[]> rows = new ArrayList<>(), knowledge = new ArrayList<>(), log = new ArrayList<>();
        Map<Long, Double> after = new HashMap<>();
        double bonding = 0;
        for (Member m : squad) {
            var rng = random(c, m.trainee.id());
            var o = TrainingGround.day(m.trainee, sessions, minutes.getOrDefault(m.trainee.id(), 0), m.state.planned(), club, rng);
            bonding += o.bonding();
            Injuries hurt = o.injuredIn() == null || m.trainee.injured() ? null : Injuries.pick(rng, c.today);
            if (hurt != null) news.add(c, "INJURY", m.name + " injured in training", hurt.name() + " during " + words(o.injuredIn()) + ". Expected back " + NewsService.day(hurt.until()) + ".", null, "player:" + m.trainee.id());
            rows.add(row(c, m, o.player(), hurt, o.player().workload().condition()));
            double moved = Ability.in(o.player().attributes(), o.player().position()) - Ability.in(m.trainee.attributes(), m.trainee.position());
            after.put(m.trainee.id(), exact(Math.clamp(m.ability + moved, 1, 99), o.player()));
            knowledge.add(new Object[]{t.id, m.trainee.id(), json.write(o.player().understanding().asMap())});
            log.add(new Object[]{c.id, day, m.trainee.id(), o.attended(), o.load(), o.player().workload().readiness(), hurt == null ? null : o.injuredIn().name()});
        }
        save(rows);
        report(c, day, squad, after, (int) sessions.stream().filter(s -> s.type().category != SessionType.Category.RECOVERY).count());
        know(knowledge);
        setPieces.dayEnded(c, sessions.stream().filter(s -> s.type() == SessionType.SET_PIECE_PRACTICE).mapToDouble(s -> s.minutes() / 60.0).sum(), Coach.quality(club.staff(), SessionType.SET_PIECE_PRACTICE));
        // Work on the next opponent counts until the match is played.
        double prepared = sessions.stream().mapToDouble(s -> s.type() == SessionType.OPPONENT_PREPARATION ? s.minutes() / 90.0 : s.type() == SessionType.TACTICAL_MEETING ? s.minutes() / 200.0 : 0).sum();
        db.update("update seat set preparation = case when ? then 0 else least(1, preparation + ?) end where id = ?", !minutes.isEmpty(), prepared, c.seat);
        db.update("update seat set bonding = least(0.08, bonding * 0.97 + 0.003 * ?) where id = ?", bonding / Math.max(1, squad.size()), c.seat);
        db.batchUpdate("insert into training_log values (?,?,?,?,?,?,?) on conflict do nothing", log);
        db.update("delete from training_choice where seat_id = ? and day <= ?", c.seat, day);
        refreshFamiliarity(t.id, t.starters);
    }

    /** Counts the day's sessions. After every {@link #REPORT} the change of each player's rating is kept and a new round starts. */
    private void report(Career c, LocalDate day, List<Member> squad, Map<Long, Double> after, int sessions) {
        db.update("delete from training_rating where seat_id = ? and player_id <> all(?)", c.seat, squad.stream().map(m -> m.trainee.id()).toArray(Long[]::new));
        db.batchUpdate("insert into training_rating (seat_id, player_id, began, since) values (?,?,?,?) on conflict do nothing", squad.stream().map(m -> new Object[]{c.seat, m.trainee.id(), m.rating(), m.rating()}).toList());
        int done = db.queryForObject("update seat set report_sessions = report_sessions + ? where id = ? returning report_sessions", Integer.class, sessions, c.seat);
        if (done < REPORT) return;
        db.batchUpdate("update training_rating set change = ?::numeric - since, since = ? where seat_id = ? and player_id = ?", after.entrySet().stream().map(e -> new Object[]{e.getValue(), e.getValue(), c.seat, e.getKey()}).toList());
        db.update("update seat set report_sessions = report_sessions - ?, report_day = ? where id = ?", REPORT, day, c.seat);
    }

    private static List<Microcycle.Day> lastMonth(Career c) {
        int days = (int) (c.today.toEpochDay() - c.today.minusMonths(1).toEpochDay());
        List<Microcycle.Fixture> weekly = new ArrayList<>();
        for (int i = 6; i < days + 8; i += 7) weekly.add(new Microcycle.Fixture(c.today.plusDays(i), 0));
        return Microcycle.plan(c.today, days, c.today.minusDays(1), weekly, .95, List.of(), EnumSet.allOf(Microcycle.Facility.class));
    }

    /** The month that has just ended for young players: the same sessions, a youth match every week, and coaching per academy. */
    List<Trainee> academyMonth(Career c, Map<Trainee, List<Coach>> groups) {
        var plan = lastMonth(c);
        Complexity simple = Complexity.of(Formations.tactic("4-3-3", TeamInstructions.balanced()), 0);
        return groups.entrySet().parallelStream().map(e -> {
            Trainee t = e.getKey();
            var club = new TrainingGround.Club(e.getValue(), simple, .8);
            var rng = random(c, -t.id());
            for (var d : plan) t = TrainingGround.day(t, d.sessions(), d.match() ? 60 : 0, DevelopmentPlan.NONE, club, rng).player();
            return t;
        }).toList();
    }

    /** Four weeks of training, matches and ageing for every other club, on the first of the month. */
    void monthEnded(Career c) {
        Map<Long, Double> reputation = reputations();
        Map<Long, Integer> minutes = new HashMap<>();
        db.query("select m.player_id, sum(m.minutes) from player_match m join fixture f on f.id = m.fixture_id join competition_season s on s.id = m.season_id where s.career_id = ? and f.match_date >= ? and f.match_date < ? group by 1", rs -> { minutes.put(rs.getLong(1), rs.getInt(2)); }, c.id, c.today.minusMonths(1), c.today);
        var plan = lastMonth(c);
        long matches = plan.stream().filter(Microcycle.Day::match).count();
        Tactic any = Formations.tactic("4-3-3", TeamInstructions.balanced());
        Complexity complexity = Complexity.of(any, 0);
        save(members(c, "cp.club_id <> all(?)", Map.of()).parallelStream().map(m -> {
            var club = new TrainingGround.Club(staff(reputation.get(m.club)), complexity, .8);
            var rng = random(c, m.trainee.id());
            int each = (int) Math.min(90, minutes.getOrDefault(m.trainee.id(), 0) / matches);
            Trainee t = m.trainee;
            Injuries hurt = null;
            for (var d : plan) {
                var o = TrainingGround.day(t, d.sessions(), d.match() ? each : 0, DevelopmentPlan.NONE, club, rng);
                t = o.player();
                if (o.injuredIn() != null && hurt == null && !m.trainee.injured()) hurt = Injuries.pick(rng, c.today);
            }
            return row(c, m, t, hurt, m.trainee.workload().condition());
        }).toList());
    }

    private static SplittableRandom random(Career c, long player) { return new SplittableRandom(c.seed * 31 + c.today.toEpochDay() * 1_000_003L + player * 7919L); }

    private Object[] row(Career c, Member m, Trainee t, Injuries hurt, double condition) {
        // While injured, the days back in training have not started.
        State s = State.of(t, m.state.plan());
        if (m.trainee.injured()) s = new State(s.acute(), s.chronic(), 0, s.pastInjuries(), s.progress(), s.positions(), s.plan());
        return new Object[]{json.write(t.attributes()), t.attributes().equals(m.trainee.attributes()) ? null : Ability.in(t.attributes(), t.position()) - Ability.in(m.trainee.attributes(), t.position()), Math.clamp(condition, 0, 1), json.write(s),
                hurt == null ? null : hurt.name(), hurt == null ? null : hurt.until(), c.id, t.id()};
    }

    private void save(List<Object[]> rows) {
        db.batchUpdate("update career_player set attributes = ?::jsonb, ability = least(99, greatest(1, ability + coalesce(?::numeric, 0))), condition = ?, training = ?::jsonb, injury = coalesce(?, injury), injured_until = coalesce(?::date, injured_until) where career_id = ? and player_id = ?", rows);
    }

    private void know(List<Object[]> rows) { db.batchUpdate("insert into tactic_understanding values (?,?,?::jsonb) on conflict (tactic_id, player_id) do update set levels = excluded.levels", rows); }

    // ------------------------------------------------------------------ tactics

    /** A new career: the squad knows the suggested tactic moderately well. */
    void begin(Career c, UserTactic t, double level) {
        String l = json.write(Understanding.uniform(level).asMap());
        know(squads.squad(c.id, c.clubId, c.today).stream().map(p -> new Object[]{t.id, p.id(), l}).toList());
    }

    /**
     * Carries knowledge from one tactic to another. Only what changed is lost, player by player.
     *
     * @param from the tactic the knowledge comes from; the same one when it is being edited
     */
    public void changed(Career c, long from, Tactic old, Long[] oldStarters, UserTactic to) {
        Tactic now = squads.read(to);
        Map<Long, Understanding> known = understanding(from);
        List<Object[]> rows = new ArrayList<>();
        for (SquadPlayer p : squads.squad(c.id, c.clubId, c.today)) {
            Understanding u = known.getOrDefault(p.id(), Understanding.uniform(STRANGER)).after(old, slot(p, old, oldStarters), now, slot(p, now, to.starters));
            rows.add(new Object[]{to.id, p.id(), json.write(u.asMap())});
        }
        double before = to.active ? familiarity(to.id, to.starters).doubleValue() : 0;
        know(rows);
        to.familiarity = familiarity(to.id, to.starters);
        if (to.active) upheaval(c, before - to.familiarity.doubleValue());
    }

    private static Execution between(Execution a, Execution b, double k) {
        return new Execution(a.buildUp() + k * (b.buildUp() - a.buildUp()), a.attack() + k * (b.attack() - a.attack()), a.defence() + k * (b.defence() - a.defence()), a.pressing() + k * (b.pressing() - a.pressing()), a.transition() + k * (b.transition() - a.transition()));
    }

    private double preparation(Career c) { return db.queryForObject("select preparation from seat where id = ?", Double.class, c.seat); }

    /** Remembers that the manager asked for something new; the dressing room may react. */
    public void upheaval(Career c, double lost) { if (lost > 0) db.update("update seat set upheaval = least(1, upheaval + ?) where id = ?", lost, c.seat); }

    /** 0-1: how well the player suits the place they train for. */
    public double roleFit(Career c, long player) {
        UserTactic ut = squads.active(c);
        Tactic t = squads.read(ut);
        List<SquadPlayer> squad = squads.squad(c.id, c.clubId, c.today);
        SquadPlayer p = squad.stream().filter(x -> x.id() == player).findFirst().orElseThrow(() -> ApiException.notFound("Player"));
        TacticSlot s = t.slots().get(slot(p, t, ut.starters));
        return RoleSuitability.of(p.attributes(), p.positionFor(s.position()), s, standard(squad)).score();
    }

    /** How someone from outside would fit the user's present tactic, compared with whoever plays there now. */
    RecruitmentFit recruit(Career c, Attributes a, List<Position> positions, double ability, double potential) {
        UserTactic ut = squads.active(c);
        var line = squads.lineup(c, ut);
        Tactic t = line.tactic();
        List<SquadPlayer> squad = squads.squad(c.id, c.clubId, c.today);
        int slot = slot(new SquadPlayer(-1, "", 0, positions, a, 1, .7, true), t, new Long[0]), standard = standard(squad);
        TacticSlot s = t.slots().get(slot);
        SquadPlayer now = line.starters().get(slot);
        Map<Attr, Integer> later = new EnumMap<>(a.asMap());
        later.replaceAll((k, v) -> (int) Math.clamp(Math.round(v * potential / ability), 1, 99));
        return RecruitmentFit.of(a, Attributes.of(later), positions.stream().max(Comparator.comparingDouble(p -> p.familiarityWith(s.position()))).orElseThrow(), Understanding.uniform(STRANGER), t, slot, RoleSuitability.of(now.attributes(), now.positionFor(s.position()), s, standard), standard, Coach.quality(people.staff(c).coaches(), SessionType.TEAM_SHAPE));
    }

    /** The place a player trains for: their own if selected, otherwise the one that suits them best. */
    static int slot(SquadPlayer p, Tactic t, Long[] starters) {
        for (int i = 0; i < starters.length; i++) if (Objects.equals(starters[i], p.id())) return i;
        int best = 0;
        double top = -1;
        for (int i = 0; i < 11; i++) { double f = Ability.familiarity(p.positions(), t.slots().get(i).position()); if (f > top) { top = f; best = i; } }
        return best;
    }

    private BigDecimal familiarity(long tacticId, Long[] starters) {
        var known = understanding(tacticId);
        var those = Arrays.stream(starters).filter(Objects::nonNull).map(id -> known.getOrDefault(id, Understanding.uniform(STRANGER))).toList();
        return BigDecimal.valueOf((those.isEmpty() ? known.values() : those).stream().mapToDouble(Understanding::average).average().orElse(STRANGER)).setScale(4, RoundingMode.HALF_UP);
    }

    private void refreshFamiliarity(long tacticId, Long[] starters) { db.update("update user_tactic set familiarity = ? where id = ?", familiarity(tacticId, starters), tacticId); }

    /** How each player will carry out the plan on the pitch: the input of the match engine. */
    public Map<Long, Execution> execution(Career c, Tactic t, List<SquadPlayer> starters, List<SquadPlayer> bench) {
        var known = understanding(squads.active(c).id);
        var minds = minds(c);
        var out = execution(known, STRANGER, minds, t, starters, bench);
        Tactic normal = squads.read(squads.active(c));
        if (!normal.slots().equals(t.slots()) || !normal.instructions().equals(t.instructions())) {
            // A plan for one match asks for something new. Preparing for the opponent in training closes most of the gap.
            Long[] xi = starters.stream().map(SquadPlayer::id).toArray(Long[]::new);
            Map<Long, Understanding> less = new HashMap<>();
            for (List<SquadPlayer> l : List.of(starters, bench)) for (SquadPlayer p : l) {
                int s = slot(p, t, xi);
                less.put(p.id(), known.getOrDefault(p.id(), Understanding.uniform(STRANGER)).after(normal, s, t, s));
            }
            var raw = execution(less, STRANGER, minds, t, starters, bench);
            double k = .85 * preparation(c);
            out.replaceAll((id, e) -> between(raw.get(id), e, k));
        }
        // A divided squad covers for each other less. A normal or good one is the neutral case.
        double divided = Math.clamp((.62 - cohesion(c)) * .25, 0, .08);
        if (divided > 0) out.replaceAll((id, e) -> e.unsettled(divided));
        return out;
    }

    /** Other clubs are judged by the same rules, so a demanding plan also costs an AI manager whose players cannot follow it. */
    /** @param known how well the squad understands its manager, .8 once settled */
    public Map<Long, Execution> rivalExecution(Tactic t, List<SquadPlayer> starters, List<SquadPlayer> bench, double known) { return execution(Map.of(), known, Map.of(), t, starters, bench); }

    private static Map<Long, Execution> execution(Map<Long, Understanding> known, double otherwise, Map<Long, Mind> minds, Tactic t, List<SquadPlayer> starters, List<SquadPlayer> bench) {
        Long[] xi = starters.stream().map(SquadPlayer::id).toArray(Long[]::new);
        Complexity complexity = Complexity.of(t, 0);
        int standard = standard(starters);
        Map<Long, Execution> out = new HashMap<>();
        for (List<SquadPlayer> l : List.of(starters, bench)) for (SquadPlayer p : l)
            out.put(p.id(), Execution.of(known.getOrDefault(p.id(), Understanding.uniform(otherwise)), Learner.of(p.attributes()), buyIn(p.attributes(), p.positions(), p.morale(), t.slots().get(slot(p, t, xi)), standard, minds.get(p.id())), complexity));
        return out;
    }

    private static int standard(List<SquadPlayer> l) { return (int) Math.round(l.stream().mapToDouble(p -> Ability.in(p.attributes(), p.mainPosition())).average().orElse(65)); }

    private static BuyIn buyIn(Attributes a, List<Position> positions, double morale, TacticSlot slot, int standard, Mind mind) {
        var n = BuyIn.Factors.neutral();
        Position natural = positions.stream().max(Comparator.comparingDouble(p -> p.familiarityWith(slot.position()))).orElseThrow();
        return BuyIn.of(new BuyIn.Factors(n.managerReputation(), mind == null ? n.trust() : mind.trust(), mind == null ? n.playingTime() : .75 * mind.satisfied(), RoleSuitability.of(a, natural, slot, standard).score(), n.recentResults(), n.styleMatch(), morale, n.adaptability(), Learner.of(a).application()));
    }

    // ------------------------------------------------------------------ screens

    public record PlayerView(long id, String name, int age, double condition, double readiness, double workload, double weeklyLoad, String risk, boolean injured, double attendance, double understanding, Map<Position, Double> learning, Map<Attr, Double> progress, DevelopmentPlan plan, double rating, Double change, double total) {}

    /** @param done sessions since the last report @param every sessions between reports @param day when the last one came, or null */
    public record Report(int done, int every, LocalDate day) {}

    public record Choice(SessionType id, SessionType.Category category, double load, double tactical, double technical, double risk, List<Attr> attributes, List<Area> areas) {}

    public record View(List<Planned> week, List<PlayerView> players, Map<Area, Double> understanding, Effectiveness effectiveness, double attendance, double readiness, List<Choice> choices, Report report) {}

    public View view(Career c) {
        UserTactic ut = squads.active(c);
        List<Member> squad = mine(c, ut);
        Map<Long, Double> attended = new HashMap<>(), load = new HashMap<>();
        db.query("select player_id, avg(attended), sum(load) from training_log where career_id = ? and day >= ? group by 1", rs -> { attended.put(rs.getLong(1), rs.getDouble(2)); load.put(rs.getLong(1), rs.getDouble(3)); }, c.id, c.today.minusDays(7));
        Map<Long, Double> changes = new HashMap<>(), began = new HashMap<>();
        db.query("select player_id, change, began from training_rating where seat_id = ?", rs -> { if (rs.getObject(2) != null) changes.put(rs.getLong(1), rs.getDouble(2)); began.put(rs.getLong(1), rs.getDouble(3)); }, c.seat);
        List<PlayerView> players = squad.stream().map(m -> {
            Trainee t = m.trainee;
            Workload w = t.workload();
            // An hour of ordinary work, compared with what the same player would risk when settled.
            double k = w.injuryRisk(.5, t.attributes(), t.age()) / Workload.settled().injuryRisk(.5, t.attributes(), 25);
            return new PlayerView(t.id(), m.name, t.age(), w.condition(), w.readiness(), w.ratio(), load.getOrDefault(t.id(), 0.0), k > 2.2 ? "HIGH" : k > 1.4 ? "RAISED" : "NORMAL", t.injured(), attended.getOrDefault(t.id(), 1.0), t.understanding().average(), t.positionWork(), t.progress(), m.state.planned(), m.rating(), changes.get(t.id()), began.containsKey(t.id()) ? m.rating() - began.get(t.id()) : 0);
        }).toList();
        var line = squads.lineup(c, ut);
        var known = understanding(ut.id);
        int standard = standard(line.starters());
        var minds = minds(c);
        List<Effectiveness.Selected> xi = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            SquadPlayer p = line.starters().get(i);
            TacticSlot s = line.tactic().slots().get(i);
            xi.add(new Effectiveness.Selected(p.id(), p.attributes(), p.positionFor(s.position()), known.getOrDefault(p.id(), Understanding.uniform(STRANGER)), buyIn(p.attributes(), p.positions(), p.morale(), s, standard, minds.get(p.id()))));
        }
        return new View(plan(c, c.today, HORIZON, squad), players, levels(squad), Effectiveness.of(line.tactic(), xi, 0, standard, OptionalDouble.of(preparation(c))),
                players.stream().mapToDouble(PlayerView::attendance).average().orElse(1), players.stream().filter(p -> !p.injured).mapToDouble(PlayerView::readiness).average().orElse(1),
                Arrays.stream(SessionType.values()).map(s -> new Choice(s, s.category, s.load, s.tacticalValue(), s.technicalValue(), s.risk, s.attributes, s.areas)).toList(),
                db.queryForObject("select report_sessions, report_day from seat where id = ?", (rs, i) -> new Report(rs.getInt(1), REPORT, rs.getObject(2, LocalDate.class)), c.seat));
    }

    @Transactional
    public void choose(Career c, LocalDate day, List<Session> sessions) {
        if (day.isBefore(c.today) || day.isAfter(c.today.plusDays(HORIZON - 1))) throw ApiException.invalid("You can plan the next " + HORIZON + " days");
        if (sessions == null) { db.update("delete from training_choice where seat_id = ? and day = ?", c.seat, day); return; }
        if (sessions.size() > 4 || sessions.stream().mapToInt(Session::minutes).sum() > 240) throw ApiException.invalid("A day holds up to four sessions and four hours");
        if (plan(c, day, 1, List.of()).getFirst().match()) throw ApiException.conflict("There is a match that day");
        db.update("insert into training_choice (seat_id, day, sessions) values (?,?,?::jsonb) on conflict (seat_id, day) do update set sessions = excluded.sessions", c.seat, day, json.write(sessions));
    }

    @Transactional
    public void develop(Career c, long player, DevelopmentPlan plan) {
        List<Member> squad = mine(c, squads.active(c));
        Member m = squad.stream().filter(x -> x.trainee.id() == player).findFirst().orElseThrow(() -> ApiException.notFound("Player"));
        // The match engine does not use these yet, so training them would achieve nothing.
        if (plan.weakFoot() || plan.trait() != null) throw ApiException.invalid("Weak foot and trait training are not available yet");
        if ((plan.newPosition() == Position.GK) != (m.trainee.position() == Position.GK) && plan.newPosition() != null) throw ApiException.invalid("Goalkeepers and outfield players cannot swap");
        if (plan.mentor() && (m.trainee.age() > 23 || squad.stream().noneMatch(x -> x.trainee.age() >= 28 && x.trainee.professionalism() >= .6 && (x.trainee.position() == Position.GK) == (m.trainee.position() == Position.GK))))
            throw ApiException.invalid("Mentoring needs a player under 24 and an experienced, professional teammate");
        State s = m.state;
        db.update("update career_player set training = ?::jsonb where career_id = ? and player_id = ?", json.write(new State(s.acute(), s.chronic(), s.sinceInjury(), s.pastInjuries(), s.progress(), s.positions(), plan)), c.id, player);
    }

    private static String words(SessionType t) { return t.name().toLowerCase(Locale.ROOT).replace('_', ' '); }
}
