package director.app.data;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

/** Invented names for generated squad players and referees. */
public final class Names {
    private Names() {}

    private static final Map<String, List<List<String>>> POOL = pool(Map.of(
            "England", List.of(List.of("Callum", "Ryan", "Josh", "Kieran", "Lewis", "Nathan", "Tyler", "Reece", "Alfie", "Harvey", "Owen", "Jake", "Connor", "Elliot", "Marcus", "Toby", "Finley", "Dominic", "Jamie", "Aaron", "Leon", "Rhys"),
                    List.of("Hartley", "Ashworth", "Pemberton", "Langley", "Whitmore", "Dunstan", "Radcliffe", "Thornbury", "Marlow", "Kingsley", "Hollis", "Barrowman", "Fenwick", "Aldridge", "Stanmore", "Colebrook", "Wexford", "Haverley", "Tunstall", "Birchall", "Ormsby", "Selwood", "Garside", "Loxley")),
            "Germany", List.of(List.of("Lukas", "Jonas", "Niklas", "Felix", "Tim", "Moritz", "Leon", "Paul", "Jannik", "Simon", "Fabian", "Tobias", "Marvin", "Philipp", "Erik", "Lennart", "Nils", "Hannes", "Julius", "Till", "Marius", "Jakob"),
                    List.of("Brandhorst", "Kellermann", "Weissbach", "Lindauer", "Rothmann", "Ehrlich", "Steinfeld", "Haller", "Dornbach", "Wiesner", "Kaltenbach", "Reinhold", "Osterkamp", "Vogelsang", "Hagedorn", "Breitner", "Falkenau", "Lohmeier", "Sandrock", "Thalmann", "Uhlig", "Westhoff", "Zellner", "Buchwald")),
            "Spain", List.of(List.of("Adrián", "Rubén", "Iván", "Javier", "Sergio", "Hugo", "Mateo", "Diego", "Álvaro", "Pablo", "Marcos", "Raúl", "Gonzalo", "Nicolás", "Jorge", "Óscar", "Aitor", "Guillermo", "Samuel", "Bruno"),
                    List.of("Valdemora", "Quintanar", "Olmedilla", "Montalbán", "Cifredo", "Barrionuevo", "Torrecilla", "Peñalver", "Escalona", "Villarrubia", "Arizcun", "Belmonte", "Carrascal", "Robledano", "Santamera", "Zaldívar", "Urquiola", "Palomeque", "Miralles", "Cebrián")),
            "Italy", List.of(List.of("Lorenzo", "Matteo", "Davide", "Simone", "Andrea", "Riccardo", "Tommaso", "Gabriele", "Filippo", "Nicolò", "Stefano", "Emanuele", "Pietro", "Edoardo", "Giacomo", "Samuele", "Alessio", "Michele", "Daniele", "Jacopo"),
                    List.of("Bellacorte", "Montefusco", "Rinaldini", "Castelvetro", "Malagoli", "Fiorentini", "Sorrentino", "Vallesi", "Pontremoli", "Brancaleoni", "Marchesini", "Ottaviani", "Santacroce", "Lombardini", "Pellegrini", "Tavernelli", "Zambrano", "Guidotti", "Cavallari", "Rovigatti")),
            "France", List.of(List.of("Lucas", "Hugo", "Théo", "Mathis", "Antoine", "Clément", "Maxime", "Baptiste", "Romain", "Julien", "Adrien", "Quentin", "Valentin", "Florian", "Damien", "Bastien", "Loïc", "Rémi", "Gaël", "Yanis"),
                    List.of("Beauvallon", "Delacourt", "Montfaucon", "Lavergne", "Rochebrune", "Chastenay", "Dubreuil", "Marchandeau", "Vauclair", "Bellefond", "Garnaud", "Pontivy", "Ravenel", "Saintonge", "Thibaudeau", "Villeret", "Lestrade", "Fontanel", "Morvandiau", "Castelnau"))));

