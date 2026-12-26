package director.match;

/**
 * The people in charge. They have habits and make mistakes, but never lean towards a club.
 *
 * @param assistantAccuracy 0-1 how rarely the assistants miss an offside
 * @param var               whether this competition uses video review
 */
public record Officials(Referee referee, double assistantAccuracy, String fourthOfficial, boolean var) {
    /**
     * Reputation, experience and advantage run 0-1; the others are multipliers with 1 as the average referee.
     *
     * @param experience    makes decisions consistent and accurate
     * @param foulDetection how readily contact is given as a foul
     * @param advantage     how often play goes on for a side in a good position
     * @param cardThreshold above 1 means fewer cards
     * @param penalties     how readily contact in the box is given
     * @param addedTime     how much of the lost time is played
     */
    public record Referee(String name, double reputation, double experience, double foulDetection, double advantage, double cardThreshold, double penalties, double addedTime) {
        public Referee {
            reputation = Math.clamp(reputation, 0, 1);
            experience = Math.clamp(experience, 0, 1);
            advantage = Math.clamp(advantage, 0, 1);
            foulDetection = Math.clamp(foulDetection, .6, 1.5);
            cardThreshold = Math.clamp(cardThreshold, .6, 1.6);
            penalties = Math.clamp(penalties, .6, 1.5);
            addedTime = Math.clamp(addedTime, .6, 1.4);
        }

        public static Referee average(String name) { return new Referee(name, .6, .7, 1, .5, 1, 1, 1); }

        /** How far single decisions stray from this referee's own line. */
        double wobble() { return .30 * (1 - experience); }

        /** Chance of seeing a real foul in the box for what it is. */
        double sees() { return .80 + .14 * experience; }

        /** Chance of giving a penalty for a clean challenge. */
        double imagines() { return .010 * (1 - .7 * experience) * penalties; }
    }

    public Officials { assistantAccuracy = Math.clamp(assistantAccuracy, 0, 1); }

    /** Chance that an offside goes unflagged. */
    double missedFlag() { return .02 + .14 * (1 - assistantAccuracy); }

    /** Chance that a review puts a wrong decision right. */
    static final double VAR_CORRECTS = .9;
}
