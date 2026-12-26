package director.app.web;

import director.app.world.*;
import director.tactics.setpieces.SetPiecePlan;

import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/careers/{careerId}/set-pieces")
public class SetPieceController {
    private final CareerService careers;
    private final SetPieceService setPieces;

    public SetPieceController(CareerService careers, SetPieceService setPieces) { this.careers = careers; this.setPieces = setPieces; }

    @GetMapping
    public SetPiecePlan get(@PathVariable long careerId) { return setPieces.plan(careers.get(careerId)); }

    /** How well each of the user's players suits the armband and each kind of dead ball. */
    @GetMapping("/candidates")
    public java.util.List<SetPieceService.Candidate> candidates(@PathVariable long careerId) { return setPieces.candidates(careers.get(careerId)); }

    /** Lists that are left out stay as they are; empty lists of players let the coaches choose. */
    @PutMapping
    public SetPiecePlan put(@PathVariable long careerId, @RequestBody SetPieceService.Change change) { return setPieces.change(careers.get(careerId), change); }
}
