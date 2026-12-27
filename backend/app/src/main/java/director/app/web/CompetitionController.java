package director.app.web;

import director.app.*;
import director.app.model.*;
import director.app.model.Repositories.*;
import director.app.world.*;
import director.world.competition.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api")
public class CompetitionController {
    private final Sql sql;
    private final Seasons seasons;
    private final ResultService results;
    private final SeasonService seasonService;
    private final CareerService careers;
    private final CompetitionAdmin admin;

    public CompetitionController(Sql sql, Seasons seasons, ResultService results, SeasonService seasonService, CareerService careers, CompetitionAdmin admin) {
        this.sql = sql; this.seasons = seasons; this.results = results; this.seasonService = seasonService; this.careers = careers; this.admin = admin;
    }

    private CompetitionSeason season(long id) { return seasons.findById(id).orElseThrow(() -> ApiException.notFound("Season")); }

    @GetMapping("/competitions")
    public List<Map<String, Object>> list(@RequestParam long careerId) {
        return sql.rows("select k.id, k.code, k.name, k.country, k.type, k.tier, s.id season_id, s.status, s.current_matchday, w.name winner, (select max(round) from fixture f where f.season_id = s.id and f.stage = 'LEAGUE') matchdays, exists(select 1 from competition_registration r where r.season_id = s.id and r.club_id = ? and r.status = 'REGISTERED') mine from career c join competition_season s on s.career_id = c.id and s.season_year = c.season_year join competition k on k.id = s.competition_id left join club w on w.id = s.winner_id where c.id = ? order by k.country, k.type desc, k.tier", careers.get(careerId).clubId, careerId);
    }

    @GetMapping("/competitions/{id}")
    public Map<String, Object> competition(@PathVariable int id) { return sql.one("Competition", "select k.id, k.code, k.name, k.country, k.type, k.tier, k.rules, u.name upper_division, l.name lower_division from competition k left join competition u on u.id = k.upper_id left join competition l on l.id = k.lower_id where k.id = ?", id); }

    @GetMapping("/competitions/{id}/seasons")
    public List<Map<String, Object>> seasonsOf(@PathVariable int id, @RequestParam long careerId) {
        return sql.rows("select s.id, s.name, s.season_year, s.status, s.start_date, s.end_date, s.current_matchday, s.winner_id, w.name winner from competition_season s left join club w on w.id = s.winner_id where s.career_id = ? and s.competition_id = ? order by s.season_year desc", careerId, id);
    }

    // ------------------------------------------------------------------ tables

    public record Row(int position, long clubId, String club, String code, String primary, String secondary, int played, int wins, int draws, int losses, int goalsFor, int goalsAgainst, int goalDifference,
                      int sportingPoints, int deducted, int added, int points, int cleanSheets, int fairPlay, double goalsPerMatch, double concededPerMatch, Form form, Zone.Kind zone, boolean shared) {}

    @GetMapping("/seasons/{id}/table")
    public Map<String, Object> table(@PathVariable long id) { return tables(id, LeagueTable.Scope.ALL, Integer.MAX_VALUE); }

    @GetMapping("/seasons/{id}/table/home")
    public Map<String, Object> home(@PathVariable long id) { return tables(id, LeagueTable.Scope.HOME, Integer.MAX_VALUE); }

    @GetMapping("/seasons/{id}/table/away")
    public Map<String, Object> away(@PathVariable long id) { return tables(id, LeagueTable.Scope.AWAY, Integer.MAX_VALUE); }

    @GetMapping("/seasons/{id}/table/form")
    public Map<String, Object> form(@PathVariable long id, @RequestParam(defaultValue = "5") int last) { return tables(id, LeagueTable.Scope.ALL, Math.clamp(last, 1, 50)); }

    /** Clubs that may not go up because they are another club's reserve side. */
    private List<Long> reserves(long id) { return sql.rows("select c.id from competition_registration r join club c on c.id = r.club_id where r.season_id = ? and c.parent_club_id is not null", id).stream().map(c -> (Long) c.get("id")).toList(); }

