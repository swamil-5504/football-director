package director.domain;

/** Tactical roles. Behaviour lives in the tactical engine; this only names them and says where they fit. */
public enum Role {
    GOALKEEPER("Goalkeeper", "GK", Line.GK), SWEEPER_KEEPER("Sweeper Keeper", "SK", Line.GK), BALL_PLAYING_GK("Ball-Playing Goalkeeper", "BGK", Line.GK),

    CENTRE_BACK("Centre-Back", "CB", Line.CENTRE_DEF), BALL_PLAYING_DEFENDER("Ball-Playing Defender", "BPD", Line.CENTRE_DEF),
    STOPPER("Stopper", "ST", Line.CENTRE_DEF), COVER("Cover Defender", "CV", Line.CENTRE_DEF), WIDE_CENTRE_BACK("Wide Centre-Back", "WCB", Line.CENTRE_DEF),
    FULL_BACK("Full-Back", "FB", Line.WIDE_DEF), WING_BACK("Wing-Back", "WB", Line.WIDE_DEF),
    INVERTED_FULL_BACK("Inverted Full-Back", "IFB", Line.WIDE_DEF), INVERTED_WING_BACK("Inverted Wing-Back", "IWB", Line.WIDE_DEF),

    DEFENSIVE_MIDFIELDER("Defensive Midfielder", "DM", Line.MIDFIELD), ANCHOR("Anchor", "A", Line.MIDFIELD), HALF_BACK("Half-Back", "HB", Line.MIDFIELD),
    DEEP_LYING_PLAYMAKER("Deep-Lying Playmaker", "DLP", Line.MIDFIELD), REGISTA("Regista", "REG", Line.MIDFIELD), SEGUNDO_VOLANTE("Segundo Volante", "SV", Line.MIDFIELD),
    BOX_TO_BOX("Box-to-Box Midfielder", "B2B", Line.MIDFIELD), BALL_WINNER("Ball-Winning Midfielder", "BWM", Line.MIDFIELD),
    MEZZALA("Mezzala", "MEZ", Line.MIDFIELD), CARRILERO("Carrilero", "CAR", Line.MIDFIELD), CENTRAL_MIDFIELDER("Central Midfielder", "CM", Line.MIDFIELD),

    ADVANCED_PLAYMAKER("Advanced Playmaker", "AP", Line.ATTACK_MID), ATTACKING_MIDFIELDER("Attacking Midfielder", "AM", Line.ATTACK_MID),
    TREQUARTISTA("Trequartista", "TRQ", Line.ATTACK_MID), SHADOW_STRIKER("Shadow Striker", "SS", Line.ATTACK_MID),
    WINGER("Winger", "W", Line.WIDE_ATT), INSIDE_FORWARD("Inside Forward", "IF", Line.WIDE_ATT), INVERTED_WINGER("Inverted Winger", "IW", Line.WIDE_ATT),
    WIDE_PLAYMAKER("Wide Playmaker", "WP", Line.WIDE_ATT),

    ADVANCED_FORWARD("Advanced Forward", "AF", Line.STRIKER), PRESSING_FORWARD("Pressing Forward", "PF", Line.STRIKER), COMPLETE_FORWARD("Complete Forward", "CF", Line.STRIKER),
    TARGET_FORWARD("Target Forward", "TF", Line.STRIKER), DEEP_LYING_FORWARD("Deep-Lying Forward", "DLF", Line.STRIKER), FALSE_NINE("False Nine", "F9", Line.STRIKER),
    POACHER("Poacher", "P", Line.STRIKER);

    public enum Line { GK, CENTRE_DEF, WIDE_DEF, MIDFIELD, ATTACK_MID, WIDE_ATT, STRIKER }

    public final String label;
    public final String code;
    public final Line line;

    Role(String label, String code, Line line) { this.label = label; this.code = code; this.line = line; }
}
