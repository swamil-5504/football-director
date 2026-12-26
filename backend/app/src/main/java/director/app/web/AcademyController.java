package director.app.web;

import director.app.world.*;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/careers/{careerId}/academy")
public class AcademyController {
    private final CareerService careers;
    private final AcademyService academy;

    public AcademyController(CareerService careers, AcademyService academy) { this.careers = careers; this.academy = academy; }

    @GetMapping
    public AcademyService.View view(@PathVariable long careerId) { return academy.view(careers.get(careerId)); }

    public record Settings(boolean assistant) {}

    @PutMapping
    public AcademyService.View settings(@PathVariable long careerId, @RequestBody Settings s) { return academy.assistant(careers.get(careerId), s.assistant); }

    @PostMapping("/extension")
    public AcademyService.View extend(@PathVariable long careerId) { return academy.extend(careers.get(careerId)); }

    public record Offer(int wage, int years) {}

    @PostMapping("/{prospectId}/contract")
    public AcademyService.Answer sign(@PathVariable long careerId, @PathVariable long prospectId, @RequestBody Offer o) { return academy.sign(careers.get(careerId), prospectId, o.wage, o.years); }

    @PostMapping("/{prospectId}/promotion")
    public Map<String, Long> promote(@PathVariable long careerId, @PathVariable long prospectId) { return Map.of("playerId", academy.promote(careers.get(careerId), prospectId)); }

    @DeleteMapping("/{prospectId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void release(@PathVariable long careerId, @PathVariable long prospectId) { academy.release(careers.get(careerId), prospectId); }
}
