package director.app.world;

import java.time.LocalDate;
import java.util.random.RandomGenerator;

/** Kinds of injury and how long they last, for matches and training alike. */
public record Injuries(String name, LocalDate until) {
    private static final String[][] KINDS = {{"Knock", "2", "6"}, {"Bruised foot", "4", "10"}, {"Calf strain", "10", "24"}, {"Hamstring strain", "14", "38"}, {"Ankle sprain", "10", "35"}, {"Groin strain", "9", "28"}, {"Knee ligament damage", "45", "150"}, {"Broken metatarsal", "50", "90"}};

    public static Injuries pick(RandomGenerator rnd, LocalDate today) {
        double x = rnd.nextDouble();
        String[] kind = KINDS[x < .3 ? 0 : x < .45 ? 1 : x < .6 ? 2 : x < .73 ? 3 : x < .85 ? 4 : x < .94 ? 5 : x < .97 ? 6 : 7];
        return new Injuries(kind[0], today.plusDays(rnd.nextInt(Integer.parseInt(kind[1]), Integer.parseInt(kind[2]) + 1)));
    }
}
