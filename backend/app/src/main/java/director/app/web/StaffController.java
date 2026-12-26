package director.app.web;

import director.app.world.*;
import director.world.staff.Employee.Answer;

import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/careers/{careerId}/staff")
public class StaffController {
    private final CareerService careers;
    private final StaffService staff;

    public StaffController(CareerService careers, StaffService staff) { this.careers = careers; this.staff = staff; }

    @GetMapping
    public StaffService.View view(@PathVariable long careerId) { return staff.view(careers.get(careerId)); }

    public record Offer(int wage, int years) {}

    /** For someone available as well as for a renewal. */
    @PostMapping("/{staffId}/offer")
    public Answer offer(@PathVariable long careerId, @PathVariable long staffId, @RequestBody Offer o) { return staff.offer(careers.get(careerId), staffId, o.wage, o.years); }

    @DeleteMapping("/{staffId}")
    public Map<String, Long> dismiss(@PathVariable long careerId, @PathVariable long staffId) { return Map.of("settlement", staff.dismiss(careers.get(careerId), staffId)); }
}
