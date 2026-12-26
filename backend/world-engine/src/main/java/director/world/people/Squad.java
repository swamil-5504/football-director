package director.world.people;

import java.time.LocalDate;
import java.util.*;

/** Relationships, hierarchy, cohesion and what happens between players. */
public final class Squad {
    private Squad() {}

    /**
     * @param line       0 goalkeeper, 1 defence, 2 midfield, 3 attack
     * @param matches    played for the club since the career began
     * @param months     at the club
     * @param known      0-1 understanding of the tactic
     * @param rating     recent average
     * @param years      left on the contract
     */
    public record Person(long id, String name, int age, String nationality, int line, double ability, Personality personality, Mind mind, double morale, Status status,
                         int matches, double months, double known, double rating, double years) {
        Person withPlaying(double share) { return new Person(id, name, age, nationality, line, ability, personality, new Mind(mind.trust(), mind.frustration(), share, mind.promise(), mind.lastTalk()), morale, status, matches, months, known, rating, years); }
    }

    public enum Bond { CLOSE_FRIENDS, RESPECT, NEUTRAL, RIVALRY, POOR }

    /**
     * -1 to 1. Chemistry is fixed, familiarity grows with time and matches together. Players may simply not be close, but a bad
     * relationship always has a cause in the game: frustration, above all between rivals for one place, or an argument.
     *
     * @param adjust what has happened between these two, such as an argument
     */
    public static double affinity(Person a, Person b, double adjust) {
        var r = new SplittableRandom(Math.min(a.id, b.id) * 1_000_003L + Math.max(a.id, b.id));
        double social = (a.personality.sociability() + b.personality.sociability()) / 2;
        double alike = 1 - (Math.abs(a.personality.professionalism() - b.personality.professionalism()) + Math.abs(a.personality.ambition() - b.personality.ambition())) / 2;
        double together = Math.min(1, Math.min(a.months, b.months) / 30) * .6 + Math.min(1, Math.min(a.matches, b.matches) / 30.0) * .4;
        double v = -.17 + .20 * r.nextGaussian() + .35 * (alike - .7) + together * (.10 + .30 * social) + (a.nationality.equals(b.nationality) ? .07 : 0) + (Math.abs(a.age - b.age) < 4 ? .04 : 0);
        double hot = 1 - (a.personality.temperament() + b.personality.temperament()) / 2;
        boolean rivals = rivals(a, b);
        if (rivals) v -= .16 * hot;
        double strain = Math.max(a.mind.frustration(), b.mind.frustration()) * (rivals ? .35 : .12) * (.4 + hot);
        return Math.clamp(Math.max(DISTANT, v) - strain + adjust, -1, 1);
    }

    /** The coolest two players can be without a reason. */
    private static final double DISTANT = -.12, BAD = -.22;

    /** They compete for the same place. */
    private static boolean rivals(Person a, Person b) { return a.line == b.line && Math.abs(a.ability - b.ability) < 3; }

    private static String cause(Person a, Person b) {
        Person x = a.mind.frustration() >= b.mind.frustration() ? a : b;
        if (x.mind.frustration() < .15) return "An earlier disagreement has not been forgotten.";
        return rivals(a, b) ? "Both want the same place in the team, and " + x.name + " is frustrated about playing time." : x.name + " is frustrated about playing time, and it is affecting the group.";
    }

    public static Bond bond(Person a, Person b, double affinity) {
        if (affinity > .48) return Bond.CLOSE_FRIENDS;
        if (affinity > .30) return Bond.RESPECT;
        if (affinity < BAD) return rivals(a, b) ? Bond.RIVALRY : Bond.POOR;
        return Bond.NEUTRAL;
    }

    public enum Rank { TEAM_LEADER, HIGHLY_INFLUENTIAL, INFLUENTIAL, REGULAR, ROTATION, PROSPECT }

    /** 0-1: character, experience, standing and how well liked. */
    public static double influence(Person p, double liked) {
        double years = Math.clamp((p.age - 19) / 12.0, 0, 1), standing = Math.min(1, p.status.share / .8), time = Math.min(1, p.months / 48);
        return Math.clamp(.38 * p.personality.leadership() + .20 * years + .20 * standing + .12 * time + .10 * Math.clamp(.5 + liked, 0, 1), 0, 1);
    }

