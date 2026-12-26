package director.world.people;

import java.time.LocalDate;
import java.util.List;

/**
 * How a player feels about their situation.
 *
 * @param trust       0-1 in the manager
 * @param frustration 0-1
 * @param playing     recent share of the minutes the player could have played
 * @param promise     an open promise from the manager, or null
 * @param lastTalk    last private conversation, or null
 */
public record Mind(double trust, double frustration, double playing, Promise promise, LocalDate lastTalk) {

    /** Playing time promised by a date. @param start share when it was made */
    public record Promise(LocalDate until, double share, double start, int matches) {}

    public Mind { trust = Math.clamp(trust, 0, 1); frustration = Math.clamp(frustration, 0, 1); playing = Math.clamp(playing, 0, 1); }

    /** At the start of a career nobody has a grievance: playing time is taken to be what the player expects. */
    public static Mind fresh(Status s) { return new Mind(.6, 0, s.share, null, null); }

    /**
     * After a match of the club.
     *
     * @param share      0-1 of the match played
     * @param available  false if injured, suspended or exhausted: missing out is then nobody's fault
     * @param importance 0-1; being left out of a minor match hardly counts
     * @param rating     average of recent matches, 6.7 is normal
     * @param won        1 win, 0 draw, -1 defeat
     */
    public Mind match(double share, boolean available, double importance, double rating, int won, Status expects, Personality p) {
        if (!available && share == 0) return this;
        double k = .10 + .10 * importance;
        double now = playing + k * (share - playing);
        double shortfall = expects.share - now;
        // A short run on the bench is accepted, longer when results are good or form is poor.
        double patience = .14 + .06 * p.professionalism() + (won > 0 && share == 0 ? .03 : 0) + Math.clamp((6.6 - rating) * .1, 0, .08);
        // Someone who has promised more playing time has bought a little time.
        if (promise != null) patience += .10;
        double target = Math.clamp((shortfall - patience) * (1.3 + 1.6 * p.ambition()), 0, 1);
        double f = frustration + (target > frustration ? .16 : .22) * (target - frustration);
        double t = trust + .006 * won - .035 * Math.max(0, f - .3) + .004 * (f < .1 ? 1 : 0);
        Promise pr = promise == null ? null : new Promise(promise.until(), promise.share(), promise.start(), promise.matches() + 1);
        return new Mind(t, f, now, pr, lastTalk);
    }

    /** @param result 1 kept, -1 broken, 0 still open or never tested */
    public record Settled(Mind mind, int result) {}

    public Settled settle(LocalDate today, Personality p) {
        if (promise == null || today.isBefore(promise.until())) return new Settled(this, 0);
        // Too few matches to judge.
        if (promise.matches() < 3) return new Settled(new Mind(trust, frustration, playing, null, lastTalk), 0);
        boolean kept = playing >= promise.share() - .08;
        double t = kept ? trust + .10 : trust - .22 - .10 * (1 - p.temperament());
        return new Settled(new Mind(t, kept ? frustration * .4 : frustration + .25, playing, null, lastTalk), kept ? 1 : -1);
    }

    /** Morale this player drifts towards: .7 is content. */
    public double contentment() { return Math.clamp(.7 - .4 * frustration + .25 * (trust - .6), .15, .9); }

    /** Playing-time satisfaction 0-1 for tactical buy-in. */
    public double satisfied() { return 1 - frustration; }
}
