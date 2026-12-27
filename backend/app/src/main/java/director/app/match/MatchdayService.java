package director.app.match;

import director.analytics.*;
import director.analytics.scouting.Pattern;
import director.app.Json;
import director.app.model.*;
import director.app.model.Repositories.*;
import director.app.model.Rows.*;
import director.app.world.*;
import director.domain.*;
import director.match.*;
import director.world.competition.Result;
import director.world.squad.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

/** Prepares teams, runs the engine, and stores everything a finished match changes. */
@Service
public class MatchdayService {
    private final JdbcTemplate db;
    private final Clubs clubs;
    private final SquadService squads;
    private final ResultService results;
    private final SeasonService seasons;
    private final NewsService news;
    private final TrainingService training;
    private final PeopleService people;
    private final ScoutingService scouting;
    private final SetPieceService setPieces;
    private final OccasionService occasions;
    private final ManagerService managers;
    private final MediaService media;
    private final director.app.world.FinanceService money;
    private final Json json;

    public MatchdayService(JdbcTemplate db, Clubs clubs, SquadService squads, ResultService results, SeasonService seasons, NewsService news, TrainingService training, PeopleService people, ScoutingService scouting, SetPieceService setPieces, OccasionService occasions, ManagerService managers, MediaService media, director.app.world.FinanceService money, Json json) {
        this.db = db; this.clubs = clubs; this.squads = squads; this.results = results; this.seasons = seasons; this.news = news; this.training = training; this.people = people; this.scouting = scouting; this.setPieces = setPieces; this.occasions = occasions; this.managers = managers; this.media = media; this.money = money; this.json = json;
    }

    /** Everything needed to play one match, independent of the database. */
    public record Prepared(FixtureRow fixture, TeamSheet home, TeamSheet away, MatchContext context) {}

    public record Played(Prepared match, MatchResult result, MatchAnalysis analysis) {}

    /** @param assistant whether the assistant manages the user's touchline */
    public List<Prepared> prepare(Career c, List<FixtureRow> fixtures, boolean assistant) {
        Set<Long> ids = new HashSet<>();
        for (FixtureRow f : fixtures) { ids.add(f.homeId()); ids.add(f.awayId()); }
        Map<Long, List<SquadPlayer>> all = squads.squads(c.id, ids, c.today);
        Map<Long, String> names = new HashMap<>();
        for (Club k : clubs.findAllById(ids)) names.put(k.id, k.name);
        var bench = managers.bench(c, ids);
        Map<Long, Integer> tiers = new HashMap<>();
        List<Prepared> out = new ArrayList<>();
        for (FixtureRow f : fixtures) {
            var day = context(c, f);
            Side h = side(c, f.homeId(), all.get(f.homeId()), bench, day.importance()), a = side(c, f.awayId(), all.get(f.awayId()), bench, day.importance());
            out.add(new Prepared(f, sheet(c, f, f.homeId(), names, h, a, true, assistant, bench), sheet(c, f, f.awayId(), names, a, h, false, assistant, bench), day));
        }
        return out;
    }

    private record Side(Tactic tactic, List<SquadPlayer> xi, List<SquadPlayer> bench, List<SquadPlayer> squad, double strength, double familiarity, boolean user) {}

    private Side side(Career c, long club, List<SquadPlayer> squad, ManagerService.Bench bench, double importance) {
        if (c.human(club) && c.clubId != club) return c.from(c.at(club).get(), () -> side(c, club, squad, bench, importance));
        if (club == c.clubId) {
            var l = squads.lineup(c, squads.active(c));
            return new Side(l.tactic(), l.starters(), l.bench(), squad, ManagerBrain.strength(l.starters(), l.tactic()), l.familiarity(), true);
        }
        Tactic t = bench.tactic(club, squad);
        var s = bench.pick(club, t, squad, importance);
        return new Side(t, s.starters(), s.bench(), squad, ManagerBrain.strength(s.starters(), t), bench.settled(club) + .05, false);
    }

