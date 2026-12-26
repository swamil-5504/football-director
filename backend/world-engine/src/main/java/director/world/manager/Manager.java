package director.world.manager;

import director.domain.*;
import director.domain.TeamInstructions.DefensiveLine;
import director.world.squad.*;
import director.world.squad.ManagerBrain.Philosophy;

import java.util.*;

/**
 * An AI manager's convictions. Values run 0-1 unless stated; .5 is ordinary.
 *
 * @param formation   the one they would always play if the squad allowed it
 * @param pressing    -1 calmer than their philosophy, 1 more aggressive
 * @param line        -1 deeper, 1 higher
 * @param risk        willingness to attack
 * @param rotation    how readily tired players are rested
 * @param youth       trust in young players
 * @param flexibility openness to new ideas over the years
 * @param adaptability how much they change for an opponent
 * @param reputation  on the clubs' scale, about 55 to 85
 * @param tactical    reputation for tactics
 */
public record Manager(String name, int age, String country, Philosophy philosophy, String formation, int pressing, int line, double risk, double rotation, double youth, Transfers transfers,
                      double flexibility, double adaptability, double reputation, double tactical) {
    public enum Transfers { READY_MADE, POTENTIAL, BARGAINS, BALANCED }

    public static Manager create(String name, String country, Philosophy p, double reputation, SplittableRandom r) {
        var f = ManagerBrain.formations(p);
        // Mostly the classic formation of the philosophy, sometimes another.
        String formation = f.get(Math.min(f.size() - 1, (int) (Math.abs(r.nextGaussian()) * 1.1)));
        return new Manager(name, 38 + r.nextInt(26), country, p, formation, r.nextInt(4) == 0 ? r.nextBoolean() ? 1 : -1 : 0, r.nextInt(4) == 0 ? r.nextBoolean() ? 1 : -1 : 0, unit(r), unit(r), unit(r), Transfers.values()[r.nextInt(4)], unit(r), unit(r),
                Math.round(Math.clamp(reputation, 50, 88) * 10) / 10.0, unit(r));
    }

    private static double unit(SplittableRandom r) { return Math.round(1000 * Math.clamp(.5 + .2 * r.nextGaussian(), .02, .98)) / 1000.0; }

    public Manager with(Philosophy p, double reputation, double tactical) {
        String f = ManagerBrain.formations(p).contains(formation) ? formation : ManagerBrain.formations(p).getFirst();
        return new Manager(name, age, country, p, f, pressing, line, risk, rotation, youth, transfers, flexibility, adaptability, Math.clamp(reputation, 45, 92), Math.clamp(tactical, 0, 1));
    }

    /** Their way of playing with this squad: the preferred formation unless the players clearly suit another. */
    public Tactic tactic(List<SquadPlayer> squad) {
        TeamInstructions b = ManagerBrain.instructions(philosophy);
        DefensiveLine[] lines = DefensiveLine.values();
        List<DefensiveLine> order = List.of(DefensiveLine.DEEP, DefensiveLine.STANDARD, DefensiveLine.HIGH);
        DefensiveLine l = order.contains(b.line()) && lines.length >= 3 ? order.get(Math.clamp(order.indexOf(b.line()) + line, 0, 2)) : b.line();
        TeamInstructions mine = b.withMentality(b.mentality() + (risk > .75 ? 1 : risk < .25 ? -1 : 0))
                .outOfPossession(b.block(), l, Math.clamp(b.pressing() + pressing, 1, 5), b.defensiveWidth(), b.triggerPress(), b.preventShortGk(), b.trap(), b.marking(), b.lineBehaviour());
        Tactic best = null;
        double top = -1;
        // Flexible managers follow the squad, stubborn ones the formation.
        for (String f : ManagerBrain.formations(philosophy)) {
            Tactic t = Formations.tactic(f, mine);
            double v = ManagerBrain.strength(SquadSelector.select(t, squad).starters(), t) + (f.equals(formation) ? 2.2 - 1.6 * flexibility : 0);
            if (v > top) { top = v; best = t; }
        }
        return best;
    }

    /**
     * Picks the team. Tired players are more likely to rest in smaller matches, and promising youngsters may be preferred to
     * slightly better older players.
     *
     * @param importance 0-1
     * @param young      ids of players of 21 or younger
     */
    public SquadSelector.Selection pick(Tactic t, List<SquadPlayer> squad, double importance, Set<Long> young) {
        Map<Long, SquadPlayer> real = new HashMap<>();
        List<SquadPlayer> seen = new ArrayList<>();
        for (SquadPlayer p : squad) {
            real.put(p.id(), p);
            double rest = Math.min(.35, rotation * Math.max(0, 1.1 - importance) * Math.max(0, .95 - p.condition()) * 5), chance = young.contains(p.id()) ? .16 * (youth - .5) * (1.2 - importance) : 0;
            seen.add(new SquadPlayer(p.id(), p.name(), p.shirt(), p.positions(), p.attributes(), Math.max(.05, p.condition() - rest + chance), p.morale(), p.available()));
        }
        var s = SquadSelector.select(t, seen);
        return new SquadSelector.Selection(s.starters().stream().map(p -> real.get(p.id())).toList(), s.bench().stream().map(p -> real.get(p.id())).toList());
    }

    /** What outsiders can see, without numbers. */
    public List<String> description() {
        List<String> l = new ArrayList<>(List.of(philosophy.label, "Prefers " + formation));
        if (pressing != 0) l.add(pressing > 0 ? "Demands intense pressing" : "Presses with restraint");
        if (risk > .7) l.add("Takes risks"); else if (risk < .3) l.add("Safety first");
        if (rotation > .7) l.add("Rotates a lot"); else if (rotation < .3) l.add("Sticks to the same team");
        if (youth > .7) l.add("Trusts young players"); else if (youth < .3) l.add("Relies on experience");
        if (adaptability > .7) l.add("Prepares closely for each opponent"); else if (adaptability < .3) l.add("Rarely changes for an opponent");
        if (flexibility > .7) l.add("Open to new ideas");
        return l;
    }
}
