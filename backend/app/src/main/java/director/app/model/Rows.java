package director.app.model;

import java.time.LocalDate;
import java.time.LocalTime;

/** Read models for tables that are handled with plain SQL because they are large or written in bulk. */
public final class Rows {
    private Rows() {}

    public record FixtureRow(long id, long seasonId, String stage, int round, int tie, int leg, long homeId, long awayId, LocalDate matchDate, LocalTime matchTime, boolean neutral, String status) {}

    public record ResultRow(long fixtureId, int homeGoals, int awayGoals, int normalHome, int normalAway, boolean extraTime, Integer shootoutHome, Integer shootoutAway, String resultType, LocalDate officialDate, int revision,
                            int homeYellows, int homeSecondYellows, int homeReds, int awayYellows, int awaySecondYellows, int awayReds) {}
}
