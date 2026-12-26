package director.world.market;

import java.util.Locale;
import java.util.Optional;
import java.util.SplittableRandom;

/** What gets into the papers. Every story comes from a real step in a deal, but details are missing or imprecise. */
public final class Rumour {
    private Rumour() {}

    public enum Stage { MONITORING, ENQUIRY, OFFER, NEGOTIATION, AGREEMENT, COMPLETED, COLLAPSED }

    /** @param certainty 0-1 as far as readers can tell */
    public record Story(Stage stage, String title, String body, double certainty) {}

    /**
     * @param fame 0-1 how interesting the player and clubs are
     * @param fee  the real amount, 0 if there is none yet; only an estimate is ever printed
     */
    public static Optional<Story> leak(Stage s, String player, String buyer, String seller, long fee, double fame, SplittableRandom r) {
        double chance = switch (s) { case MONITORING -> .10; case ENQUIRY -> .18; case OFFER -> .45; case NEGOTIATION -> .55; case AGREEMENT -> .8; case COLLAPSED -> .4; case COMPLETED -> 1; };
        if (r.nextDouble() > chance * (.25 + .75 * fame)) return Optional.empty();
        double sure = switch (s) { case MONITORING -> .25; case ENQUIRY -> .35; case OFFER -> .6; case NEGOTIATION -> .7; case AGREEMENT -> .9; default -> 1; };
        // Early on, reporters often do not know which club it is.
        boolean named = r.nextDouble() < sure + .25;
        String who = named ? buyer : "A club", price = fee <= 0 ? "" : " A fee of around " + about(fee * (1 + .15 * r.nextGaussian())) + " is mentioned.";
        return Optional.of(switch (s) {
            case MONITORING -> new Story(s, who + " watching " + player, "Scouts have reportedly seen the player several times. There has been no contact.", sure);
            case ENQUIRY -> new Story(s, who + " ask about " + player, seller + " are said to have received a first enquiry.", sure);
            case OFFER -> new Story(s, who + " make an offer for " + player, "An offer is understood to have reached " + seller + "." + price, sure);
            case NEGOTIATION -> new Story(s, player + " in talks with " + (named ? buyer : "another club"), "The clubs have found common ground, and personal terms are being discussed.", sure);
            case AGREEMENT -> new Story(s, player + " close to joining " + buyer, "All sides are reported to agree. Only the paperwork is missing." + price, sure);
            case COMPLETED -> new Story(s, buyer + " sign " + player, "The clubs have confirmed the move from " + seller + ".", 1);
            case COLLAPSED -> new Story(s, "Move for " + player + " falls through", "Talks with " + (named ? buyer : "an interested club") + " have ended.", .8);
        });
    }

    /** Two leading digits at most. */
    static String about(double v) {
        if (v < 950_000) return "€" + Math.max(50, Math.round(v / 50_000) * 50) + "k";
        return v < 9.5e6 ? String.format(Locale.ROOT, "€%.1fm", Math.round(v / 5e5) * .5) : "€" + Math.round(v / (v > 4e7 ? 5e6 : 1e6)) * (v > 4e7 ? 5 : 1) + "m";
    }
}
