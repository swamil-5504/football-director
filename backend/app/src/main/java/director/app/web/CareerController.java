package director.app.web;

import director.world.scout.Estimate;
import director.app.ApiException;
import director.app.Sql;
import director.app.match.LiveMatchService;
import director.app.match.OppositionService;
import director.app.model.Career;
import director.app.world.*;
import director.domain.*;
import director.world.squad.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api")
public class CareerController {
    private final Sql sql;
    private final CareerService careers;
    private final WorldService world;
    private final SeasonService seasons;
    private final LiveMatchService live;
    private final OppositionService opposition;

    private final StaffService staff;

    public CareerController(Sql sql, CareerService careers, WorldService world, SeasonService seasons, LiveMatchService live, OppositionService opposition, StaffService staff) {
        this.sql = sql; this.careers = careers; this.world = world; this.seasons = seasons; this.live = live; this.opposition = opposition; this.staff = staff;
    }

    /** Vocabulary the interface needs: roles, duties, formations and attribute groups come from the engine, not the frontend. */
    @GetMapping("/meta")
    public Map<String, Object> meta() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("roles", Arrays.stream(Role.values()).map(r -> Map.of("id", r.name(), "label", r.label, "code", r.code, "line", r.line.name())).toList());
        m.put("duties", Duty.values());
        Map<String, String> lines = new LinkedHashMap<>();
        for (Position p : Position.values()) lines.put(p.name(), (switch (p) { case GK -> Role.Line.GK; case CB -> Role.Line.CENTRE_DEF; case LB, RB, LWB, RWB -> Role.Line.WIDE_DEF; case DM, CM -> Role.Line.MIDFIELD; case AM -> Role.Line.ATTACK_MID; case LM, RM, LW, RW -> Role.Line.WIDE_ATT; case ST -> Role.Line.STRIKER; }).name());
        m.put("positionLines", lines);
        m.put("instructions", Arrays.stream(PlayerInstruction.values()).map(i -> Map.of("id", i.name(), "label", i.label)).toList());
        m.put("formations", Formations.names().stream().map(f -> Map.of("name", f, "slots", Formations.slots(f))).toList());
        m.put("styles", Arrays.stream(ManagerBrain.Philosophy.values()).map(p -> Map.of("id", p.name(), "label", p.label, "instructions", ManagerBrain.instructions(p))).toList());
        m.put("attributes", Arrays.stream(Attr.values()).map(a -> Map.of("id", a.name(), "group", a.group.name())).toList());
        m.put("sources", sql.rows("select name, url, licence, files, fetched from data_source order by id"));
        return m;
    }

    @GetMapping("/clubs")
    public List<Map<String, Object>> clubs() {
        return sql.rows("""
                select c.id, c.name, c.code, c.country, c.stadium, c.capacity, c.founded, c.primary_color, c.secondary_color, c.reputation, k.id league_id, k.name league, k.tier,
                    count(p.id) players, count(p.id) filter (where p.source = 'GENERATED') generated,
                    rank() over (partition by k.id order by c.reputation desc) as league_rank
                from club c join initial_entry e on e.club_id = c.id join competition k on k.id = e.competition_id and k.type = 'LEAGUE' join player p on p.club_id = c.id
                where c.parent_club_id is null
                group by c.id, k.id order by k.country, k.tier, c.name""");
    }

    public record NewCareer(@Size(max = 60) String name, @NotBlank @Size(max = 60) String manager, @NotBlank @Size(max = 60) String nationality, @NotBlank String style, @NotNull Long clubId, Long seed, Integer places, Integer league) {}

    private static final String SAVES = "select k.id, k.name, k.places, e.manager_name, k.today, k.season_year, k.played_at, e.host, c.name club, c.code, c.primary_color, c.secondary_color from career k join seat e on e.career_id = k.id and ";

    /** A career takes up a lot of room on the computer that runs the game, so one phone cannot fill it. */
    static final int PER_PHONE = 5;

    @GetMapping("/careers")
    public List<Map<String, Object>> list() {
        if (Seats.device() != null) return sql.rows(SAVES + "(e.id = ? or " + Seats.SEALED + ") join club c on c.id = e.club_id order by k.played_at desc", Seats.asking(), Seats.device());
        return sql.rows(SAVES + "(e.id = ? or ?::bigint is null and e.host) join club c on c.id = e.club_id order by k.played_at desc", Seats.asking(), Seats.asking());
    }

    @PostMapping("/careers")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@Valid @RequestBody NewCareer n) {
        if (Seats.device() != null && sql.rows("select e.id from seat e where e.host and " + Seats.SEALED, Seats.device()).size() >= PER_PHONE) throw ApiException.conflict("This phone has " + PER_PHONE + " careers already. Delete one first");
        return get(careers.create(n.name, n.manager, n.nationality, n.style, n.clubId, n.seed, n.places == null ? 1 : n.places, n.league).id);
    }

    @GetMapping("/careers/{id}")
    public Map<String, Object> get(@PathVariable long id) {
        Map<String, Object> m = sql.one("Career", "select k.id, k.name, k.places, e.manager_name, e.manager_nationality, e.style, e.dismissed, e.dismissal, k.today, k.season_year, e.club_id, c.name club, c.code, c.primary_color, c.secondary_color, c.stadium from career k join seat e on e.career_id = k.id join club c on c.id = e.club_id where k.id = ? and e.id = ?", id, careers.get(id).seat);
        m.put("seasonLabel", SeasonService.label((Integer) m.get("seasonYear")));
        m.put("liveFixture", live.find(id).map(l -> l.match().fixture().id()).orElse(null));
        m.put("seasonOver", world.over(careers.get(id)));
        // The match that blocks the calendar, if any.
        m.put("dueFixture", sql.rows(FIXTURES + " where s.career_id = ? and f.match_date <= ? and f.status in ('SCHEDULED', 'POSTPONED') and (f.home_id = ? or f.away_id = ?) order by f.match_date limit 1", id, careers.get(id).today, m.get("clubId"), m.get("clubId")).stream().findFirst().orElse(null));
        return m;
    }

    @PostMapping("/careers/{id}/open")
    public Map<String, Object> open(@PathVariable long id) { careers.get(id); careers.touch(id); return get(id); }

    @DeleteMapping("/careers/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) { careers.delete(id); live.forget(id); }

    public record Advance(@NotNull WorldService.Step step) {}

    @PostMapping("/careers/{id}/advance")
    public WorldService.Advanced advance(@PathVariable long id, @Valid @RequestBody Advance a) {
        if (live.find(id).isPresent()) throw ApiException.conflict("Finish the match in progress first");
        return world.advance(id, a.step, 12_000);
    }

    /** How the season went for the user's club, and who won what. Tables and scorers come from the competition's own addresses. */
    @GetMapping("/careers/{id}/season-review")
    public Map<String, Object> review(@PathVariable long id) {
        var c = careers.get(id);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("label", SeasonService.label(c.seasonYear));
        m.put("nextLabel", SeasonService.label(c.seasonYear + 1));
        m.put("over", world.over(c));
        m.put("league", sql.rows("""
                select t.season_id, k.id competition_id, k.name competition, t.position, (select count(*) from league_standing x where x.season_id = t.season_id) clubs, t.played, t.wins, t.draws, t.losses, t.goals_for, t.goals_against, t.official_points points,
                    h.champion, h.promoted, h.relegated, h.qualification, (select season_target from seat where id = ?) target
                from league_standing t join competition_season s on s.id = t.season_id join competition k on k.id = s.competition_id and k.type = 'LEAGUE' left join season_history h on h.season_id = t.season_id and h.club_id = t.club_id
                where s.career_id = ? and s.season_year = ? and t.club_id = ?""", c.seat, id, c.seasonYear, c.clubId).stream().findFirst().orElse(null));
        m.put("honours", sql.rows("""
                select s.id season_id, k.id competition_id, k.name competition, k.type, k.country, k.tier, w.id winner_id, w.name winner, w.code, w.primary_color, w.secondary_color, h.points
                from competition_season s join competition k on k.id = s.competition_id left join club w on w.id = s.winner_id left join season_history h on h.season_id = s.id and h.club_id = s.winner_id
                where s.career_id = ? and s.season_year = ? order by case k.type when 'EUROPE' then 0 else 1 end, k.country, k.type desc, k.tier, k.id""", id, c.seasonYear));
        m.put("cups", sql.rows("select * from (" + FIXTURES.replaceFirst("select ", "select row_number() over (partition by f.season_id order by f.match_date desc, f.id desc) latest, k.name cup, s.winner_id = ? won, ") + " where s.career_id = ? and s.season_year = ? and k.type in ('CUP', 'EUROPE') and f.status = 'COMPLETED' and (f.home_id = ? or f.away_id = ?)) q where latest = 1 order by cup", c.clubId, id, c.seasonYear, c.clubId, c.clubId));
        m.put("players", sql.rows("""
                select p.id, p.name, split_part(p.positions, ',', 1) as position, count(*) apps, sum(x.goals) goals, sum(x.assists) assists, round(avg(x.rating), 2) rating
                from player_match x join player p on p.id = x.player_id join competition_season s on s.id = x.season_id where s.career_id = ? and s.season_year = ? and x.club_id = ? group by p.id order by avg(x.rating) * least(1, count(*) / 15.0) desc limit 8""", id, c.seasonYear, c.clubId));
        return m;
    }

    static final String FIXTURES = """
            select f.id, f.season_id, f.stage, f.round, f.tie, f.leg, case when f.stage = 'KNOCKOUT' and f.round = 1 and (s.rules ->> 'knockoutPlaces')::int = 24 then 12 when f.stage in ('KNOCKOUT', 'CUP') then (select count(distinct o.tie) from fixture o where o.season_id = f.season_id and o.stage = f.stage and o.round = f.round) end ties, f.match_date, f.match_time, f.status, f.neutral, k.name competition, k.type competition_type, k.id competition_id,
                h.id home_id, h.name home, h.code home_code, h.primary_color home_primary, h.secondary_color home_secondary, h.stadium, a.id away_id, a.name away, a.code away_code, a.primary_color away_primary, a.secondary_color away_secondary,
                r.home_goals, r.away_goals, r.normal_home, r.normal_away, r.extra_time, r.shootout_home, r.shootout_away, r.result_type, r.revision, r.home_xg, r.away_xg
            from fixture f join competition_season s on s.id = f.season_id join competition k on k.id = s.competition_id join club h on h.id = f.home_id join club a on a.id = f.away_id left join match_result r on r.fixture_id = f.id
            """;

    @GetMapping("/careers/{id}/portal")
    public Map<String, Object> portal(@PathVariable long id) {
        Career c = careers.get(id);
        Map<String, Object> m = new LinkedHashMap<>();
        String mine = FIXTURES + " where s.career_id = ? and (f.home_id = ? or f.away_id = ?) ";
        m.put("upcoming", sql.rows(mine + "and f.status in ('SCHEDULED', 'POSTPONED') order by f.match_date limit 6", id, c.clubId, c.clubId));
        m.put("recent", sql.rows(mine + "and f.status = 'COMPLETED' order by f.match_date desc limit 6", id, c.clubId, c.clubId));
        m.put("standing", sql.rows("select t.*, k.name competition, (select count(*) from league_standing x where x.season_id = t.season_id) clubs from league_standing t join competition_season s on s.id = t.season_id join competition k on k.id = s.competition_id and k.type = 'LEAGUE' where s.career_id = ? and s.season_year = ? and t.club_id = ?", id, c.seasonYear, c.clubId).stream().findFirst().orElse(null));
        m.put("table", sql.rows("select t.position, t.club_id, t.played, t.goal_difference, t.official_points, t.form, k.name, k.code, k.primary_color, k.secondary_color from league_standing t join club k on k.id = t.club_id where t.season_id = (select t2.season_id from league_standing t2 join competition_season s on s.id = t2.season_id join competition q on q.id = s.competition_id and q.type = 'LEAGUE' where s.career_id = ? and s.season_year = ? and t2.club_id = ?) order by t.position, k.name", id, c.seasonYear, c.clubId));
        m.put("news", sql.rows("select n.id, n.news_date, n.kind, n.title, n.body, n.fixture_id, n.source, j.name journalist, j.publication from news n left join journalist j on j.id = n.journalist_id where n.career_id = ? and (n.seat_id is null or n.seat_id = ?) order by n.id desc limit 40", id, c.seat));
        m.put("absences", sql.rows("select p.id, p.name, p.positions, x.injury, x.injured_until, x.suspended_matches from career_player x join player p on p.id = x.player_id where x.career_id = ? and x.club_id = ? and (x.injured_until > ? or x.suspended_matches > 0) order by x.injured_until nulls last", id, c.clubId, c.today));
        m.put("squad", sql.one("Squad", "select count(*) players, avg(condition) condition, avg(morale) morale, count(*) filter (where condition < 0.8) tired from career_player where career_id = ? and club_id = ?", id, c.clubId));
        m.put("leaders", sql.rows("select p.id, p.name, sum(m.goals) goals, sum(m.assists) assists, round(avg(m.rating), 2) rating, count(*) apps from player_match m join player p on p.id = m.player_id join competition_season s on s.id = m.season_id where s.career_id = ? and s.season_year = ? and m.club_id = ? group by p.id order by avg(m.rating) desc limit 5", id, c.seasonYear, c.clubId));
        return m;
    }

    @GetMapping("/careers/{id}/fixtures")
    public List<Map<String, Object>> fixtures(@PathVariable long id, @RequestParam(required = false) Long club) {
        Career c = careers.get(id);
        long k = club == null ? c.clubId : club;
        return sql.rows(FIXTURES + " where s.career_id = ? and s.season_year = ? and (f.home_id = ? or f.away_id = ?) order by f.match_date", id, c.seasonYear, k, k);
    }

    /** What the scouts expect from the next opponent, from the same data its AI manager will use. */
    @GetMapping("/careers/{id}/opposition/{fixtureId}")
    public OppositionService.Report opposition(@PathVariable long id, @PathVariable long fixtureId) { return opposition.report(careers.get(id), fixtureId); }

    // ------------------------------------------------------------------ squad and players

    @GetMapping("/careers/{id}/squad")
    public Map<String, Object> squad(@PathVariable long id, @RequestParam(required = false) Long club) {
        Career c = careers.get(id);
        long k = club == null ? c.clubId : club;
        Map<String, Object> m = sql.one("Club", "select c.id, c.name, c.code, c.country, c.stadium, c.capacity, c.founded, c.primary_color, c.secondary_color, c.reputation from club c where c.id = ?", k);
        var players = sql.rows("""
                select p.id, p.name, x.shirt, extract(year from age(?::date, p.dob))::int age, p.nationality, p.nationality2, p.positions, p.positions_source, p.foot, p.height, p.source, x.ability, x.potential, x.condition, x.morale,
                    case when x.injured_until > ? then x.injury end injury, case when x.injured_until > ? then x.injured_until end injured_until, x.suspended_matches, x.contract_until, x.wage, x.value, x.registered, x.listed, x.parent_id,
                    coalesce(s.apps, 0) apps, coalesce(s.goals, 0) goals, coalesce(s.assists, 0) assists, coalesce(s.minutes, 0) minutes, s.rating
                from career_player x join player p on p.id = x.player_id
                left join (select m.player_id, count(*) apps, sum(m.goals) goals, sum(m.assists) assists, sum(m.minutes) minutes, round(avg(m.rating), 2) rating from player_match m join competition_season q on q.id = m.season_id
                    where q.career_id = ? and q.season_year = ? and m.club_id = ? group by m.player_id) s on s.player_id = p.id
                where x.career_id = ? and x.club_id = ? order by x.ability desc""", c.today, c.today, c.today, id, c.seasonYear, k, id, k);
        var judge = staff.judge(c);
        players.forEach(p -> judged(judge, p, k));
        m.put("players", players);
        return m;
    }

    private static StaffService.Judged judged(StaffService.Judge judge, Map<String, Object> p, Long club) {
        Number parent = (Number) p.get("parentId");
        var seen = judge.of(((Number) p.get("id")).longValue(), club, parent == null ? null : parent.longValue(), ((Number) p.get("ability")).doubleValue(), ((Number) p.get("potential")).doubleValue(), ((Number) p.get("age")).intValue());
        p.put("ability", seen.ability().middle());
        p.put("potential", seen.potential().middle());
        p.put("abilityRange", seen.ability());
        p.put("potentialRange", seen.potential());
        p.put("knowledge", seen.knowledge());
        p.put("confidence", Estimate.confidence(seen.knowledge()));
        return seen;
    }

    @GetMapping("/careers/{id}/players/{playerId}")
    public Map<String, Object> player(@PathVariable long id, @PathVariable long playerId) {
        Career c = careers.get(id);
        Map<String, Object> m = sql.one("Player", """
                select p.id, p.external_id, p.name, p.dob, extract(year from age(?::date, p.dob))::int age, p.nationality, p.nationality2, p.height, p.weight, p.foot, p.foot_source, p.positions, p.positions_source, p.joined, p.caps, p.source, p.attributes_source,
                    x.shirt, x.club_id, coalesce(k.name, case when x.retired then 'Retired' else 'Free agent' end) club, k.code, k.primary_color, k.secondary_color, x.attributes, x.ability, x.potential, x.condition, x.morale, x.injury, x.injured_until, x.suspended_matches, x.season_yellows, x.contract_until, x.wage, x.value, x.registered, x.listed, x.parent_id
                from career_player x join player p on p.id = x.player_id left join club k on k.id = x.club_id where x.career_id = ? and p.id = ?""", c.today, id, playerId);
        var judge = staff.judge(c);
        var seen = judged(judge, m, m.get("clubId") == null ? null : ((Number) m.get("clubId")).longValue());
        Map<Attr, Integer> attrs = new EnumMap<>(Attr.class);
        ((Map<?, ?>) m.get("attributes")).forEach((k, v) -> { Attr x = Attr.valueOf((String) k); attrs.put(x, judge.attribute(playerId, seen.knowledge(), x, ((Number) v).intValue())); });
        m.put("attributes", attrs);
        Attributes a = Attributes.of(attrs);
        List<Position> natural = SquadService.positions((String) m.get("positions"));
        // Suitability: attribute fit for a position scaled by how familiar the player is with it.
        List<Map<String, Object>> fit = new ArrayList<>();
        for (Position p : Position.values()) fit.add(Map.of("position", p.name(), "rating", Math.round(Ability.in(a, p) * 10) / 10.0, "familiarity", Ability.familiarity(natural, p)));
        m.put("suitability", fit);
        m.put("keyAttributes", Ability.keyAttributes(natural.getFirst()).stream().limit(8).map(Enum::name).toList());
        m.put("matches", sql.rows("select m.*, f.match_date, f.home_id, h.name home, h.code home_code, w.name away, w.code away_code, r.home_goals, r.away_goals, k.name competition from player_match m join fixture f on f.id = m.fixture_id join club h on h.id = f.home_id join club w on w.id = f.away_id join match_result r on r.fixture_id = f.id join competition_season s on s.id = m.season_id join competition k on k.id = s.competition_id where s.career_id = ? and s.season_year = ? and m.player_id = ? order by f.match_date desc", id, c.seasonYear, playerId));
        m.put("seasons", sql.rows("select s.season_year, k.name competition, max(b.name) club, count(*) apps, sum(m.minutes) minutes, sum(m.goals) goals, sum(m.assists) assists, sum(m.xg) xg, sum(m.xa) xa, round(avg(m.rating), 2) rating from player_match m join competition_season s on s.id = m.season_id join competition k on k.id = s.competition_id join club b on b.id = m.club_id where s.career_id = ? and m.player_id = ? group by s.season_year, k.id order by s.season_year desc, k.id", id, playerId));
        return m;
    }
}
