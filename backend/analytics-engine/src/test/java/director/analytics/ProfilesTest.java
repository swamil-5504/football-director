package director.analytics;

import static org.junit.jupiter.api.Assertions.*;

import director.analytics.PlayerProfile.*;
import director.match.*;
import org.junit.jupiter.api.Test;

import java.util.*;

class ProfilesTest {
    static Totals player(long id, Group g, int minutes, double goals, double tackles) { return new Totals(id, g, minutes, Map.of("goals", goals, "tackles", tackles, "passes", 100.0, "passesCompleted", 80.0, "ratingMinutes", 7.0 * minutes, "saves", g == Group.GOALKEEPER ? 30.0 : 0)); }

    static List<Totals> pool() {
        var l = new ArrayList<Totals>();
        for (int i = 0; i < 10; i++) { l.add(player(i, Group.FORWARD, 900, i, 20 - i)); l.add(player(100 + i, Group.GOALKEEPER, 900, 0, 0)); }
        return l;
    }

    @Test void threatGrowsTowardsGoalAndTheCentre() {
        assertTrue(Threat.at(100, 34) > Threat.at(88, 34) && Threat.at(88, 34) > Threat.at(60, 34));
        assertTrue(Threat.at(100, 34) > Threat.at(100, 5));
        assertTrue(Threat.at(105, 34) <= .5 && Threat.at(0, 34) < .001);
        assertEquals(0, Threat.added(new MatchEvent(1, 1, 1, 0, EventType.PASS, Outcome.INTERCEPTED, 1, 2, 60, 34, 95, 34, 0, 0, "")));
        assertEquals(0, Threat.added(new MatchEvent(1, 1, 1, 0, EventType.PASS, Outcome.SUCCESS, 1, 2, 90, 34, 60, 34, 0, 0, "")), "a pass back is not punished");
    }

    @Test void playersAreComparedOnlyWithTheirOwnPosition() {
        var best = PlayerProfile.of(player(9, Group.FORWARD, 900, 9, 11), pool(), 450);
        assertEquals(9, best.compared());
        assertEquals(100, best.percentiles().get("goals"));
        assertEquals(0, best.percentiles().get("tackles"));
        var keeper = PlayerProfile.of(player(100, Group.GOALKEEPER, 900, 0, 0), pool(), 450);
        assertTrue(keeper.percentiles().containsKey("saves") && !keeper.percentiles().containsKey("goals"));
        assertEquals(50, keeper.percentiles().get("saves"), "equal to everyone");
        assertTrue(PlayerProfile.of(player(500, Group.WINGER, 900, 9, 9), pool(), 450).percentiles().isEmpty(), "no percentile without enough peers");
        var short_ = PlayerProfile.of(player(9, Group.FORWARD, 450, 9, 11), pool(), 450);
        assertEquals(1.8, short_.values().get("goals"), 1e-9, "per ninety minutes");
    }

    @Test void similarityIsAboutStyleNotLevel() {
        var all = pool();
        var a = PlayerProfile.of(all.get(18), all, 450); // most goals, fewest tackles
        var near = PlayerProfile.of(all.get(16), all, 450);
        var opposite = PlayerProfile.of(all.get(0), all, 450);
        assertTrue(PlayerProfile.similarity(a, near) > 80 && PlayerProfile.similarity(a, opposite) < 20);
        assertEquals(0, PlayerProfile.similarity(a, PlayerProfile.of(all.get(1), all, 450)), "a striker is never like a goalkeeper");
    }

    @Test void adviceNeedsEvidenceAndEnoughMatches() {
        Map<Long, Map<String, Double>> own = new HashMap<>(), against = new HashMap<>();
        for (long c = 1; c <= 18; c++) { own.put(c, team(12, 1.3 + c * .01)); against.put(c, team(12, 1.3)); }
        own.put(1L, team(18, 1.1));
        var p = TeamProfile.of(1, 20, own, against);
        assertEquals("Shoot from better places", p.advice().getFirst().title());
        assertTrue(p.advice().getFirst().evidence().contains("xG per shot 0.061"), p.advice().getFirst().evidence());
        assertEquals(1, p.metrics().stream().filter(m -> m.id().equals("shots")).findFirst().orElseThrow().rank());
        assertEquals(18, p.metrics().stream().filter(m -> m.id().equals("xgPerShot")).findFirst().orElseThrow().rank());
        assertTrue(TeamProfile.of(1, 3, own, against).advice().isEmpty(), "three matches prove nothing");
        assertEquals("LOW", TeamProfile.of(1, 3, own, against).confidence());
    }

    private static Map<String, Double> team(double shots, double xg) { return new HashMap<>(Map.of("shots", shots, "xg", xg, "goals", xg, "ppda", 12.0, "possession", 50.0, "leftShare", 33.0, "rightShare", 33.0)); }
}
