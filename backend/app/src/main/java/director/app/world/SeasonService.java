package director.app.world;

import director.app.ApiException;
import director.app.Json;
import director.app.model.*;
import director.app.model.Repositories.*;
import director.app.model.Rows.*;
import director.world.competition.*;
import director.world.competition.Zone.Kind;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

/** Runs competitions through a season: fixtures, cup rounds, play-offs, the archive, and movement between divisions. */
@Service
public class SeasonService {
    public static final String LEAGUE = "LEAGUE", SEMI = "PLAYOFF_SEMI", FINAL = "PLAYOFF_FINAL", RELEGATION = "RELEGATION_PLAYOFF", CUP = "CUP";
    private static final LocalTime AFTERNOON = LocalTime.of(15, 0), EVENING = LocalTime.of(19, 45);

    private final JdbcTemplate db;
    private final Seasons seasons;
    private final Competitions competitions;
    private final Clubs clubs;
    private final ResultService results;
    private final NewsService news;
    private final Json json;

    public SeasonService(JdbcTemplate db, Seasons seasons, Competitions competitions, Clubs clubs, ResultService results, NewsService news, Json json) {
        this.db = db; this.seasons = seasons; this.competitions = competitions; this.clubs = clubs; this.results = results; this.news = news; this.json = json;
    }

    public static String label(int year) { return year + "/" + String.format("%02d", (year + 1) % 100); }

    // ------------------------------------------------------------------ starting

    @Transactional
    public void startFirst(Career c) {
        for (Competition k : competitions.findAll()) {
            List<Long> entries = db.queryForList("select club_id from initial_entry where competition_id = ? order by club_id", Long.class, k.id);
            start(c, k, entries, true);
        }
    }

    private void start(Career c, Competition k, List<Long> entries, boolean first) {
        CompetitionSeason s = new CompetitionSeason();
        s.careerId = c.id;
        s.competitionId = k.id;
        s.seasonYear = c.seasonYear;
        s.name = k.name + " " + label(c.seasonYear);
        s.startDate = LocalDate.of(c.seasonYear, 8, 1);
        s.endDate = LocalDate.of(c.seasonYear + 1, 6, 20);
        s.rules = k.rules;
        s.status = "ACTIVE";
        seasons.saveAndFlush(s);
        db.batchUpdate("insert into competition_registration (season_id, club_id) values (?, ?)", entries.stream().map(e -> new Object[]{s.id, e}).toList());
        CompetitionRules rules = results.rules(s);
        if (rules.format() == CompetitionRules.Format.KNOCKOUT) { drawCup(c, s, entries, 1); return; }
        int published = first ? db.update("insert into fixture (season_id, stage, round, home_id, away_id, match_date, match_time) select ?, 'LEAGUE', round, home_id, away_id, match_date, match_time from initial_fixture where competition_id = ?", s.id, k.id) : 0;
        if (published == 0) generate(s, entries, rules, c.seed);
        results.rebuild(s.id);
    }

    private void generate(CompetitionSeason s, List<Long> entries, CompetitionRules rules, long seed) {
        var pairings = FixtureGenerator.roundRobin(entries, rules.meetings(), seed * 31 + s.id);
        int rounds = pairings.stream().mapToInt(FixtureGenerator.Pairing::round).max().orElseThrow();
        var dates = FixtureGenerator.calendar(LocalDate.of(s.seasonYear, 8, rounds > 40 ? 7 : 14), LocalDate.of(s.seasonYear + 1, 5, rounds > 40 ? 3 : 20), rounds);
        db.batchUpdate("insert into fixture (season_id, stage, round, home_id, away_id, match_date, match_time) values (?, 'LEAGUE', ?, ?, ?, ?, ?)", pairings.stream().map(p -> {
            LocalDate d = dates.get(p.round() - 1);
            return new Object[]{s.id, p.round(), p.home(), p.away(), d, d.getDayOfWeek() == DayOfWeek.SATURDAY ? AFTERNOON : EVENING};
        }).toList());
    }

