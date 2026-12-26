package director.world.competition;

import static org.junit.jupiter.api.Assertions.*;

import director.world.competition.Zone.Kind;

import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.stream.*;

class EuropeTest {
    private static List<Long> clubs(int from, int n) { return LongStream.range(from, from + n).boxed().toList(); }

    @Test void theLeaguePhaseIsBalancedAndKeepsCountriesApart() {
        // Champions League, Europa League and Conference League as the game fills them.
        int[][] fields = {{36, 8, 6, 5, 5, 4, 4, 2, 2, 2, 1, 1, 1, 1, 1, 1}, {36, 8, 3, 3, 3, 3, 3, 2, 2, 2, 2, 2, 2, 2, 2, 2, 1, 1, 1}, {36, 6, 3, 3, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2}, {8, 6, 2, 2, 2, 1, 1}};
        for (int[] f : fields) for (long seed = 1; seed <= 12; seed++) {
            var clubs = clubs(1, f[0]);
            Map<Long, String> country = new HashMap<>();
            for (int c = 2, at = 0; c < f.length; c++) for (int i = 0; i < f[c]; i++) country.put(clubs.get(at++), "C" + c);
            var draw = LeaguePhase.draw(clubs, country, f[1], seed);
            assertEquals(f[0] * f[1] / 2, draw.size());
            Set<Set<Long>> met = new HashSet<>();
            for (long c : clubs) {
                assertEquals(f[1] / 2, draw.stream().filter(p -> p.home() == c).count(), "home matches");
                assertEquals(f[1] / 2, draw.stream().filter(p -> p.away() == c).count(), "away matches");
                assertEquals(f[1], draw.stream().filter(p -> p.home() == c || p.away() == c).map(FixtureGenerator.Pairing::round).distinct().count(), "one match per round");
            }
            for (var p : draw) assertTrue(met.add(Set.of(p.home(), p.away())), "nobody meets twice");
            long same = draw.stream().filter(p -> country.get(p.home()).equals(country.get(p.away()))).count();
            // With eight clubs and six matches each, only one opponent can be avoided.
            assertEquals(0, same, f[0] + " clubs, seed " + seed);
            assertEquals(draw, LeaguePhase.draw(clubs, country, f[1], seed));
        }
    }

    @Test void aSeededDrawIsFairFromEveryPot() {
        int[][] fields = {{36, 8, 4, 6, 5, 5, 4, 4, 2, 2, 2, 1, 1, 1, 1, 1, 1}, {36, 8, 4, 3, 3, 3, 3, 3, 2, 2, 2, 2, 2, 2, 2, 2, 2, 1, 1, 1}, {36, 6, 6, 3, 3, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2, 2}};
        for (int[] f : fields) for (long seed = 1; seed <= 12; seed++) {
            var clubs = clubs(1, f[0]);
            List<String> from = new ArrayList<>();
            for (int c = 3; c < f.length; c++) for (int i = 0; i < f[c]; i++) from.add("C" + c);
            Collections.shuffle(from, new Random(seed)); // countries spread over the pots
            Map<Long, String> country = new HashMap<>();
            for (int i = 0; i < f[0]; i++) country.put(clubs.get(i), from.get(i));
            var draw = LeaguePhase.draw(clubs, country, f[1], f[2], seed);
            assertEquals(f[0] * f[1] / 2, draw.size());
            assertEquals(draw.size(), draw.stream().map(p -> Set.of(p.home(), p.away())).distinct().count(), "nobody meets twice");
            int size = f[0] / f[2], each = f[1] / f[2], wide = 3 - each;
            for (long c : clubs) {
                var home = draw.stream().filter(p -> p.home() == c).map(FixtureGenerator.Pairing::away).toList();
                var away = draw.stream().filter(p -> p.away() == c).map(FixtureGenerator.Pairing::home).toList();
                var all = Stream.concat(home.stream(), away.stream()).toList();
                assertEquals(f[1], draw.stream().filter(p -> p.home() == c || p.away() == c).map(FixtureGenerator.Pairing::round).distinct().count(), "one match per round");
                for (int p = 0; p < f[2]; p++) { int q = p; assertEquals(each, all.stream().filter(o -> (o - 1) / size == q).count(), "opponents from pot " + (p + 1)); }
                for (int g = 0; g < f[1] / 2; g++) { int q = g; assertEquals(1, home.stream().filter(o -> (o - 1) / size / wide == q).count(), "one of the two at home"); }
                for (String k : new HashSet<>(from)) assertTrue(all.stream().filter(o -> country.get(o).equals(k)).count() <= (k.equals(country.get(c)) ? 0 : 2), "countries");
            }
            assertEquals(draw, LeaguePhase.draw(clubs, country, f[1], f[2], seed));
        }
    }

    @Test void twentyFourPlacesMeanPlayOffsForSixteen() {
        var rules = CompetitionRules.phase(8, 24, List.of(TieBreaker.GOAL_DIFFERENCE));
        assertEquals(8, rules.directPlaces());
        assertEquals(List.of(new Zone(1, 8, Kind.KNOCKOUT), new Zone(9, 24, Kind.KNOCKOUT_PLAYOFF)), rules.zones());
        assertEquals(16, CompetitionRules.phase(8, 16, List.of(TieBreaker.GOAL_DIFFERENCE)).directPlaces());
        // Ninth against twenty-fourth, with the better club at home in the second leg.
        assertArrayEquals(new long[]{24, 9}, Knockout.seededDraw(clubs(9, 16)).getFirst());
    }

    @Test void holdersAndSparePlacesFillTheFields() {
        Map<Kind, List<Long>> earned = Map.of(Kind.CHAMPIONS_LEAGUE, clubs(1, 34), Kind.EUROPA_LEAGUE, clubs(101, 32), Kind.CONFERENCE_LEAGUE, clubs(201, 31));
        var quiet = EuropeanEntry.fields(earned, Map.of(Kind.CHAMPIONS_LEAGUE, 1L, Kind.EUROPA_LEAGUE, 2L, Kind.CONFERENCE_LEAGUE, 101L), clubs(301, 40));
        assertEquals(List.of(36, 36, 36), Stream.of(Kind.CHAMPIONS_LEAGUE, Kind.EUROPA_LEAGUE, Kind.CONFERENCE_LEAGUE).map(k -> quiet.get(k).size()).toList());
        var busy = EuropeanEntry.fields(earned, Map.of(Kind.CHAMPIONS_LEAGUE, 1L, Kind.EUROPA_LEAGUE, 305L, Kind.CONFERENCE_LEAGUE, 306L), clubs(301, 40));
        assertTrue(busy.get(Kind.CHAMPIONS_LEAGUE).containsAll(List.of(305L, 101L)));
        assertEquals(36, busy.get(Kind.CHAMPIONS_LEAGUE).size());
        assertTrue(busy.get(Kind.EUROPA_LEAGUE).contains(306L));
        var all = busy.values().stream().flatMap(List::stream).toList();
        assertEquals(all.size(), new HashSet<>(all).size(), "nobody plays in two competitions");
        // In the first season there are no holders.
        assertEquals(36, EuropeanEntry.fields(earned, Map.of(), clubs(301, 40)).get(Kind.CHAMPIONS_LEAGUE).size());
    }
}
