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

/**
 * The game clock. Each day is one transaction, so an interruption can never leave a day half done.
 * Every manager has their own date. Whoever is furthest ahead takes the rest of the world along; those behind them live through their own days
 * and matches when they like. Managers only wait for each other when their teams meet, or when a cup round or the season needs a missing result.
 */
@Service
public class WorldService {
    /** Only NEW_SEASON leaves a finished season behind; every other step stops there. */
    public enum Step { DAY, WEEK, NEXT_MATCH, SEASON_END, NEW_SEASON }

    /**
     * @param seasonOver every competition is decided and the new season has not been started
     * @param more       a long simulation was handed back early; asking again continues it
     * @param waitingFor friends without whom this manager cannot go on, and why
     */
    public record Advanced(LocalDate today, int days, int matchesPlayed, Long userFixture, boolean newSeason, boolean seasonOver, boolean more, List<String> waitingFor, String why) {}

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

    /** @param stopped the match this manager has to play before time can pass */
    private record Day(int matches, Long stopped, boolean newSeason, List<String> waitingFor, String why) {}

    /**
     * Moves time on. Stops early on a day when the user's club plays, unless the assistant takes the matches
     * (which is what simulating to the end of the season does).
     */
    public Advanced advance(long careerId, Step step) { return advance(careerId, step, Long.MAX_VALUE); }

    /** @param millis after which simulating to the end of the season pauses between two days, so that a screen can follow and stop it */
    public Advanced advance(long careerId, Step step, long millis) {
        placeAbsent(careerId);
        Career c = seats.get(careerId);
        if (dismissed(c.seat)) throw ApiException.conflict("Choose your next club first");
        boolean over = over(c);
        if (step == Step.NEW_SEASON && !over) throw ApiException.conflict("The season is not over yet");
        // Whoever simulates the season lets the assistant play against a friend who does the same.
        db.update("update seat set ready = ? where id = ?", step == Step.SEASON_END ? step.name() : null, c.seat);
        if (over && (step == Step.NEXT_MATCH || step == Step.SEASON_END || step != Step.NEW_SEASON && lastDay(c))) return new Advanced(c.today, 0, 0, null, false, true, false, List.of(), null);
        return move(c, step, millis);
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
        for (int i = 0; i < limit; i++) {
            Day d = tx.execute(s -> day(seats.lock(careerId), assistant));
            played += d.matches;
            Career now = seats.get(careerId);
            boolean ended = step != Step.NEW_SEASON && over(now) && (!over || lastDay(now)); // when the last trophy has been won, and again before the first day of the next season
            boolean later = assistant && System.currentTimeMillis() - began > millis;
            if (d.stopped != null || d.newSeason || !d.waitingFor.isEmpty() || dismissed(now.seat) || ended || later)
                return new Advanced(now.today, days(from, now.today), played, d.stopped, d.newSeason, ended, later && !ended && d.stopped == null && d.waitingFor.isEmpty() && !dismissed(now.seat), d.waitingFor, d.why);
        }
        Career now = seats.get(careerId);
        return new Advanced(now.today, days(from, now.today), played, null, false, over, false, List.of(), null);
    }

    private static int days(LocalDate from, LocalDate to) { return (int) (to.toEpochDay() - from.toEpochDay()); }

    /** Whoever is away cannot choose, so the biggest club that wants them gets them and the others can play on. */
    private void placeAbsent(long career) {
        Long asking = Seats.asking();
        for (long seat : db.queryForList("select id from seat where career_id = ? and dismissed is not null and away order by id", Long.class, career)) try {
            Seats.asking(seat);
            Career c = seats.get(career);
            managers.accept(c, ((Number) managers.offers(c).getFirst().get("clubId")).longValue());
        } finally { Seats.asking(asking); }
    }

    private boolean dismissed(long seat) { return db.queryForObject("select dismissed is not null from seat where id = ?", Boolean.class, seat); }

