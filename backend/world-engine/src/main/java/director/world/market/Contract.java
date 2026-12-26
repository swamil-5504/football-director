package director.world.market;

import director.world.people.Status;

/**
 * Terms between a club and a player. Money in euros; wages per week.
 *
 * @param role      playing time the club promises
 * @param rise      yearly wage increase, .05 = 5%
 * @param release   fee at which the club must let the player talk to others, or null
 * @param loyalty   paid each summer while still at the club
 */
public record Contract(int wage, int years, Status role, long signingFee, int appearance, int goal, int assist, int cleanSheet, long promotion, long loyalty, double rise, Long release) {
    public Contract {
        if (wage < 100 || years < 1 || years > 6) throw new IllegalArgumentException("A contract needs a wage and a length of one to six years");
        if (signingFee < 0 || appearance < 0 || goal < 0 || assist < 0 || cleanSheet < 0 || promotion < 0 || loyalty < 0 || rise < 0 || rise > .25) throw new IllegalArgumentException("Bonuses cannot be negative, and wages rise by at most 25% a year");
        if (release != null && release <= 0) throw new IllegalArgumentException("A release clause needs an amount");
        // Bonuses reward; they do not replace the wage.
        if (appearance > wage || goal > wage * 2L || assist > wage * 2L || cleanSheet > wage * 2L) throw new IllegalArgumentException("Bonuses are out of proportion to the wage");
        if (role == null) role = Status.SQUAD;
    }

    public static Contract plain(int wage, int years, Status role) { return new Contract(wage, years, role, 0, 0, 0, 0, 0, 0, 0, 0, null); }

    public Contract withWage(int w) { return new Contract(w, years, role, signingFee, Math.min(appearance, w), goal, assist, cleanSheet, promotion, loyalty, rise, release); }

    /** Average weekly worth to the player; uncertain money counts for less than certain money. */
    public double weekly(double share, double goalsPerMatch) {
        double matches = 44 * share / 52;
        return wage * (1 + rise * (years - 1) / 2) + signingFee / (52.0 * years) + loyalty / 52.0 + promotion * .1 / 52
                + .8 * matches * (appearance + goalsPerMatch * (goal + assist * .7) + .3 * cleanSheet) + (release == null ? 0 : .03 * wage);
    }
}
