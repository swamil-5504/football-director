package director.world.market;

import java.time.LocalDate;
import java.util.*;

/** Squad registration. Every number comes from the competition's own configuration. */
public final class Registration {
    private Registration() {}

    /** @param from and to as MM-dd, both days included */
    public record Window(String from, String to) {
        boolean open(LocalDate d) { String x = String.format("%02d-%02d", d.getMonthValue(), d.getDayOfMonth()); return x.compareTo(from) >= 0 && x.compareTo(to) <= 0; }
    }

    /**
     * Zero means no such rule.
     *
     * @param squad      most players over the age limit
     * @param exemptAge  younger players need no place: 21 means aged 21 or under when the season starts
     * @param otherMax   most registered players who are not homegrown
     * @param homegrown  at least this many homegrown players at the club
     * @param nationals  at least this many players of the country at the club
     * @param permit     points a foreign player needs for a work permit
     * @param loansIn    most players on loan at once
     */
    public record Rules(int squad, int exemptAge, int otherMax, int homegrown, int nationals, int permit, int loansIn, List<Window> windows) {
        public static final Rules NONE = new Rules(0, 0, 0, 0, 0, 0, 0, List.of(new Window("07-01", "09-01"), new Window("01-01", "02-02")));

        public boolean open(LocalDate d) { return windows.stream().anyMatch(w -> w.open(d)); }

        /** Days until the open window closes, or -1. */
        public int daysLeft(LocalDate d) {
            if (!open(d)) return -1;
            int n = 0;
            while (open(d.plusDays(n + 1))) n++;
            return n;
        }
    }

    /** @param age at the start of the season, @param homegrown trained in the country, @param national of the country */
    public record Person(long id, String name, int age, boolean homegrown, boolean national, double rating, boolean keeper) {}

    private static boolean exempt(Rules r, Person p) { return r.exemptAge > 0 && p.age <= r.exemptAge; }

    /** What is wrong with a list, in plain words; empty if it can be submitted. */
    public static List<String> problems(Rules r, List<Person> list) {
        List<String> out = new ArrayList<>();
        var senior = list.stream().filter(p -> !exempt(r, p)).toList();
        if (r.squad > 0 && senior.size() > r.squad) out.add(senior.size() + " players need a place, but only " + r.squad + " can be registered");
        long other = senior.stream().filter(p -> !p.homegrown).count();
        if (r.otherMax > 0 && other > r.otherMax) out.add(other + " players are not homegrown; the limit is " + r.otherMax);
        long home = list.stream().filter(Person::homegrown).count(), nat = list.stream().filter(Person::national).count();
        if (home < r.homegrown) out.add("Only " + home + " homegrown players; at least " + r.homegrown + " are needed");
        if (nat < r.nationals) out.add("Only " + nat + " players from the country; at least " + r.nationals + " are needed");
        if (list.stream().filter(Person::keeper).count() < 1) out.add("No goalkeeper is registered");
        return out;
    }

    /** The strongest legal list. Rules a club cannot meet at all are left as problems. */
    public static List<Person> best(Rules r, List<Person> all) {
        List<Person> out = new ArrayList<>();
        int places = 0, other = 0, keepers = 0;
        var order = new ArrayList<>(all);
        order.sort(Comparator.comparingDouble(p -> -p.rating));
        // Two goalkeepers first, then by quality.
        for (int pass = 0; pass < 2; pass++) for (Person p : order) {
            if (out.contains(p) || pass == 0 && (!p.keeper || keepers >= 2)) continue;
            if (!exempt(r, p)) {
                if (r.squad > 0 && places >= r.squad || r.otherMax > 0 && !p.homegrown && other >= r.otherMax) continue;
                places++;
                if (!p.homegrown) other++;
            }
            if (p.keeper) keepers++;
            out.add(p);
        }
        return out;
    }

    /**
     * A simplified points system for foreign players: international matches, the level of the club they come from, and quality.
     * Real systems use national-team rankings and minutes that are not in the game's data.
     */
    public static int permitPoints(int caps, double sellingReputation, int sellingTier, double ability, int age) {
        int n = caps >= 40 ? 10 : caps >= 15 ? 8 : caps >= 5 ? 5 : caps > 0 ? 3 : 0;
        n += sellingTier == 1 ? 6 : sellingTier == 2 ? 3 : 1;
        n += ability >= 74 ? 6 : ability >= 69 ? 4 : ability >= 64 ? 2 : 0;
        return n + (sellingReputation >= 74 ? 2 : 0) + (age <= 21 ? 2 : 0);
    }
}
