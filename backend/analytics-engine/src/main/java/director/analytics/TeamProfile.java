package director.analytics;

import java.util.*;

/** A team's season compared with every other team in the same competition. */
public record TeamProfile(int matches, String confidence, List<Metric> metrics, List<Advice> advice) {
    public enum Area { ATTACK, POSSESSION, DEFENCE, PRESSING, SET_PIECES, PHYSICAL }

    /** @param rank 1 = best. For neutral measures such as possession, 1 = most */
    public record Metric(String id, String label, Area area, double value, double average, int rank, int teams) {}

    /** @param evidence the numbers behind it, so the user can judge */
    public record Advice(String title, String text, String evidence, double weight) {}

    private record Def(String id, String label, Area area, boolean lowIsGood, java.util.function.ToDoubleBiFunction<Map<String, Double>, Map<String, Double>> f) {}

    private static double v(Map<String, Double> m, String k) { return m.getOrDefault(k, 0.0); }

    private static double per(double a, double b) { return b == 0 ? 0 : a / b; }

    /** @param own the team's averages per match, @param opp its opponents' in the same matches */
    private static final List<Def> DEFS = List.of(
            new Def("goals", "Goals", Area.ATTACK, false, (o, p) -> v(o, "goals")), new Def("xg", "xG", Area.ATTACK, false, (o, p) -> v(o, "xg")),
            new Def("shots", "Shots", Area.ATTACK, false, (o, p) -> v(o, "shots")), new Def("xgPerShot", "xG per shot", Area.ATTACK, false, (o, p) -> per(v(o, "xg"), v(o, "shots"))),
            new Def("bigChances", "Big chances", Area.ATTACK, false, (o, p) -> v(o, "bigChances")), new Def("boxEntries", "Penalty-area entries", Area.ATTACK, false, (o, p) -> v(o, "boxEntries")),
            new Def("finalThirdEntries", "Final-third entries", Area.ATTACK, false, (o, p) -> v(o, "finalThirdEntries")), new Def("counterXg", "xG after winning the ball", Area.ATTACK, false, (o, p) -> v(o, "counterXg")),
            new Def("possession", "Possession %", Area.POSSESSION, false, (o, p) -> v(o, "possession")), new Def("fieldTilt", "Field tilt %", Area.POSSESSION, false, (o, p) -> v(o, "fieldTilt")),
            new Def("progressivePasses", "Progressive passes", Area.POSSESSION, false, (o, p) -> v(o, "progressivePasses")), new Def("progressiveCarries", "Progressive carries", Area.POSSESSION, false, (o, p) -> v(o, "progressiveCarries")),
            new Def("buildUpCompletion", "Build-up completion %", Area.POSSESSION, false, (o, p) -> v(o, "buildUpCompletion")),
            new Def("goalsAgainst", "Goals conceded", Area.DEFENCE, true, (o, p) -> v(p, "goals")), new Def("xga", "xG conceded", Area.DEFENCE, true, (o, p) -> v(p, "xg")),
            new Def("xgd", "xG difference", Area.DEFENCE, false, (o, p) -> v(o, "xg") - v(p, "xg")), new Def("xgPerShotAgainst", "xG per shot conceded", Area.DEFENCE, true, (o, p) -> per(v(p, "xg"), v(p, "shots"))),
            new Def("throughAgainst", "Through balls conceded", Area.DEFENCE, true, (o, p) -> v(p, "throughBallsCompleted")), new Def("counterXgAgainst", "xG conceded after losing the ball", Area.DEFENCE, true, (o, p) -> v(p, "counterXg")),
            new Def("ppda", "Passes allowed per defensive action", Area.PRESSING, true, (o, p) -> v(o, "ppda")), new Def("highTurnovers", "High turnovers", Area.PRESSING, false, (o, p) -> v(o, "highTurnovers")),
            new Def("setPieceXg", "Set-piece xG", Area.SET_PIECES, false, (o, p) -> v(o, "setPieceXg")), new Def("setPieceXgAgainst", "Set-piece xG conceded", Area.SET_PIECES, true, (o, p) -> v(p, "setPieceXg")),
            new Def("distanceKm", "Distance (km)", Area.PHYSICAL, false, (o, p) -> v(o, "distanceKm")), new Def("endCondition", "Condition at full time", Area.PHYSICAL, false, (o, p) -> v(o, "endCondition")));

