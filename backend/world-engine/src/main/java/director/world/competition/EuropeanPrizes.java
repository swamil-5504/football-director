package director.world.competition;

import java.util.Map;

/**
 * Prize money in euros, after the amounts UEFA published for 2024 to 2027 (fixed fees and match bonuses only).
 *
 * @param playoff paid for reaching the knockout play-offs
 * @param rounds paid for reaching the last sixteen, quarter-finals, semi-finals and final, in that order
 */
public record EuropeanPrizes(long entry, long win, long draw, long playoff, long[] rounds, long winner) {
    private static final Map<String, EuropeanPrizes> ALL = Map.of(
            "UCL", new EuropeanPrizes(18_620_000, 2_100_000, 700_000, 1_000_000, new long[]{11_000_000, 12_500_000, 15_000_000, 18_500_000}, 6_500_000),
            "UEL", new EuropeanPrizes(4_310_000, 450_000, 150_000, 300_000, new long[]{1_750_000, 2_500_000, 4_200_000, 7_000_000}, 6_000_000),
            "UECL", new EuropeanPrizes(3_170_000, 400_000, 133_000, 200_000, new long[]{800_000, 1_300_000, 2_500_000, 4_000_000}, 3_000_000));

    public static EuropeanPrizes of(String code) { return ALL.get(code); }

    /** @param clubs how many clubs are left in the round */
    public long reaching(int clubs) { return rounds[4 - Integer.numberOfTrailingZeros(clubs)]; }
}
