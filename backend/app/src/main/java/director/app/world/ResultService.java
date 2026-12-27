package director.app.world;

import director.app.ApiException;
import director.app.Json;
import director.app.model.CompetitionSeason;
import director.app.model.PointsAdjustment;
import director.app.model.Repositories.*;
import director.app.model.Rows.*;
import director.world.competition.*;

import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

/**
 * The only way results and points enter a league. Standings are always rebuilt from official results inside the same
 * transaction, so there is no running total that could be counted twice or left behind.
 */
@Service
public class ResultService {
    static final DataClassRowMapper<FixtureRow> FIXTURE = new DataClassRowMapper<>(FixtureRow.class);
    static final DataClassRowMapper<ResultRow> RESULT = new DataClassRowMapper<>(ResultRow.class);
    private final JdbcTemplate db;
    private final Seasons seasons;
    private final Adjustments adjustments;
    private final Json json;

    public ResultService(JdbcTemplate db, Seasons seasons, Adjustments adjustments, Json json) { this.db = db; this.seasons = seasons; this.adjustments = adjustments; this.json = json; }

    /** A finished match as handed over by the match side. Shootout scores are null when there was none. */
    public record Final(long fixtureId, int homeGoals, int awayGoals, int normalHome, int normalAway, boolean extraTime, Integer shootoutHome, Integer shootoutAway,
                        Result.Discipline home, Result.Discipline away, double homeXg, double awayXg) {}

    public CompetitionRules rules(CompetitionSeason s) { return json.read(s.rules, CompetitionRules.class); }

