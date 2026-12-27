package director.app.world;

import director.app.ApiException;
import director.app.model.Career;
import director.app.model.Career.Seat;
import director.app.model.Repositories.Careers;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;

/** Opens a career from the seat of whoever is asking. */
@Service
public class Seats {
    /** The seat a request comes from. Without one it is the host at the computer the game runs on. */
    private static final ThreadLocal<Long> ASKING = new ThreadLocal<>();

    /** The private key of the phone a request comes from; one phone can have a place in many careers. */
    private static final ThreadLocal<String> DEVICE = new ThreadLocal<>();

    private final Careers careers;
    private final JdbcTemplate db;

    public Seats(Careers careers, JdbcTemplate db) { this.careers = careers; this.db = db; }

    public static void asking(Long seat) { if (seat == null) ASKING.remove(); else ASKING.set(seat); }

    public static Long asking() { return ASKING.get(); }

    public static void device(String key) { if (key == null) DEVICE.remove(); else DEVICE.set(key); }

    public static String device() { return DEVICE.get(); }

    /** What is stored for a phone's seat. It differs in every career, so one key opens all of them and none tells which others belong to it. */
    static String seal(String device, long career) { return CareerService.hash(device + ":" + career); }

    /** The same as {@link #seal} within a query on seats named e; takes the key as its parameter. */
    public static final String SEALED = "e.key_hash = encode(sha256(convert_to(? || ':' || e.career_id, 'UTF8')), 'hex')";

    public Career get(long career) { return look(careers.findById(career).orElseThrow(() -> ApiException.notFound("Career"))); }

    /** Also holds the career until the transaction ends. */
    public Career lock(long career) { return look(careers.lock(career).orElseThrow(() -> ApiException.notFound("Career"))); }

    /** Reads the seats again and sits down. */
    public Career look(Career c) {
        refresh(c);
        Long me = ASKING.get();
        c.sit(c.seats.stream().filter(s -> me == null ? s.host() : s.id() == me).findFirst().orElseThrow(() -> ApiException.notFound("Your place in this career")));
        return c;
    }

    void refresh(Career c) {
        c.seats = db.query("select * from seat where career_id = ? order by id", (rs, i) -> new Seat(rs.getLong("id"), rs.getLong("club_id"), rs.getString("manager_name"), rs.getString("manager_nationality"), rs.getString("style"), rs.getBoolean("host"), rs.getString("ready"), rs.getBoolean("away"), rs.getObject("today", java.time.LocalDate.class)), c.id);
    }
}
