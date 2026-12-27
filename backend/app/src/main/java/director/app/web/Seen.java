package director.app.web;

import director.app.world.ResultService;
import director.app.world.Seats;

import jakarta.servlet.ServletException;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;

import java.io.IOException;
import java.time.LocalDate;

/** Shows a manager who is behind the world as it was on their own date, so that a friend who is ahead spoils nothing. */
@Component
class Seen {
    interface Work { void run() throws ServletException, IOException; }

    private record Viewer(long seat, long career, LocalDate day, LocalDate world, int season, String seen) {}

    private final JdbcTemplate db;
    private final ResultService results;
    private final PlatformTransactionManager transactions;

    Seen(JdbcTemplate db, ResultService results, PlatformTransactionManager transactions) { this.db = db; this.results = results; this.transactions = transactions; }

    /** Runs a request that only reads. Whoever is as far as the world simply sees the world. */
    void through(Long career, Work work) throws ServletException, IOException {
        Long seat = Seats.asking();
        Viewer v = career == null ? null : db.query("select e.id, c.id, e.today, c.today, c.season_year, e.seen from seat e join career c on c.id = e.career_id where c.id = ? and (e.id = ? or ?::bigint is null and e.host)", (rs, i) -> new Viewer(rs.getLong(1), rs.getLong(2), rs.getObject(3, LocalDate.class), rs.getObject(4, LocalDate.class), rs.getInt(5), rs.getString(6)), career, seat, seat).stream().findFirst().orElse(null);
        if (v == null || !v.day.isBefore(v.world)) { work.run(); return; }
        tables(v);
        inside(v, work);
    }

    private void inside(Viewer v, Work work) throws ServletException, IOException {
        TransactionStatus t = transactions.getTransaction(new DefaultTransactionDefinition());
        try {
            // Both settings end with the transaction, so the connection goes back to the pool as it was.
            db.query("select set_config('fd.day', ?, true), set_config('fd.seat', ?, true), set_config('search_path', 'seen, public', true)", rs -> {}, v.day.toString(), String.valueOf(v.seat));
            work.run();
        } catch (RuntimeException | ServletException | IOException e) { t.setRollbackOnly(); throw e; } finally {
            if (t.isRollbackOnly()) transactions.rollback(t); else transactions.commit(t);
        }
    }

    /** Works out the tables of that day, again only when the day or a result has changed. */
    private void tables(Viewer v) throws ServletException, IOException {
        String now = db.queryForObject("select ? || ':' || count(*) || ':' || coalesce(sum(r.revision), 0) || ':' || (select count(*) || '-' || count(*) filter (where a.status = 'ACTIVE') from points_adjustment a join competition_season x on x.id = a.season_id where x.career_id = ?) from match_result r join fixture f on f.id = r.fixture_id join competition_season s on s.id = f.season_id where s.career_id = ? and s.season_year = ? and f.match_date <= ?",
                String.class, v.day + "/" + v.season, v.career, v.career, v.season, v.day);
        if (now.equals(v.seen)) return;
        inside(v, () -> {
            // A page asks for several things at once; the first request does the work.
            db.query("select pg_advisory_xact_lock(?)", rs -> {}, v.seat);
            if (now.equals(db.queryForObject("select seen from seat where id = ?", String.class, v.seat))) return;
            db.update("delete from seen_standing where seat_id = ?", v.seat);
            results.standings(v.career, v.season, "insert into seen_standing (seat_id, ", v.seat);
            db.update("update seat set seen = ? where id = ?", now, v.seat);
        });
    }
}
