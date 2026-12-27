package director.app.world;

import director.app.model.Career;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.*;

/** Club money. Every change of a balance has a ledger entry. Amounts are the game's own estimates. */
@Service
public class FinanceService {
    private final JdbcTemplate db;

    public FinanceService(JdbcTemplate db) { this.db = db; }

    void begin(Career c) {
        // Central income roughly covers wages; tickets and good management make the difference.
        db.update("""
                insert into club_finance (career_id, club_id, balance, transfer_budget, wage_budget, income, settled)
                select ?, q.club_id, 0, round(q.value * (0.05 + 0.05 * q.pr) / 100000) * 100000, round(q.wages * 1.12), round(q.wages * 1.12), ?
                from (select x.club_id, sum(x.wage) wages, sum(x.value) as value, percent_rank() over (order by k.reputation) pr from career_player x join club k on k.id = x.club_id where x.career_id = ? group by x.club_id, k.reputation) q""", c.id, c.today, c.id);
        db.update("insert into ledger (career_id, club_id, day, kind, amount, note) select career_id, club_id, ?, 'OPENING', transfer_budget + wage_budget * 22, 'Money at the start' from club_finance where career_id = ?", c.today, c.id);
        db.update("update club_finance f set balance = (select sum(amount) from ledger l where l.career_id = f.career_id and l.club_id = f.club_id) where career_id = ?", c.id);
    }

    void pay(Career c, long club, String kind, long amount, Long player, String note) {
        if (amount == 0) return;
        db.update("insert into ledger (career_id, club_id, day, kind, amount, player_id, note) values (?,?,?,?,?,?,?)", c.id, club, c.today, kind, amount, player, note);
        db.update("update club_finance set balance = balance + ? where career_id = ? and club_id = ?", amount, c.id, club);
    }

    void budget(Career c, long club, long change) { db.update("update club_finance set transfer_budget = greatest(0, transfer_budget + ?) where career_id = ? and club_id = ?", change, c.id, club); }

    /** Regular money since the last settlement. The clubs' matches decide tickets and bonuses. */
    void settle(Career c) {
        LocalDate from = db.queryForObject("select min(settled) from club_finance where career_id = ?", LocalDate.class, c.id);
        double weeks = (c.today.toEpochDay() - from.toEpochDay()) / 7.0;
        if (weeks <= 0) return;
        long last = db.queryForObject("select coalesce(max(id), 0) from ledger", Long.class);
        String put = "insert into ledger (career_id, club_id, day, kind, amount) ";
        db.update(put + "select career_id, club_id, ?, 'CENTRAL', round(income * ?) from club_finance where career_id = ?", c.today, weeks, c.id);
        db.update(put + "select career_id, club_id, ?, 'RUNNING_COSTS', -round(income * case when club_id = any(?) then 0.10 else 0.14 end * ?) from club_finance where career_id = ?", c.today, c.humans(), weeks, c.id);
        db.update(put + "select career_id, club_id, ?, 'WAGES', -round(sum(wage) * ?) from prospect where career_id = ? and contract_until is not null group by career_id, club_id", c.today, weeks, c.id);
        // Elsewhere the staff are part of the running costs.
        db.update(put + "select career_id, club_id, ?, 'STAFF', -round(sum(wage) * ?) from staff where career_id = ? and club_id = any(?) group by career_id, club_id", c.today, weeks, c.id, c.humans());
        // On loan, the two clubs share the wage as agreed.
        db.update(put + """
                select ?, club, ?, 'WAGES', -round(sum(w) * ?) from (
                    select x.club_id club, x.wage * coalesce((l.terms->>'wageShare')::numeric, 1) w from career_player x left join loan l on l.career_id = x.career_id and l.player_id = x.player_id and l.ended is null where x.career_id = ? and x.club_id is not null
                    union all select l.parent, x.wage * (1 - (l.terms->>'wageShare')::numeric) from career_player x join loan l on l.career_id = x.career_id and l.player_id = x.player_id and l.ended is null where x.career_id = ?) q group by club""", c.id, c.today, weeks, c.id, c.id);
        matches(c, put, "f.match_date >= ? and f.match_date < ?", from, c.today);
        db.update("delete from ledger where id > ? and amount = 0", last);
        db.update("update club_finance f set balance = balance + coalesce((select sum(amount) from ledger l where l.id > ? and l.career_id = f.career_id and l.club_id = f.club_id), 0), settled = ? where career_id = ?", last, c.today, c.id);
    }