    private TeamSheet sheet(Career c, FixtureRow f, long club, Map<Long, String> names, Side me, Side them, boolean home, boolean assistant, ManagerService.Bench bench) {
        if (me.user && c.clubId != club) return c.from(c.at(club).get(), () -> sheet(c, f, club, names, me, them, home, assistant, bench));
        Tactic t = me.user ? scouting.tactic(c, f.id(), me.tactic) : bench.prepare(f, club, ManagerBrain.forOpponent(me.tactic, me.strength - them.strength, home));
        TeamSheet s = SquadSelector.sheet(club, names.get(club), t, me.xi, me.bench, me.familiarity, !me.user || assistant || c.at(club).get().away());
        s = setPieces.ready(c, s, me.user);
        return s.withExecution(me.user ? training.execution(c, t, me.xi, me.bench) : training.rivalExecution(t, me.xi, me.bench, bench.settled(club)));
    }

    private MatchContext context(Career c, FixtureRow f) {
        long seed = c.seed * 1_000_003L + f.id() * 7919L;
        boolean league = f.stage().equals(SeasonService.LEAGUE);
        boolean europe = db.queryForObject("select k.type = 'EUROPE' from competition_season s join competition k on k.id = s.competition_id where s.id = ?", Boolean.class, f.seasonId());
        double importance = Math.min(.95, (!league ? .9 : europe ? .8 : f.round() > 30 ? .7 : .5) + .15 * occasions.rivalry(c, f));
        var day = occasions.setting(c, f, importance);
        var weather = OccasionService.headline(day.environment());
        double strict = 1;
        if (league) return new MatchContext(seed, false, importance, strict, weather, false, false, 0, 0).with(day.officials(), day.environment());
        int aggHome = 0, aggAway = 0;
        boolean twoLegs = f.stage().equals(SeasonService.SEMI) || f.stage().equals(SeasonService.RELEGATION) || f.stage().equals(SeasonService.KNOCKOUT) && !f.neutral();
        if (twoLegs && f.leg() == 2) {
            var first = db.queryForMap("select r.home_goals, r.away_goals from fixture f join match_result r on r.fixture_id = f.id where f.season_id = ? and f.stage = ? and f.round = ? and f.tie = ? and f.leg = 1", f.seasonId(), f.stage(), f.round(), f.tie());
            aggHome = ((Number) first.get("away_goals")).intValue(); // today's home side were away in the first leg
            aggAway = ((Number) first.get("home_goals")).intValue();
        }
        boolean decisive = !twoLegs || f.leg() == 2;
        return new MatchContext(seed, f.neutral(), importance, strict, weather, decisive, decisive, aggHome, aggAway).with(day.officials(), day.environment());
    }

    /** Plays matches in parallel. The engine shares nothing between matches, so order does not matter. */
    public List<Played> play(List<Prepared> matches) {
        return matches.parallelStream().map(p -> played(p, MatchSimulation.play(p.home, p.away, p.context))).toList();
    }

    public static Played played(Prepared p, MatchResult r) { return new Played(p, r, MatchAnalysis.of(r)); }

    // ------------------------------------------------------------------ after the whistle

    /** Stores results, statistics and consequences for players in one transaction, then moves competitions on. */
    @Transactional
    public void complete(Career c, List<Played> matches) { if (!matches.isEmpty()) c.nobody(() -> store(c, matches)); }

