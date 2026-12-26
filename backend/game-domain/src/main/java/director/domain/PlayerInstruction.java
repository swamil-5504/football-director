package director.domain;

public enum PlayerInstruction {
    STAY_WIDER("Stay wider"), MOVE_INTO_CHANNELS("Move into channels"), ROAM("Roam from position"), HOLD_POSITION("Hold position"),
    GET_FORWARD("Get further forward"), STAY_BACK("Stay back while attacking"), MORE_RISK("Take more risks"), SHOOT_MORE("Shoot more often"),
    DRIBBLE_MORE("Dribble more"), CROSS_MORE("Cross more often"), PRESS_MORE("Press more"), TACKLE_HARDER("Tackle harder"), MARK_TIGHTER("Mark tighter");

    public final String label;

    PlayerInstruction(String label) { this.label = label; }
}
