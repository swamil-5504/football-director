package director.app.world;

import director.app.Json;
import director.app.model.*;
import director.app.model.Repositories.Tactics;
import director.domain.Tactic;
import director.world.squad.*;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

/** Puts the user in charge of a club: a first tactic, training and the dressing room. */
@Service
public class Appointments {
    private final SquadService squads;
    private final Tactics tactics;
    private final TrainingService training;
    private final PeopleService people;
    private final Json json;

    public Appointments(SquadService squads, Tactics tactics, TrainingService training, PeopleService people, Json json) { this.squads = squads; this.tactics = tactics; this.training = training; this.people = people; this.json = json; }

    /** @param familiarity how well the squad knows the suggested tactic; low when a new manager arrives during a career */
    Tactic install(Career c, double familiarity) {
        List<SquadPlayer> squad = squads.squad(c.id, c.clubId, c.today);
        Tactic t = ManagerBrain.baseTactic(ManagerBrain.Philosophy.valueOf(c.style), squad);
        var pick = SquadSelector.select(t, squad);
        for (UserTactic o : tactics.findBySeatIdOrderById(c.seat)) { tactics.delete(o); }
        tactics.flush();
        UserTactic ut = new UserTactic();
        ut.careerId = c.id;
        ut.seatId = c.seat;
        ut.name = "First choice";
        ut.active = true;
        ut.tactic = json.write(new Tactic("First choice", t.formation(), t.slots(), t.instructions()));
        ut.starters = pick.starters().stream().map(SquadPlayer::id).toArray(Long[]::new);
        ut.bench = pick.bench().stream().map(SquadPlayer::id).toArray(Long[]::new);
        ut.familiarity = BigDecimal.valueOf(familiarity);
        tactics.saveAndFlush(ut);
        training.begin(c, ut, familiarity);
        people.begin(c);
        return t;
    }
}