    public static Map<Long, Rank> hierarchy(List<Person> squad, Map<Long, Double> influence) {
        var order = squad.stream().sorted(Comparator.comparingDouble(p -> -influence.get(p.id))).toList();
        Map<Long, Rank> m = new HashMap<>();
        for (int i = 0; i < order.size(); i++) {
            Person p = order.get(i);
            double v = influence.get(p.id);
            m.put(p.id, i < 3 && v > .60 ? Rank.TEAM_LEADER : i < 6 && v > .52 ? Rank.HIGHLY_INFLUENTIAL : i < 10 && v > .45 ? Rank.INFLUENTIAL
                    : p.status.share >= .6 ? Rank.REGULAR : p.status == Status.PROSPECT ? Rank.PROSPECT : Rank.ROTATION);
        }
        return m;
    }

    /** @param reasons what helps or hurts most, for the user */
    public record Cohesion(double value, double together, double relations, double knowledge, double mood, List<String> reasons) {}

    /** How well the group works together, 0-1; a settled, content squad is around .75. */
    public static Cohesion cohesion(List<Person> squad, Map<Long, Double> influence, ToAffinity bonds) {
        if (squad.isEmpty()) return new Cohesion(.5, .5, .5, .5, .5, List.of());
        double w = 0, together = 0, know = 0, mood = 0, rel = 0, pairs = 0;
        int newcomers = 0, unhappy = 0;
        for (Person p : squad) {
            double k = .2 + p.status.share;
            w += k;
            together += k * Math.min(1, p.months / 24) * .7 + k * Math.min(1, p.matches / 20.0) * .3;
            know += k * p.known;
            // Influential players set the mood.
            mood += k * p.morale;
            if (p.months < 6) newcomers++;
            if (p.mind.frustration() > .4) unhappy++;
        }
        double lead = 0, leadMood = 0;
        for (Person p : squad) { double v = Math.pow(influence.get(p.id), 3); lead += v; leadMood += v * p.morale; }
        mood = .6 * mood / w + .4 * leadMood / lead;
        for (int i = 0; i < squad.size(); i++) for (int j = i + 1; j < squad.size(); j++) {
            double k = (.2 + squad.get(i).status.share) * (.2 + squad.get(j).status.share);
            rel += k * bonds.of(squad.get(i), squad.get(j));
            pairs += k;
        }
        together /= w;
        know /= w;
        double relations = Math.clamp(.5 + rel / Math.max(1e-9, pairs), 0, 1);
        double value = Math.clamp(.34 * together + .24 * relations + .20 * know + .22 * Math.clamp(mood / .85, 0, 1), 0, 1);
        List<String> why = new ArrayList<>();
        if (newcomers >= 4) why.add(newcomers + " players are still settling in");
        if (unhappy >= 2) why.add(unhappy + " players are unhappy with their playing time");
        if (relations < .55) why.add("Few close relationships in the squad");
        if (relations > .72) why.add("The players get on well");
        if (know < .6) why.add("The squad is still learning the tactic");
        if (together > .85) why.add("Most of the squad has been together for years");
        return new Cohesion(value, together, relations, know, mood, why);
    }

    public interface ToAffinity { double of(Person a, Person b); }

    public enum Kind { WANTS_TO_PLAY, WANTS_LOAN, WANTS_CONTRACT, TACTICAL_DOUBTS, ARGUMENT, LEADER_CALMS, TEAMMATE_SUPPORT, STRUGGLING_TO_SETTLE }

    /** @param bondChange how it changes the relationship of the two, @param morale change for {@code player} */
    public record Event(Kind kind, long player, Long other, String title, String body, double bondChange, double morale) {}

