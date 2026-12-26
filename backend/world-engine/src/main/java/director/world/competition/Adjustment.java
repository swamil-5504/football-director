package director.world.competition;

/** A points deduction (negative) or award (positive). Only adjustments in force count. */
public record Adjustment(long club, int points, Status status) {
    public enum Status { ACTIVE, SUSPENDED, UNDER_APPEAL, REVERSED;
        /** A deduction under appeal stands until it is overturned. */
        public boolean inForce() { return this == ACTIVE || this == UNDER_APPEAL; } }
}