    /** Draws a new league calendar. Only possible before the first result. */
    @Transactional
    public void regenerate(Career c, int competitionId) {
        CompetitionSeason s = seasons.findByCareerIdAndSeasonYearOrderByCompetitionId(c.id, c.seasonYear).stream().filter(x -> x.competitionId == competitionId).findFirst().orElseThrow(() -> ApiException.notFound("Competition season"));
        seasons.lock(s.id);
        CompetitionRules rules = results.rules(s);
        if (rules.format() != CompetitionRules.Format.LEAGUE) throw ApiException.conflict("Cup rounds are drawn as the competition progresses");
        if (db.queryForObject("select count(*) from fixture where season_id = ? and status <> 'SCHEDULED'", Integer.class, s.id) > 0) throw ApiException.conflict("Matches have already been played or moved, so the calendar is fixed");
        if (!c.today.isBefore(LocalDate.of(s.seasonYear, 8, 1))) throw ApiException.conflict("The calendar can only be redrawn before August");
        db.update("delete from fixture where season_id = ?", s.id);
        generate(s, results.clubs(s.id), rules, c.seed + 1);
    }

    // ------------------------------------------------------------------ cups

    private static final int[][] CUP_DATES = {{8, 26}, {10, 28}, {12, 9}, {1, 20}, {2, 24}, {4, 7}, {5, 25}};

    /** Draws a cup round. Clubs with byes simply join the next draw. */
    private void drawCup(Career c, CompetitionSeason s, List<Long> alive, int round) {
        List<Long> playing = new ArrayList<>(alive);
        if (round == 1) {
            List<Long> seeded = alive.stream().sorted(Comparator.comparing((Long id) -> clubs.findById(id).orElseThrow().reputation).reversed()).toList();
            playing.removeAll(Knockout.byes(seeded));
        }
        int remainingRounds = 32 - Integer.numberOfLeadingZeros(alive.size() - 1);
        boolean last = alive.size() == 2;
        int[] md = CUP_DATES[Math.min(CUP_DATES.length - 1, Math.max(0, CUP_DATES.length - remainingRounds))];
        LocalDate target = LocalDate.of(md[0] > 7 ? s.seasonYear : s.seasonYear + 1, md[0], md[1]);
        if (!target.isAfter(c.today)) target = c.today.plusDays(7);
        int tie = 0;
        for (long[] t : Knockout.draw(playing, c.seed * 17 + s.id * 101 + round)) {
            LocalDate d = freeDate(c.id, target, t[0], t[1]);
            db.update("insert into fixture (season_id, stage, round, tie, home_id, away_id, match_date, match_time, neutral) values (?, 'CUP', ?, ?, ?, ?, ?, ?, ?)", s.id, round, ++tie, t[0], t[1], d, last ? AFTERNOON : EVENING, last);
            if (t[0] == c.clubId || t[1] == c.clubId) news.add(c, "CUP", s.name + " draw", clubs.findById(t[0]).orElseThrow().name + " v " + clubs.findById(t[1]).orElseThrow().name + (last ? " in the final." : "."), null);
        }
        db.update("update competition_season set current_matchday = ? where id = ?", round, s.id);
    }

    /** First day from the target on which neither club plays within two days, or failing that on the same day. */
    private LocalDate freeDate(long careerId, LocalDate target, long a, long b) {
        Set<LocalDate> busy = new HashSet<>(db.queryForList("select f.match_date from fixture f join competition_season s on s.id = f.season_id where s.career_id = ? and f.status in ('SCHEDULED', 'POSTPONED') and (f.home_id in (?, ?) or f.away_id in (?, ?))", LocalDate.class, careerId, a, b, a, b));
        for (int gap = 2; gap >= 0; gap--) for (int i = 0; i < 16; i++) {
            LocalDate d = target.plusDays(i);
            boolean free = true;
            for (int k = -gap; k <= gap; k++) free &= !busy.contains(d.plusDays(k));
            if (free) return d;
        }
        throw new IllegalStateException("No free date for a cup tie near " + target);
    }

    // ------------------------------------------------------------------ progress