    private Map<String, Object> tables(long id, LeagueTable.Scope scope, int last) {
        CompetitionSeason s = season(id);
        CompetitionRules rules = results.rules(s);
        if (rules.format() != CompetitionRules.Format.LEAGUE) throw ApiException.invalid("A knockout competition has no table");
        boolean official = scope == LeagueTable.Scope.ALL && last == Integer.MAX_VALUE;
        Map<Long, Map<String, Object>> clubs = new HashMap<>();
        for (var c : sql.rows("select c.id, c.name, c.code, c.primary_color, c.secondary_color from competition_registration r join club c on c.id = r.club_id where r.season_id = ?", id)) clubs.put((Long) c.get("id"), c);
        List<Row> rows = new ArrayList<>();
        for (Standing t : results.table(s, scope, last)) {
            var c = clubs.get(t.club());
            double n = Math.max(1, t.played());
            rows.add(new Row(t.position(), t.club(), (String) c.get("name"), (String) c.get("code"), (String) c.get("primaryColor"), (String) c.get("secondaryColor"), t.played(), t.wins(), t.draws(), t.losses(), t.goalsFor(), t.goalsAgainst(), t.goalDifference(),
                    t.sportingPoints(), t.deducted(), t.added(), t.points(), t.cleanSheets(), t.fairPlay(), Math.round(100 * t.goalsFor() / n) / 100.0, Math.round(100 * t.goalsAgainst() / n) / 100.0, Form.of(rules, t.form()), official ? rules.zoneAt(t.position()).map(Zone::kind).orElse(null) : null, t.shared()));
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("season", s.name);
        m.put("status", s.status);
        m.put("matchday", s.currentMatchday);
        m.put("zones", rules.zones());
        m.put("tieBreakers", rules.tieBreakers());
        m.put("reserveSides", reserves(id));
        m.put("pointsRule", List.of(rules.pointsForWin(), rules.pointsForDraw(), rules.pointsForLoss()));
        m.put("rows", rows);
        m.put("adjustments", sql.rows("select a.*, c.name club from points_adjustment a join club c on c.id = a.club_id where a.season_id = ? order by a.id", id));
        return m;
    }

    @GetMapping("/seasons/{id}/fixtures")
    public List<Map<String, Object>> fixtures(@PathVariable long id, @RequestParam(required = false) Integer round, @RequestParam(required = false) String stage) {
        season(id);
        return sql.rows(CareerController.FIXTURES + " where f.season_id = ? and (?::int is null or f.round = ?) and (?::text is null or f.stage = ?) and (?::text is not null or ?::int is null or f.stage in ('LEAGUE', 'CUP')) order by f.match_date, f.match_time, h.name", id, round, round, stage, stage, stage, round);
    }

    @GetMapping("/seasons/{id}/results")
    public List<Map<String, Object>> resultsOf(@PathVariable long id) { season(id); return sql.rows(CareerController.FIXTURES + " where f.season_id = ? and f.status = 'COMPLETED' order by f.match_date desc, f.match_time desc, h.name", id); }

    @GetMapping("/seasons/{id}/matchdays")
    public List<Map<String, Object>> matchdays(@PathVariable long id) {
        season(id);
        return sql.rows("select stage, round, min(match_date) starts, max(match_date) ends, count(*) matches, count(*) filter (where status = 'COMPLETED') played from fixture where season_id = ? group by stage, round order by min(match_date), stage, round", id);
    }

    @GetMapping("/seasons/{id}/top-scorers")
    public List<Map<String, Object>> scorers(@PathVariable long id) { return leaders(id, "goals"); }

    @GetMapping("/seasons/{id}/top-assists")
    public List<Map<String, Object>> assists(@PathVariable long id) { return leaders(id, "assists"); }

    private List<Map<String, Object>> leaders(long id, String kind) {
        season(id);
        return sql.rows("select p.id, p.name, c.name club, c.code, c.primary_color, c.secondary_color, sum(m." + kind + ") total, count(*) apps, sum(m.minutes) minutes, sum(m.xg) xg, sum(m.xa) xa from player_match m join player p on p.id = m.player_id join club c on c.id = m.club_id where m.season_id = ? group by p.id, c.id having sum(m." + kind + ") > 0 order by total desc, minutes, p.name limit 20", id);
    }

    // ------------------------------------------------------------------ race, qualification, movement

    public record Target(String name, Zone.Kind kind, int from, int to) {}

    public record RaceRow(Race.Outlook outlook, String club, int position, Map<String, Race.Verdict> verdicts, Map<String, Integer> pointsToGuarantee) {}

    @GetMapping("/seasons/{id}/race")
    public Map<String, Object> race(@PathVariable long id) {
        CompetitionSeason s = season(id);
        CompetitionRules rules = results.rules(s);
        List<Standing> table = results.table(s, LeagueTable.Scope.ALL, Integer.MAX_VALUE);
        Map<Long, Integer> left = new HashMap<>();
        Map<Long, String> names = new HashMap<>();
        for (var r : sql.rows("select r.club_id, c.name, (select count(*) from fixture f where f.season_id = r.season_id and f.stage = 'LEAGUE' and f.status in ('SCHEDULED', 'POSTPONED', 'ABANDONED') and (f.home_id = r.club_id or f.away_id = r.club_id)) remaining from competition_registration r join club c on c.id = r.club_id where r.season_id = ?", id)) {
            left.put((Long) r.get("clubId"), ((Number) r.get("remaining")).intValue());
            names.put((Long) r.get("clubId"), (String) r.get("name"));
        }
        List<Target> targets = new ArrayList<>();
        targets.add(new Target("Title", null, 1, 1));
        for (Zone z : rules.zones()) targets.add(new Target(SeasonService.words(z.kind()), z.kind(), z.from(), z.to()));
        var outlook = Race.outlook(rules, table, left);
        // The domestic cup can move European places, so those are only certain once the season is closed.
        boolean closed = s.status.equals("COMPLETED");
        Map<Long, String> europe = new HashMap<>();
        if (closed) for (var r : sql.rows("select club_id, qualification from season_history where season_id = ? and qualification is not null", id)) europe.put((Long) r.get("clubId"), (String) r.get("qualification"));
        List<Long> reserves = reserves(id);
        List<RaceRow> rows = new ArrayList<>();
        for (Standing t : table) {
            Map<String, Race.Verdict> v = new LinkedHashMap<>();
            Map<String, Integer> need = new LinkedHashMap<>();
            for (Target g : targets) {
                Race.Verdict verdict = Race.verdict(outlook.get(t.club()), t.position(), g.from, g.to, cushion(table, t, g));
                if (g.kind != null && g.kind.ordinal() <= Zone.Kind.CONFERENCE_LEAGUE.ordinal()) {
                    if (closed) verdict = g.kind.name().equals(europe.get(t.club())) ? Race.Verdict.CONFIRMED : Race.Verdict.ELIMINATED;
                    else if (g.kind != Zone.Kind.CHAMPIONS_LEAGUE) verdict = switch (verdict) { case CONFIRMED -> Race.Verdict.LIKELY; case ELIMINATED -> outlook.get(t.club()).worstPosition() < g.from ? verdict : Race.Verdict.POSSIBLE; default -> verdict; };
                }
                if ((g.kind == Zone.Kind.PROMOTION || g.kind == Zone.Kind.PROMOTION_PLAYOFF) && reserves.contains(t.club())) verdict = Race.Verdict.ELIMINATED;
                v.put(g.name, verdict);
                if (g.kind != Zone.Kind.RELEGATION && g.kind != Zone.Kind.RELEGATION_PLAYOFF) need.put(g.name, Race.pointsToGuarantee(rules, table, left, t.club(), g.to));
            }
            rows.add(new RaceRow(outlook.get(t.club()), names.get(t.club()), t.position(), v, need));
        }
        return Map.of("targets", targets, "rows", rows, "leaderPoints", table.getFirst().points());
    }

    /** Points between a club inside a band and the nearest club that would push it out. */
    private static int cushion(List<Standing> table, Standing me, Target g) {
        int c = Integer.MAX_VALUE;
        if (g.to < table.size()) c = me.points() - table.get(g.to).points();
        if (g.from > 1) c = Math.min(c, table.get(g.from - 2).points() - me.points());
        return c;
    }

    @GetMapping("/seasons/{id}/qualification")
    public Map<String, Object> qualification(@PathVariable long id) {
        CompetitionSeason s = season(id);
        if (s.status.equals("COMPLETED")) return Map.of("final", true, "places", sql.rows("select h.club_id club, c.name, h.qualification competition, h.route from season_history h join club c on c.id = h.club_id where h.season_id = ? and h.qualification is not null order by h.final_position", id));
        CompetitionRules rules = results.rules(s);
        List<Map<String, Object>> out = new ArrayList<>();
        // Projection from today's table. The cup place is only known once the final has been played.
        var cup = sql.rows("select s2.winner_id, s2.rules from competition_season s2 join competition k2 on k2.id = s2.competition_id join competition k on k.id = ? and k.country = k2.country and k.tier = 1 where s2.career_id = ? and s2.season_year = ? and k2.type = 'CUP'", s.competitionId, s.careerId, s.seasonYear);
        Long winner = cup.isEmpty() ? null : (Long) cup.getFirst().get("winnerId");
        for (var p : Qualification.resolve(rules, results.order(id), winner, winner == null ? null : Zone.Kind.EUROPA_LEAGUE))
            out.add(Map.of("club", p.club(), "name", sql.one("Club", "select name from club where id = ?", p.club()).get("name"), "competition", p.competition(), "route", p.route()));
        return Map.of("final", false, "places", out);
    }

    @GetMapping("/seasons/{id}/promotion-relegation")
    public Map<String, Object> movement(@PathVariable long id) {
        CompetitionSeason s = season(id);
        boolean done = s.status.equals("COMPLETED");
        List<Map<String, Object>> clubs = new ArrayList<>();
        if (done) clubs = sql.rows("select h.club_id club, c.name, h.final_position position, case when h.promoted then 'PROMOTED' else 'RELEGATED' end movement from season_history h join club c on c.id = h.club_id where h.season_id = ? and (h.promoted or h.relegated) order by h.final_position", id);
        else for (var r : sql.rows("select t.club_id club, c.name, t.position from league_standing t join club c on c.id = t.club_id where t.season_id = ? order by t.position", id)) {
            var z = results.rules(s).zoneAt((Integer) r.get("position"));
            if (z.isPresent() && z.get().kind().ordinal() >= Zone.Kind.PROMOTION.ordinal()) { r.put("movement", z.get().kind()); clubs.add(r); }
        }
        return Map.of("final", done, "clubs", clubs, "playoffs", sql.rows(CareerController.FIXTURES + " where f.season_id = ? and f.stage not in ('LEAGUE', 'CUP') order by f.match_date", id));
    }

    // ------------------------------------------------------------------ history

    @GetMapping("/seasons/{id}/history")
    public Map<String, Object> history(@PathVariable long id) {
        season(id);
        return Map.of("table", sql.rows("select h.*, c.name club, c.code, c.primary_color, c.secondary_color from season_history h join club c on c.id = h.club_id where h.season_id = ? order by h.final_position, c.name", id),
                "awards", sql.rows("select a.kind, a.rank, a.total, p.id player_id, p.name, c.name club from season_award a join player p on p.id = a.player_id join club c on c.id = a.club_id where a.season_id = ? order by a.kind desc, a.rank", id));
    }

    @GetMapping("/clubs/{clubId}/competition-history")
    public Map<String, Object> clubHistory(@PathVariable long clubId, @RequestParam long careerId) {
        return Map.of("leagues", sql.rows("select h.*, s.season_year, k.name competition, k.tier from season_history h join competition_season s on s.id = h.season_id join competition k on k.id = s.competition_id and k.type = 'LEAGUE' where s.career_id = ? and h.club_id = ? order by s.season_year desc", careerId, clubId),
                "cups", sql.rows("select s.season_year, k.name competition from competition_season s join competition k on k.id = s.competition_id where s.career_id = ? and s.winner_id = ? and k.type in ('CUP', 'EUROPE') order by s.season_year desc", careerId, clubId));
    }

    private static final String TEAM_STATS = """
            select c.id club_id, c.name club, c.code, c.primary_color, c.secondary_color, count(*) matches, round(avg((x.o->>'goals')::numeric), 2) goals, round(avg((x.d->>'goals')::numeric), 2) conceded,
                round(avg((x.o->>'xg')::numeric), 2) xg, round(avg((x.d->>'xg')::numeric), 2) xga, round(avg((x.o->>'shots')::numeric), 1) shots, round(avg((x.o->>'shotsOnTarget')::numeric), 1) shots_on_target, round(avg((x.o->>'possession')::numeric), 1) possession,
                round(100 * sum((x.o->>'passesCompleted')::numeric) / nullif(sum((x.o->>'passes')::numeric), 0), 1) pass_accuracy, round(avg((x.o->>'progressivePasses')::numeric), 1) progressive_passes, round(avg((x.o->>'progressiveCarries')::numeric), 1) progressive_carries,
                round(avg((x.o->>'finalThirdEntries')::numeric), 1) final_third_entries, round(avg((x.o->>'boxEntries')::numeric), 1) box_entries, round(avg((x.o->>'highTurnovers')::numeric), 1) high_turnovers, round(avg((x.o->>'ppda')::numeric), 1) ppda,
                round(avg((x.o->>'setPieceXg')::numeric), 2) set_piece_xg, round(avg((x.o->>'counterXg')::numeric), 2) counter_xg, round(avg((x.o->>'fieldTilt')::numeric), 1) field_tilt, round(avg((x.o->>'distanceKm')::numeric), 1) distance_km
            from (select f.season_id, f.home_id club, home_stats o, away_stats d from match_detail m join fixture f on f.id = m.fixture_id where f.season_id = ? and f.stage in ('LEAGUE', 'CUP', 'KNOCKOUT')
                  union all select f.season_id, f.away_id, away_stats, home_stats from match_detail m join fixture f on f.id = m.fixture_id where f.season_id = ? and f.stage in ('LEAGUE', 'CUP', 'KNOCKOUT')) x join club c on c.id = x.club group by c.id order by c.name""";

    @GetMapping("/clubs/{clubId}/season-statistics")
    public Map<String, Object> clubStats(@PathVariable long clubId, @RequestParam long seasonId) {
        return teams(seasonId).stream().filter(r -> r.get("clubId").equals(clubId)).findFirst().orElseThrow(() -> ApiException.notFound("Statistics for this club"));
    }

    /** Per-match team averages for the Data Hub. */
    @GetMapping("/seasons/{id}/teams")
    public List<Map<String, Object>> teams(@PathVariable long id) { season(id); return sql.rows(TEAM_STATS, id, id); }

    @GetMapping("/seasons/{id}/players")
    public List<Map<String, Object>> players(@PathVariable long id) {
        season(id);
        return sql.rows("""
                select p.id, p.name, split_part(p.positions, ',', 1) as position, c.id club_id, c.name club, c.code, count(*) apps, sum(m.minutes) minutes, sum(m.goals) goals, sum(m.assists) assists, sum(m.xg) xg, sum(m.xa) xa, sum(m.shots) shots, sum(m.shots_on_target) shots_on_target, sum(m.key_passes) key_passes,
                    sum(m.passes) passes, sum(m.passes_completed) passes_completed, sum(m.progressive_passes) progressive_passes, sum(m.progressive_carries) progressive_carries, sum(m.dribbles) dribbles, sum(m.dribbles_completed) dribbles_completed, sum(m.tackles) tackles, sum(m.interceptions) interceptions,
                    sum(m.clearances) clearances, sum(m.aerials) aerials, sum(m.aerials_won) aerials_won, sum(m.yellows) yellows, sum(m.reds) reds, sum(m.saves) saves, sum(m.goals_prevented) goals_prevented, round(avg(m.rating), 2) rating
                from player_match m join player p on p.id = m.player_id join club c on c.id = m.club_id where m.season_id = ? group by p.id, c.id order by avg(m.rating) desc""", id);
    }

    // ------------------------------------------------------------------ administration

    /** Official decisions need an explicit confirmation header, so no ordinary click or stray request can trigger them. */
    private static void confirmed(String header) { if (!"confirmed".equals(header)) throw new ApiException(HttpStatus.FORBIDDEN, "This changes official records. Send the header X-Official-Decision: confirmed"); }

    private LocalDate today(long seasonId) { return careers.get(season(seasonId).careerId).today; }

    public record OfficialResult(@NotNull @Min(0) @Max(99) Integer home, @NotNull @Min(0) @Max(99) Integer away, @NotBlank @Size(max = 200) String reason) {}

    @PostMapping("/fixtures/{id}/result")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void result(@PathVariable long id, @Valid @RequestBody OfficialResult r, @RequestHeader(value = "X-Official-Decision", required = false) String ok) {
        confirmed(ok);
        admin.notLive(id);
        results.correct(id, r.home, r.away, r.reason, today(results.fixture(id).seasonId()));
    }

    public record Reschedule(@NotNull LocalDate date) {}

    @PostMapping("/fixtures/{id}/postpone")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void postpone(@PathVariable long id, @Valid @RequestBody Reschedule r, @RequestHeader(value = "X-Official-Decision", required = false) String ok) {
        confirmed(ok);
        admin.notLive(id);
        if (r.date.isBefore(today(results.fixture(id).seasonId()))) throw ApiException.invalid("Choose a date that has not passed");
        results.postpone(id, r.date);
    }

    @PostMapping("/fixtures/{id}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable long id, @RequestHeader(value = "X-Official-Decision", required = false) String ok) { confirmed(ok); admin.notLive(id); admin.cancel(id); }

    public record Abandon(@Min(0) @Max(99) Integer home, @Min(0) @Max(99) Integer away, Boolean scoreStands) {}

    @PostMapping("/fixtures/{id}/abandon")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void abandon(@PathVariable long id, @Valid @RequestBody Abandon a, @RequestHeader(value = "X-Official-Decision", required = false) String ok) { confirmed(ok); admin.notLive(id); admin.abandon(id, a.home, a.away, Boolean.TRUE.equals(a.scoreStands), today(results.fixture(id).seasonId())); }

    public record Adjust(@NotNull Long clubId, @NotNull @Min(-60) @Max(60) Integer points, @NotBlank @Size(max = 200) String reason, @NotBlank @Size(max = 100) String authority, String status) {}

    @PostMapping("/seasons/{id}/points-adjustments")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void adjust(@PathVariable long id, @Valid @RequestBody Adjust a, @RequestHeader(value = "X-Official-Decision", required = false) String ok) {
        confirmed(ok);
        results.adjust(id, a.clubId, a.points, a.reason, a.authority, a.status == null ? "ACTIVE" : a.status, today(id));
    }

    public record AdjustmentStatus(@NotBlank String status) {}

    @PostMapping("/points-adjustments/{id}/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void adjustmentStatus(@PathVariable long id, @Valid @RequestBody AdjustmentStatus s, @RequestHeader(value = "X-Official-Decision", required = false) String ok) { confirmed(ok); results.adjustmentStatus(id, s.status); }

    @PostMapping("/competitions/{id}/generate-fixtures")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void generate(@PathVariable int id, @RequestParam long careerId, @RequestHeader(value = "X-Official-Decision", required = false) String ok) { confirmed(ok); seasonService.regenerate(careers.get(careerId), id); }

    @PostMapping("/seasons/{id}/complete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void complete(@PathVariable long id, @RequestHeader(value = "X-Official-Decision", required = false) String ok) {
        confirmed(ok);
        if (season(id).status.equals("COMPLETED")) return;
        seasonService.progress(careers.get(season(id).careerId));
        if (!season(id).status.equals("COMPLETED")) {
            var open = sql.one("Season", "select count(*) n from fixture where season_id = ? and status in ('SCHEDULED', 'POSTPONED', 'ABANDONED')", id);
            throw ApiException.conflict("The season cannot be completed yet: " + open.get("n") + " matches here are open, or a play-off or cup in the same country is undecided");
        }
    }
}
