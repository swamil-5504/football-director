package director.app.world;

import director.app.ApiException;
import director.app.Json;
import director.app.model.*;
import director.app.model.Repositories.*;
import director.domain.*;
import director.world.squad.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Date;
import java.time.LocalDate;
import java.util.*;

/** Squads as managers see them, and the user's tactics. */
@Service
public class SquadService {
    private final JdbcTemplate db;
    private final Json json;
    private final Tactics tactics;

    public SquadService(JdbcTemplate db, Json json, Tactics tactics) { this.db = db; this.json = json; this.tactics = tactics; }

    /** Squads of many clubs in one query. A player is available if fit, registered and, for league and cup alike, not suspended. */
    public Map<Long, List<SquadPlayer>> squads(long careerId, Collection<Long> clubs, LocalDate day) {
        Map<Long, List<SquadPlayer>> out = new HashMap<>();
        for (long c : clubs) out.put(c, new ArrayList<>());
        db.query("select cp.*, p.name, p.positions from career_player cp join player p on p.id = cp.player_id where cp.career_id = ? and cp.club_id = any(?) order by cp.player_id", rs -> {
            Date until = rs.getDate("injured_until");
            boolean ok = (until == null || !until.toLocalDate().isAfter(day)) && rs.getInt("suspended_matches") == 0 && rs.getBoolean("registered");
            out.get(rs.getLong("club_id")).add(new SquadPlayer(rs.getLong("player_id"), rs.getString("name"), rs.getInt("shirt"), learned(positions(rs.getString("positions")), rs.getString("training")), json.read(rs.getString("attributes"), Attributes.class),
                    rs.getDouble("condition"), rs.getDouble("morale"), ok));
        }, careerId, clubs.toArray(new Long[0]));
        return out;
    }

    public List<SquadPlayer> squad(long careerId, long clubId, LocalDate day) { return squads(careerId, List.of(clubId), day).get(clubId); }

    /** Adds positions a player has mastered in training during this career. */
    private List<Position> learned(List<Position> natural, String training) {
        if (!training.contains("\"positions\"")) return natural;
        var work = json.read(training, TrainingService.State.class).positions();
        if (work == null || work.isEmpty()) return natural;
        List<Position> all = new ArrayList<>(natural);
        work.forEach((p, v) -> { if (v >= TrainingService.LEARNED && !all.contains(p)) all.add(p); });
        return all;
    }

    public static List<Position> positions(String s) { return Arrays.stream(s.split(",")).map(Position::valueOf).toList(); }

    public ManagerBrain.Philosophy philosophy(long careerId, long clubId) { return ManagerBrain.Philosophy.valueOf(db.queryForObject("select philosophy from club_state where career_id = ? and club_id = ?", String.class, careerId, clubId)); }

    // ------------------------------------------------------------------ user tactics

    public UserTactic active(long careerId) { return tactics.findByCareerIdAndActiveTrue(careerId).orElseThrow(() -> ApiException.notFound("Tactic")); }

    public Tactic read(UserTactic t) { return json.read(t.tactic, Tactic.class); }

    public record Lineup(Tactic tactic, List<SquadPlayer> starters, List<SquadPlayer> bench, List<String> notes, double familiarity) {}

    /** The user's team as it would take the field. Unavailable picks are replaced, and each change is explained. */
    public Lineup lineup(Career c, UserTactic ut) {
        Tactic t = read(ut);
        List<SquadPlayer> squad = squad(c.id, c.clubId, c.today);
        Map<Long, SquadPlayer> byId = new HashMap<>();
        for (SquadPlayer p : squad) byId.put(p.id(), p);
        var auto = SquadSelector.select(t, squad);
        if (ut.starters.length != 11) return new Lineup(t, auto.starters(), auto.bench(), List.of(), ut.familiarity.doubleValue());
        List<String> notes = new ArrayList<>();
        SquadPlayer[] xi = new SquadPlayer[11];
        Set<Long> used = new HashSet<>();
        for (int i = 0; i < 11; i++) {
            SquadPlayer p = ut.starters[i] == null ? null : byId.get(ut.starters[i]);
            if (p != null && p.available() && used.add(p.id())) xi[i] = p;
        }
        for (int i = 0; i < 11; i++) if (xi[i] == null) {
            Position pos = t.slots().get(i).position();
            Set<Long> starting = new HashSet<>(Arrays.asList(ut.starters));
            SquadPlayer in = squad.stream().filter(p -> p.available() && !used.contains(p.id())).max(Comparator.comparingDouble(p -> p.ratingIn(pos) - (starting.contains(p.id()) ? 100 : 0))).orElse(null);
            if (in == null) in = auto.starters().stream().filter(p -> !used.contains(p.id())).findFirst().orElseThrow(() -> ApiException.conflict("There are not enough players to field a team"));
            used.add(in.id());
            xi[i] = in;
            SquadPlayer out = ut.starters[i] == null ? null : byId.get(ut.starters[i]);
            notes.add(out == null ? in.name() + " fills an empty place" : in.name() + " replaces " + out.name() + ", who is unavailable");
        }
        List<SquadPlayer> bench = new ArrayList<>();
        for (Long id : ut.bench) { SquadPlayer p = id == null ? null : byId.get(id); if (p != null && p.available() && used.add(p.id()) && bench.size() < SquadSelector.BENCH) bench.add(p); }
        if (bench.isEmpty()) bench = SquadSelector.bench(squad, List.of(xi));
        return new Lineup(t, List.of(xi), bench, notes, ut.familiarity.doubleValue());
    }
}
