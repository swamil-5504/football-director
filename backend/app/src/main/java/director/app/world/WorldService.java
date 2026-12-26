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
    /** Only NEW_SEASON leaves a finished season behind; every other step stops there. */
    public enum Step { DAY, WEEK, NEXT_MATCH, SEASON_END, NEW_SEASON }

    /**
     * @param seasonOver every competition is decided and the new season has not been started
     * @param more       a long simulation was handed back early; asking again continues it
     */
    public record Advanced(LocalDate today, int days, int matchesPlayed, Long userFixture, boolean newSeason, boolean seasonOver, boolean more, List<String> waitingFor) {}

    private final Careers careers;
    private final Seats seats;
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

    private final RecruitmentService recruitment;

    public WorldService(Careers careers, Seats seats, MatchdayService matchday, SeasonService seasons, TrainingService training, PeopleService people, MarketService market, ManagerService managers, MediaService media, StaffService staff, AcademyService academy, RecruitmentService recruitment, JdbcTemplate db, TransactionTemplate tx) { this.careers = careers; this.seats = seats; this.matchday = matchday; this.seasons = seasons; this.training = training; this.people = people; this.market = market; this.managers = managers; this.media = media; this.staff = staff; this.academy = academy; this.recruitment = recruitment; this.db = db; this.tx = tx; }

    private record Day(int matches, Long userFixture, boolean newSeason, LocalDate today, boolean moved) {}

    /**
     * Moves time on. Stops early on a day when the user's club plays, unless the assistant takes the matches
     * (which is what simulating to the end of the season does).
     */
    public Advanced advance(long careerId, Step step) { return advance(careerId, step, Long.MAX_VALUE); }

    /** @param millis after which simulating to the end of the season pauses between two days, so that a screen can follow and stop it */
    public Advanced advance(long careerId, Step step, long millis) {
        Career c = seats.get(careerId);
        placeAbsent(careerId);
        if (betweenClubs(careerId)) throw ApiException.conflict(db.queryForObject("select dismissed is not null from seat where id = ?", Boolean.class, c.seat) ? "Choose your next club first" : "A friend has to choose a new club first");
        boolean over = over(c);
        if (step == Step.NEW_SEASON && !over) throw ApiException.conflict("The season is not over yet");
        if (over && (step == Step.NEXT_MATCH || step == Step.SEASON_END || step != Step.NEW_SEASON && lastDay(c))) return new Advanced(c.today, 0, 0, null, false, true, false, List.of());
        if (!c.shared()) return move(c, step, millis);
        Step agreed = tx.execute(t -> agree(careerId, step));
        if (agreed == null) {
            Career now = seats.get(careerId);
            return new Advanced(now.today, 0, 0, mine(now), false, over, false, now.seats.stream().filter(s -> s.ready() == null && !s.away()).map(Career.Seat::managerName).toList());
        }
        Advanced a = move(c, agreed, millis);
        // Everyone's agreement holds until the season has been played.
        if (agreed == Step.SEASON_END && !a.more) db.update("update seat set ready = null where career_id = ?", careerId);
        return a;
    }

    /** Time is everyone's. @return the shortest step anybody asked for once all are ready, or null while someone is not */
    private Step agree(long careerId, Step step) {
        Career c = seats.lock(careerId);
        if (c.seats.size() < c.places) throw ApiException.conflict("Still waiting for friends to join with the code " + c.joinCode);
        // Someone's unplayed match has to be finished first.
        if (mine(c) != null && step != Step.SEASON_END) return null;
        db.update("update seat set ready = ? where id = ?", step.name(), c.seat);
        seats.look(c);
        if (c.seats.stream().anyMatch(s -> s.ready() == null && !s.away())) return null;
        if (db.queryForObject("select count(*) from live_match where career_id = ?", Integer.class, careerId) > 0) return null;
        Step agreed = c.seats.stream().filter(s -> s.ready() != null).map(s -> Step.valueOf(s.ready())).min(java.util.Comparator.naturalOrder()).orElse(step);
        if (agreed != Step.SEASON_END) db.update("update seat set ready = null where career_id = ?", careerId);
        return agreed;
    }

    /** Every competition of the season is decided, and the next season has not begun. */
    public boolean over(Career c) { return c.today.getYear() > c.seasonYear && c.today.getMonthValue() >= 5 && seasons.finished(c); }

    /** The day before the next season. */
    private static boolean lastDay(Career c) { return !c.today.isBefore(LocalDate.of(c.seasonYear + 1, 6, 30)); }

    private Advanced move(Career c, Step step, long millis) {
        long careerId = c.id, began = System.currentTimeMillis();
        boolean over = over(c);
        LocalDate from = c.today;
        int limit = switch (step) { case DAY -> 1; case WEEK -> 7; default -> 366; };
        boolean assistant = step == Step.SEASON_END;
        int played = 0;
        LocalDate today = from;
        for (int i = 0; i < limit; i++) {
            Day d = tx.execute(s -> day(careerId, assistant));
            played += d.matches;
            today = d.today;
            int days = (int) (today.toEpochDay() - from.toEpochDay());
            if (d.userFixture != null) return new Advanced(today, days, played, mine(seats.get(careerId)), false, false, false, List.of());
            if (betweenClubs(careerId)) return new Advanced(today, days, played, null, d.newSeason, false, false, List.of());
            if (d.newSeason) return new Advanced(today, days, played, null, true, false, false, List.of());
            if (step != Step.NEW_SEASON) {
                Career now = seats.get(careerId);
                // Stop when the last trophy has been won, and again before the first day of the next season.
                if (over(now) && (!over || lastDay(now))) return new Advanced(today, days, played, null, false, true, false, List.of());
            }
            if (assistant && System.currentTimeMillis() - began > millis) return new Advanced(today, days, played, null, false, false, true, List.of());
        }
        return new Advanced(today, (int) (today.toEpochDay() - from.toEpochDay()), played, null, false, over, false, List.of());
    }

    private Day day(long careerId, boolean assistant) {
        Career c = seats.lock(careerId);
        return c.from(null, () -> day(c, assistant));
    }

    /** Whoever is away cannot choose, so the biggest club that wants them gets them and the others can play on. */
    private void placeAbsent(long career) {
        Long asking = Seats.asking();
        for (long seat : db.queryForList("select id from seat where career_id = ? and dismissed is not null and away order by id", Long.class, career)) try {
            Seats.asking(seat);
            Career c = seats.get(career);
            managers.accept(c, ((Number) managers.offers(c).getFirst().get("clubId")).longValue());
        } finally { Seats.asking(asking); }
    }

    private boolean betweenClubs(long career) { return db.queryForObject("select count(*) from seat where career_id = ? and dismissed is not null and not away", Integer.class, career) > 0; }

    private Day day(Career c, boolean assistant) {
        c.assisted = assistant;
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

    /** A match that waits for a human who is there to manage it. */
    private Long userFixture(Career c) { return due(c, c.seats.stream().filter(s -> !s.away()).map(Career.Seat::clubId).toArray(Long[]::new)); }

    private Long mine(Career c) { return due(c, c.clubId); }

    private Long due(Career c, Long... clubs) {
        return db.queryForList("select f.id from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.match_date <= ? and f.status in ('SCHEDULED', 'POSTPONED') and (f.home_id = any(?) or f.away_id = any(?)) order by f.match_date limit 1", Long.class, c.id, c.today, clubs, clubs).stream().findFirst().orElse(null);
    }

    private static boolean waits(Career c, long club) { return c.at(club).filter(s -> !s.away()).isPresent(); }

    /** Plays every other match due today; the user's own only when the assistant is in charge. */
    private int playToday(Career c, boolean includeUser) {
        List<FixtureRow> due = db.query("select f.* from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.match_date <= ? and f.status in ('SCHEDULED', 'POSTPONED') order by f.id", ResultService.FIXTURE, c.id, c.today);
        List<FixtureRow> now = due.stream().filter(f -> includeUser || !waits(c, f.homeId()) && !waits(c, f.awayId())).toList();
        if (now.isEmpty()) return 0;
        matchday.complete(c, matchday.play(matchday.prepare(c, now, true)));
        return now.size();
    }

    /** The user's club trains and recovers in detail. Others recover by {@link director.world.training.Workload#rivalRecovery}; morale drifts back to normal. */
    private void overnight(Career c) {
        db.update("update career_player set condition = case when club_id = any(?) then condition else condition + (0.935 - condition) * (0.42 + (attributes->>'NATURAL_FITNESS')::numeric * 0.0025) end, morale = morale + (0.7 - morale) * 0.02 where career_id = ? and (club_id <> all(?) and abs(condition - 0.935) > 0.001 or abs(morale - 0.7) > 0.005)", c.humans(), c.id, c.humans());
        c.each(() -> training.dayEnded(c));
        if (c.today.getDayOfMonth() == 1) training.monthEnded(c);
        if (c.today.getDayOfWeek() == java.time.DayOfWeek.MONDAY) c.each(() -> { people.week(c); recruitment.week(c); });
        market.day(c);
        c.each(() -> staff.day(c));
        academy.day(c);
        managers.day(c);
        media.day(c);
        db.update("update career_player set injury = null, injured_until = null where career_id = ? and injured_until <= ?", c.id, c.today);
    }
}
