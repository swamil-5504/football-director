package director.app.world;

import director.app.ApiException;
import director.app.Json;
import director.app.model.*;
import director.app.model.Repositories.*;
import director.domain.*;
import director.world.squad.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/** Creates, lists and deletes careers. Every change in a career is stored as it happens, so there is no unsaved state. */
@Service
public class CareerService {
    private final JdbcTemplate db;
    private final Careers careers;
    private final Clubs clubs;
    private final SeasonService seasons;
    private final SquadService squads;
    private final Tactics tactics;
    private final NewsService news;
    private final TrainingService training;
    private final PeopleService people;
    private final MarketService market;
    private final ManagerService managers;
    private final MediaService media;
    private final Appointments appointments;
    private final Json json;
    private final Seats seats;
    private final AcademyService academy;
    private final StaffService staff;

    public CareerService(JdbcTemplate db, Careers careers, Clubs clubs, SeasonService seasons, SquadService squads, Tactics tactics, NewsService news, TrainingService training, PeopleService people, MarketService market, ManagerService managers, MediaService media, Appointments appointments, Json json, Seats seats, AcademyService academy, StaffService staff) {
        this.db = db; this.careers = careers; this.clubs = clubs; this.seasons = seasons; this.squads = squads; this.tactics = tactics; this.news = news; this.training = training; this.people = people; this.market = market; this.managers = managers; this.media = media; this.appointments = appointments; this.json = json; this.seats = seats; this.academy = academy; this.staff = staff;
    }

    public Career get(long id) { return seats.get(id); }

    @Transactional
    public Career create(String name, String manager, String nationality, String style, long clubId, Long seed) { return create(name, manager, nationality, style, clubId, seed, 1, null); }

    /** @param places how many people will manage a club in this world, @param league where friends get their clubs; null means anywhere */
    @Transactional
    public Career create(String name, String manager, String nationality, String style, long clubId, Long seed, int places, Integer league) {
        if (places < 1 || places > 4) throw ApiException.invalid("A career has room for one to four managers");
        Club club = clubs.findById(clubId).orElseThrow(() -> ApiException.notFound("Club"));
        if (db.queryForObject("select parent_club_id from club where id = ?", Long.class, clubId) != null) throw ApiException.invalid(club.name + " is a reserve side. Choose a first team");
        ManagerBrain.Philosophy ph = ManagerBrain.Philosophy.valueOf(style);
        Career c = new Career();
        c.name = name == null || name.isBlank() ? club.name : name.trim();
        c.places = places;
        c.league = league;
        c.joinCode = places > 1 ? code() : null;
        c.seasonYear = db.queryForObject("select extract(year from min(match_date)) from initial_fixture", Integer.class);
        c.today = db.queryForObject("select min(match_date) from initial_fixture", LocalDate.class).minusDays(10);
        c.seed = seed == null ? System.nanoTime() & 0xFFFFFFFFL : seed;
        careers.saveAndFlush(c);
        String device = Seats.device();
        long seat = db.queryForObject("insert into seat (career_id, club_id, manager_name, manager_nationality, style, host, key_hash) values (?,?,?,?,?,true,?) returning id", Long.class, c.id, clubId, manager.trim(), nationality.trim(), ph.name(), device == null ? null : Seats.seal(device, c.id));
        seats.refresh(c);
        c.sit(c.seats.getFirst());
        // Wages and values are estimates from ability, age and potential.
        db.update("""
                insert into career_player (career_id, player_id, club_id, shirt, attributes, ability, potential, contract_until, wage, value)
                select ?, p.id, p.club_id, p.shirt, p.attributes, p.ability, p.potential, make_date(? + 1 + (p.id % 4)::int, 6, 30),
                       (round((1200 * exp((p.ability - 55) * 0.142))::numeric / 100) * 100)::int,
                       (round((250000 * exp((p.ability * 0.7 + p.potential * 0.3 - 55) * 0.20) * case when p.dob < make_date(? - 31, 7, 1) then 0.35 when p.dob < make_date(? - 28, 7, 1) then 0.75 else 1 end)::numeric / 50000) * 50000)::bigint
                from player p where p.only_career is null""", c.id, c.seasonYear, c.seasonYear, c.seasonYear);
        db.query("select c.id, percent_rank() over (partition by e.competition_id order by c.reputation) pr from club c join initial_entry e on e.club_id = c.id join competition k on k.id = e.competition_id and k.type = 'LEAGUE'", rs -> {
            db.update("insert into club_state values (?, ?, ?)", c.id, rs.getLong(1), ManagerBrain.philosophy(rs.getLong(1) * 7 + c.seed % 1000, rs.getDouble(2)).name());
        });
        seasons.startFirst(c);
        market.begin(c);
        managers.begin(c);
        media.begin(c);
        staff.welcome(c);
        Tactic t = appointments.install(c, .75);
        news.add(c, "CLUB", c.managerName + " takes charge of " + club.name, "Your assistant has suggested a " + t.formation() + " based on the squad and your preferred style. Review it before the first match.", null);
        return c;
    }

