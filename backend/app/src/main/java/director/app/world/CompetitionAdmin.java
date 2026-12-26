package director.app.world;

import director.app.ApiException;
import director.app.model.CompetitionSeason;
import director.app.model.Repositories.Seasons;
import director.app.model.Rows.FixtureRow;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;

/** Official decisions about single fixtures: cancelled and abandoned matches. */
@Service
public class CompetitionAdmin {
    private final JdbcTemplate db;
    private final Seasons seasons;
    private final ResultService results;

    public CompetitionAdmin(JdbcTemplate db, Seasons seasons, ResultService results) { this.db = db; this.seasons = seasons; this.results = results; }

    public void notLive(long fixtureId) {
        if (db.queryForObject("select count(*) from live_match where fixture_id = ?", Integer.class, fixtureId) > 0) throw ApiException.conflict("That match is being played right now");
    }

    /** The fixture will not be played and nobody receives points. */
    @Transactional
    public void cancel(long fixtureId) {
        FixtureRow f = openLeagueFixture(fixtureId);
        db.update("update fixture set status = 'CANCELLED' where id = ?", f.id());
    }

    /** Either the score at the time stands, if the rules allow it, or the match waits for a new date. */
    @Transactional
    public void abandon(long fixtureId, Integer home, Integer away, boolean stands, LocalDate date) {
        FixtureRow f = openLeagueFixture(fixtureId);
        if (!stands) { db.update("update fixture set status = 'ABANDONED' where id = ?", f.id()); return; }
        if (home == null || away == null) throw ApiException.invalid("Enter the score that stands");
        if (!results.rules(seasons.findById(f.seasonId()).orElseThrow()).abandonedMatchesMayStand()) throw ApiException.conflict("This competition does not let abandoned matches stand");
        db.update("insert into match_result (fixture_id, home_goals, away_goals, normal_home, normal_away, result_type, official_date) values (?,?,?,?,?,'ABANDONED_STANDS',?)", f.id(), home, away, home, away, date);
        db.update("update fixture set status = 'COMPLETED' where id = ?", f.id());
        results.rebuild(f.seasonId());
    }

    private FixtureRow openLeagueFixture(long id) {
        FixtureRow f = results.fixture(id);
        CompetitionSeason s = seasons.lock(f.seasonId()).orElseThrow();
        if (s.status.equals("COMPLETED")) throw ApiException.conflict("That season is finished and archived");
        f = results.fixture(id);
        if (!f.stage().equals("LEAGUE")) throw ApiException.conflict("A knockout tie needs a winner, so it can only be moved to another date");
        if (f.status().equals("COMPLETED") || f.status().equals("CANCELLED")) throw ApiException.conflict("That match is already settled");
        return f;
    }
}
