package director.world.market;

import director.world.people.Status;

import java.util.List;

/** Contract talks with a player and agent. No dice: the same offer gets the same answer. */
public final class Talks {
    private Talks() {}

    public enum Verdict { ACCEPT, COUNTER, REJECT }

    /** @param counter what would be accepted now, only for COUNTER */
    public record Answer(Verdict verdict, Contract counter, String reason) {}

    /** What someone of this level usually earns; the same estimate careers start with. */
    public static double fairWage(double ability) { return 1200 * Math.exp((ability - 55) * .142); }

    /**
     * The opening demand.
     *
     * @param line       0 goalkeeper, 1 defence, 2 midfield, 3 attack
     * @param clubWages  the club's own level: a rich club is asked for more. 1 is normal for this player.
     */
    public static Contract demand(Motivation.Player p, Agent agent, double relation, int currentWage, double clubWages, int line, Status role) {
        double base = p.fairWage() * Math.clamp(clubWages, .8, 1.3);
        // Nobody asks for a pay cut, but an overpaid player must be realistic.
        int wage = (int) (Math.round(Math.max(base, Math.min(currentWage * 1.04, base * 1.25)) * agent.markup(relation) / 100) * 100);
        int years = p.age() <= 23 ? 5 : p.age() <= 28 ? 4 : p.age() <= 31 ? 3 : p.age() <= 33 ? 2 : 1;
        int round = Math.max(100, wage);
        return new Contract(round, years, role, Math.round(round * 6.0 * (1 + agent.greed())), round / 20 / 10 * 10, line == 3 ? round / 10 / 10 * 10 : line == 2 ? round / 20 / 10 * 10 : 0, line >= 2 ? round / 20 / 10 * 10 : 0, line <= 1 ? round / 10 / 10 * 10 : 0, 0, 0, .02, null);
    }

    /**
     * @param view  the player's opinion of the move with this offer
     * @param stay  opinion of the alternative: staying, or 0 without a club
     * @param round offers already made, 0 for the first
     */
    public static Answer answer(Contract offer, Contract demand, Motivation.View view, double stay, Agent agent, double relation, int round, double goals) {
        double edge = view.total() - stay;
        String worst = view.worst().map(Motivation.Reason::text).orElse("The present situation is better");
        if (edge < -.25) return new Answer(Verdict.REJECT, null, worst + ".");
        // A keen player settles for less; a good agent gives ground slowly.
        double need = Math.clamp(1 - .22 * edge - .035 * round * (1.4 - agent.skill()), .75, 1.1);
        double ratio = offer.weekly(offer.role().share, goals) / demand.weekly(demand.role().share, goals);
        boolean role = offer.role().share >= demand.role().share - .12;
        if (ratio >= need && role && edge > -.05) return new Answer(Verdict.ACCEPT, null, view.best().map(Motivation.Reason::text).orElse("The offer is fair") + ".");
        if (round + 1 >= agent.patience(relation)) return new Answer(Verdict.REJECT, null, "The agent has lost patience after " + (round + 1) + " offers.");
        if (ratio < .6) return new Answer(round > 0 ? Verdict.REJECT : Verdict.COUNTER, round > 0 ? null : demand, "The offer is far below expectations.");
        Contract c = demand.withWage(Math.max(100, (int) (Math.ceil(demand.wage() * Math.max(need, .8) * (edge < 0 ? 1.03 : 1) / 100) * 100)));
        return new Answer(Verdict.COUNTER, c, !role ? "Expects a bigger role in the team." : ratio < need ? "The terms are not good enough yet." : worst + ".");
    }

    public static List<Status> roles() { return List.of(Status.STAR, Status.IMPORTANT, Status.REGULAR, Status.SQUAD, Status.IMPACT, Status.PROSPECT, Status.BACKUP); }
}
