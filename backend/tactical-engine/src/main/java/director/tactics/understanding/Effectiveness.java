package director.tactics.understanding;

import static director.domain.Attr.*;

import director.domain.Attr;
import director.domain.Attributes;
import director.domain.Position;
import director.domain.Tactic;
import director.domain.TacticSlot;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;

/**
 * The tactics-screen view of a line-up in a tactic. The four measurements stay separate on purpose.
 *
 * @param preparation empty when nobody has prepared for this opponent
 */
public record Effectiveness(double understanding, double ability, double buyIn, OptionalDouble preparation, Complexity complexity,
                            Map<PhaseOfPlay, Rating> phases, List<PlayerView> players) {

    public enum Grade { WEAK, MODERATE, STRONG }

    public record Rating(Grade grade, double score, String reason) {}

    public record PlayerView(long id, RoleSuitability suitability, double understanding, BuyIn buyIn, Execution execution) {}

    public record Selected(long id, Attributes attributes, Position position, Understanding understanding, BuyIn buyIn) {}

    /** A phase as a manager talks about it: what must be known, what it takes, and which lines carry it. */
    public enum PhaseOfPlay {
        BUILD_UP("Build-up", 0, 46, new Area[]{Area.BUILD_UP, Area.FORMATION}, PASSING, FIRST_TOUCH, COMPOSURE, DECISIONS),
        HIGH_PRESSING("High pressing", 42, 105, new Area[]{Area.PRESSING_TRIGGERS}, WORK_RATE, STAMINA, ANTICIPATION, TEAMWORK, ACCELERATION),
        SETTLED_DEFENCE("Settled defence", 6, 55, new Area[]{Area.DEFENSIVE_SHAPE, Area.DEFENSIVE_LINE}, POSITIONING, DEFENSIVE_AWARENESS, MARKING, CONCENTRATION),
        DEFENSIVE_TRANSITION("Defensive transitions", 6, 60, new Area[]{Area.TRANSITIONS}, ANTICIPATION, SPRINT_SPEED, POSITIONING, WORK_RATE),
        COUNTER_ATTACK("Counter-attacks", 44, 105, new Area[]{Area.COUNTER_ATTACK, Area.TRANSITIONS}, SPRINT_SPEED, OFF_THE_BALL, PASSING, DECISIONS),
        ATTACKING_BOX("Attacking box movements", 55, 105, new Area[]{Area.ATTACKING_SHAPE, Area.ROTATIONS}, OFF_THE_BALL, ANTICIPATION, FINISHING, FIRST_TOUCH);

        public final String label;
        final double from, to;
        final Area[] areas;
        final Attr[] attributes;

        PhaseOfPlay(String label, double from, double to, Area[] areas, Attr... attributes) {
            this.label = label; this.from = from; this.to = to; this.areas = areas; this.attributes = attributes;
        }
    }

    /** @param lineup players in tactic-slot order */
    public static Effectiveness of(Tactic tactic, List<Selected> lineup, int recentChanges, int standard, OptionalDouble preparation) {
        if (lineup.size() != 11) throw new IllegalArgumentException("A line-up needs 11 players, got " + lineup.size());
        Complexity c = Complexity.of(tactic, recentChanges);
        var players = new ArrayList<PlayerView>();
        double u = 0, a = 0, b = 0;
        for (int i = 0; i < 11; i++) {
            Selected p = lineup.get(i);
            var fit = RoleSuitability.of(p.attributes(), p.position(), tactic.slots().get(i), standard);
            players.add(new PlayerView(p.id(), fit, p.understanding().average(), p.buyIn(), Execution.of(p.understanding(), Learner.of(p.attributes()), p.buyIn(), c)));
            u += p.understanding().average() / 11;
            a += fit.score() / 11;
            b += p.buyIn().acceptance() / 11;
        }
        var phases = new EnumMap<PhaseOfPlay, Rating>(PhaseOfPlay.class);
        for (PhaseOfPlay ph : PhaseOfPlay.values()) phases.put(ph, rate(ph, tactic, lineup, c, standard));
        return new Effectiveness(u, a, b, preparation, c, phases, List.copyOf(players));
    }

    private static Rating rate(PhaseOfPlay ph, Tactic t, List<Selected> lineup, Complexity c, int standard) {
        double know = 0, tools = 0, will = 0;
        int n = 0;
        for (int i = 0; i < 11; i++) {
            TacticSlot s = t.slots().get(i);
            if (s.isGoalkeeper() || s.x() < ph.from || s.x() > ph.to) continue;
            Selected p = lineup.get(i);
            know += Execution.reliability(p.understanding(), Learner.of(p.attributes()), c, ph.areas);
            double v = 0;
            for (Attr x : ph.attributes) v += p.attributes().get(x);
            // 0.7 means exactly the expected standard.
            tools += Math.clamp(.7 + (v / ph.attributes.length - standard) / 40, 0, 1);
            will += p.buyIn().commitment();
            n++;
        }
        if (n == 0) return new Rating(Grade.WEAK, 0, "Nobody is placed to do this");
        know /= n; tools /= n; will /= n;
        double score = know * (.35 + .65 * tools) * (.8 + .2 * will);
        Grade g = score >= .66 ? Grade.STRONG : score >= .5 ? Grade.MODERATE : Grade.WEAK;
        String why = g == Grade.STRONG ? "Players know it and can do it"
                : know <= tools && know <= will ? "Not yet understood well enough" : tools <= will ? "Players lack the attributes for it" : "Players are not convinced";
        return new Rating(g, score, why);
    }
}
