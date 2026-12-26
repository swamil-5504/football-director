package director.app.world;

import director.app.ApiException;
import director.app.match.MatchdayService;
import director.app.model.Career;
import director.app.model.Repositories.Careers;
import director.app.model.Rows.FixtureRow;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.util.List;

/** The game clock. Each day is one transaction, so an interruption can never leave a day half done. */
@Service
public class WorldService {
    public enum Step { DAY, WEEK, NEXT_MATCH, SEASON_END }

    public record Advanced(LocalDate today, int days, int matchesPlayed, Long userFixture, boolean newSeason) {}

    private final Careers careers;
    private final MatchdayService matchday;
    private final SeasonService seasons;
    private final TrainingService training;
    private final PeopleService people;
    private final MarketService market;
    private final ManagerService managers;
    private final MediaService media;
    private final StaffService staff;
    private final AcademyService academy;
    private final JdbcTemplate db;
    private final TransactionTemplate tx;

    public WorldService(Careers careers, MatchdayService matchday, SeasonService seasons, TrainingService training, PeopleService people, MarketService market, ManagerService managers, MediaService media, StaffService staff, AcademyService academy, JdbcTemplate db, TransactionTemplate tx) { this.careers = careers; this.matchday = matchday; this.seasons = seasons; this.training = training; this.people = people; this.market = market; this.managers = managers; this.media = media; this.staff = staff; this.academy = academy; this.db = db; this.tx = tx; }

    private record Day(int matches, Long userFixture, boolean newSeason, LocalDate today, boolean moved) {}

    /**
     * Moves time on. Stops early on a day when the user's club plays, unless the assistant takes the matches
     * (which is what simulating to the end of the season does).
     */
    public Advanced advance(long careerId, Step step) {
        LocalDate from = careers.findById(careerId).orElseThrow(() -> ApiException.notFound("Career")).today;
        int limit = switch (step) { case DAY -> 1; case WEEK -> 7; default -> 366; };
        boolean assistant = step == Step.SEASON_END;
        int played = 0;
        LocalDate today = from;
        for (int i = 0; i < limit; i++) {
            Day d = tx.execute(s -> day(careerId, assistant));
            played += d.matches;
            today = d.today;
            if (d.userFixture != null) return new Advanced(today, (int) (today.toEpochDay() - from.toEpochDay()), played, d.userFixture, false);
            if (d.newSeason) return new Advanced(today, (int) (today.toEpochDay() - from.toEpochDay()), played, null, true);
        }
        return new Advanced(today, (int) (today.toEpochDay() - from.toEpochDay()), played, null, false);
    }

    private Day day(long careerId, boolean assistant) {
        Career c = careers.lock(careerId).orElseThrow();
        // Finish today first: if the user's match is still unplayed, time cannot pass.
        Long pending = userFixture(c);
        if (pending != null && !assistant) return new Day(0, pending, false, c.today, false);
        int played = playToday(c, assistant);
        c.today = c.today.plusDays(1);
        overnight(c);
        boolean fresh = false;
        if (c.today.getMonthValue() == 7 && c.today.getDayOfMonth() == 1 && c.today.getYear() > c.seasonYear) {
            if (!seasons.finished(c)) throw ApiException.conflict("The season cannot end: an abandoned match still needs a new date or an official result");
            seasons.nextSeason(c);
            market.newSeason(c);
            academy.newSeason(c);
            managers.newSeason(c);
            media.newSeason(c);
            db.update("update career_player set season_yellows = 0, condition = 1 where career_id = ?", c.id);
            fresh = true;
        }
        careers.saveAndFlush(c);
        Long mine = userFixture(c);
        if (mine != null && !assistant) { played += playToday(c, false); return new Day(played, mine, fresh, c.today, true); }
        return new Day(played, null, fresh, c.today, true);
    }

    private Long userFixture(Career c) {
        return db.queryForList("select f.id from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.match_date <= ? and f.status in ('SCHEDULED', 'POSTPONED') and (f.home_id = ? or f.away_id = ?) order by f.match_date limit 1", Long.class, c.id, c.today, c.clubId, c.clubId).stream().findFirst().orElse(null);
    }

    /** Plays every other match due today; the user's own only when the assistant is in charge. */
    private int playToday(Career c, boolean includeUser) {
        List<FixtureRow> due = db.query("select f.* from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.match_date <= ? and f.status in ('SCHEDULED', 'POSTPONED') order by f.id", ResultService.FIXTURE, c.id, c.today);
        List<FixtureRow> now = due.stream().filter(f -> includeUser || f.homeId() != c.clubId && f.awayId() != c.clubId).toList();
        if (now.isEmpty()) return 0;
        matchday.complete(c, matchday.play(matchday.prepare(c, now, true)));
        return now.size();
    }

    /** The user's club trains and recovers in detail. Others recover by {@link director.world.training.Workload#rivalRecovery}; morale drifts back to normal. */
    private void overnight(Career c) {
        db.update("update career_player set condition = case when club_id = ? then condition else condition + (0.935 - condition) * (0.42 + (attributes->>'NATURAL_FITNESS')::numeric * 0.0025) end, morale = morale + (0.7 - morale) * 0.02 where career_id = ? and (club_id <> ? and abs(condition - 0.935) > 0.001 or abs(morale - 0.7) > 0.005)", c.clubId, c.id, c.clubId);
        training.dayEnded(c);
        if (c.today.getDayOfMonth() == 1) training.monthEnded(c);
        if (c.today.getDayOfWeek() == java.time.DayOfWeek.MONDAY) people.week(c);
        market.day(c);
        staff.day(c);
        academy.day(c);
        managers.day(c);
        media.day(c);
        db.update("update career_player set injury = null, injured_until = null where career_id = ? and injured_until <= ?", c.id, c.today);
    }
}