    private void store(Career c, List<Played> matches) {
        List<ResultService.Final> finals = new ArrayList<>();
        for (Played p : matches) {
            MatchResult r = p.result;
            finals.add(new ResultService.Final(p.match.fixture.id(), r.homeGoals(), r.awayGoals(), r.normalTimeHome(), r.normalTimeAway(), r.extraTime(), r.shootoutHome() < 0 ? null : r.shootoutHome(), r.shootoutAway() < 0 ? null : r.shootoutAway(),
                    discipline(r, 0), discipline(r, 1), p.analysis.teams[0].xg(), p.analysis.teams[1].xg()));
        }
        results.record(finals, c.today);
        List<Object[]> details = new ArrayList<>(), players = new ArrayList<>(), events = new ArrayList<>(), effects = new ArrayList<>();
        for (Played p : matches) {
            FixtureRow f = p.match.fixture;
            boolean mine = c.human(f.homeId()) || c.human(f.awayId());
            details.add(new Object[]{f.id(), p.match.context.seed(), json.write(p.analysis.teams[0]), json.write(p.analysis.teams[1]), mine ? json.write(p.match.home) : null, mine ? json.write(p.match.away) : null,
                    mine ? json.write(p.result.tracks()) : null, mine ? json.write(p.result.commands()) : null,
                    json.write(Pattern.of(p.analysis, p.result.events(), p.result.tracks(), p.match.home, 0)), json.write(Pattern.of(p.analysis, p.result.events(), p.result.tracks(), p.match.away, 1)),
                    json.write(occasions.setting(c, f, p.match.context.importance()).with(OfficiatingReport.of(p.result.events())))});
            for (PlayerStats s : p.analysis.players.values()) {
                if (s.minutes() < 1) continue;
                players.add(new Object[]{f.id(), f.seasonId(), s.player(), s.side() == 0 ? f.homeId() : f.awayId(), s.started(), (int) s.minutes(), s.rating(), s.goals(), s.assists(), s.xg(), s.xa(), s.shots(), s.shotsOnTarget(), s.keyPasses(), s.passes(), s.passesCompleted(),
                        s.progressivePasses(), s.progressiveCarries(), s.dribbles(), s.dribblesCompleted(), s.tackles(), s.interceptions(), s.clearances(), s.aerials(), s.aerialsWon(), s.yellows(), s.reds(), s.saves(), s.goalsConceded(), s.goalsPrevented(), s.distanceKm(), s.recoveries(), s.errors(), s.threat(), s.pressedPasses(), s.pressedCompleted()});
            }
            if (mine) for (MatchEvent e : p.result.events()) events.add(new Object[]{f.id(), e.seq(), e.period(), e.second(), e.side(), e.type().name(), e.outcome().name(), e.player() == 0 ? null : e.player(), e.other() == 0 ? null : e.other(),
                    e.x(), e.y(), e.endX(), e.endY(), e.xg(), e.pressure(), e.detail()});
            consequences(c, p, effects);
        }
        db.batchUpdate("insert into match_detail (fixture_id, seed, home_stats, away_stats, home_sheet, away_sheet, tracks, commands, home_pattern, away_pattern, occasion) values (?,?,?::jsonb,?::jsonb,?::jsonb,?::jsonb,?::jsonb,?::jsonb,?::jsonb,?::jsonb,?::jsonb)", details);
        // Remember the price of the day: it decides the income.
        db.update("update match_detail d set ticket = w.ticket from fixture f, club_state w where f.id = d.fixture_id and w.career_id = ? and w.club_id = f.home_id and d.fixture_id = any(?)", c.id, matches.stream().map(p -> p.match.fixture.id()).toArray(Long[]::new));
        db.batchUpdate("""
                insert into player_match (fixture_id, season_id, player_id, club_id, started, minutes, rating, goals, assists, xg, xa, shots, shots_on_target, key_passes, passes, passes_completed, progressive_passes, progressive_carries,
                    dribbles, dribbles_completed, tackles, interceptions, clearances, aerials, aerials_won, yellows, reds, saves, conceded, goals_prevented, distance, recoveries, errors, threat, pressed_passes, pressed_completed) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""", players);
        db.batchUpdate("insert into match_event (fixture_id, seq, period, second, side, type, outcome, player_id, other_id, x, y, end_x, end_y, xg, pressure, detail) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", events);
        for (Played p : matches) {
            FixtureRow f = p.match.fixture;
            int margin = p.result.homeGoals() - p.result.awayGoals();
            c.as(f.homeId(), () -> people.afterMatch(c, f.id(), f.stage().equals(SeasonService.LEAGUE), Integer.signum(margin)));
            c.as(f.awayId(), () -> people.afterMatch(c, f.id(), f.stage().equals(SeasonService.LEAGUE), Integer.signum(-margin)));
        }
        // Bans are served by the match just played; new ones from it are added on top.
        Set<Long> involved = new HashSet<>();
        for (Played p : matches) { involved.add(p.match.fixture.homeId()); involved.add(p.match.fixture.awayId()); }
        db.update("update career_player set suspended_matches = suspended_matches - 1 where career_id = ? and suspended_matches > 0 and club_id = any(?)", c.id, involved.toArray(new Long[0]));
        db.batchUpdate("""
                update career_player set condition = ?, morale = least(1, greatest(0, morale + ?)), injury = coalesce(?, injury), injured_until = coalesce(?, injured_until),
                    suspended_matches = suspended_matches + ? + case when ? and (season_yellows + 1) % 5 = 0 then 1 else 0 end, season_yellows = season_yellows + case when ? then 1 else 0 end where career_id = ? and player_id = ?""", effects);
        for (Played p : matches) for (long k : new long[]{p.match.fixture.homeId(), p.match.fixture.awayId()}) c.as(k, () -> report(c, p));
        media.afterMatches(c, matches.stream().map(p -> new MediaService.Finished(p.match.fixture, p.result.homeGoals(), p.result.awayGoals(), p.analysis.teams[0].xg(), p.analysis.teams[1].xg(), occasions.rivalry(c, p.match.fixture), p.match.context.importance())).toList());
        Long[] late = matches.stream().filter(p -> p.match.fixture.matchDate().isBefore(c.world)).map(p -> p.match.fixture.id()).toArray(Long[]::new);
        if (late.length > 0) money.late(c, late);
        // New rounds are drawn from the day the world has reached, also after a match that was played late.
        LocalDate day = c.clock;
        c.clock = null;
        try { c.nobody(() -> seasons.progress(c)); } finally { c.clock = day; }
    }

