package director.app;

import java.sql.DriverManager;

/** A separate database on the same local PostgreSQL server, so tests never touch real careers. */
final class TestDb {
    private TestDb() {}

    /** Each checkout has its own databases, so two of them can run the tests at the same time. */
    private static String own(String name) {
        String dir = System.getProperty("user.dir").replace('\\', '/');
        return dir.endsWith("/football-director/backend/app") ? name : name + "_" + Integer.toHexString(dir.hashCode());
    }

    static String fresh(String base0) {
        String name = own(base0);
        String base = "jdbc:postgresql://localhost:5433/";
        try (var c = DriverManager.getConnection(base + "football", "football", "football"); var s = c.createStatement()) {
            s.execute("drop database if exists " + name + " with (force)");
            s.execute("create database " + name);
        } catch (java.sql.SQLException e) { throw new IllegalStateException("The tests need the local database: run 'docker compose up -d' first", e); }
        return base + name + "?reWriteBatchedInserts=true";
    }
}
