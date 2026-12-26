package director.lab;

import director.analytics.*;
import director.domain.*;
import director.domain.TeamInstructions.*;
import director.match.*;

import java.util.*;
import java.util.function.ToDoubleFunction;
import java.util.stream.IntStream;

/**
 * The simulation laboratory: plays many seeded matches between configurable teams and prints what kind of football
 * came out. Usage: {@code gradlew :sim-lab:run --args="[matches]"}.
 */
public final class SimLab {
    private SimLab() {}

    /** Two evenly matched squads with realistic position-by-position differences. */
    public static TeamSheet squad(long base, String name, Tactic tactic, int level, boolean managed) {
        List<MatchPlayer> xi = new ArrayList<>(), bench = new ArrayList<>();
        for (int i = 0; i < 11; i++) xi.add(player(base + i, tactic.slots().get(i).position(), level));
        Position[] b = {Position.GK, Position.CB, Position.LB, Position.DM, Position.CM, Position.AM, Position.RW, Position.ST, Position.ST};
        for (int i = 0; i < b.length; i++) bench.add(player(base + 11 + i, b[i], level - 5));
        return new TeamSheet(base, name, tactic, xi, bench, .85, managed);
    }

    public static MatchPlayer player(long id, Position pos, int level) {
        var r = new SplittableRandom(id * 7919 + 13);
        Map<Attr, Integer> m = new EnumMap<>(Attr.class);
        for (Attr a : Attr.values()) m.put(a, level + bias(pos, a) + (int) Math.round(r.nextGaussian() * 4));
        return new MatchPlayer(id, pos + " " + id, (int) (id % 100), pos, Attributes.of(m), 1, .7);
    }

    /** How a position's typical attributes differ from the player's overall level. */
    static int bias(Position pos, Attr a) {
        if (a.group == Attr.Group.GOALKEEPING) return pos == Position.GK ? 2 : -60;
        if (pos == Position.GK) return a.group == Attr.Group.PHYSICAL ? -10 : a == Attr.PASSING || a == Attr.FIRST_TOUCH ? -20 : -25;
        double d = pos.depth();
        return switch (a) {
            case TACKLING, MARKING, DEFENSIVE_AWARENESS -> d < 1 ? 4 : d < 2 ? 3 : d < 3 ? -6 : -28;
            case POSITIONING -> d < 2 ? 3 : d < 3 ? -3 : -20;
            case FINISHING -> d < 1 ? -32 : d < 2 ? -20 : d < 3 ? -9 : d < 4 ? 0 : 6;
            case LONG_SHOTS -> d < 1 ? -25 : d < 3 ? -4 : 0;
            case DRIBBLING, OFF_THE_BALL -> pos == Position.CB ? -22 : d < 2 ? -8 : d < 3 ? -2 : 4;
            case CROSSING -> pos == Position.CB || pos == Position.ST ? -20 : pos.lane() != 0 ? 3 : -6;
            case PASSING, VISION, TECHNIQUE, FIRST_TOUCH -> pos == Position.CB ? -8 : d < 1 ? -4 : d < 4 ? 4 : -2;
            case HEADING, STRENGTH, JUMPING -> pos == Position.CB ? 7 : pos == Position.ST ? 1 : -10;
            case ACCELERATION, SPRINT_SPEED, AGILITY -> pos == Position.CB ? -8 : pos.lane() != 0 ? 5 : 0;
            case SET_PIECES, PENALTIES -> -10;
            default -> 0;
        };
    }

    /** Averages over many matches. Side 0 plays at a neutral venue so that only tactics differ. */
    public static final class Batch {
        public final List<MatchAnalysis> all;
        public final double homeWins, draws, awayWins;

        Batch(List<MatchAnalysis> all) {
            this.all = all;
            homeWins = 100.0 * all.stream().filter(a -> a.teams[0].goals() > a.teams[1].goals()).count() / all.size();
            draws = 100.0 * all.stream().filter(a -> a.teams[0].goals() == a.teams[1].goals()).count() / all.size();
            awayWins = 100 - homeWins - draws;
        }

        public double avg(int side, ToDoubleFunction<TeamStats> f) { return all.stream().mapToDouble(a -> f.applyAsDouble(a.teams[side])).average().orElse(0); }
    }

