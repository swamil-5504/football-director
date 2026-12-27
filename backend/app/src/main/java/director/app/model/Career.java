package director.app.model;

import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.function.Supplier;

/**
 * One football world. It is always looked at from somewhere: from the seat of one of its human managers, whose club is then {@link #clubId},
 * or from nobody's, which is how everything that happens to the whole world is worked out.
 */
@Entity
public class Career {
    /** @param away the assistant decides for this manager, @param today how far this manager has got; never beyond {@link #world} */
    public record Seat(long id, long clubId, String managerName, String nationality, String style, boolean host, String ready, boolean away, LocalDate today) {}

    /** No club has this number, so nothing belongs to "me" while nobody is looking. */
    private static final Long NOBODY = -1L;

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY) public Long id;
    public String name, joinCode;
    /** How far the world has been played: the date of whoever is furthest ahead. */
    @Column(name = "today") public LocalDate world;
    /** The date where one is looking from: a manager's own, or the world's from nobody's seat. */
    @Transient public LocalDate today;
    /** Set while a manager who is behind plays a match, so that it happens on that day and not on the world's. */
    @Transient public LocalDate clock;
    public int seasonYear, places = 1;
    public Integer league;
    public long seed;
    public int saveVersion = 1;
    public Instant createdAt = Instant.now(), playedAt = Instant.now();

    @Transient public List<Seat> seats = List.of();
    @Transient public Long seat;
    /** The assistant takes every match today, so nobody is judged by results they had no hand in. */
    @Transient public boolean assisted;
    @Transient public Long clubId = NOBODY;
    @Transient public String managerName, managerNationality, style;

    /** Nobody is looking yet. */
    @PostLoad void loaded() { if (today == null) today = world; }

    public void sit(Seat s) {
        seat = s == null ? null : (Long) s.id;
        clubId = s == null ? NOBODY : (Long) s.clubId;
        today = s != null ? s.today : clock != null ? clock : world;
        managerName = s == null ? null : s.managerName;
        managerNationality = s == null ? null : s.nationality;
        style = s == null ? null : s.style;
    }

    /** The human in charge of a club, if there is one. */
    public Optional<Seat> at(Long club) { return seats.stream().filter(s -> club != null && s.clubId == club).findFirst(); }

    public boolean human(Long club) { return at(club).isPresent(); }

    public Long[] humans() { return seats.stream().map(Seat::clubId).toArray(Long[]::new); }

    public boolean shared() { return places > 1; }

    /** For work that must happen once although it is done from a manager's seat. */
    public boolean first() { return !seats.isEmpty() && Objects.equals(seats.getFirst().id, seat); }

    private Optional<Seat> now() { return seats.stream().filter(s -> Objects.equals(s.id, seat)).findFirst(); }

    /** Looks at the world from someone's seat, or nobody's with null, and then returns to where it was. */
    public <T> T from(Seat s, Supplier<T> work) {
        Seat before = now().orElse(null);
        sit(s);
        try { return work.get(); } finally { sit(before == null ? null : now(before.id)); }
    }

    private Seat now(long id) { return seats.stream().filter(s -> s.id == id).findFirst().orElse(null); }

    public void nobody(Runnable work) { from(null, () -> { work.run(); return null; }); }

    /** Once for every human manager. */
    public void each(Runnable work) { for (Seat s : seats) from(s, () -> { work.run(); return null; }); }

    /** Once for each of these seats. */
    public void each(List<Long> ids, Runnable work) { for (long id : ids) from(now(id), () -> { work.run(); return null; }); }

    public Seat seat(long id) { return now(id); }

    /** A manager reaches another day. */
    public void reach(long id, LocalDate day) {
        seats = seats.stream().map(s -> s.id == id ? new Seat(s.id, s.clubId, s.managerName, s.nationality, s.style, s.host, s.ready, s.away, day) : s).toList();
        if (Objects.equals(seat, id)) today = day;
    }

    /** Does something that belongs to an earlier day than the one the world has reached. */
    public void on(LocalDate day, Runnable work) {
        LocalDate before = clock;
        clock = day;
        try { nobody(work); } finally { clock = before; }
    }

    /** From the seat of the human in charge of the club; does nothing if there is none. */
    public void as(Long club, Runnable work) { at(club).ifPresent(s -> from(s, () -> { work.run(); return null; })); }
}