    /** One day for the manager who is asking, and for the world if nobody has been there yet. */
    private Day day(Career c, boolean assistant) {
        c.assisted = assistant;
        long me = c.seat;
        List<FixtureRow> mine = due(c, c.today, c.clubId);
        // Finish today first: while the user's match is unplayed, time cannot pass.
        if (!mine.isEmpty() && !assistant) return new Day(0, mine.getFirst().id(), false, List.of(), null);
        for (FixtureRow f : mine) {
            var friend = rival(c, f, c.clubId);
            if (friend != null && !agrees(friend, f)) return new Day(0, null, false, List.of(friend.managerName()), "MATCH");
        }
        boolean first = !c.today.isBefore(c.world);
        if (first) {
            catchUp(c);
            List<String> missing = missing(c);
            if (!missing.isEmpty()) return new Day(0, null, false, missing, c.world.isBefore(summer(c)) ? "CUP" : "SEASON");
        }
        int played = 0;
        if (first) played = playToday(c, assistant ? me : null);
        else if (!mine.isEmpty()) { play(c, c.today, mine); played = mine.size(); }
        LocalDate next = c.today.plusDays(1);
        List<Long> moving = first ? c.seats.stream().filter(s -> s.id() == me || s.away()).map(Career.Seat::id).toList() : List.of(me);
        if (first) c.world = next;
        for (long s : moving) c.reach(s, next);
        overnight(c, moving, first);
        boolean fresh = false;
        if (first && next.getMonthValue() == 7 && next.getDayOfMonth() == 1 && next.getYear() > c.seasonYear) {
            if (!seasons.finished(c)) throw ApiException.conflict("The season cannot end: an abandoned match still needs a new date or an official result");
            // Summer has no matches, so everybody meets again on its first day.
            for (Career.Seat s : c.seats) c.reach(s.id(), next);
            c.nobody(() -> {
                seasons.nextSeason(c);
                market.newSeason(c);
                academy.newSeason(c);
                managers.newSeason(c);
                media.newSeason(c);
            });
            db.update("update career_player set season_yellows = 0, condition = 1 where career_id = ?", c.id);
            fresh = true;
        }
        for (Career.Seat s : c.seats) db.update("update seat set today = ? where id = ?", s.today(), s.id());
        if (first) careers.saveAndFlush(c);
        Long stop = assistant ? null : due(c, c.today, c.seat(me).clubId()).stream().map(FixtureRow::id).findFirst().orElse(null);
        // On the user's matchday the others have played as well.
        if (stop != null && first) played += playToday(c, null);
        return new Day(played, stop, fresh, List.of(), null);
    }

    private static LocalDate summer(Career c) { return LocalDate.of(c.seasonYear + 1, 6, 1); }

    /** Unplayed matches of these clubs up to a day. */
    private List<FixtureRow> due(Career c, LocalDate until, Long... clubs) {
        return db.query("select f.* from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.match_date <= ? and f.status in ('SCHEDULED', 'POSTPONED') and (f.home_id = any(?) or f.away_id = any(?)) order by f.match_date, f.id", ResultService.FIXTURE, c.id, until, clubs, clubs);
    }

    /** The friend on the other side of a match, if one is there to manage it. */
    private static Career.Seat rival(Career c, FixtureRow f, long club) { return c.at(f.homeId() == club ? f.awayId() : f.homeId()).filter(s -> !s.away()).orElse(null); }

    /** Both simulate the season and have got this far, so the assistants may play it. */
    private static boolean agrees(Career.Seat friend, FixtureRow f) { return friend.ready() != null && !friend.today().isBefore(f.matchDate()); }

    /** Friends whose missing result holds up a cup draw, or in June the end of the season. League matches can be played late. */
    private List<String> missing(Career c) {
        Long[] others = c.seats.stream().filter(s -> s.id() != c.seat && !s.away()).map(Career.Seat::clubId).toArray(Long[]::new);
        if (others.length == 0) return List.of();
        return due(c, c.world, others).stream()
                .filter(f -> !c.world.isBefore(summer(c)) || !f.matchDate().isAfter(c.world.minusDays(5)) && (!f.stage().equals(SeasonService.LEAGUE) || lastBeforeDraw(f)))
                .flatMap(f -> java.util.stream.Stream.of(f.homeId(), f.awayId())).filter(k -> List.of(others).contains(k)).map(k -> c.at(k).orElseThrow().managerName()).distinct().toList();
    }

    /** The last matchday of a European league phase. */
    private boolean lastBeforeDraw(FixtureRow f) { return db.queryForObject("select k.type = 'EUROPE' and ? = (select max(round) from fixture where season_id = s.id and stage = 'LEAGUE') from competition_season s join competition k on k.id = s.competition_id where s.id = ?", Boolean.class, f.round(), f.seasonId()); }

