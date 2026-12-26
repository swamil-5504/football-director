package director.world.manager;

import java.util.*;
import java.util.stream.Collectors;

/** What clubs expect and what they do about it. */
public final class Board {
    private Board() {}

    /** @param ambition and youth and patience run 0-1 */
    public record Identity(double ambition, double youth, double patience, Recruitment recruitment, Money money) {}

    public enum Recruitment { STARS, DEVELOP_AND_SELL, LOCAL, VALUE }

    public enum Money { RICH, SOLID, CAREFUL }

    /** @param rank 0-1 strength within the league, @param wealth 0-1 balance compared with others */
    public static Identity identity(double rank, double wealth, SplittableRandom r) {
        double ambition = Math.clamp(.25 + .5 * rank + .15 * r.nextGaussian(), .05, .98), youth = Math.clamp(.6 - .25 * rank + .2 * r.nextGaussian(), .05, .95);
        return new Identity(round(ambition), round(youth), round(Math.clamp(.5 + .2 * r.nextGaussian(), .1, .9)), rank > .75 && ambition > .6 ? Recruitment.STARS : youth > .6 ? Recruitment.DEVELOP_AND_SELL : r.nextInt(3) == 0 ? Recruitment.LOCAL : Recruitment.VALUE,
                wealth > .7 ? Money.RICH : wealth > .3 ? Money.SOLID : Money.CAREFUL);
    }

    private static double round(double v) { return Math.round(v * 1000) / 1000.0; }

    /** Where the club should finish: its strength in the league, moved a little by ambition. */
    public static int expected(int strengthRank, int clubs, double ambition) { return Math.clamp((int) Math.round(strengthRank - 2.5 * (ambition - .5)), 1, clubs); }

    /**
     * Pressure on the manager, 0-1, after another month.
     *
     * @param before  last month's value
     * @param recent  points share of the last five matches
     * @param inDanger in a relegation place although not expected there
     */
    public static double pressure(double before, int position, int expected, int clubs, int played, double recent, double patience, boolean inDanger) {
        // The table says little after a few matches.
        double weight = Math.min(1, played / 12.0), gap = (position - expected) / (double) clubs;
        double now = .36 + weight * 1.25 * gap + .45 * (.42 - recent) + (inDanger ? .15 * weight : 0);
        double k = .65 - .25 * patience;
        return Math.clamp(before + k * (now - before), 0, 1);
    }

    /** Where the board stands when a new season begins: a poor finish is remembered, but everyone gets a chance to put it right. */
    public static double verdict(int position, int expected, int clubs, double patience) { return Math.clamp(.35 + (1.25 - .5 * patience) * (position - expected) / clubs, .15, .62); }

    /** Monthly chance of a dismissal. Nobody goes in the first weeks of a job. */
    public static double dismissal(double pressure, int played, int weeksInJob, double patience) { return played < 7 || weeksInJob < 14 || pressure < .64 ? 0 : Math.min(.7, (pressure - .60) * (3.2 - 1.6 * patience)); }

    /** How well a candidate suits a vacancy. Below zero the club does not want them; the manager must want it too. */
    public static double suits(Manager m, double clubReputation, Identity id, boolean employed, double employerReputation) {
        double gap = m.reputation() - clubReputation;
        if (employed && clubReputation < employerReputation + 2.5) return -1;
        if (gap > 9 || gap < -9) return -1;
        return 1 - Math.abs(gap - 1) / 9 + .25 * m.tactical() + .3 * (id.youth() - .5) * (m.youth() - .5) * 4 - (employed ? .25 : 0);
    }

    /** Change of reputation after a season. */
    public static double season(int position, int expected, int clubs, boolean trophy, boolean promoted, boolean relegated) {
        return Math.clamp(7.0 * (expected - position) / clubs, -3, 3) + (trophy ? 1.5 : 0) + (promoted ? 1.2 : 0) - (relegated ? 1.2 : 0);
    }

    /** Clubs of a league from strongest to weakest, as rank 1..n. */
    public static Map<Long, Integer> ranks(Map<Long, Double> strength) {
        List<Long> l = strength.entrySet().stream().sorted(Map.Entry.<Long, Double>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey())).map(Map.Entry::getKey).toList();
        return l.stream().collect(Collectors.toMap(x -> x, x -> l.indexOf(x) + 1));
    }
}
