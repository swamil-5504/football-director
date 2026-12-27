package director.app.web;

import director.app.world.*;
import director.world.manager.Board;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/careers/{careerId}")
public class ManagerController {
    private final CareerService careers;
    private final ManagerService managers;
    private final ResultService results;

    public ManagerController(CareerService careers, ManagerService managers, ResultService results) { this.careers = careers; this.managers = managers; this.results = results; }

    @GetMapping("/managers")
    public List<ManagerService.Profile> managers(@PathVariable long careerId) { return managers.managers(careers.get(careerId)); }

    @GetMapping("/managers/{managerId}/history")
    public List<Map<String, Object>> history(@PathVariable long careerId, @PathVariable long managerId) { return managers.history(careers.get(careerId), managerId); }

    /** What the opposing manager had prepared for you; only after the match. */
    @GetMapping("/managers/plans/{fixtureId}")
    public ManagerService.RivalPlan plan(@PathVariable long careerId, @PathVariable long fixtureId) { return managers.rivalPlan(careers.get(careerId), results.fixture(fixtureId)); }

    @GetMapping("/clubs/{clubId}/identity")
    public Board.Identity identity(@PathVariable long careerId, @PathVariable long clubId) { return managers.identityOf(careers.get(careerId), clubId); }

    @GetMapping("/trends")
    public List<Map<String, Object>> trends(@PathVariable long careerId) { return managers.trends(careers.get(careerId)); }

    /** The user's own standing. */
    @GetMapping("/job")
    public ManagerService.MyJob job(@PathVariable long careerId) { return managers.job(careers.get(careerId)); }

    /** What this manager has won, latest first. */
    @GetMapping("/trophies")
    public List<Map<String, Object>> trophies(@PathVariable long careerId) { return managers.trophies(careers.get(careerId)); }

    @GetMapping("/offers")
    public List<Map<String, Object>> offers(@PathVariable long careerId) { return managers.offers(careers.get(careerId)); }

    @GetMapping("/vacancies")
    public List<Map<String, Object>> vacancies(@PathVariable long careerId) { return managers.vacancies(careers.get(careerId)); }

    @PostMapping("/vacancies/{clubId}/application")
    public ManagerService.Reply apply(@PathVariable long careerId, @PathVariable long clubId) { return managers.apply(careers.get(careerId), clubId); }

    @PostMapping("/vacancies/{clubId}/acceptance")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void accept(@PathVariable long careerId, @PathVariable long clubId) { managers.accept(careers.get(careerId), clubId); }
}
