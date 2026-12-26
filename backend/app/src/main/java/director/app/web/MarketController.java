package director.app.web;

import director.app.world.*;
import director.domain.Position;
import director.world.market.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api/careers/{careerId}")
public class MarketController {
    private final CareerService careers;
    private final MarketService market;
    private final RegistrationService registration;

    public MarketController(CareerService careers, MarketService market, RegistrationService registration) { this.careers = careers; this.market = market; this.registration = registration; }

    /** Budgets, window, own deals, loans and rumours. */
    @GetMapping("/market")
    public MarketService.View view(@PathVariable long careerId) { return market.view(careers.get(careerId)); }

    @GetMapping("/market/players")
    public List<MarketService.Person> search(@PathVariable long careerId, @RequestParam(required = false) String text, @RequestParam(required = false) Set<Position> position, @RequestParam(required = false) Integer minAge, @RequestParam(required = false) Integer maxAge,
                                             @RequestParam(required = false) Double minAbility, @RequestParam(required = false) Double minPotential, @RequestParam(required = false) Long maxValue, @RequestParam(required = false) Integer maxWage, @RequestParam(required = false) LocalDate contractBefore,
                                             @RequestParam(defaultValue = "false") boolean listed, @RequestParam(required = false) String on, @RequestParam(defaultValue = "false") boolean free, @RequestParam(defaultValue = "ABILITY") MarketService.Order order) {
        return market.search(careers.get(careerId), new MarketService.Search(text, position == null ? Set.of() : position, minAge, maxAge, minAbility, minPotential, maxValue, maxWage, contractBefore, listed, on, free, order));
    }

    @GetMapping("/market/players/{playerId}")
    public MarketService.Assessment assess(@PathVariable long careerId, @PathVariable long playerId) { return market.assess(careers.get(careerId), playerId); }

    /** Give either an offer or a loan; neither for a free agent. */
    public record Bid(@NotNull Long playerId, Sale.Offer offer, Loan loan) {}

    @PostMapping("/market/bids")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> bid(@PathVariable long careerId, @Valid @RequestBody Bid b) { return Map.of("dealId", market.bid(careers.get(careerId), b.playerId, b.offer, b.loan)); }

    @PostMapping("/market/deals/{dealId}/terms")
    public Talks.Answer terms(@PathVariable long careerId, @PathVariable long dealId, @RequestBody Contract offer) { return market.terms(careers.get(careerId), dealId, offer); }

    public record Reply(@NotNull MarketService.Reply reply, Long asking) {}

    @PostMapping("/market/deals/{dealId}/reply")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reply(@PathVariable long careerId, @PathVariable long dealId, @Valid @RequestBody Reply r) { market.reply(careers.get(careerId), dealId, r.reply, r.asking); }

    @DeleteMapping("/market/deals/{dealId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@PathVariable long careerId, @PathVariable long dealId) { market.withdraw(careers.get(careerId), dealId); }

    public record Listing(@NotNull String listed) {}

    @PutMapping("/market/listings/{playerId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void list(@PathVariable long careerId, @PathVariable long playerId, @Valid @RequestBody Listing l) { market.list(careers.get(careerId), playerId, l.listed); }

    @PostMapping("/market/loans/{playerId}/recall")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void recall(@PathVariable long careerId, @PathVariable long playerId) { market.recall(careers.get(careerId), playerId); }

    @GetMapping("/contracts/{playerId}")
    public MarketService.Renewal demand(@PathVariable long careerId, @PathVariable long playerId) { return market.renewalDemand(careers.get(careerId), playerId); }

    @PostMapping("/contracts/{playerId}")
    public Talks.Answer renew(@PathVariable long careerId, @PathVariable long playerId, @RequestBody Contract offer) { return market.renew(careers.get(careerId), playerId, offer); }

    @GetMapping("/finances")
    public List<Map<String, Object>> ledger(@PathVariable long careerId) { return market.ledger(careers.get(careerId)); }

    @GetMapping("/registration")
    public RegistrationService.View registered(@PathVariable long careerId) { return registration.view(careers.get(careerId)); }

    /** @param players everyone to register, or null to leave it to the staff */
    public record Listed(List<Long> players) {}

    @PutMapping("/registration")
    public RegistrationService.View register(@PathVariable long careerId, @RequestBody Listed l) { return registration.choose(careers.get(careerId), l.players); }
}
