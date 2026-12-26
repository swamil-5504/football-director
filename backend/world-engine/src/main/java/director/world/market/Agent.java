package director.world.market;

/**
 * Represents players. All values run 0-1.
 *
 * @param skill how well they negotiate
 * @param greed how much they want for client and themselves
 */
public record Agent(long id, String name, double reputation, double skill, double greed, Style style) {
    public enum Style { FRIENDLY, BUSINESSLIKE, TOUGH }

    /** For a player without one. */
    public static final Agent NONE = new Agent(0, "No agent", .3, .2, 0, Style.FRIENDLY);

    /** What the client asks for compared with a fair wage. @param relation -1 to 1 with the club */
    public double markup(double relation) { return 1 + .12 * greed + .08 * skill - .06 * relation; }

    /** Share of a transfer fee, or of the first year's wages for a free player. */
    public double commission() { return .03 + .07 * greed; }

    /** Offers they listen to before walking away. */
    public int patience(double relation) { return Math.max(2, 4 + (style == Style.FRIENDLY ? 1 : style == Style.TOUGH ? -1 : 0) + (relation > .4 ? 1 : relation < -.4 ? -1 : 0)); }
}