    private static Result.Discipline discipline(MatchResult r, int side) {
        int y = 0, second = 0, red = 0;
        for (MatchEvent e : r.events()) if (e.side() == side) {
            if (e.type() == EventType.YELLOW_CARD) y++;
            if (e.type() == EventType.RED_CARD) if (e.detail().startsWith("second")) second++; else red++;
        }
        return new Result.Discipline(y - 2 * second, second, red);
    }

    private void consequences(Career c, Played p, List<Object[]> effects) {
        MatchResult r = p.result;
        var rnd = new SplittableRandom(p.match.context.seed() ^ 0x1F2E3DL);
        for (PlayerTrack t : r.tracks()) {
            int gf = t.side() == 0 ? r.homeGoals() : r.awayGoals(), ga = t.side() == 0 ? r.awayGoals() : r.homeGoals();
            double rating = p.analysis.players.containsKey(t.player()) ? p.analysis.players.get(t.player()).rating() : 6.5;
            double morale = (gf > ga ? .035 : gf < ga ? -.035 : 0) + (rating - 6.7) * .02;
            String injury = null;
            LocalDate until = null;
            if (t.injured()) {
                Injuries i = Injuries.pick(rnd, c.today);
                injury = i.name();
                until = i.until();
            }
            boolean yellow = false;
            int ban = 0;
            for (MatchEvent e : r.events()) if (e.player() == t.player()) {
                if (e.type() == EventType.YELLOW_CARD) yellow = true;
                if (e.type() == EventType.RED_CARD) ban = e.detail().startsWith("second") ? 1 : 3;
            }
            if (ban == 1) yellow = false; // the two yellows became the red
            effects.add(new Object[]{Math.clamp(t.endCondition(), .2, 1), morale, injury, until, ban, yellow, yellow, c.id, t.player()});
            long club = t.side() == 0 ? p.match.fixture.homeId() : p.match.fixture.awayId();
            if (c.human(club) && (injury != null || ban > 0)) {
                String name = db.queryForObject("select name from player where id = ?", String.class, t.player());
                news.to(c, club, injury != null ? "INJURY" : "SUSPENSION", injury != null ? name + " injured" : name + " suspended", injury != null ? injury + ". Expected back " + NewsService.day(until) + "." : "Misses the next " + (ban == 1 ? "match." : ban + " matches."), p.match.fixture.id(), "fixture:" + p.match.fixture.id());
            }
        }
    }

    private void report(Career c, Played p) {
        MatchResult r = p.result;
        String so = r.shootoutHome() >= 0 ? " (" + r.shootoutHome() + "-" + r.shootoutAway() + " on penalties)" : "";
        news.add(c, "RESULT", p.match.home.name() + " " + r.homeGoals() + "-" + r.awayGoals() + " " + p.match.away.name() + so, String.format(Locale.ROOT, "xG %.2f-%.2f. Read the report for the reasons behind the result.", p.analysis.teams[0].xg(), p.analysis.teams[1].xg()), p.match.fixture.id());
    }
}
