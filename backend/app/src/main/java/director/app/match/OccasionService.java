package director.app.match;

import director.app.data.Names;
import director.app.model.Career;
import director.app.model.Rows.FixtureRow;
import director.match.*;
import director.world.media.*;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.*;

/** Who is in charge and what the day is like. The same career and fixture always give the same answer. */
@Service
public class OccasionService {
    private final JdbcTemplate db;

    public OccasionService(JdbcTemplate db) { this.db = db; }

    /** What is stored with the match. The referee's exact habits stay hidden; the report shows what they did. */
    public record Occasion(String referee, List<String> assistants, String fourthOfficial, boolean var, int capacity, int attendance, Environment conditions, OfficiatingReport decisions) {}

    public record Setting(Officials officials, List<String> assistants, Environment environment, int capacity, int attendance) {
        Occasion with(OfficiatingReport r) { return new Occasion(officials.referee().name(), assistants, officials.fourthOfficial(), officials.var(), capacity, attendance, environment, r); }
    }

    private static final int REFEREES = 22;

    /** The country's invented referees, best first. They stay the same for the whole career. */
    static List<Officials.Referee> referees(String country, long seed) {
        var r = new SplittableRandom(seed * 53 + country.hashCode());
        Set<String> used = new HashSet<>();
        List<Officials.Referee> l = new ArrayList<>();
        for (int i = 0; i < REFEREES; i++) {
            double exp = Math.clamp(.62 + .18 * r.nextGaussian(), .15, .98);
            l.add(new Officials.Referee(Names.next(country, r, used), Math.clamp(exp + .1 * r.nextGaussian(), 0, 1), exp, 1 + .14 * r.nextGaussian(), .5 + .2 * r.nextGaussian(), 1 + .16 * r.nextGaussian(), 1 + .14 * r.nextGaussian(), 1 + .10 * r.nextGaussian()));
        }
        l.sort(Comparator.comparingDouble(x -> -x.reputation()));
        return l;
    }

    /** Rough middle of each country, for the season's weather. */
    private static final Map<String, Double> LATITUDE = Map.of("England", 52.5, "Germany", 50.5, "France", 46.5, "Italy", 43.5, "Spain", 40.0);

    public Setting setting(Career c, FixtureRow f, double importance) {
        var m = db.queryForMap("""
                select h.country, h.code hc, a.code ac, coalesce(w.mood, 0.55) mood, coalesce(w.ticket, 1) ticket, h.capacity, h.reputation hr, a.reputation ar, o.var_from_round, coalesce(k.tier, 1) tier,
                    -- Only earlier matches, so the answer is the same before and after this one is played.
                    (select avg(case when g.mine > g.theirs then 1 when g.mine = g.theirs then 1 / 3.0 else 0 end) from (select case when e.home_id = h.id then r.home_goals else r.away_goals end mine, case when e.home_id = h.id then r.away_goals else r.home_goals end theirs
                        from fixture e join match_result r on r.fixture_id = e.id join competition_season s2 on s2.id = e.season_id where s2.career_id = s.career_id and (e.home_id = h.id or e.away_id = h.id) and e.match_date < f.match_date order by e.match_date desc limit 5) g) form
                from fixture f join competition_season s on s.id = f.season_id join competition k on k.id = s.competition_id join club h on h.id = f.home_id join club a on a.id = f.away_id left join competition_officiating o on o.code = k.code left join club_state w on w.career_id = s.career_id and w.club_id = h.id where f.id = ?""", f.id());
        String country = (String) m.get("country");
        var r = new SplittableRandom((c.seed * 1_000_003L + f.id() * 7919L) ^ 0x7E57L);
        var pool = referees(country, c.seed);
        // Bigger matches and higher divisions go to the more respected referees.
        int tier = ((Number) m.get("tier")).intValue(), from = importance > .8 ? 0 : tier > 1 ? 8 : 0, to = importance > .8 ? 8 : tier > 1 ? REFEREES : 15;
        // Each referee has one match a day at most: walk through the panel by fixture.
        var referee = pool.get(from + (int) Math.floorMod(f.id() + f.round() * 3L, (long) (to - from)));
        Set<String> used = new HashSet<>(List.of(referee.name()));
        String one = Names.next(country, r, used), two = Names.next(country, r, used), fourth = Names.next(country, r, used);
        Integer var = (Integer) m.get("var_from_round");
        var officials = new Officials(referee, Math.clamp((tier > 1 ? .70 : .82) + .08 * r.nextGaussian(), .4, .98), fourth, var != null && f.round() >= var);

        int capacity = m.get("capacity") == null ? 20000 : ((Number) m.get("capacity")).intValue();
        double home = ((Number) m.get("hr")).doubleValue(), away = ((Number) m.get("ar")).doubleValue(), form = m.get("form") == null ? .45 : ((Number) m.get("form")).doubleValue();
        double mood = ((Number) m.get("mood")).doubleValue(), rivalry = Rivalries.strength((String) m.get("hc"), (String) m.get("ac"), races(c, f));
        var fans = new Supporters(mood, .5, ((Number) m.get("ticket")).doubleValue());
        double full = f.neutral() ? .97 : Math.clamp(.78 + .010 * (home - 68) + .004 * (away - 68) + .10 * (form - .45) + .08 * (importance - .5) + .06 * rivalry + .03 * r.nextGaussian(), .30, 1) * (f.neutral() ? 1 : fans.demand());
        full = Math.min(1, full);
        int attendance = (int) Math.round(capacity * full);
        int month = f.matchDate().getMonthValue();
        // Pitches wear down over the winter; richer clubs look after theirs better.
        double pitch = Math.clamp(.86 + .003 * (home - 68) - (month == 1 || month == 2 ? .10 : month == 12 || month == 3 ? .06 : 0) + .03 * r.nextGaussian(), .45, .98);
        // Clubs' pitch sizes, altitude and locations are not in the data, so those stay neutral.
        Environment e = Environment.mild().pitch(pitch, Environment.Surface.HYBRID, 105, 68).occasion(50, Environment.atmosphere(capacity, attendance, .25 + .7 * mood, rivalry, importance, form), 0)
                .onDate(LATITUDE.getOrDefault(country, 50.0), f.matchDate().getDayOfYear(), f.matchDate().toEpochDay() * 31 + f.homeId() * 7 + c.seed);
        return new Setting(officials, List.of(one, two), e, capacity, attendance);
    }

    /** Finished seasons in which the two fought for the same places. */
    private int races(Career c, FixtureRow f) {
        return db.queryForObject("select count(*) from season_history a join season_history b on b.season_id = a.season_id join competition_season s on s.id = a.season_id where s.career_id = ? and a.club_id = ? and b.club_id = ? and abs(a.final_position - b.final_position) = 1 and (least(a.final_position, b.final_position) <= 3 or a.relegated <> b.relegated)", Integer.class, c.id, f.homeId(), f.awayId());
    }

    /** 0-1, and the usual name of the match if it has one. */
    public double rivalry(Career c, FixtureRow f) {
        var k = db.queryForMap("select h.code hc, a.code ac from club h, club a where h.id = ? and a.id = ?", f.homeId(), f.awayId());
        return Rivalries.strength((String) k.get("hc"), (String) k.get("ac"), races(c, f));
    }

    /** One word for the scoreboard. */
    static MatchContext.Weather headline(Environment e) {
        return e.rain() > .25 || e.snow() > .25 ? MatchContext.Weather.RAIN : e.windMs() > 9 ? MatchContext.Weather.WIND : e.temperatureC() > 26 ? MatchContext.Weather.HEAT : MatchContext.Weather.CLEAR;
    }
}
