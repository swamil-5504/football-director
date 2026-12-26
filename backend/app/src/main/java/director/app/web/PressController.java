package director.app.web;

import director.app.world.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/careers/{careerId}")
public class PressController {
    private final CareerService careers;
    private final MediaService media;

    public PressController(CareerService careers, MediaService media) { this.careers = careers; this.media = media; }

    @GetMapping("/supporters")
    public MediaService.SupportersView supporters(@PathVariable long careerId) { return media.supporters(careers.get(careerId)); }

    public record Price(double level) {}

    @PutMapping("/supporters/ticket")
    public MediaService.SupportersView price(@PathVariable long careerId, @RequestBody Price p) { return media.price(careers.get(careerId), p.level); }

    /** 204 when no press conference is due. */
    @GetMapping("/press")
    public ResponseEntity<MediaService.Conference> press(@PathVariable long careerId) {
        var p = media.conference(careers.get(careerId));
        return p == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(p);
    }

    public record Answers(@NotNull List<MediaService.Reply> answers) {}

    @PostMapping("/press/{pressId}")
    public MediaService.Conference answer(@PathVariable long careerId, @PathVariable long pressId, @Valid @RequestBody Answers a) { return media.answer(careers.get(careerId), pressId, a.answers); }

    @GetMapping("/journalists")
    public List<Map<String, Object>> journalists(@PathVariable long careerId) { return media.journalists(careers.get(careerId)); }
}
