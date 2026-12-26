package director.world.people;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** One-to-one conversations. The same words land differently depending on who hears them, whether they are true, and trust. */
public final class Talk {
    private Talk() {}

    public enum Topic { PLAYING_TIME, FORM, TRANSFER, CONTRACT, ROLE, TRAINING, DISCIPLINE, MORALE }

    public enum Tone { SUPPORTIVE, HONEST, FIRM, PROMISE }

    /**
     * @param rating     average recent match rating; 6.7 is normal
     * @param attendance share of training completed
     * @param cards      bookings and dismissals this season per ten matches
     * @param roleFit    0-1 suitability for the assigned role
     * @param years      left on the contract
     */
    public record Facts(Status status, double rating, double attendance, double cards, double roleFit, double years) {}

    /** @param reasons why the player reacted this way, for the user */
    public record Reaction(Mind mind, double morale, String response, List<String> reasons) {}

    public static Reaction hold(Topic topic, Tone tone, Mind m, Personality p, Facts f, LocalDate today) {
        if (tone == Tone.PROMISE && topic != Topic.PLAYING_TIME) throw new IllegalArgumentException("You can only promise playing time for now");
        if (tone == Tone.PROMISE && m.promise() != null) throw new IllegalArgumentException("You have already made a promise that is still open");
        List<String> why = new ArrayList<>();
        // Whether there is something to talk about: criticism without cause is unfair, comfort without cause is empty.
        double cause = switch (topic) {
            case PLAYING_TIME -> Math.clamp((f.status().share - m.playing()) * 2.5, 0, 1);
            case FORM -> Math.clamp((6.7 - f.rating()) / .6, 0, 1);
            case TRAINING -> Math.clamp((.92 - f.attendance()) * 5 + (.45 - p.professionalism()) * 1.5, 0, 1);
            case DISCIPLINE -> Math.clamp(f.cards() / 4 + (.35 - p.discipline()), 0, 1);
            case ROLE -> Math.clamp((.62 - f.roleFit()) * 3, 0, 1);
            case CONTRACT -> Math.clamp((1.6 - f.years()) / 1.2, 0, 1);
            case TRANSFER -> Math.clamp(m.frustration() * 1.4, 0, 1);
            case MORALE -> Math.clamp(m.frustration() + (.6 - m.trust()), 0, 1);
        };
        double trust = 0, frustration = 0, morale = 0;
        Mind.Promise promise = m.promise();
        switch (tone) {
            case SUPPORTIVE -> {
                morale = .02 + .05 * cause * (1.2 - .4 * p.determination());
                trust = .012 + .02 * cause;
                frustration = -.05 * cause;
                if (cause < .15) { morale *= .4; trust = 0; why.add("There was no real problem to discuss"); }
                // Comfort does not replace minutes on the pitch.
                if (topic == Topic.PLAYING_TIME && p.ambition() > .6 && cause > .3) { frustration = 0; trust = -.01; why.add("Ambitious players want to play, not to be comforted"); }
            }
            case HONEST -> {
                double takes = .6 * p.professionalism() + .4 * p.temperament();
                trust = .015 + .05 * (takes - .35) * (.4 + cause);
                morale = cause * (.10 * (takes - .5));
                frustration = topic == Topic.PLAYING_TIME ? -.12 * cause * takes : -.03 * cause * takes;
                why.add(takes > .55 ? "Appreciates a straight answer" : takes < .4 ? "Takes honest words personally" : "Listened, without much enthusiasm");
            }
            case FIRM -> {
                double hard = .45 * p.determination() + .3 * p.professionalism() + .25 * p.temperament();
                double fair = cause - .35;
                if (fair < 0) { trust = .16 * fair * (1.5 - p.temperament()); morale = .20 * fair * (1.4 - p.temperament()); frustration = -.25 * fair * (1.3 - p.temperament()); why.add("Feels the criticism is unfair"); }
                else {
                    morale = .16 * (hard - .5);
                    trust = .08 * (hard - .5);
                    frustration = -.10 * (hard - .5);
                    why.add(hard > .55 ? "Sees it as a challenge" : hard < .45 ? "Reacts badly to criticism" : "Accepts the point");
                }
                if (m.trust() < .35) { trust -= .03; why.add("Already has little trust in you"); }
            }
            case PROMISE -> {
                // A manager who has lost trust is not believed.
                double believed = Math.clamp((m.trust() - .2) * 1.8, 0, 1);
                frustration = -(.15 + .30 * m.frustration()) * believed;
                morale = .06 * believed;
                promise = new Mind.Promise(today.plusDays(56), Math.min(f.status().share, Math.max(m.playing() + .15, f.status().share * .85)), m.playing(), 0);
                why.add(believed > .6 ? "Believes you and expects to see it" : believed > .25 ? "Will wait and see whether you mean it" : "Does not believe you");
            }
        }
        if (m.lastTalk() != null && m.lastTalk().plusDays(14).isAfter(today)) {
            // Constant talking wears off, whatever the tone.
            morale = Math.min(morale, morale * .3);
            trust = Math.min(trust, trust * .3) - .005;
            frustration *= frustration < 0 ? .4 : 1;
            why.add("You spoke only recently");
        }
        double net = 2 * trust + morale - frustration;
        String response = net > .06 ? "The conversation went well." : net < -.03 ? "The conversation made things worse." : "The conversation changed little.";
        return new Reaction(new Mind(m.trust() + trust, m.frustration() + frustration, m.playing(), promise, today), morale, response, List.copyOf(why));
    }
}