    // ------------------------------------------------------------------ friends

    private static final java.security.SecureRandom SECRET = new java.security.SecureRandom();

    /** Without letters and digits that look alike. */
    private static String code() {
        var b = new StringBuilder();
        for (int i = 0; i < 8; i++) b.append("ABCDEFGHJKLMNPQRSTUVWXYZ23456789".charAt(SECRET.nextInt(32)));
        return b.toString();
    }

    public static String hash(String key) {
        try { return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(key.getBytes(java.nio.charset.StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    /** @param key proves who the manager is from now on; it is shown to that manager's browser only once */
    public record Joined(long careerId, long clubId, String club, String key) {}

    /** Clubs nobody manages yet, within the league the friends agreed on. */
    private List<Long> free(Career c) {
        return db.queryForList("select r.club_id from competition_registration r join competition_season s on s.id = r.season_id join competition k on k.id = s.competition_id where s.career_id = ? and s.season_year = ? and k.type = 'LEAGUE' and (?::int is null or k.id = ?) and r.club_id not in (select club_id from seat where career_id = s.career_id) order by r.club_id", Long.class, c.id, c.seasonYear, c.league, c.league);
    }

    private long invited(String code) {
        return db.queryForList("select id from career where join_code = ?", Long.class, code == null ? "" : code.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT)).stream().findFirst().orElseThrow(() -> ApiException.notFound("A career with this code"));
    }

    /** @param takenBy the friend who manages the club already, or null */
    public record Choice(long id, String name, String code, String country, String primaryColor, String secondaryColor, String stadium, Integer capacity, Integer founded, String league, int tier, int players, int leagueRank, String takenBy) {}

    public record Invitation(String host, int places, int joined, List<Choice> clubs) {}

    /** What somebody with the code sees before joining: every club they may take, in the leagues of this season. */
    public Invitation invitation(String code) {
        Career c = careers.findById(invited(code)).orElseThrow();
        seats.refresh(c);
        if (c.seats.size() >= c.places) throw ApiException.conflict("Every place in this career is taken");
        return new Invitation(c.seats.stream().filter(s -> s.host()).findFirst().orElseThrow().managerName(), c.places, c.seats.size(), db.query("""
                select b.*, k.name league, k.tier, e.manager_name taken_by, (select count(*) from career_player p where p.career_id = s.career_id and p.club_id = b.id) players, rank() over (partition by k.id order by b.reputation desc) league_rank
                from competition_registration r join competition_season s on s.id = r.season_id join competition k on k.id = s.competition_id join club b on b.id = r.club_id left join seat e on e.career_id = s.career_id and e.club_id = b.id
                where s.career_id = ? and s.season_year = ? and k.type = 'LEAGUE' and (?::int is null or k.id = ?) order by k.country, k.tier, b.name""", (rs, i) -> new Choice(rs.getLong("id"), rs.getString("name"), rs.getString("code"), rs.getString("country"), rs.getString("primary_color"), rs.getString("secondary_color"),
                rs.getString("stadium"), rs.getObject("capacity", Integer.class), rs.getObject("founded", Integer.class), rs.getString("league"), rs.getInt("tier"), rs.getInt("players"), rs.getInt("league_rank"), rs.getString("taken_by")), c.id, c.seasonYear, c.league, c.league));
    }

    /** A friend takes over the club they chose; without a choice one is drawn. This works before the first match and during a season. */
    @Transactional
    public Joined join(String code, String manager, String nationality, String style, Long wanted) {
        long id = invited(code);
        Career c = careers.lock(id).orElseThrow();
        seats.refresh(c);
        if (c.seats.size() >= c.places) throw ApiException.conflict("Every place in this career is taken");
        if (c.seats.stream().anyMatch(s -> s.managerName().equalsIgnoreCase(manager.trim()))) throw ApiException.conflict("Someone in this career already has that name");
        if (db.queryForObject("select count(*) from live_match where career_id = ?", Integer.class, id) > 0) throw ApiException.conflict("A match is being played. Join when it has finished");
        List<Long> free = free(c);
        if (wanted != null && !free.contains(wanted)) throw ApiException.conflict("Someone else manages that club, or it is not in this career's leagues. Choose another one");
        long club = wanted != null ? wanted : free.get(SECRET.nextInt(free.size()));
        String device = Seats.device();
        if (device != null && db.queryForObject("select count(*) from seat where key_hash = ?", Integer.class, Seats.seal(device, id)) > 0) throw ApiException.conflict("You manage a club in this career already. Open it from the start screen");
        byte[] secret = new byte[24];
        SECRET.nextBytes(secret);
        String key = HexFormat.of().formatHex(secret);
        long seat = db.queryForObject("insert into seat (career_id, club_id, manager_name, manager_nationality, style, key_hash) values (?,?,?,?,?,?) returning id", Long.class, id, club, manager.trim(), nationality.trim(), ManagerBrain.Philosophy.valueOf(style).name(), device == null ? hash(key) : Seats.seal(device, id));
        seats.refresh(c);
        boolean early = db.queryForObject("select count(*) from match_result r join fixture f on f.id = r.fixture_id join competition_season s on s.id = f.season_id where s.career_id = ?", Integer.class, id) == 0;
        String name = clubs.findById(club).orElseThrow().name;
        c.from(c.at(club).orElseThrow(), () -> {
            managers.makeRoom(c, club);
            Tactic t = appointments.install(c, early ? .75 : .5);
            staff.welcome(c);
            academy.widen(c);
            news.add(c, "CLUB", c.managerName + " takes charge of " + name, "Your assistant has suggested a " + t.formation() + ". Review it before the first match.", null);
            return null;
        });
        c.nobody(() -> news.add(c, "MANAGER", name + " appoint " + manager.trim(), "A new rival in the dugout.", null, "club:" + club));
        return new Joined(id, club, name, key);
    }

    /** @param waiting people who still have to press Continue, or a match of theirs that is not finished */
    public record Friend(long clubId, String club, String code, String manager, boolean host, boolean you, boolean ready, String wants, boolean away, boolean matchToday) {}

    @org.springframework.beans.factory.annotation.Value("#{'${server.address:127.0.0.1}' != '127.0.0.1'}") private boolean open;
    @org.springframework.beans.factory.annotation.Value("${server.port:8080}") private int port;

    /** @param addresses where friends on the same network find the game; empty while it is only open to this computer */
    public record Table(int places, String code, Integer league, LocalDate today, List<Friend> friends, List<String> addresses) {}

    private List<String> addresses() {
        if (!open) return List.of();
        try {
            return java.net.NetworkInterface.networkInterfaces().filter(n -> { try { return n.isUp() && !n.isLoopback() && !n.isVirtual(); } catch (java.net.SocketException e) { return false; } })
                    .flatMap(java.net.NetworkInterface::inetAddresses).filter(a -> a instanceof java.net.Inet4Address && a.isSiteLocalAddress()).map(a -> "http://" + a.getHostAddress() + ":" + port).sorted().toList();
        } catch (java.net.SocketException e) { return List.of(); }
    }

    public Table table(Career c) {
        return new Table(c.places, c.joinCode, c.league, c.today, c.seats.stream().map(s -> {
            Club k = clubs.findById(s.clubId()).orElseThrow();
            boolean match = db.queryForObject("select count(*) from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.match_date <= ? and f.status in ('SCHEDULED', 'POSTPONED') and (f.home_id = ? or f.away_id = ?)", Integer.class, c.id, c.today, k.id, k.id) > 0;
            return new Friend(k.id, k.name, k.code, s.managerName(), s.host(), Objects.equals(s.id(), c.seat), s.ready() != null, s.ready(), s.away(), match);
        }).toList(), addresses());
    }

    /** The host makes room for more friends at any time, also in a career begun alone, or gives up places nobody has taken. */
    @Transactional
    public Table places(long career, int places) {
        Career c = seats.lock(career);
        if (c.seats.stream().noneMatch(s -> s.host() && Objects.equals(s.id(), c.seat))) throw ApiException.conflict("Only the host can invite friends");
        if (places < 1 || places > 4) throw ApiException.invalid("A career has room for one to four managers");
        if (places < c.seats.size()) throw ApiException.conflict("Somebody has already taken that place");
        if (c.joinCode == null) c.joinCode = code();
        c.places = places;
        careers.saveAndFlush(c);
        // What was agreed before does not bind the others.
        db.update("update seat set ready = null where career_id = ?", career);
        return table(seats.get(career));
    }

    /** Everyone may hand their own team to the assistant for a while; the host may do it for someone who is not there. */
    @Transactional
    public Table away(Career c, long club, boolean away) {
        var s = c.at(club).orElseThrow(() -> ApiException.notFound("Manager"));
        if (!Objects.equals(s.id(), c.seat) && c.seats.stream().noneMatch(x -> x.host() && Objects.equals(x.id(), c.seat))) throw ApiException.conflict("Only the host can do this for someone else");
        if (away && c.seats.stream().allMatch(x -> x.away() || x.id() == s.id())) throw ApiException.conflict("Somebody has to stay");
        db.update("update seat set away = ?, ready = null where id = ?", away, s.id());
        return table(seats.get(c.id));
    }

    @Transactional
    public void delete(long id) { get(id); db.update("delete from career where id = ?", id); }

    @Transactional
    public void touch(long id) { db.update("update career set played_at = ? where id = ?", java.sql.Timestamp.from(Instant.now()), id); }
}