    public static Batch run(TeamSheet a, TeamSheet b, int n, long seed, boolean neutral) {
        return new Batch(IntStream.range(0, n).parallel().mapToObj(i ->
                MatchAnalysis.of(MatchSimulation.play(a, b, new MatchContext(seed + i * 1009L, neutral, .5, 1, MatchContext.Weather.CLEAR, false, false, 0, 0)))).toList());
    }

    public static Batch duel(Tactic a, Tactic b, int n) { return run(squad(100, "A", a, 72, false), squad(300, "B", b, 72, false), n, 42, true); }

    static final TeamInstructions BASE = TeamInstructions.balanced();

    static TeamInstructions press() { return BASE.outOfPossession(Block.HIGH, DefensiveLine.HIGH, 5, 3, true, true, Trap.NONE, Marking.MIXED, LineBehaviour.STEP_UP).transition(OnLoss.COUNTER_PRESS, OnWin.BALANCED, Distribution.MIXED, false); }
    static TeamInstructions outFromBack() { return BASE.inPossession(Passing.SHORT, 3, 3, true, false).transition(OnLoss.BALANCED, OnWin.HOLD_SHAPE, Distribution.CENTRE_BACKS, false); }
    static TeamInstructions lowBlock() { return BASE.withMentality(-1).outOfPossession(Block.LOW, DefensiveLine.DEEP, 2, 2, false, false, Trap.NONE, Marking.ZONAL, LineBehaviour.DROP_OFF).transition(OnLoss.REGROUP, OnWin.COUNTER, Distribution.MIXED, false); }
    static TeamInstructions direct() { return BASE.inPossession(Passing.DIRECT, 4, 3, false, true).transition(OnLoss.BALANCED, OnWin.COUNTER, Distribution.TARGET_FORWARD, true); }
    static TeamInstructions highLine() { return BASE.outOfPossession(Block.MID, DefensiveLine.HIGH, 3, 3, false, false, Trap.NONE, Marking.MIXED, LineBehaviour.STEP_UP); }

    public static void main(String[] args) {
        int n0 = args.length > 0 ? Integer.parseInt(args[0]) : 300; int n = n0;
        long t0 = System.nanoTime();
        String f = "4-3-3";
        var base = Formations.tactic(f, BASE);
        Batch league = run(squad(100, "Home", base, 72, true), squad(300, "Away", base, 72, true), n, 7, false);
        System.out.printf("%d matches in %.1fs%n", n, (System.nanoTime() - t0) / 1e9);
        print("Baseline, equal teams, home advantage", league);
        if (args.length > 1 && args[1].equals("base")) return;
        print("Better team at home (78 v 68)", run(squad(100, "H", base, 78, true), squad(300, "A", base, 68, true), n, 7, false));
        print("1a neutral reference: balanced v build-up", duel(base, base.with(outFromBack()), n));
        print("1b high press v build-up from the back", duel(base.with(press()), base.with(outFromBack()), n));
        print("1c high press v direct", duel(base.with(press()), base.with(direct()), n));
        print("2 low block v possession", duel(Formations.tactic("5-3-2", lowBlock()), base.with(outFromBack()), n));
        print("3a high line v direct counter", duel(base.with(highLine()), base.with(direct()), n));
        print("3b standard line v direct counter", duel(base, base.with(direct()), n));
        print("4a wide attack v narrow defence", duel(base.with(BASE.inPossession(Passing.MIXED, 3, 5, false, false).finalThird(false, true, true, false, Focus.BALANCED)),
                base.with(BASE.outOfPossession(Block.MID, DefensiveLine.STANDARD, 3, 1, false, false, Trap.INSIDE, Marking.MIXED, LineBehaviour.HOLD)), n));
        print("4b narrow attack v narrow defence", duel(base.with(BASE.inPossession(Passing.MIXED, 3, 1, false, false).finalThird(false, false, false, true, Focus.CENTRE)),
                base.with(BASE.outOfPossession(Block.MID, DefensiveLine.STANDARD, 3, 1, false, false, Trap.INSIDE, Marking.MIXED, LineBehaviour.HOLD)), n));
        print("5 high tempo v low tempo", duel(base.with(BASE.inPossession(Passing.MIXED, 5, 3, false, false)), base.with(BASE.inPossession(Passing.MIXED, 1, 3, false, false)), n));
        print("6a man marking v fixed positions", duel(base.with(marking(Marking.MAN)), rotations(false), n));
        print("6b man marking v rotations", duel(base.with(marking(Marking.MAN)), rotations(true), n));
        print("6c zonal v rotations", duel(base.with(marking(Marking.ZONAL)), rotations(true), n));
        System.out.printf("total %.1fs%n", (System.nanoTime() - t0) / 1e9);
    }

