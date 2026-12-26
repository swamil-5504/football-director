package director.world.market;

import director.world.people.Status;

/** The selling club's side of a transfer. */
public final class Sale {
    private Sale() {}

    /**
     * @param instalments yearly payments after the first, 0-4; the fee is split evenly
     * @param addOn       extra paid after {@code addOnMatches} matches for the new club
     * @param sellOn      share of the next transfer fee
     */
    public record Offer(long fee, int instalments, long addOn, int addOnMatches, double sellOn) {
        public Offer {
            if (fee < 0 || addOn < 0 || instalments < 0 || instalments > 4 || sellOn < 0 || sellOn > .5 || addOn > 0 && (addOnMatches < 1 || addOnMatches > 200)) throw new IllegalArgumentException("Check the fee: up to four yearly instalments, up to 50% of a future sale, and a number of matches for any add-on");
        }

        public static Offer cash(long fee) { return new Offer(fee, 0, 0, 0, 0); }

        /** Money now is worth more than money later or perhaps. @param need 0-1 how badly cash is wanted */
        public double worth(long value, int age, double need) {
            double rate = .05 + .12 * need, part = fee / (double) (instalments + 1), sum = 0;
            for (int i = 0; i <= instalments; i++) sum += part / Math.pow(1 + rate, i);
            return sum + addOn * .55 + sellOn * value * (age <= 21 ? .6 : age <= 25 ? .35 : .1);
        }

        public long first() { return fee - instalments * (fee / (instalments + 1)); }
    }

    /**
     * @param years     left on the contract
     * @param cover     how many others of similar quality play in the same part of the team
     * @param need      0-1 financial need
     * @param daysLeft  until the window closes
     */
    public record Position(long value, int age, double years, Status status, int cover, boolean listed, double frustration, double need, int daysLeft, Long release) {}

    public record Answer(Talks.Verdict verdict, long asking, String reason) {}

    public static long asking(Position s) {
        double k = switch (s.status) { case STAR -> 1.7; case IMPORTANT -> 1.4; case REGULAR -> 1.2; case PROSPECT -> 1.2; case SQUAD -> 1.0; default -> .85; };
        k *= s.years < .5 ? .4 : s.years < 1 ? .62 : s.years < 2 ? .85 : s.years < 3 ? 1 : 1.08;
        k *= s.cover >= 3 ? .92 : s.cover == 0 ? 1.15 : 1;
        if (s.listed) k *= .8;
        k *= 1 - .18 * s.frustration - .15 * s.need;
        // Hard to replace someone important in the last days.
        if (s.daysLeft < 5 && s.status.share >= .6 && !s.listed) k *= 1.25;
        return Math.max(25_000, Math.round(s.value * k / 25_000) * 25_000);
    }

    public static Answer answer(Offer o, Position s) {
        long ask = asking(s);
        if (s.release != null && o.fee >= s.release) return new Answer(Talks.Verdict.ACCEPT, ask, "The offer meets the release clause.");
        double worth = o.worth(s.value, s.age, s.need);
        if (worth >= ask * .98) return new Answer(Talks.Verdict.ACCEPT, ask, s.years < 1 ? "The contract is running out, so this is a good price." : s.need > .6 ? "The club needs the money." : "The offer reflects the player's value.");
        if (worth >= ask * .65) return new Answer(Talks.Verdict.COUNTER, ask, o.instalments > 1 && o.fee >= ask ? "The club wants more of the money sooner." : "The club expects more.");
        return new Answer(Talks.Verdict.REJECT, ask, s.cover == 0 ? "The club has no replacement." : s.status.share >= .7 ? "The player is too important to the team." : "The offer is far too low.");
    }
}
