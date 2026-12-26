package director.app.data;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

/** Invented names for generated squad players and referees. */
public final class Names {
    private Names() {}

    private static final Map<String, List<List<String>>> POOL = Map.of(
            "England", List.of(List.of("Callum", "Ryan", "Josh", "Kieran", "Lewis", "Nathan", "Tyler", "Reece", "Alfie", "Harvey", "Owen", "Jake", "Connor", "Elliot", "Marcus", "Toby", "Finley", "Dominic", "Jamie", "Aaron", "Leon", "Rhys"),
                    List.of("Hartley", "Ashworth", "Pemberton", "Langley", "Whitmore", "Dunstan", "Radcliffe", "Thornbury", "Marlow", "Kingsley", "Hollis", "Barrowman", "Fenwick", "Aldridge", "Stanmore", "Colebrook", "Wexford", "Haverley", "Tunstall", "Birchall", "Ormsby", "Selwood", "Garside", "Loxley")),
            "Germany", List.of(List.of("Lukas", "Jonas", "Niklas", "Felix", "Tim", "Moritz", "Leon", "Paul", "Jannik", "Simon", "Fabian", "Tobias", "Marvin", "Philipp", "Erik", "Lennart", "Nils", "Hannes", "Julius", "Till", "Marius", "Jakob"),
                    List.of("Brandhorst", "Kellermann", "Weissbach", "Lindauer", "Rothmann", "Ehrlich", "Steinfeld", "Haller", "Dornbach", "Wiesner", "Kaltenbach", "Reinhold", "Osterkamp", "Vogelsang", "Hagedorn", "Breitner", "Falkenau", "Lohmeier", "Sandrock", "Thalmann", "Uhlig", "Westhoff", "Zellner", "Buchwald")));

    public static String next(String country, SplittableRandom r, Set<String> used) {
        var p = POOL.get(country);
        for (int i = 0; ; i++) {
            String n = p.get(0).get(r.nextInt(p.get(0).size())) + " " + p.get(1).get(r.nextInt(p.get(1).size())) + (i > 200 ? "-" + p.get(1).get(r.nextInt(p.get(1).size())) : "");
            if (used.add(n)) return n;
        }
    }
}
