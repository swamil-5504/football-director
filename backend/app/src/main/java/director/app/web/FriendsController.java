package director.app.web;

import director.app.world.*;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Map;

/** Two to four people managing clubs in the same world. */
@RestController
@RequestMapping("/api")
public class FriendsController {
    static final String COOKIE = "fd_seat";
    private final CareerService careers;

    public FriendsController(CareerService careers) { this.careers = careers; }

    public record Join(@NotBlank @Size(max = 20) String code, @NotBlank @Size(max = 60) String manager, @NotBlank @Size(max = 60) String nationality, @NotBlank String style, @NotNull(message = "is missing. Choose a club first") Long clubId) {}

    /** Who invites, and the clubs to choose from. */
    @GetMapping("/friends/clubs")
    public CareerService.Invitation clubs(@RequestParam String code) { return careers.invitation(code); }

    /** In a browser the key goes into a cookie that scripts cannot read. */
    @PostMapping("/friends/join")
    public Map<String, Object> join(@Valid @RequestBody Join j, HttpServletResponse out) {
        var x = careers.join(j.code, j.manager, j.nationality, j.style, j.clubId);
        // A phone is known by its own key.
        if (Seats.device() == null) out.addHeader(HttpHeaders.SET_COOKIE, ResponseCookie.from(COOKIE, x.key()).httpOnly(true).sameSite("Strict").path("/").maxAge(Duration.ofDays(400)).build().toString());
        return Map.of("careerId", x.careerId(), "clubId", x.clubId(), "club", x.club());
    }

    @GetMapping("/careers/{id}/friends")
    public CareerService.Table table(@PathVariable long id) { return careers.table(careers.get(id)); }

    public record Places(int places) {}

    @PutMapping("/careers/{id}/friends/places")
    public CareerService.Table places(@PathVariable long id, @RequestBody Places p) { return careers.places(id, p.places); }

    public record Away(long clubId, boolean away) {}

    @PutMapping("/careers/{id}/friends/away")
    public CareerService.Table away(@PathVariable long id, @RequestBody Away a) { return careers.away(careers.get(id), a.clubId, a.away); }
}
