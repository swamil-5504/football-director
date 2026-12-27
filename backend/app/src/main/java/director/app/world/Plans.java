package director.app.world;

import org.springframework.jdbc.core.JdbcTemplate;

/** Help for the database where it cannot know better. */
final class Plans {
    private Plans() {}

    /**
     * Joins by hash tables. In a career's first days the database has not counted its rows yet, takes them for a handful,
     * and compares every row of one table with every row of the other: a second or more instead of a hundredth.
     */
    static void hashed(JdbcTemplate db, Runnable query) {
        db.execute("set local enable_nestloop = off");
        query.run();
        db.execute("set local enable_nestloop = on");
    }
}
