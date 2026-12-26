package director.app.world;

import director.app.*;
import director.app.model.Career;
import director.world.market.*;
import director.world.market.Registration.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.util.*;

/** Who may play. The league's rules decide; cups use the same list. */
@Service
public class RegistrationService {
    private final JdbcTemplate db;
    private final Json json;

    public RegistrationService(JdbcTemplate db, Json json) { this.db = db; this.json = json; }

    public record League(int tier, String country, Rules rules) {}

    Map<Long, League> leagues(Career c) {
        Map<String, Rules> parsed = new HashMap<>();
        Map<Long, League> m = new HashMap<>();
        db.query("select r.club_id, k.tier, k.country, x.rules::text rules from competition_registration r join competition_season s on s.id = r.season_id join competition k on k.id = s.competition_id left join competition_registration_rules x on x.code = k.code where s.career_id = ? and s.season_year = ? and k.type = 'LEAGUE'",
                rs -> { String t = rs.getString("rules"); m.put(rs.getLong(1), new League(rs.getInt(2), rs.getString(3), t == null ? Rules.NONE : parsed.computeIfAbsent(t, x -> json.read(x, Rules.class)))); }, c.id, c.seasonYear);
        return m;
    }

    private static final Set<String> BRITISH = Set.of("England", "Scotland", "Wales", "Northern Ireland");

    /** Training history is not in the data: someone of the country, or who joined the club as a teenager, counts as homegrown. */
    static boolean homegrown(String country, String nat, String nat2, LocalDate dob, LocalDate joined) {
        return national(country, nat, nat2) || country.equals("England") && (BRITISH.contains(nat) || nat2 != null && BRITISH.contains(nat2)) || joined != null && Period.between(dob, joined).getYears() < 19;
    }

    static boolean national(String country, String nat, String nat2) { return country.equals(nat) || country.equals(nat2); }

    Map<Long, List<Person>> people(Career c, Map<Long, League> leagues, Collection<Long> clubs) {
        Map<Long, List<Person>> m = new HashMap<>();
        LocalDate start = LocalDate.of(c.seasonYear, 7, 1);
        for (long k : clubs) m.put(k, new ArrayList<>());
        db.query("select x.player_id, p.name, p.dob, p.nationality, p.nationality2, x.club_id, x.ability, p.positions, case when p.club_id = x.club_id then p.joined end joined from career_player x join player p on p.id = x.player_id where x.career_id = ? and x.club_id = any(?) order by x.player_id", rs -> {
            String country = leagues.containsKey(rs.getLong("club_id")) ? leagues.get(rs.getLong("club_id")).country : "";
            LocalDate dob = rs.getObject("dob", LocalDate.class);
            String a = rs.getString("nationality"), b = rs.getString("nationality2");
            m.get(rs.getLong("club_id")).add(new Person(rs.getLong(1), rs.getString("name"), Period.between(dob, start).getYears(), homegrown(country, a, b, dob, rs.getObject("joined", LocalDate.class)), national(country, a, b), rs.getDouble("ability"), rs.getString("positions").startsWith("GK")));
        }, c.id, clubs.toArray(new Long[0]));
        return m;
    }

    /** Submits the strongest legal list. The user's own list is respected as long as it stays legal. */
    void submit(Career c, Collection<Long> clubs) {
        if (clubs.isEmpty()) return;
        var leagues = leagues(c);
        Set<Long> own = new HashSet<>(db.queryForList("select club_id from seat where career_id = ? and own_registration", Long.class, c.id));
        List<Object[]> rows = new ArrayList<>();
        for (var e : people(c, leagues, clubs).entrySet()) {
            if (!leagues.containsKey(e.getKey()) || own.contains(e.getKey())) continue;
            Set<Long> in = new HashSet<>();
            Registration.best(leagues.get(e.getKey()).rules, e.getValue()).forEach(p -> in.add(p.id()));
            for (Person p : e.getValue()) rows.add(new Object[]{in.contains(p.id()), c.id, p.id(), in.contains(p.id())});
        }
        db.batchUpdate("update career_player set registered = ? where career_id = ? and player_id = ? and registered <> ?", rows);
    }

    /** @param problems with the current list, @param windowDays until registration closes, -1 if closed */
    public record View(Rules rules, boolean own, int windowDays, List<Entry> players, List<String> problems) {}

    public record Entry(long id, String name, int age, boolean homegrown, boolean national, boolean needsPlace, boolean registered) {}

    public View view(Career c) {
        var leagues = leagues(c);
        Rules r = leagues.get(c.clubId).rules;
        Set<Long> in = new HashSet<>(db.queryForList("select player_id from career_player where career_id = ? and club_id = ? and registered", Long.class, c.id, c.clubId));
        var all = people(c, leagues, List.of(c.clubId)).get(c.clubId);
        return new View(r, db.queryForObject("select own_registration from seat where id = ?", Boolean.class, c.seat), r.daysLeft(c.today), all.stream().map(p -> new Entry(p.id(), p.name(), p.age(), p.homegrown(), p.national(), r.squad() > 0 && (r.exemptAge() == 0 || p.age() > r.exemptAge()), in.contains(p.id()))).toList(),
                Registration.problems(r, all.stream().filter(p -> in.contains(p.id())).toList()));
    }

    /** @param players the full list, or null to leave it to the staff again */
    @Transactional
    public View choose(Career c, List<Long> players) {
        var leagues = leagues(c);
        Rules r = leagues.get(c.clubId).rules;
        if (!r.open(c.today)) throw ApiException.conflict("The list can only change while the transfer window is open");
        if (players == null) {
            db.update("update seat set own_registration = false where id = ?", c.seat);
            submit(c, List.of(c.clubId));
            return view(c);
        }
        var all = people(c, leagues, List.of(c.clubId)).get(c.clubId);
        var list = all.stream().filter(p -> players.contains(p.id())).toList();
        if (list.size() != new HashSet<>(players).size()) throw ApiException.invalid("A chosen player is not at your club");
        // Shortages of the whole squad are not the list's fault, but leaving players out must not cause them.
        var whole = Registration.problems(r, all);
        var wrong = Registration.problems(r, list).stream().filter(x -> !whole.contains(x) || x.contains("limit") || x.contains("place")).toList();
        if (!wrong.isEmpty()) throw ApiException.invalid(String.join(". ", wrong));
        if (list.size() < 14) throw ApiException.invalid("Register at least 14 players");
        db.update("update career_player set registered = player_id = any(?) where career_id = ? and club_id = ?", players.toArray(new Long[0]), c.id, c.clubId);
        db.update("update seat set own_registration = true where id = ?", c.seat);
        return view(c);
    }
}