    /** Called after every matchday: draws next rounds, sets up play-offs, and closes seasons that are complete. */
    @Transactional
    public void progress(Career c) {
        List<CompetitionSeason> all = seasons.findByCareerIdAndSeasonYearOrderByCompetitionId(c.id, c.seasonYear);
        Map<Integer, Competition> comps = new HashMap<>();
        for (Competition k : competitions.findAll()) comps.put(k.id, k);
        for (CompetitionSeason s : all) if (comps.get(s.competitionId).type.equals("CUP") && s.status.equals("ACTIVE") && s.winnerId == null) advanceCup(c, s);

        Map<String, List<CompetitionSeason>> byCountry = new TreeMap<>();
        for (CompetitionSeason s : all) byCountry.computeIfAbsent(comps.get(s.competitionId).country, k -> new ArrayList<>()).add(s);
        for (List<CompetitionSeason> group : byCountry.values()) {
            if (group.stream().allMatch(s -> s.status.equals("COMPLETED"))) continue;
            CompetitionSeason cup = group.stream().filter(s -> comps.get(s.competitionId).type.equals("CUP")).findFirst().orElse(null);
            List<CompetitionSeason> leagues = group.stream().filter(s -> comps.get(s.competitionId).type.equals("LEAGUE")).sorted(Comparator.comparing(s -> comps.get(s.competitionId).tier)).toList();
            boolean ready = cup == null || cup.winnerId != null;
            for (int i = 0; i + 1 < leagues.size(); i++) ready &= playoffsDone(c, leagues.get(i), leagues.get(i + 1));
            for (CompetitionSeason l : leagues) ready &= open(l.id, LEAGUE) == 0;
            if (ready) close(c, leagues, cup);
        }
    }

    private int open(long seasonId, String stage) { return db.queryForObject("select count(*) from fixture where season_id = ? and stage = ? and status in ('SCHEDULED', 'POSTPONED', 'ABANDONED')", Integer.class, seasonId, stage); }

    private List<FixtureRow> stage(long seasonId, String stage) { return db.query("select * from fixture where season_id = ? and stage = ? order by round, tie, leg", ResultService.FIXTURE, seasonId, stage); }

    private long tieWinner(CompetitionRules rules, List<FixtureRow> legs) {
        List<Knockout.Leg> l = legs.stream().sorted(Comparator.comparingInt(FixtureRow::leg)).map(f -> {
            ResultRow r = results.result(f.id());
            return new Knockout.Leg(f.homeId(), f.awayId(), r.homeGoals(), r.awayGoals(), r.shootoutHome() == null ? -1 : r.shootoutHome(), r.shootoutAway() == null ? -1 : r.shootoutAway());
        }).toList();
        return Knockout.winner(rules, l).orElseThrow(() -> new IllegalStateException("A knockout tie finished level"));
    }

    private static final CompetitionRules PLAYOFF_RULES = CompetitionRules.knockout(2, 1, null);

    private void advanceCup(Career c, CompetitionSeason s) {
        if (open(s.id, CUP) > 0) return;
        List<FixtureRow> played = stage(s.id, CUP);
        int round = played.stream().mapToInt(FixtureRow::round).max().orElseThrow();
        CompetitionRules rules = results.rules(s);
        Set<Long> alive = new TreeSet<>(results.clubs(s.id));
        for (FixtureRow f : played) alive.remove(tieWinner(rules, List.of(f)) == f.homeId() ? f.awayId() : f.homeId());
        if (alive.size() == 1) {
            s.winnerId = alive.iterator().next();
            seasons.saveAndFlush(s);
            news.add(c, "TROPHY", clubs.findById(s.winnerId).orElseThrow().name + " win the " + s.name, "", null);
        } else drawCup(c, s, List.copyOf(alive), round + 1);
    }

