package director.world.media;

import java.util.*;

/** Well-known derbies and old rivalries. Strength runs 0-1. */
public final class Rivalries {
    private Rivalries() {}

    /** @param name null if it has no common name */
    public record Rivalry(String a, String b, double strength, String name) {}

    private static Rivalry r(String a, String b, double s, String name) { return new Rivalry(a, b, s, name); }

    public static final List<Rivalry> KNOWN = List.of(
            r("RMA", "BAR", 1, "El Clásico"), r("RMA", "ATM", .95, "Madrid derby"), r("BAR", "ESP", .85, "Barcelona derby"), r("SEV", "BET", 1, "Seville derby"), r("ATH", "RSO", .95, "Basque derby"), r("CEL", "DEP", 1, "Galician derby"), r("VAL", "LVT", .8, "Valencia derby"), r("VAL", "VIL", .6, null), r("OSA", "ATH", .6, null), r("ALA", "ATH", .5, null), r("GET", "RAY", .5, null), r("ATM", "BAR", .6, null),
            r("INT", "ACM", 1, "Milan derby"), r("ROM", "LAZ", 1, "Rome derby"), r("JUV", "TOR", .9, "Turin derby"), r("JUV", "INT", .95, "Derby d'Italia"), r("JUV", "NAP", .8, null), r("JUV", "FIO", .8, null), r("JUV", "ACM", .65, null), r("ROM", "NAP", .75, "Derby del Sole"), r("BFC", "FIO", .6, "Apennine derby"), r("ROM", "FRO", .4, null), r("ACM", "MZA", .4, null), r("ATA", "INT", .45, null),
            r("PSG", "MAR", 1, "Le Classique"), r("PSG", "PFC", .7, "Paris derby"), r("RCL", "LIL", .95, "Northern derby"), r("OLY", "MAR", .8, null), r("REN", "LOR", .7, "Breton derby"), r("REN", "SBR", .65, "Breton derby"), r("LOR", "SBR", .65, "Breton derby"), r("NIC", "ASM", .8, "Côte d'Azur derby"), r("NIC", "MAR", .6, null), r("ANG", "LMN", .5, null), r("AUX", "TRO", .5, null),
            r("ARS", "TOT", 1, "North London derby"), r("LIV", "EVE", .95, "Merseyside derby"), r("LIV", "MUN", 1, null), r("MUN", "MCI", .95, "Manchester derby"), r("NEW", "SUN", 1, "Tyne-Wear derby"), r("AVL", "BIR", .95, "Second City derby"),
            r("WBA", "WOL", .95, "Black Country derby"), r("LEE", "MUN", .8, null), r("CHE", "TOT", .7, null), r("CHE", "FUL", .6, "West London derby"), r("CHE", "ARS", .65, null), r("WHU", "MIL", 1, null), r("WHU", "TOT", .65, null), r("BHA", "CRY", .85, null), r("NOR", "IPS", .95, "East Anglian derby"),
            r("POR", "SOU", 1, "South Coast derby"), r("SWA", "CAR", 1, "South Wales derby"), r("NFO", "DER", .95, "East Midlands derby"), r("BUR", "BLB", .95, "East Lancashire derby"), r("QPR", "FUL", .6, null), r("QPR", "BRE", .6, null), r("QPR", "CHE", .55, null), r("CHA", "MIL", .65, null), r("CHA", "CRY", .6, null),
            r("BOU", "SOU", .5, null), r("PNE", "BLB", .5, null), r("PNE", "BOL", .5, null), r("BOL", "BLB", .45, null), r("MID", "SUN", .55, null), r("MID", "NEW", .55, null), r("SHU", "LEE", .5, "Yorkshire derby"), r("HUL", "LEE", .4, null), r("STK", "WBA", .4, null), r("AVL", "WBA", .6, null), r("AVL", "WOL", .5, null), r("BIR", "WOL", .5, null), r("ARS", "MUN", .55, null), r("LIV", "MCI", .5, null),
            r("BVB", "S04", 1, "Revierderby"), r("FCB", "BVB", .7, "Klassiker"), r("HSV", "SVW", .9, "Nordderby"), r("HSV", "STP", .95, "Hamburg derby"), r("KOE", "BMG", .95, "Rhine derby"), r("KOE", "B04", .6, null), r("KOE", "F95", .7, null), r("BSC", "FCU", .85, "Berlin derby"), r("FCN", "SGF", .9, "Franconian derby"), r("FCB", "FCN", .5, "Bavarian derby"), r("FCB", "FCA", .4, null),
            r("H96", "EBS", 1, "Lower Saxony derby"), r("H96", "WOB", .4, null), r("EBS", "WOB", .4, null), r("SGE", "D98", .6, null), r("SGE", "M05", .55, null), r("FCK", "M05", .5, null), r("FCK", "KSC", .6, null), r("KSC", "VFB", .8, null), r("VFB", "SCF", .5, null), r("TSG", "VFB", .35, null), r("BVB", "BOC", .5, null), r("S04", "BOC", .5, null), r("HSV", "KSV", .4, null), r("FCM", "SGD", .75, null), r("RBL", "SGD", .5, null), r("PRM", "DSC", .7, null), r("DSC", "SCP", .7, null));

    private static final Map<String, Rivalry> BY = new HashMap<>();
    static { for (Rivalry x : KNOWN) { BY.put(x.a + x.b, x); BY.put(x.b + x.a, x); } }

    public static Optional<Rivalry> between(String a, String b) { return Optional.ofNullable(BY.get(a + b)); }

    /**
     * Strength for a match. New rivalries grow out of matches that mattered, but never reach the old ones.
     *
     * @param closeRaces seasons in which both clubs finished next to each other near the top or bottom
     */
    public static double strength(String a, String b, int closeRaces) { return Math.max(between(a, b).map(Rivalry::strength).orElse(0.0), Math.min(.4, .12 * closeRaces)); }
}
