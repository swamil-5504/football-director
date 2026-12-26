package director.world.competition;

import java.util.*;
import java.util.function.ToIntFunction;

/** Builds tables from results. The results are the only input: there are no running totals to fall out of step. */
public final class LeagueTable {
    private LeagueTable() {}

    public enum Scope { ALL, HOME, AWAY }

    public static List<Standing> calculate(CompetitionRules rules, Collection<Long> clubs, Collection<Result> results, Collection<Adjustment> adjustments, long seed) {
        return calculate(rules, clubs, results, adjustments, Scope.ALL, Integer.MAX_VALUE, seed);
    }

    /** @param last only count each club's most recent matches in scope; adjustments are ignored for partial tables */
    public static List<Standing> calculate(CompetitionRules rules, Collection<Long> clubs, Collection<Result> results, Collection<Adjustment> adjustments, Scope scope, int last, long seed) {
        List<Result> ordered = unique(results);
        boolean partial = scope != Scope.ALL || last != Integer.MAX_VALUE;
        Map<Long, Row> rows = new LinkedHashMap<>();
        for (long c : clubs) rows.put(c, new Row(c));
        for (Result r : ordered) if (!rows.containsKey(r.home()) || !rows.containsKey(r.away())) throw new IllegalArgumentException("Result " + r.fixtureId() + " involves an unregistered club");
        for (Row row : rows.values()) {
            List<Result> mine = ordered.stream().filter(r -> scope == Scope.HOME ? r.home() == row.club : scope == Scope.AWAY ? r.away() == row.club : r.involves(row.club)).toList();
            if (mine.size() > last) mine = mine.subList(mine.size() - last, mine.size());
            for (Result r : mine) row.add(rules, r);
        }
        if (!partial) for (Adjustment a : adjustments) {
            Row row = rows.get(a.club());
            if (row == null || !a.status().inForce()) continue;
            if (a.points() < 0) row.deducted -= a.points(); else row.added += a.points();
        }
        List<List<Row>> groups = split(List.of(new ArrayList<>(rows.values())), r -> -r.points());
        List<List<Row>> ranked = new ArrayList<>();
        for (List<Row> g : groups) ranked.addAll(separate(rules, g, ordered, 0, seed));

        List<Standing> table = new ArrayList<>();
        int position = 1;
        for (List<Row> g : ranked) {
            g.sort(Comparator.comparingLong(r -> r.club));
            for (Row r : g) table.add(r.toStanding(position, g.size() > 1));
            position += g.size();
        }
        return table;
    }

    /** Keeps one result per fixture, so a result delivered twice cannot count twice. */
    private static List<Result> unique(Collection<Result> results) {
        Map<Long, Result> byFixture = new LinkedHashMap<>();
        for (Result r : results) {
            Result old = byFixture.putIfAbsent(r.fixtureId(), r);
            if (old != null && !old.equals(r)) throw new IllegalArgumentException("Conflicting results for fixture " + r.fixtureId());
        }
        return byFixture.values().stream().sorted(Comparator.comparingLong(Result::order).thenComparingLong(Result::fixtureId)).toList();
    }

    /** Applies the criteria from {@code index} on. When head-to-head splits a group, each part starts a new mini-table. */
    private static List<List<Row>> separate(CompetitionRules rules, List<Row> group, List<Result> results, int index, long seed) {
        if (group.size() == 1 || index >= rules.tieBreakers().size()) return List.of(new ArrayList<>(group));
        TieBreaker t = rules.tieBreakers().get(index);
        if (t == TieBreaker.PLAYOFF) return List.of(new ArrayList<>(group));
        ToIntFunction<Row> key = key(rules, t, group, results, seed);
        List<List<Row>> parts = split(List.of(group), key);
        if (parts.size() == 1) return separate(rules, group, results, index + 1, seed);
        // Fewer clubs are level now, so their mini-table is rebuilt from the first head-to-head criterion.
        int again = index + 1;
        if (t.headToHead()) for (int i = 0; i <= index; i++) if (rules.tieBreakers().get(i).headToHead()) { again = i; break; }
        List<List<Row>> out = new ArrayList<>();
        for (List<Row> p : parts) out.addAll(separate(rules, p, results, again, seed));
        return out;
    }

    private static ToIntFunction<Row> key(CompetitionRules rules, TieBreaker t, List<Row> group, List<Result> results, long seed) {
        if (t.headToHead()) {
            Set<Long> ids = new HashSet<>();
            for (Row r : group) ids.add(r.club);
            Map<Long, Row> mini = new HashMap<>();
            for (Row r : group) mini.put(r.club, new Row(r.club));
            for (Result r : results) if (ids.contains(r.home()) && ids.contains(r.away())) { mini.get(r.home()).add(rules, r); mini.get(r.away()).add(rules, r); }
            return switch (t) {
                case HEAD_TO_HEAD_POINTS -> r -> -mini.get(r.club).points;
                case HEAD_TO_HEAD_GOAL_DIFFERENCE -> r -> -(mini.get(r.club).gf - mini.get(r.club).ga);
                case HEAD_TO_HEAD_GOALS -> r -> -mini.get(r.club).gf;
                default -> r -> -mini.get(r.club).awayGoals;
            };
        }
        return switch (t) {
            case GOAL_DIFFERENCE -> r -> r.ga - r.gf;
            case GOALS_SCORED -> r -> -r.gf;
            case AWAY_GOALS -> r -> -r.awayGoals;
            case WINS -> r -> -r.w;
            case AWAY_WINS -> r -> -r.awayWins;
            case FAIR_PLAY -> r -> r.fairPlay;
            case LOTS -> {
                List<Long> ids = new ArrayList<>(group.stream().map(r -> r.club).sorted().toList());
                Collections.shuffle(ids, new Random(seed));
                yield r -> ids.indexOf(r.club);
            }
            default -> r -> 0;
        };
    }

    private static List<List<Row>> split(List<List<Row>> groups, ToIntFunction<Row> key) {
        List<List<Row>> out = new ArrayList<>();
        for (List<Row> g : groups) {
            TreeMap<Integer, List<Row>> m = new TreeMap<>();
            for (Row r : g) m.computeIfAbsent(key.applyAsInt(r), k -> new ArrayList<>()).add(r);
            out.addAll(m.values());
        }
        return out;
    }

    private static final class Row {
        final long club;
        int p, w, d, l, gf, ga, points, awayGoals, awayWins, clean, fairPlay, deducted, added;
        final List<Character> form = new ArrayList<>();

        Row(long club) { this.club = club; }

        void add(CompetitionRules rules, Result r) {
            int f = r.goalsFor(club), a = r.goalsAgainst(club);
            p++;
            gf += f;
            ga += a;
            points += rules.points(f, a);
            if (f > a) w++; else if (f == a) d++; else l++;
            if (a == 0) clean++;
            if (club == r.away()) { awayGoals += f; if (f > a) awayWins++; }
            var c = club == r.home() ? r.homeCards() : r.awayCards();
            fairPlay += rules.fairPlay().score(c.yellows(), c.secondYellows(), c.straightReds());
            form.add(f > a ? 'W' : f == a ? 'D' : 'L');
        }

        int points() { return points - deducted + added; }

        Standing toStanding(int position, boolean shared) { return new Standing(position, club, p, w, d, l, gf, ga, points, deducted, added, clean, fairPlay, List.copyOf(form), shared); }
    }
}
