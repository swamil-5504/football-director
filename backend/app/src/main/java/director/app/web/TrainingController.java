package director.app.web;

import director.app.world.*;
import director.domain.*;
import director.world.training.*;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/careers/{careerId}/training")
public class TrainingController {
    private final CareerService careers;
    private final TrainingService training;

    public TrainingController(CareerService careers, TrainingService training) { this.careers = careers; this.training = training; }

    /** Next week's plan, every player's load and readiness, and how well the team can carry out the tactic. */
    @GetMapping
    public TrainingService.View view(@PathVariable long careerId) { return training.view(careers.get(careerId)); }

    @PutMapping("/days/{day}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void choose(@PathVariable long careerId, @PathVariable LocalDate day, @RequestBody List<Session> sessions) { training.choose(careers.get(careerId), day, sessions); }

    /** Hands the day back to the coaches. */
    @DeleteMapping("/days/{day}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@PathVariable long careerId, @PathVariable LocalDate day) { training.choose(careers.get(careerId), day, null); }

    /** Everything is optional; an empty plan returns the player to normal training. */
    public record Plan(Role role, Position newPosition, List<Attr> attributes, Boolean weakFoot, String trait, Boolean mentor, Double rest) {}

    @PutMapping("/players/{playerId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void develop(@PathVariable long careerId, @PathVariable long playerId, @RequestBody Plan p) {
        training.develop(careers.get(careerId), playerId, new DevelopmentPlan(p.role, p.newPosition, p.attributes == null ? List.of() : p.attributes, Boolean.TRUE.equals(p.weakFoot), p.trait, Boolean.TRUE.equals(p.mentor), p.rest == null ? 0 : p.rest));
    }
}