    /** Tickets and bonuses of the chosen matches. */
    private void matches(Career c, String put, String which, Object... choice) {
        Object[] args = java.util.stream.Stream.concat(java.util.stream.Stream.of(c.id, c.today, c.id), java.util.Arrays.stream(choice)).toArray();
        db.update((put + """
                select ?, f.home_id, ?, 'TICKETS', round(sum((d.occasion->>'attendance')::numeric * (6 + 0.7 * greatest(0, k.reputation - 60)) * d.ticket)) from fixture f join match_detail d on d.fixture_id = f.id join competition_season s on s.id = f.season_id join club k on k.id = f.home_id
                where s.career_id = ? and WHICH and not f.neutral and d.occasion is not null group by f.home_id""").replace("WHICH", which), args);
        db.update((put + """
                select ?, m.club_id, ?, 'BONUSES', -sum((x.terms->>'appearance')::int + m.goals * (x.terms->>'goal')::int + m.assists * (x.terms->>'assist')::int + case when m.minutes >= 60 and case when f.home_id = m.club_id then r.away_goals else r.home_goals end = 0 then (x.terms->>'cleanSheet')::int else 0 end)
                from player_match m join competition_season s on s.id = m.season_id join fixture f on f.id = m.fixture_id join match_result r on r.fixture_id = f.id join career_player x on x.career_id = s.career_id and x.player_id = m.player_id
                where s.career_id = ? and WHICH and x.terms ? 'appearance' group by m.club_id""").replace("x.terms ? 'app", "x.terms ?? 'app").replace("WHICH", which), args);
    }

    /** A match played after its month was settled is paid at once. */
    public void late(Career c, Long[] fixtures) {
        long last = db.queryForObject("select coalesce(max(id), 0) from ledger", Long.class);
        matches(c, "insert into ledger (career_id, club_id, day, kind, amount) ", "f.id = any(?) and f.match_date < (select min(settled) from club_finance where career_id = s.career_id)", (Object) fixtures);
        db.update("update club_finance f set balance = balance + q.sum from (select club_id, sum(amount) sum from ledger where id > ? and career_id = ? group by club_id) q where f.career_id = ? and f.club_id = q.club_id", last, c.id, c.id);
    }

    record Due(long id, long payer, long receiver, long player, long amount, boolean addOn) {}

    void payments(Career c) {
        for (Due d : db.query("""
                select p.*, p.matches is not null add_on from payment_due p where p.career_id = ? and (p.due <= ? or p.matches is not null and
                    (select count(*) from player_match m join fixture f on f.id = m.fixture_id join competition_season s on s.id = m.season_id where s.career_id = p.career_id and m.player_id = p.player_id and m.club_id = p.payer and f.match_date >= p.since) >= p.matches)""",
                (rs, i) -> new Due(rs.getLong("id"), rs.getLong("payer"), rs.getLong("receiver"), rs.getLong("player_id"), rs.getLong("amount"), rs.getBoolean("add_on")), c.id, c.today)) {
            pay(c, d.payer, d.addOn ? "ADD_ON" : "INSTALMENT", -d.amount, d.player, "");
            pay(c, d.receiver, d.addOn ? "ADD_ON" : "INSTALMENT", d.amount, d.player, "");
            db.update("delete from payment_due where id = ?", d.id);
        }
    }

    /** New budgets come from the money that is left after keeping five months of wages. */
    void newSeason(Career c) {
        db.update("""
                update club_finance f set wage_budget = greatest(round(f.income * 1.04), round(q.wages * 1.03)), transfer_budget = greatest(0, round((f.balance - q.wages * 22 - coalesce((select sum(amount) from payment_due d where d.career_id = f.career_id and d.payer = f.club_id and d.due < ?), 0)) * 0.75))
                from (select coalesce(parent_id, club_id) club, sum(wage) wages from career_player where career_id = ? and club_id is not null group by 1) q where f.career_id = ? and f.club_id = q.club""", c.today.plusYears(1), c.id, c.id);
    }
}
