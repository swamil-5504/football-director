package director.app.web;

import director.analytics.PlayerProfile;
import director.app.model.Career;
import director.app.world.*;
import director.domain.Role;

import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/careers/{careerId}/analytics")
public class AnalyticsController {
    private final CareerService careers;
    private final AnalyticsService analytics;

    public AnalyticsController(CareerService careers, AnalyticsService analytics) { this.careers = careers; this.analytics = analytics; }

    private static int or(Integer v, int otherwise) { return v == null ? otherwise : v; }

    /** Season metrics with league ranks, match-by-match form, and advice with its evidence. */
    @GetMapping("/team")
    public AnalyticsService.TeamView team(@PathVariable long careerId, @RequestParam(required = false) Long club, @RequestParam(required = false) Integer season) {
        Career c = careers.get(careerId);
        return analytics.team(c, club == null ? c.clubId : club, or(season, c.seasonYear));
    }

    /** Recruitment search. Percentiles always compare players of the same position group. */
    @GetMapping("/players")
    public List<AnalyticsService.Row> players(@PathVariable long careerId, @RequestParam(required = false) PlayerProfile.Group group, @RequestParam(required = false) Integer competition, @RequestParam(required = false) Integer minAge, @RequestParam(required = false) Integer maxAge,
                                              @RequestParam(required = false) Double minPotential, @RequestParam(required = false) Role role, @RequestParam(required = false) Long similarTo, @RequestParam(required = false) Integer from, @RequestParam(required = false) Integer to,
                                              @RequestParam(defaultValue = "450") int minutes, @RequestParam(required = false) String sort, @RequestParam(defaultValue = "50") int limit) {
        Career c = careers.get(careerId);
        return analytics.players(c, new AnalyticsService.Filter(group, competition, minAge, maxAge, minPotential, role, similarTo, or(from, or(to, c.seasonYear)), or(to, c.seasonYear), minutes, sort, limit));
    }

    @GetMapping("/compare")
    public List<AnalyticsService.Compared> compare(@PathVariable long careerId, @RequestParam List<Long> players, @RequestParam(required = false) Integer from, @RequestParam(required = false) Integer to) {
        Career c = careers.get(careerId);
        return analytics.compare(c, players, or(from, c.seasonYear), or(to, c.seasonYear));
    }

    @GetMapping("/maps")
    public AnalyticsService.Maps maps(@PathVariable long careerId, @RequestParam(required = false) Integer season, @RequestParam(required = false) Long player) {
        Career c = careers.get(careerId);
        return analytics.maps(c, or(season, c.seasonYear), player);
    }
}