    static TeamInstructions marking(Marking m) { return BASE.outOfPossession(Block.MID, DefensiveLine.STANDARD, 3, 3, false, false, Trap.NONE, m, LineBehaviour.HOLD); }

    static Tactic rotations(boolean on) {
        Tactic t = Formations.tactic("4-3-3", BASE);
        for (int i = 5; i < 11; i++) {
            TacticSlot s = t.slots().get(i);
            t = t.withSlot(i, new TacticSlot(s.x(), s.y(), s.role(), s.duty(), Set.of(on ? PlayerInstruction.ROAM : PlayerInstruction.HOLD_POSITION)));
        }
        return t;
    }

    private static void print(String title, Batch b) {
        System.out.printf("%n== %s ==  W %.0f D %.0f L %.0f%n", title, b.homeWins, b.draws, b.awayWins);
        for (int s = 0; s < 2; s++) {
            final int k = s;
            System.out.printf(Locale.ROOT, "%s goals %.2f xG %.2f shots %.1f sot %.1f xg/s %.3f blk %.1f big %.1f setxG %.2f ctrxG %.2f | poss %.0f pass %.0f acc %.1f build %.0f long %.0f cross %.0f/%.1f thru %.1f/%.1f prog %.0f f3 %.0f box %.0f%n",
                    s == 0 ? "A" : "B", b.avg(k, TeamStats::goals), b.avg(k, TeamStats::xg), b.avg(k, TeamStats::shots), b.avg(k, TeamStats::shotsOnTarget), b.avg(k, TeamStats::xg) / b.avg(k, TeamStats::shots), b.avg(k, TeamStats::blockedShots),
                    b.avg(k, TeamStats::bigChances), b.avg(k, TeamStats::setPieceXg), b.avg(k, TeamStats::counterXg), b.avg(k, TeamStats::possession), b.avg(k, TeamStats::passes), 100 * b.avg(k, TeamStats::passesCompleted) / b.avg(k, TeamStats::passes), b.avg(k, TeamStats::buildUpCompletion),
                    b.avg(k, TeamStats::longPasses), b.avg(k, TeamStats::crosses), b.avg(k, TeamStats::crossesCompleted), b.avg(k, TeamStats::throughBalls), b.avg(k, TeamStats::throughBallsCompleted), b.avg(k, TeamStats::progressivePasses), b.avg(k, TeamStats::finalThirdEntries), b.avg(k, TeamStats::boxEntries));
            System.out.printf(Locale.ROOT, "  ppda %.1f rec %.0f high %.1f tkl %.0f/%.0f int %.0f clr %.0f drib %.0f/%.0f aer %.0f fouls %.1f yel %.2f red %.2f off %.1f cor %.1f | km %.0f spr %.1f end %.2f%n",
                    b.avg(k, TeamStats::ppda), b.avg(k, TeamStats::recoveries), b.avg(k, TeamStats::highTurnovers), b.avg(k, TeamStats::tackles), b.avg(k, TeamStats::tackleAttempts), b.avg(k, TeamStats::interceptions), b.avg(k, TeamStats::clearances),
                    b.avg(k, TeamStats::dribblesCompleted), b.avg(k, TeamStats::dribbles), b.avg(k, TeamStats::aerials), b.avg(k, TeamStats::fouls), b.avg(k, TeamStats::yellows), b.avg(k, TeamStats::reds), b.avg(k, TeamStats::offsides), b.avg(k, TeamStats::corners),
                    b.avg(k, TeamStats::distanceKm), b.avg(k, TeamStats::sprintKm), b.avg(k, TeamStats::endCondition));
        }
    }
}
