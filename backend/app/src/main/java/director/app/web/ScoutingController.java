package director.app.web;

import director.analytics.scouting.Move;
import director.app.world.*;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/careers/{careerId}/scouting/{fixtureId}")
public class ScoutingController {
    private final CareerService careers;
    private final ScoutingService scouting;

    public ScoutingController(CareerService careers, ScoutingService scouting) { this.careers = careers; this.scouting = scouting; }

    @GetMapping
    public ScoutingService.View view(@PathVariable long careerId, @PathVariable long fixtureId) { return scouting.view(careers.get(careerId), fixtureId); }

    /** @param markPlayer opposing player to mark tightly, or null */
    public record Prepare(List<Move> moves, Long markPlayer) {}

    @PutMapping("/plan")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void prepare(@PathVariable long careerId, @PathVariable long fixtureId, @RequestBody Prepare p) { scouting.prepare(careers.get(careerId), fixtureId, p.moves == null ? List.of() : p.moves, p.markPlayer); }

    /** What the preparation got right and wrong. */
    @GetMapping("/review")
    public ScoutingService.Reviewed review(@PathVariable long careerId, @PathVariable long fixtureId) { return scouting.review(careers.get(careerId), fixtureId); }
}