    /**
     * What happened this week. Every event needs a cause in the squad's state; chance only decides when it comes out.
     *
     * @param tacticUpheaval 0-1 how much of the tactic changed in recent weeks
     */
    public static List<Event> week(List<Person> squad, Map<Long, Double> influence, ToAffinity bonds, double tacticUpheaval, Set<String> recent, SplittableRandom rng) {
        List<Event> out = new ArrayList<>();
        for (Person p : squad) {
            Personality q = p.personality;
            if (p.mind.frustration() > .35 && p.mind.promise() == null && p.status != Status.PROSPECT) maybe(out, recent, rng, .25 + .5 * p.mind.frustration(), Kind.WANTS_TO_PLAY, p, null, p.name + " wants to play more",
                    p.name + " expected to play about " + pct(p.status.share) + " of the minutes and is getting " + pct(p.mind.playing()) + ".", 0, -.01);
            if (p.age <= 21 && p.status == Status.PROSPECT && p.mind.playing() < .10 && p.matches < 5 && q.ambition() > .4) maybe(out, recent, rng, .04 + .08 * q.ambition(), Kind.WANTS_LOAN, p, null, p.name + " asks about a loan",
                    p.name + " feels ready for regular football and does not see a way into your team yet.", 0, 0);
            if (p.years < 1.1 && p.status.share >= .6) maybe(out, recent, rng, .05 + .10 * q.ambition(), Kind.WANTS_CONTRACT, p, null, p.name + " wants to talk about a new contract", "The current deal ends in " + Math.max(1, Math.round(p.years * 12)) + " months.", 0, 0);
            if (tacticUpheaval > .12 && influence.get(p.id) > .55 && q.adaptability() < .5 && p.known < .7) maybe(out, recent, rng, .15 + tacticUpheaval, Kind.TACTICAL_DOUBTS, p, null, p.name + " questions the new tactics", "As a senior player, " + p.name + " doubts that the squad is ready for so many changes.", 0, -.02);
            if (p.months < 6 && q.adaptability() < .42 && q.sociability() < .5) maybe(out, recent, rng, .12, Kind.STRUGGLING_TO_SETTLE, p, null, p.name + " is finding it hard to settle", "The staff say " + p.name + " spends most of the time alone.", 0, -.03);
            if (p.morale < .5) squad.stream().filter(x -> x != p && x.morale > .6).max(Comparator.comparingDouble(x -> bonds.of(p, x))).filter(x -> bonds.of(p, x) > .35)
                    .ifPresent(x -> maybe(out, recent, rng, .3, Kind.TEAMMATE_SUPPORT, p, x, x.name + " supports " + p.name, x.name + " has been helping " + p.name + " through a difficult spell.", .06, .04));
        }
        for (int i = 0; i < squad.size(); i++) for (int j = i + 1; j < squad.size(); j++) {
            Person a = squad.get(i), b = squad.get(j);
            double v = bonds.of(a, b);
            if (v >= BAD) continue;
            double heat = (2 - a.personality.temperament() - b.personality.temperament()) / 2 + .5 * Math.max(a.mind.frustration(), b.mind.frustration());
            if (maybe(out, recent, rng, .008 * heat, Kind.ARGUMENT, a, b, a.name + " and " + b.name + " argue in training", cause(a, b), -.08, -.03)) {
                squad.stream().filter(x -> x != a && x != b && influence.get(x.id) > .6 && x.personality.temperament() > .45 && bonds.of(x, a) > -.1 && bonds.of(x, b) > -.1).max(Comparator.comparingDouble(x -> influence.get(x.id)))
                        .ifPresent(x -> { if (rng.nextDouble() < .5 + .4 * x.personality.leadership()) out.add(new Event(Kind.LEADER_CALMS, a.id, b.id, x.name + " settles a dispute", x.name + " sat down with " + a.name + " and " + b.name + ".", .11, .02)); });
            }
        }
        return out;
    }

    public static String key(Kind k, long player) { return k + ":" + player; }

    private static boolean maybe(List<Event> out, Set<String> recent, SplittableRandom rng, double chance, Kind k, Person p, Person other, String title, String body, double bond, double morale) {
        boolean now = rng.nextDouble() < chance;
        if (!now || recent.contains(key(k, p.id))) return false;
        out.add(new Event(k, p.id, other == null ? null : other.id, title, body, bond, morale));
        return true;
    }

    private static String pct(double v) { return Math.round(v * 100) + "%"; }
}
