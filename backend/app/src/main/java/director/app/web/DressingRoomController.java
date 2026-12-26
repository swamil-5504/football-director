package director.app.web;

import director.app.world.*;
import director.world.people.Talk;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/careers/{careerId}/dressing-room")
public class DressingRoomController {
    private final CareerService careers;
    private final PeopleService people;

    public DressingRoomController(CareerService careers, PeopleService people) { this.careers = careers; this.people = people; }

    @GetMapping
    public PeopleService.View view(@PathVariable long careerId) { return people.view(careers.get(careerId)); }

    public record TalkRequest(@NotNull Long playerId, @NotNull Talk.Topic topic, @NotNull Talk.Tone tone) {}

    @PostMapping("/talks")
    public PeopleService.Answer talk(@PathVariable long careerId, @Valid @RequestBody TalkRequest t) { return people.talk(careers.get(careerId), t.playerId, t.topic, t.tone); }
}