    /** Records results and rebuilds the affected tables. Repeating an identical delivery changes nothing. */
    @Transactional
    public void record(Collection<Final> results, LocalDate date) {
        Set<Long> touched = new TreeSet<>();
        Map<Long, FixtureRow> fixtures = new HashMap<>();
        for (Final r : results) {
            FixtureRow f = fixture(r.fixtureId());
            fixtures.put(f.id(), f);
            touched.add(f.seasonId());
        }
        // Locked in id order: two matches finishing together queue up instead of overwriting each other's table.
        for (long id : touched) {
            CompetitionSeason s = seasons.lock(id).orElseThrow();
            if (s.status.equals("COMPLETED")) throw ApiException.conflict("That season is already finished");
        }
        for (Final r : results) {
            FixtureRow f = fixture(r.fixtureId()); // read again now that the season is locked
            if (f.status().equals("COMPLETED")) {
                ResultRow old = result(f.id());
                if (old.normalHome() == r.normalHome() && old.normalAway() == r.normalAway() && old.homeGoals() == r.homeGoals() && old.awayGoals() == r.awayGoals()) continue;
                throw ApiException.conflict("This match already has an official result. Use a correction to change it");
            }
            if (f.status().equals("CANCELLED")) throw ApiException.conflict("This fixture was cancelled");
            for (long club : new long[]{f.homeId(), f.awayId()})
                if (db.queryForObject("select count(*) from competition_registration where season_id = ? and club_id = ?", Integer.class, f.seasonId(), club) == 0) throw ApiException.invalid("A club in this fixture is not registered for the competition");
            db.update("""
                    insert into match_result (fixture_id, home_goals, away_goals, normal_home, normal_away, extra_time, shootout_home, shootout_away, official_date,
                        home_yellows, home_second_yellows, home_reds, away_yellows, away_second_yellows, away_reds, home_xg, away_xg) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
                    f.id(), r.homeGoals(), r.awayGoals(), r.normalHome(), r.normalAway(), r.extraTime(), r.shootoutHome(), r.shootoutAway(), date,
                    r.home().yellows(), r.home().secondYellows(), r.home().straightReds(), r.away().yellows(), r.away().secondYellows(), r.away().straightReds(), r.homeXg(), r.awayXg());
            db.update("update fixture set status = 'COMPLETED' where id = ?", f.id());
        }
        for (long id : touched) rebuild(id);
    }

    /** Replaces an official score. The table is rebuilt, so the old contribution disappears by construction. */
    @Transactional
    public void correct(long fixtureId, int home, int away, String reason, LocalDate date) {
        FixtureRow f = fixture(fixtureId);
        CompetitionSeason s = seasons.lock(f.seasonId()).orElseThrow();
        if (s.status.equals("COMPLETED")) throw ApiException.conflict("That season is finished and archived");
        CompetitionRules rules = rules(s);
        if (!rules.administrativeResultsAllowed()) throw ApiException.conflict("This competition does not allow administrative results");
        if (!f.stage().equals("LEAGUE")) throw ApiException.conflict("Only league results can be corrected: a knockout round may already depend on this one");
        if (home < 0 || away < 0) throw ApiException.invalid("Goals cannot be negative");
        if (db.queryForObject("select count(*) from fixture where season_id = ? and stage = 'KNOCKOUT'", Integer.class, s.id) > 0) throw ApiException.conflict("The knockout rounds have been drawn from this table");
        List<ResultRow> old = db.query("select * from match_result where fixture_id = ?", RESULT, fixtureId);
        db.update("insert into result_correction (fixture_id, old_home, old_away, new_home, new_away, reason, decided) values (?,?,?,?,?,?,?)", fixtureId,
                old.isEmpty() ? null : old.getFirst().homeGoals(), old.isEmpty() ? null : old.getFirst().awayGoals(), home, away, reason, date);
        if (old.isEmpty()) db.update("insert into match_result (fixture_id, home_goals, away_goals, normal_home, normal_away, result_type, official_date) values (?,?,?,?,?,'ADMINISTRATIVE',?)", fixtureId, home, away, home, away, date);
        else db.update("update match_result set home_goals = ?, away_goals = ?, normal_home = ?, normal_away = ?, result_type = 'ADMINISTRATIVE', revision = revision + 1 where fixture_id = ?", home, away, home, away, fixtureId);
        db.update("update fixture set status = 'COMPLETED' where id = ?", fixtureId);
        rebuild(f.seasonId());
    }

    @Transactional
    public void postpone(long fixtureId, LocalDate newDate) {
        FixtureRow f = fixture(fixtureId);
        CompetitionSeason s = seasons.lock(f.seasonId()).orElseThrow();
        if (f.status().equals("COMPLETED") || f.status().equals("CANCELLED")) throw ApiException.conflict("Only a match that is still to be played can be moved");
        if (newDate.isAfter(s.endDate)) throw ApiException.invalid("The new date must be before the season ends on " + s.endDate);
        int clash = db.queryForObject("select count(*) from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.id <> ? and f.match_date = ? and f.status in ('SCHEDULED', 'POSTPONED') and (f.home_id in (?, ?) or f.away_id in (?, ?))",
                Integer.class, s.careerId, fixtureId, newDate, f.homeId(), f.awayId(), f.homeId(), f.awayId());
        if (clash > 0) throw ApiException.conflict("One of the clubs already plays on that day");
        db.update("update fixture set status = 'POSTPONED', match_date = ? where id = ?", newDate, fixtureId);
    }

    @Transactional
    public void adjust(long seasonId, long clubId, int points, String reason, String authority, String status, LocalDate date) {
        CompetitionSeason s = seasons.lock(seasonId).orElseThrow(() -> ApiException.notFound("Season"));
        if (s.status.equals("COMPLETED")) throw ApiException.conflict("That season is finished and archived");
        CompetitionRules rules = rules(s);
        if (rules.format() != CompetitionRules.Format.LEAGUE || !rules.deductionsAllowed()) throw ApiException.conflict("This competition has no points to adjust");
        if (points == 0) throw ApiException.invalid("Enter the number of points to add or deduct");
        if (db.queryForObject("select count(*) from competition_registration where season_id = ? and club_id = ?", Integer.class, seasonId, clubId) == 0) throw ApiException.invalid("That club is not in this competition");
        PointsAdjustment a = new PointsAdjustment();
        a.seasonId = seasonId;
        a.clubId = clubId;
        a.points = points;
        a.reason = reason;
        a.authority = authority;
        a.status = Adjustment.Status.valueOf(status).name();
        a.decided = date;
        adjustments.saveAndFlush(a);
        rebuild(seasonId);
    }

    /** Suspends, reverses or reinstates an adjustment. The original decision stays on record. */
    @Transactional
    public void adjustmentStatus(long id, String status) {
        PointsAdjustment a = adjustments.findById(id).orElseThrow(() -> ApiException.notFound("Adjustment"));
        CompetitionSeason s = seasons.lock(a.seasonId).orElseThrow();
        if (s.status.equals("COMPLETED")) throw ApiException.conflict("That season is finished and archived");
        a.status = Adjustment.Status.valueOf(status).name();
        adjustments.saveAndFlush(a);
        rebuild(a.seasonId);
    }

    // ------------------------------------------------------------------ tables

    public FixtureRow fixture(long id) { return db.query("select * from fixture where id = ?", FIXTURE, id).stream().findFirst().orElseThrow(() -> ApiException.notFound("Fixture")); }

    public ResultRow result(long id) { return db.query("select * from match_result where fixture_id = ?", RESULT, id).stream().findFirst().orElseThrow(() -> ApiException.notFound("Result")); }

    /** Members of the competition. Clubs that only join for a play-off are registered separately. */
    public List<Long> clubs(long seasonId) { return db.queryForList("select club_id from competition_registration where season_id = ? and status = 'REGISTERED' order by club_id", Long.class, seasonId); }

    /** League results only: play-off matches never earn points. */
    public List<Result> results(long seasonId) {
        return db.query("select f.id, f.home_id, f.away_id, f.match_date, f.match_time, r.* from fixture f join match_result r on r.fixture_id = f.id where f.season_id = ? and f.stage = 'LEAGUE' and f.status = 'COMPLETED'", (rs, i) ->
                new Result(rs.getLong("id"), rs.getLong("home_id"), rs.getLong("away_id"), rs.getInt("normal_home"), rs.getInt("normal_away"), rs.getObject("match_date", LocalDate.class).toEpochDay() * 1440 + rs.getTime("match_time").toLocalTime().toSecondOfDay() / 60,
                        new Result.Discipline(rs.getInt("home_yellows"), rs.getInt("home_second_yellows"), rs.getInt("home_reds")), new Result.Discipline(rs.getInt("away_yellows"), rs.getInt("away_second_yellows"), rs.getInt("away_reds"))), seasonId);
    }

    public List<Standing> table(CompetitionSeason s, LeagueTable.Scope scope, int last) {
        List<Adjustment> adj = adjustments.findBySeasonIdOrderById(s.id).stream().map(a -> new Adjustment(a.clubId, a.points, Adjustment.Status.valueOf(a.status))).toList();
        return LeagueTable.calculate(rules(s), clubs(s.id), results(s.id), adj, scope, last, s.id);
    }

    private static final String STANDING = "season_id, club_id, position, shared, played, wins, draws, losses, goals_for, goals_against, goal_difference, sporting_points, points_deducted, points_added, official_points, clean_sheets, fair_play, form) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)";

    private List<Object[]> rows(CompetitionSeason s) {
        List<Object[]> rows = new ArrayList<>();
        for (Standing t : table(s, LeagueTable.Scope.ALL, Integer.MAX_VALUE)) {
            StringBuilder form = new StringBuilder();
            t.form().forEach(form::append);
            rows.add(new Object[]{s.id, t.club(), t.position(), t.shared(), t.played(), t.wins(), t.draws(), t.losses(), t.goalsFor(), t.goalsAgainst(), t.goalDifference(), t.sportingPoints(), t.deducted(), t.added(), t.points(), t.cleanSheets(), t.fairPlay(), form.toString()});
        }
        return rows;
    }

    /** Works out every table of a season from the results that can be seen now and stores it elsewhere. @param first what stands before the usual columns, with the value for it */
    @Transactional
    public void standings(long career, int year, String first, long value) {
        for (CompetitionSeason s : seasons.findByCareerIdAndSeasonYearOrderByCompetitionId(career, year)) if (rules(s).format() == CompetitionRules.Format.LEAGUE)
            db.batchUpdate(first + STANDING.replace("values (", "values (?,"), rows(s).stream().map(r -> { Object[] a = new Object[r.length + 1]; a[0] = value; System.arraycopy(r, 0, a, 1, r.length); return a; }).toList());
    }

    @Transactional
    public void rebuild(long seasonId) {
        CompetitionSeason s = seasons.findById(seasonId).orElseThrow();
        if (rules(s).format() != CompetitionRules.Format.LEAGUE) return;
        db.update("delete from league_standing where season_id = ?", seasonId);
        db.batchUpdate("insert into league_standing (" + STANDING, rows(s));
        // The current matchday is the latest round that has begun.
        db.update("update competition_season set current_matchday = coalesce((select max(round) from fixture where season_id = ? and stage = 'LEAGUE' and status = 'COMPLETED'), 0) where id = ?", seasonId, seasonId);
    }

    /** Final or current order of clubs. */
    public List<Long> order(long seasonId) { return db.queryForList("select club_id from league_standing where season_id = ? order by position, club_id", Long.class, seasonId); }
}