    /** Whether nothing remains to be played to decide movement between two neighbouring divisions. */
    private boolean playoffsDone(Career c, CompetitionSeason upper, CompetitionSeason lower) {
        Optional<Zone> up = results.rules(lower).zone(Kind.PROMOTION_PLAYOFF), down = results.rules(upper).zone(Kind.RELEGATION_PLAYOFF);
        if (up.isEmpty()) return true;
        if (down.isPresent()) { // upper club against lower club over two legs
            if (open(upper.id, LEAGUE) + open(lower.id, LEAGUE) > 0) return false;
            if (stage(upper.id, RELEGATION).isEmpty()) {
                long above = results.order(upper.id).get(down.get().from() - 1), below = results.order(lower.id).get(up.get().from() - 1);
                db.update("insert into competition_registration values (?, ?, 'PLAYOFF')", upper.id, below);
                twoLegs(c, upper.id, RELEGATION, 1, above, below);
                return false;
            }
            return open(upper.id, RELEGATION) == 0;
        }
        if (open(lower.id, LEAGUE) > 0) return false;
        List<FixtureRow> semis = stage(lower.id, SEMI);
        if (semis.isEmpty()) {
            int tie = 0;
            for (long[] t : Knockout.seededDraw(Movement.at(results.order(lower.id), up.get()))) twoLegs(c, lower.id, SEMI, ++tie, t[0], t[1]);
            return false;
        }
        if (open(lower.id, SEMI) > 0) return false;
        if (stage(lower.id, FINAL).isEmpty()) {
            List<Long> finalists = new ArrayList<>();
            for (int t = 1; t <= semis.size() / 2; t++) { final int k = t; finalists.add(tieWinner(PLAYOFF_RULES, semis.stream().filter(f -> f.tie() == k).toList())); }
            LocalDate d = freeDate(c.id, c.today.plusDays(9), finalists.get(0), finalists.get(1));
            db.update("insert into fixture (season_id, stage, round, tie, home_id, away_id, match_date, match_time, neutral) values (?, ?, 1, 1, ?, ?, ?, ?, true)", lower.id, FINAL, finalists.get(0), finalists.get(1), d, AFTERNOON);
            return false;
        }
        return open(lower.id, FINAL) == 0;
    }

    /** The second club has home advantage in the return leg. */
    private void twoLegs(Career c, long seasonId, String stage, int tie, long first, long second) {
        LocalDate d1 = freeDate(c.id, c.today.plusDays(4), first, second), d2 = d1.plusDays(4);
        String sql = "insert into fixture (season_id, stage, round, tie, leg, home_id, away_id, match_date, match_time) values (?,?,1,?,?,?,?,?,?)";
        db.update(sql, seasonId, stage, tie, 1, first, second, d1, EVENING);
        db.update(sql, seasonId, stage, tie, 2, second, first, d2, EVENING);
        if (first == c.clubId || second == c.clubId) news.add(c, "PLAYOFF", "Play-off place confirmed", clubs.findById(first).orElseThrow().name + " meet " + clubs.findById(second).orElseThrow().name + " over two legs.", null);
    }

    public record Moves(List<Long> playoffPromoted, List<Long> playoffRelegated) {}

    private Moves playoffMoves(CompetitionSeason upper, CompetitionSeason lower) {
        List<FixtureRow> rel = stage(upper.id, RELEGATION);
        if (!rel.isEmpty()) {
            long winner = tieWinner(PLAYOFF_RULES, rel), upperClub = rel.getFirst().homeId(), lowerClub = rel.getFirst().awayId();
            return winner == lowerClub ? new Moves(List.of(lowerClub), List.of(upperClub)) : new Moves(List.of(), List.of());
        }
        List<FixtureRow> fin = stage(lower.id, FINAL);
        return new Moves(fin.isEmpty() ? List.of() : List.of(tieWinner(PLAYOFF_RULES, fin)), List.of());
    }

    // ------------------------------------------------------------------ archive

