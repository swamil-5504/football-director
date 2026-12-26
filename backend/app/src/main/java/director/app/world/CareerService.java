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
    private final Json json;

    public CareerService(JdbcTemplate db, Careers careers, Clubs clubs, SeasonService seasons, SquadService squads, Tactics tactics, NewsService news, TrainingService training, PeopleService people, MarketService market, Json json) {
        this.db = db; this.careers = careers; this.clubs = clubs; this.seasons = seasons; this.squads = squads; this.tactics = tactics; this.news = news; this.training = training; this.people = people; this.market = market; this.json = json;
    }

    public Career get(long id) { return careers.findById(id).orElseThrow(() -> ApiException.notFound("Career")); }

    @Transactional
    public Career create(String name, String manager, String nationality, String style, long clubId, Long seed) {
        Club club = clubs.findById(clubId).orElseThrow(() -> ApiException.notFound("Club"));
        ManagerBrain.Philosophy ph = ManagerBrain.Philosophy.valueOf(style);
        Career c = new Career();
        c.name = name == null || name.isBlank() ? club.name : name.trim();
        c.managerName = manager.trim();
        c.managerNationality = nationality.trim();
        c.style = ph.name();
        c.clubId = clubId;
        c.seasonYear = db.queryForObject("select extract(year from min(match_date)) from initial_fixture", Integer.class);
        c.today = db.queryForObject("select min(match_date) from initial_fixture", LocalDate.class).minusDays(10);
        c.seed = seed == null ? System.nanoTime() & 0xFFFFFFFFL : seed;
        careers.saveAndFlush(c);
        // Wages and values are estimates from ability, age and potential.
        db.update("""
                insert into career_player (career_id, player_id, club_id, shirt, attributes, ability, potential, contract_until, wage, value)
                select ?, p.id, p.club_id, p.shirt, p.attributes, p.ability, p.potential, make_date(? + 1 + (p.id % 4)::int, 6, 30),
                       (round((1200 * exp((p.ability - 55) * 0.142))::numeric / 100) * 100)::int,
                       (round((250000 * exp((p.ability * 0.7 + p.potential * 0.3 - 55) * 0.20) * case when p.dob < make_date(? - 31, 7, 1) then 0.35 when p.dob < make_date(? - 28, 7, 1) then 0.75 else 1 end)::numeric / 50000) * 50000)::bigint
                from player p""", c.id, c.seasonYear, c.seasonYear, c.seasonYear);
        db.query("select c.id, percent_rank() over (partition by e.competition_id order by c.reputation) pr from club c join initial_entry e on e.club_id = c.id join competition k on k.id = e.competition_id and k.type = 'LEAGUE'", rs -> {
            db.update("insert into club_state values (?, ?, ?)", c.id, rs.getLong(1), ManagerBrain.philosophy(rs.getLong(1) * 7 + c.seed % 1000, rs.getDouble(2)).name());
        });
        seasons.startFirst(c);
        market.begin(c);
        List<SquadPlayer> squad = squads.squad(c.id, clubId, c.today);
        Tactic t = ManagerBrain.baseTactic(ph, squad);
        var pick = SquadSelector.select(t, squad);
        UserTactic ut = new UserTactic();
        ut.careerId = c.id;
        ut.name = "First choice";
        ut.active = true;
        ut.tactic = json.write(new Tactic("First choice", t.formation(), t.slots(), t.instructions()));
        ut.starters = pick.starters().stream().map(SquadPlayer::id).toArray(Long[]::new);
        ut.bench = pick.bench().stream().map(SquadPlayer::id).toArray(Long[]::new);
        ut.familiarity = new BigDecimal("0.75");
        tactics.save(ut);
        training.begin(c, ut, .75);
        people.begin(c);
        news.add(c, "CLUB", c.managerName + " takes charge of " + club.name, "Your assistant has suggested a " + t.formation() + " based on the squad and your preferred style. Review it before the first match.", null);
        return c;
    }

    @Transactional
    public void delete(long id) { get(id); db.update("delete from career where id = ?", id); }

    @Transactional
    public void touch(long id) { db.update("update career set played_at = ? where id = ?", java.sql.Timestamp.from(Instant.now()), id); }
}
