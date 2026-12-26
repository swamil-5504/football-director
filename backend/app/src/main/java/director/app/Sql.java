package director.app;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.sql.Time;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.*;

/** Read queries for screens: rows as maps with camelCase keys, JSON columns parsed. */
@Component
public class Sql {
    private final JdbcTemplate db;
    private final Json json;

    public Sql(JdbcTemplate db, Json json) { this.db = db; this.json = json; }

    public List<Map<String, Object>> rows(String sql, Object... args) {
        return db.query(sql, (rs, n) -> {
            var md = rs.getMetaData();
            Map<String, Object> m = new LinkedHashMap<>();
            for (int i = 1; i <= md.getColumnCount(); i++) {
                Object v = rs.getObject(i);
                if (v != null && md.getColumnType(i) == Types.OTHER && md.getColumnTypeName(i).equals("jsonb")) v = json.read(rs.getString(i), Object.class);
                else if (v instanceof Date d) v = d.toLocalDate().toString();
                else if (v instanceof Time t) v = t.toLocalTime().toString();
                else if (v instanceof Timestamp t) v = t.toInstant().toString();
                m.put(camel(md.getColumnLabel(i)), v);
            }
            return m;
        }, args);
    }

    public Map<String, Object> one(String what, String sql, Object... args) { return rows(sql, args).stream().findFirst().orElseThrow(() -> ApiException.notFound(what)); }

    private static String camel(String s) {
        StringBuilder b = new StringBuilder();
        for (String p : s.split("_")) b.append(b.isEmpty() ? p : Character.toUpperCase(p.charAt(0)) + p.substring(1));
        return b.toString();
    }
}