    /** Someone who was behind and then handed over to the assistant joins the others. */
    private void catchUp(Career c) {
        for (long id : c.seats.stream().filter(Career.Seat::away).map(Career.Seat::id).toList()) while (c.seat(id).today().isBefore(c.world)) {
            Career.Seat s = c.seat(id);
            List<FixtureRow> waiting = due(c, s.today(), s.clubId()).stream().filter(f -> rival(c, f, s.clubId()) == null).toList();
            if (!waiting.isEmpty()) play(c, s.today(), waiting);
            c.reach(id, s.today().plusDays(1));
            overnight(c, List.of(id), false);
            db.update("update seat set today = ? where id = ?", c.seat(id).today(), id);
        }
    }

    private void play(Career c, LocalDate day, List<FixtureRow> matches) { c.on(day, () -> matchday.complete(c, matchday.play(matchday.prepare(c, matches, true)))); }

    /** Plays the world's matches, except those a human is there to manage. @param assisted the manager whose assistant takes them today, or null */
    private int playToday(Career c, Long assisted) {
        List<FixtureRow> due = db.query("select f.* from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.match_date <= ? and f.status in ('SCHEDULED', 'POSTPONED') order by f.id", ResultService.FIXTURE, c.id, c.world);
        List<FixtureRow> now = due.stream().filter(f -> {
            var there = c.seats.stream().filter(s -> !s.away() && (s.clubId() == f.homeId() || s.clubId() == f.awayId())).toList();
            // What a simulating friend agreed to only counts for matches against the one who is simulating now.
            return there.isEmpty() || there.stream().anyMatch(s -> Long.valueOf(s.id()).equals(assisted)) && there.stream().allMatch(s -> Long.valueOf(s.id()).equals(assisted) || agrees(s, f));
        }).toList();
        if (!now.isEmpty()) play(c, c.world, now);
        return now.size();
    }

    /**
     * The user's club trains and recovers in detail. Others recover by {@link director.world.training.Workload#rivalRecovery}; morale drifts back to normal.
     *
     * @param moving seats that reach a new day, @param world whether the rest of the world does too
     */
    private void overnight(Career c, List<Long> moving, boolean world) {
        // Clubs whose managers are still on an earlier day are left alone.
        Long[] still = c.seats.stream().filter(s -> !moving.contains(s.id())).map(Career.Seat::clubId).toArray(Long[]::new), mine = moving.stream().map(id -> c.seat(id).clubId()).toArray(Long[]::new);
        if (world) db.update("update career_player set condition = case when club_id = any(?) then condition else condition + (0.935 - condition) * (0.42 + (attributes->>'NATURAL_FITNESS')::numeric * 0.0025) end, morale = morale + (0.7 - morale) * 0.02 where career_id = ? and coalesce(club_id, -1) <> all(?) and (club_id <> all(?) and abs(condition - 0.935) > 0.001 or abs(morale - 0.7) > 0.005)", c.humans(), c.id, still, c.humans());
        else db.update("update career_player set morale = morale + (0.7 - morale) * 0.02 where career_id = ? and club_id = any(?) and abs(morale - 0.7) > 0.005", c.id, mine);
        c.each(moving, () -> training.dayEnded(c));
        if (world && c.world.getDayOfMonth() == 1) c.nobody(() -> training.monthEnded(c));
        c.each(moving, () -> { if (c.today.getDayOfWeek() == java.time.DayOfWeek.MONDAY) { people.week(c); recruitment.week(c); } });
        if (world) c.nobody(() -> market.day(c)); else c.each(moving, () -> market.ownDay(c));
        c.each(moving, () -> staff.day(c));
        if (world) c.nobody(() -> {
            academy.day(c);
            managers.day(c);
            media.day(c);
        });
        c.each(moving, () -> media.eve(c));
        if (world) db.update("update career_player set injury = null, injured_until = null where career_id = ? and coalesce(club_id, -1) <> all(?) and injured_until <= ?", c.id, still, c.world);
        else for (long id : moving) db.update("update career_player set injury = null, injured_until = null where career_id = ? and club_id = ? and injured_until <= ?", c.id, c.seat(id).clubId(), c.seat(id).today());
    }
}