    /**
     * @param own     averages per match by club, keyed like {@link TeamStats}
     * @param against averages of their opponents
     */
    public static TeamProfile of(long club, int matches, Map<Long, Map<String, Double>> own, Map<Long, Map<String, Double>> against) {
        String confidence = matches < 5 ? "LOW" : matches < 12 ? "MEDIUM" : "HIGH";
        if (!own.containsKey(club)) return new TeamProfile(0, "LOW", List.of(), List.of());
        List<Metric> out = new ArrayList<>();
        Map<String, Double> z = new HashMap<>(), val = new HashMap<>(), avg = new HashMap<>();
        for (Def d : DEFS) {
            double mine = d.f.applyAsDouble(own.get(club), against.get(club));
            double[] all = own.keySet().stream().mapToDouble(c -> d.f.applyAsDouble(own.get(c), against.get(c))).toArray();
            double mean = Arrays.stream(all).average().orElse(0), sd = Math.sqrt(Arrays.stream(all).map(x -> (x - mean) * (x - mean)).average().orElse(0));
            int rank = 1 + (int) Arrays.stream(all).filter(x -> d.lowIsGood ? x < mine - 1e-9 : x > mine + 1e-9).count();
            out.add(new Metric(d.id, d.label, d.area, MatchAnalysis.round(mine, 3), MatchAnalysis.round(mean, 3), rank, all.length));
            z.put(d.id, sd < 1e-9 ? 0 : (mine - mean) / sd);
            val.put(d.id, mine);
            avg.put(d.id, mean);
        }
        return new TeamProfile(matches, confidence, out, matches < 5 || own.size() < 6 ? List.of() : advise(z, val, avg, own.get(club)));
    }

    private static List<Advice> advise(Map<String, Double> z, Map<String, Double> v, Map<String, Double> m, Map<String, Double> raw) {
        List<Advice> l = new ArrayList<>();
        if (z.get("shots") > .4 && z.get("xgPerShot") < -.6) l.add(new Advice("Shoot from better places", "You take plenty of shots, but from poor positions. Work on getting into the penalty area before trying to shoot more often.", say("xG per shot", v, m, "xgPerShot", 3) + "; " + say("shots", v, m, "shots", 1), -z.get("xgPerShot")));
        if (z.get("fieldTilt") > .5 && z.get("boxEntries") < -.2) l.add(new Advice("Turn territory into chances", "You play in the opponent's third but rarely get into the area. More runs beyond the defence or play from wide could help.", say("field tilt", v, m, "fieldTilt", 0) + "; " + say("area entries", v, m, "boxEntries", 1), z.get("fieldTilt") - z.get("boxEntries")));
        if (z.get("buildUpCompletion") < -.7) l.add(new Advice("Your build-up breaks down", "Passes out of your own third fail more than elsewhere. Consider more direct goal kicks or a deeper midfielder to offer an outlet.", say("build-up completion", v, m, "buildUpCompletion", 0), -z.get("buildUpCompletion")));
        if (z.get("counterXgAgainst") > .7) l.add(new Advice("Exposed when you lose the ball", "Opponents create a lot right after winning it. Keep more players behind the ball, or press at once to delay them.", say("xG conceded after losing the ball", v, m, "counterXgAgainst", 2), z.get("counterXgAgainst")));
        if (z.get("throughAgainst") > .8) l.add(new Advice("Balls behind your defence", "Opponents find runners behind you more than is usual. A slightly deeper line or more pressure on the passer reduces this.", say("through balls conceded", v, m, "throughAgainst", 1), z.get("throughAgainst")));
        if (z.get("setPieceXgAgainst") > .8) l.add(new Advice("Vulnerable at set pieces", "Set pieces against you are more dangerous than average. Spend training time on defending them.", say("set-piece xG conceded", v, m, "setPieceXgAgainst", 2), z.get("setPieceXgAgainst")));
        if (z.get("setPieceXg") < -.8) l.add(new Advice("Set pieces bring you little", "Rehearsed routines are an underused source of chances for you.", say("set-piece xG", v, m, "setPieceXg", 2), -z.get("setPieceXg")));
        if (z.get("ppda") < -.6 && z.get("highTurnovers") < .1) l.add(new Advice("The press costs more than it wins", "You press more than most but do not win the ball high. The pressing may lack coordination; train it or press less often.", say("passes allowed per defensive action", v, m, "ppda", 1) + "; " + say("high turnovers", v, m, "highTurnovers", 1), -z.get("ppda")));
        double left = v(raw, "leftShare"), right = v(raw, "rightShare");
        if (Math.max(left, right) > 45) l.add(new Advice("Predictable attacks", "Most of your attacks go down the " + (left > right ? "left" : "right") + ". Opponents can prepare for that.", String.format(Locale.ROOT, "%.0f%% of advanced passes on that side", Math.max(left, right)), (Math.max(left, right) - 40) / 6));
        double luck = v.get("goals") - v.get("xg");
        if (Math.abs(luck) > .35) l.add(new Advice(luck > 0 ? "Scoring more than your chances suggest" : "Scoring less than your chances suggest", luck > 0 ? "This rate is hard to sustain, so do not rely on it." : "The chances are there. Results should improve even without changes.",
                String.format(Locale.ROOT, "%.2f goals from %.2f xG per match", v.get("goals"), v.get("xg")), Math.abs(luck) * 2));
        l.sort(Comparator.comparingDouble(a -> -a.weight));
        return List.copyOf(l.subList(0, Math.min(5, l.size())));
    }

    private static String say(String what, Map<String, Double> v, Map<String, Double> m, String k, int dp) { return String.format(Locale.ROOT, "%s %." + dp + "f, league average %." + dp + "f", what, v.get(k), m.get(k)); }
}
