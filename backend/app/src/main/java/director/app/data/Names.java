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
                    List.of("Brandhorst", "Kellermann", "Weissbach", "Lindauer", "Rothmann", "Ehrlich", "Steinfeld", "Haller", "Dornbach", "Wiesner", "Kaltenbach", "Reinhold", "Osterkamp", "Vogelsang", "Hagedorn", "Breitner", "Falkenau", "Lohmeier", "Sandrock", "Thalmann", "Uhlig", "Westhoff", "Zellner", "Buchwald")),
            "Spain", List.of(List.of("Adrián", "Rubén", "Iván", "Javier", "Sergio", "Hugo", "Mateo", "Diego", "Álvaro", "Pablo", "Marcos", "Raúl", "Gonzalo", "Nicolás", "Jorge", "Óscar", "Aitor", "Guillermo", "Samuel", "Bruno"),
                    List.of("Valdemora", "Quintanar", "Olmedilla", "Montalbán", "Cifredo", "Barrionuevo", "Torrecilla", "Peñalver", "Escalona", "Villarrubia", "Arizcun", "Belmonte", "Carrascal", "Robledano", "Santamera", "Zaldívar", "Urquiola", "Palomeque", "Miralles", "Cebrián")),
            "Italy", List.of(List.of("Lorenzo", "Matteo", "Davide", "Simone", "Andrea", "Riccardo", "Tommaso", "Gabriele", "Filippo", "Nicolò", "Stefano", "Emanuele", "Pietro", "Edoardo", "Giacomo", "Samuele", "Alessio", "Michele", "Daniele", "Jacopo"),
                    List.of("Bellacorte", "Montefusco", "Rinaldini", "Castelvetro", "Malagoli", "Fiorentini", "Sorrentino", "Vallesi", "Pontremoli", "Brancaleoni", "Marchesini", "Ottaviani", "Santacroce", "Lombardini", "Pellegrini", "Tavernelli", "Zambrano", "Guidotti", "Cavallari", "Rovigatti")),
            "France", List.of(List.of("Lucas", "Hugo", "Théo", "Mathis", "Antoine", "Clément", "Maxime", "Baptiste", "Romain", "Julien", "Adrien", "Quentin", "Valentin", "Florian", "Damien", "Bastien", "Loïc", "Rémi", "Gaël", "Yanis"),
                    List.of("Beauvallon", "Delacourt", "Montfaucon", "Lavergne", "Rochebrune", "Chastenay", "Dubreuil", "Marchandeau", "Vauclair", "Bellefond", "Garnaud", "Pontivy", "Ravenel", "Saintonge", "Thibaudeau", "Villeret", "Lestrade", "Fontanel", "Morvandiau", "Castelnau")));

    public static final List<String> COUNTRIES = List.of("England", "Germany", "Spain", "Italy", "France");

    /** Spreads invented people over the countries. */
    public static String country(int i) { return COUNTRIES.get(i % COUNTRIES.size()); }

    public static String next(String country, SplittableRandom r, Set<String> used) {
        var p = POOL.get(country);
        for (int i = 0; ; i++) {
            String n = p.get(0).get(r.nextInt(p.get(0).size())) + " " + p.get(1).get(r.nextInt(p.get(1).size())) + (i > 200 ? "-" + p.get(1).get(r.nextInt(p.get(1).size())) : "");
            if (used.add(n)) return n;
        }
    }
}
