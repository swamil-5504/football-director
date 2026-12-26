package director.domain;

/** Natural positions a player can be trained in. */
public enum Position {
    GK, RB, CB, LB, RWB, LWB, DM, CM, RM, LM, AM, RW, LW, ST;

    /** 0-1 suitability for a player whose natural position is {@code this} when asked to play {@code other}. */
    public double familiarityWith(Position other) {
        if (this == other) return 1.0;
        if (this == GK || other == GK) return 0.2;
        if (mirror() == other) return 0.85;
        double line = Math.abs(depth() - other.depth());
        double lane = Math.abs(lane() - other.lane());
        return Math.max(0.45, 1.0 - 0.16 * line - 0.14 * lane);
    }

    private Position mirror() {
        return switch (this) {
            case RB -> LB; case LB -> RB; case RWB -> LWB; case LWB -> RWB;
            case RM -> LM; case LM -> RM; case RW -> LW; case LW -> RW;
            default -> this;
        };
    }

    /** Line of the team, 0 = defence and 4 = attack. */
    public double depth() {
        return switch (this) {
            case GK -> -2; case CB -> 0; case RB, LB -> 0.3; case RWB, LWB -> 0.8; case DM -> 1;
            case CM, RM, LM -> 2; case AM -> 3; case RW, LW -> 3; case ST -> 4;
        };
    }

    /** -1 = left, 0 = centre, 1 = right (doubled so that crossing the pitch costs more). */
    public double lane() {
        return switch (this) {
            case RB, RWB, RM, RW -> 1.5; case LB, LWB, LM, LW -> -1.5; default -> 0;
        };
    }
}