    /** Freezes a country's season: final tables, champions, movement and European places. */
    private void close(Career c, List<CompetitionSeason> leagues, CompetitionSeason cup) {
        Set<Long> up = new HashSet<>(), down = new HashSet<>();
        for (int i = 0; i + 1 < leagues.size(); i++) {
            var m = movement(leagues.get(i), leagues.get(i + 1));
            up.addAll(m.promoted());
            down.addAll(m.relegated());
        }
        for (int i = 0; i < leagues.size(); i++) {
            CompetitionSeason l = leagues.get(i);
            List<Long> order = results.order(l.id);
            CompetitionRules rules = results.rules(l);
            Map<Long, Qualification.Place> europe = new HashMap<>();
            if (i == 0) for (var p : Qualification.resolve(rules, order, cup == null ? null : cup.winnerId, cup == null ? null : results.rules(cup).winnerQualifiesFor())) europe.put(p.club(), p);
            long champion = order.getFirst();
            // A lower-division cup winner's European place is recorded with their own division.
            if (i > 0 && cup != null && order.contains(cup.winnerId)) europe.put(cup.winnerId, new Qualification.Place(cup.winnerId, results.rules(cup).winnerQualifiesFor(), "Domestic cup winner"));
            for (var row : db.queryForList("select * from league_standing where season_id = ?", l.id)) {
                long club = ((Number) row.get("club_id")).longValue();
                var q = europe.get(club);
                db.update("insert into season_history (season_id, club_id, final_position, played, wins, draws, losses, goals_for, goals_against, points, points_deducted, champion, promoted, relegated, qualification, route) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                        l.id, club, row.get("position"), row.get("played"), row.get("wins"), row.get("draws"), row.get("losses"), row.get("goals_for"), row.get("goals_against"), row.get("official_points"), row.get("points_deducted"),
                        club == champion, order.contains(club) && up.contains(club), order.contains(club) && down.contains(club), q == null ? null : q.competition().name(), q == null ? null : q.route());
                if (club == c.clubId) news.add(c, "SEASON", l.name + ": finished " + ordinal(((Number) row.get("position")).intValue()), q == null ? up.contains(club) ? "Promoted." : down.contains(club) ? "Relegated." : "" : "Qualified for the " + words(q.competition()) + " (" + q.route().toLowerCase() + ").", null);
            }
            for (String kind : List.of("goals", "assists"))
                db.update("insert into season_award (season_id, kind, rank, player_id, club_id, total) select ?, ?, row_number() over (order by sum(" + kind + ") desc, sum(minutes), player_id), player_id, max(club_id), sum(" + kind + ") from player_match where season_id = ? group by player_id having sum(" + kind + ") > 0 order by sum(" + kind + ") desc, sum(minutes), player_id limit 10", l.id, kind.toUpperCase(), l.id);
            l.winnerId = champion;
            l.status = "COMPLETED";
            seasons.saveAndFlush(l);
            news.add(c, "TROPHY", clubs.findById(champion).orElseThrow().name + " win the " + l.name, "", null);
        }
        if (cup != null) { cup.status = "COMPLETED"; seasons.saveAndFlush(cup); }
    }

    private Movement.Outcome movement(CompetitionSeason upper, CompetitionSeason lower) {
        Moves m = playoffMoves(upper, lower);
        return Movement.apply(results.rules(upper), results.order(upper.id), results.rules(lower), results.order(lower.id), m.playoffPromoted, m.playoffRelegated);
    }

    @Transactional(readOnly = true)
    public boolean finished(Career c) { return seasons.findByCareerIdAndSeasonYearOrderByCompetitionId(c.id, c.seasonYear).stream().allMatch(s -> s.status.equals("COMPLETED")); }

    /** Opens the next season with the clubs in their new divisions. Clubs themselves are never created or removed. */
    @Transactional
    public void nextSeason(Career c) {
        Map<Integer, CompetitionSeason> old = new HashMap<>();
        for (CompetitionSeason s : seasons.findByCareerIdAndSeasonYearOrderByCompetitionId(c.id, c.seasonYear)) old.put(s.competitionId, s);
        List<Competition> all = competitions.findAll();
        Map<Integer, List<Long>> entries = new LinkedHashMap<>();
        for (Competition k : all) entries.put(k.id, new ArrayList<>(results.clubs(old.get(k.id).id)));
        for (Competition k : all) if (k.type.equals("LEAGUE") && k.lowerId != null) {
            var m = movement(old.get(k.id), old.get(k.lowerId));
            entries.get(k.id).removeAll(m.relegated());
            entries.get(k.id).addAll(m.promoted());
            entries.get(k.lowerId).removeAll(m.promoted());
            entries.get(k.lowerId).addAll(m.relegated());
        }
        c.seasonYear++;
        for (Competition k : all) start(c, k, entries.get(k.id), false);
        news.add(c, "SEASON", "The " + label(c.seasonYear) + " season is set", "New fixtures are out and clubs have moved divisions.", null);
    }

    static String ordinal(int n) { return n + (n % 100 / 10 == 1 ? "th" : switch (n % 10) { case 1 -> "st"; case 2 -> "nd"; case 3 -> "rd"; default -> "th"; }); }

    public static String words(Kind k) { StringBuilder b = new StringBuilder(); for (String w : k.name().split("_")) b.append(b.isEmpty() ? "" : " ").append(w.charAt(0)).append(w.substring(1).toLowerCase()); return b.toString(); }
}
