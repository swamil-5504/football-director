package director.world.market;

import director.world.people.Personality;
import director.world.people.Status;

import java.util.*;

/** What a player thinks of a move. Money is one reason among several, and how much each counts depends on character. */
public final class Motivation {
    private Motivation() {}

    /** @param fairWage what someone this good normally earns */
    public record Player(Personality character, int age, double ability, double potential, String nationality, double fairWage, Status expects) {}

    /**
     * @param reputation on the same scale as player ability
     * @param manager    0-1 reputation of the manager
     * @param fit        0-1 suitability for the club's way of playing
     */
    public record Club(double reputation, int tier, String country, double manager, double fit) {}

    public record Reason(String text, double value) {}

    /** @param total around 0 is indifferent, .3 keen, -.3 clearly not interested */
    public record View(double total, List<Reason> reasons) {
        public Optional<Reason> worst() { return reasons.stream().filter(r -> r.value < -.03).min(Comparator.comparingDouble(Reason::value)); }
        public Optional<Reason> best() { return reasons.stream().filter(r -> r.value > .03).max(Comparator.comparingDouble(Reason::value)); }
    }

    private static final Map<String, Set<String>> HOME = home();

    private static Map<String, Set<String>> home() {
        var m = new HashMap<>(Map.of("England", Set.of("England", "Scotland", "Wales", "Northern Ireland", "Ireland", "Republic of Ireland", "United States", "Canada", "Australia", "New Zealand", "Jamaica", "Nigeria", "Ghana"),
            "Germany", Set.of("Germany", "Austria", "Switzerland", "Liechtenstein", "Luxembourg"),
            "Spain", Set.of("Spain", "Argentina", "Uruguay", "Colombia", "Chile", "Mexico", "Ecuador", "Paraguay", "Peru", "Venezuela", "Bolivia", "Costa Rica", "Panama", "Honduras", "Dominican Republic", "Cuba"),
            "Italy", Set.of("Italy", "San Marino", "Switzerland"),
            "France", Set.of("France", "Belgium", "Switzerland", "Luxembourg", "Senegal", "Ivory Coast", "Mali", "Cameroon", "Guinea", "Burkina Faso", "DR Congo", "Congo", "Gabon", "Togo", "Benin", "Algeria", "Morocco", "Tunisia", "Haiti", "Martinique", "Guadeloupe")));
        m.put("Netherlands", Set.of("Belgium", "Suriname", "Curaçao", "Aruba"));
        m.put("Belgium", Set.of("Netherlands", "France", "Suriname", "Luxembourg", "Senegal", "Ivory Coast", "Mali", "Cameroon", "Guinea", "DR Congo", "Burkina Faso"));
        m.put("Portugal", Set.of("Brazil", "Angola", "Mozambique", "Cape Verde", "Guinea-Bissau", "São Tomé and Príncipe", "East Timor"));
        m.put("Scotland", m.get("England"));
        m.put("Austria", m.get("Germany"));
        m.put("Switzerland", Set.of("Germany", "Austria", "Liechtenstein", "France", "Italy", "Luxembourg"));
        m.put("Greece", Set.of("Cyprus"));
        m.put("Turkey", Set.of("Azerbaijan", "Northern Cyprus"));
        for (String n : List.of("Denmark", "Norway", "Sweden")) m.put(n, Set.of("Denmark", "Norway", "Sweden", "Iceland", "Faroe Islands", "Finland"));
        m.put("Czech Republic", Set.of("Slovakia"));
        m.put("Croatia", Set.of("Bosnia and Herzegovina", "Serbia", "Montenegro", "Slovenia", "North Macedonia"));
        return Map.copyOf(m);
    }

    /** Whether someone from there speaks the country's language. */
    public static boolean speaks(String nationality, String country) { return nationality.equals(country) || HOME.getOrDefault(country, Set.of()).contains(nationality); }

    public static View of(Player p, Club c, double weekly, Status role) {
        Personality q = p.character;
        List<Reason> l = new ArrayList<>();
        double money = Math.clamp(Math.log(weekly / p.fairWage) / .5, -1.4, 1.2) * .30;
        l.add(new Reason(money > 0 ? "The wages are attractive" : "The wages are too low", money));
        double play = Math.clamp((role.share - p.expects.share) / .4, -1, .6) * (.20 + .14 * q.ambition());
        l.add(new Reason(play > 0 ? "Would play an important role" : "Would play less than expected", play));
        double level = Math.clamp((c.reputation - p.ability) / 10, -1.2, 1) * (.10 + .30 * q.ambition());
        l.add(new Reason(level > 0 ? "It is a step up" : "The club is not at the right level", level));
        if (c.tier > 1) l.add(new Reason("Wants to play in a top division", -.18 * q.ambition() * Math.clamp((p.ability - 62) / 8, 0, 1)));
        double fit = Math.clamp((c.fit - .6) / .4, -1, 1) * .10;
        l.add(new Reason(fit > 0 ? "The style of play suits the player" : "The style of play does not suit the player", fit));
        l.add(speaks(p.nationality, c.country) ? new Reason("Feels at home in the country", .06) : new Reason("Worried about settling in a new country", -.14 * (1 - q.adaptability())));
        double boss = (c.manager - .5) * .14;
        l.add(new Reason(boss > 0 ? "Wants to work with the manager" : "Has doubts about the manager", boss));
        if (p.age <= 23 && p.potential - p.ability > 4) l.add(new Reason(role.share >= .5 ? "Sees a chance to develop" : "Fears for the next step of a young career", role.share >= .5 ? .10 : -.08));
        return new View(l.stream().mapToDouble(Reason::value).sum(), List.copyOf(l));
    }

    /** Pull of the present club: loyalty and trust hold a player, frustration pushes. */
    public static double attachment(Personality q, double trust, double frustration, double yearsThere) { return .22 * q.loyalty() + .25 * (trust - .5) + .06 * Math.min(1, yearsThere / 4) - .55 * frustration; }
}
