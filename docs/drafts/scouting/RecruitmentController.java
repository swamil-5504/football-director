package director.app.web;

import director.app.world.*;
import director.world.scout.Brief;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/careers/{careerId}/recruitment")
public class RecruitmentController {
    private final CareerService careers;
    private final RecruitmentService recruitment;

    public RecruitmentController(CareerService careers, RecruitmentService recruitment) { this.careers = careers; this.recruitment = recruitment; }

    @GetMapping
    public RecruitmentService.View view(@PathVariable long careerId) { return recruitment.view(careers.get(careerId)); }

    @PutMapping("/scouts/{staffId}/search")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void search(@PathVariable long careerId, @PathVariable long staffId, @RequestBody Brief b) { recruitment.search(careers.get(careerId), staffId, b); }

    @PutMapping("/scouts/{staffId}/player/{playerId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void watch(@PathVariable long careerId, @PathVariable long staffId, @PathVariable long playerId) { recruitment.watch(careers.get(careerId), staffId, playerId); }

    @DeleteMapping("/scouts/{staffId}/assignment")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void rest(@PathVariable long careerId, @PathVariable long staffId) { recruitment.rest(careers.get(careerId), staffId); }

    @DeleteMapping("/reports/{playerId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void dismiss(@PathVariable long careerId, @PathVariable long playerId) { recruitment.dismiss(careers.get(careerId), playerId); }
}