    private static Map<String, List<List<String>>> pool(Map<String, List<List<String>>> first) {
        var m = new HashMap<>(first);
        put(m, "Netherlands", "Daan Sem Thijs Bram Jesse Lars Ruben Stijn Joris Koen Niels Wouter Gijs Mees Tijn Sven Luuk Jelle Floris Teun", "Van der Heuvel|Bosveld|Van Rijswijk|Hoekman|De Wilde|Verhagen|Kuipers|Van Dorland|Brouwershof|Terpstra|Van Loenen|Hofstede|Schoutens|Veldkamp|Dijkhuizen|Van Egmond|Molenaar|Roosendaal|Zandstra|Wolfswinkel");
        put(m, "Portugal", "João Tiago Rui Nuno Pedro Miguel Diogo Gonçalo André Rafael Duarte Tomás Bernardo Vasco Afonso Martim Simão Henrique Luís Xavier", "Vilarinho|Azeredo|Montenegro|Quaresma Dias|Figueiral|Lousada|Carvalhal|Mesquita|Pinhal|Salgueiro|Seabra|Teixeirinha|Valadares|Arantes|Bragança|Cardosal|Falcão|Guimarães|Leitão|Sobral");
        put(m, "Belgium", "Arne Wout Jens Maxim Robbe Lowie Senne Matthias Pieter Brecht Louis Nathan Thibaut Simon Victor Emile Jules Bastien Corentin Dries", "Van den Bossche|Claeskens|Dewaelheyns|Vermeersch|Lambrechts|Goossens|Van Acker|Delvigne|Hermans|Stevaert|Wouters|Declercq|Peetermans|Van Hecke|Dumoulin|Lefèbre|Jacquemin|Renders|Thyssen|Maesen");
        put(m, "Turkey", "Emre Burak Mert Kerem Oğuz Serkan Volkan Hakan Tolga Barış Cem Deniz Yusuf Furkan Ozan Kaan Umut Berk Selim Onur", "Karadağ|Yıldırımer|Akbulut|Demirkol|Özgüven|Tekinel|Sarıkaya|Günaydın|Koçyiğit|Altıntaş|Bozkurt|Çakmak|Erdoğmuş|Kılıçarslan|Şenol|Taşdemir|Uçar|Yalçınkaya|Aksoylu|Durmaz");
        put(m, "Scotland", "Craig Euan Fraser Lewis Callum Ross Struan Cameron Blair Finlay Rory Angus Murray Gregor Duncan Kerr Innes Logan Scott Iain", "Abercrombie|Dalgleish|Farquhar|Galbraith|Kinloch|Lochhead|MacAllan|McCrindle|McKendrick|McTavish|Ogilvie|Pitcairn|Ruthven|Strathairn|Tulloch|Urquhart|Weir|Balfour|Carmichael|Drummond");
        put(m, "Austria", "Lukas Stefan Florian Manuel Dominik Matthias Patrick Raphael Thomas Christoph Andreas Michael Sebastian Alexander Johannes Marcel Valentin Elias Markus Bernhard", "Hofstätter|Pichlmayr|Oberlechner|Wieser|Schwaiger|Kirchmair|Brandstätter|Egger|Mooslechner|Hinterberger|Stadlbauer|Leitgeb|Ortner|Rainer|Steinlechner|Thalhammer|Unterberger|Zauner|Gruberbauer|Moserl");
        put(m, "Switzerland", "Luca Noah Nico Joel Yannick Silvan Fabio Remo Sandro Kevin Pascal Reto Janik Loris Dario Cédric Mattia Livio Ramon Severin", "Aebischer|Burgener|Caduff|Dubach|Eggenberger|Fankhauser|Gerber|Hürlimann|Imboden|Jordi|Kälin|Lüthi|Meierhans|Niederberger|Oesch|Pfister|Rüegg|Stauffer|Tschudi|Zurbriggen");
        put(m, "Greece", "Giorgos Nikos Kostas Dimitris Vasilis Panagiotis Thanasis Christos Stelios Spyros Alexandros Ioannis Michalis Petros Manolis Lefteris Andreas Marios Apostolos Fotis", "Papanikolaidis|Karagounakis|Dimitropoulos|Vlachakis|Theodorakis|Mavroudis|Stathopoulos|Kalogerakis|Anastasopoulos|Makridis|Pavlidakis|Sotiriadis|Tsakiris|Zervoudakis|Economakis|Galanopoulos|Lambridis|Nikolakis|Roussos|Xenakis");
        put(m, "Denmark", "Mads Rasmus Mikkel Frederik Oliver Emil Kasper Jonas Anders Søren Christian Nikolaj Magnus Tobias Jeppe Lasse Simon Morten Malthe Gustav", "Bjerregaard|Dalsgaard|Engelbrecht|Fisker|Gammelgaard|Holmgaard|Iversholt|Juul|Kirkegaard|Lundgaard|Mortensborg|Nygaard|Overgaard|Post|Ravnborg|Skovgaard|Thorup|Vestergaard|Winther|Østerby");
        put(m, "Norway", "Sander Håkon Eirik Sindre Magnus Henrik Kristoffer Jonas Mathias Martin Ola Vegard Lars Tobias Andreas Even Fredrik Trym Sivert Aksel", "Aasheim|Bakkerud|Dalbakk|Engeset|Fossum|Grønvold|Haugland|Isaksvik|Kleppe|Lundestad|Myhre|Nesbakk|Opdal|Ravnestad|Solbakk|Tveit|Ulvestad|Vikanes|Øvrebø|Ødegårdsvik");
        put(m, "Sweden", "Oscar Viktor Erik Gustav Anton Filip Ludvig Axel Emil Hugo Johan Mattias Simon Isak Linus Albin Pontus Rasmus Jesper Melker", "Almkvist|Bergendahl|Cederlund|Dahlgren|Edvinsson|Forslund|Granberg|Hallström|Isberg|Kjellander|Lindblad|Malmsten|Norrby|Oskarsson|Palmgren|Rosenqvist|Sandelin|Tornberg|Wallander|Åkerblom");
        put(m, "Poland", "Jakub Kacper Mateusz Szymon Bartosz Dawid Michał Piotr Kamil Paweł Tomasz Adrian Filip Maciej Wojciech Damian Konrad Marcin Hubert Igor", "Wiśniowiecki|Zawadzki|Kaczorowski|Malinowski|Borkowski|Dąbrowiecki|Gajewski|Jabłoński|Krajewski|Lisiecki|Mazurkiewicz|Nowakowski|Olszewski|Piekarski|Rutkowski|Sokolnicki|Tomaszewicz|Urbański|Walczak|Zieleniec");
        put(m, "Czech Republic", "Jan Tomáš Lukáš Jakub Ondřej Petr Martin David Vojtěch Adam Matěj Michal Filip Daniel Radek Pavel Marek Jiří Štěpán Dominik", "Havelka|Bartoníček|Čermák|Doležal|Fialka|Horáček|Jelínek|Kolařík|Kubíček|Líska|Machala|Novotný|Pokorný|Růžička|Sedláček|Šimůnek|Tichý|Vaněk|Zeman|Žák");
        put(m, "Croatia", "Ivan Luka Marko Josip Ante Mateo Tomislav Filip Dominik Karlo Petar Domagoj Nikola Stipe Bruno Leon Marin Hrvoje Duje Toma", "Babić|Čolaković|Dragović|Grgurić|Horvatić|Ivančević|Jurković|Kovačić|Lončar|Marušić|Novosel|Pavličević|Radošević|Šarić|Tomašević|Vidović|Vukelić|Zorić|Barišić|Matković");
        return Map.copyOf(m);
    }

    private static void put(Map<String, List<List<String>>> m, String country, String first, String last) { m.put(country, List.of(List.of(first.split(" ")), List.of(last.split("\\|")))); }

    public static final List<String> COUNTRIES = List.of("England", "Germany", "Spain", "Italy", "France",
            "Netherlands", "Portugal", "Belgium", "Turkey", "Scotland", "Austria", "Switzerland", "Greece", "Denmark", "Norway", "Sweden", "Poland", "Czech Republic", "Croatia");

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
