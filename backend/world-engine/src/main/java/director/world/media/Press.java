package director.world.media;

import director.world.people.Personality;

import java.util.*;

/** Press conferences. Questions come from facts; the same answer works differently depending on the situation and the people. */
public final class Press {
    private Press() {}

    public enum Topic { MATCH, FORM, TACTICS, SELECTION, CRITICISM, TRANSFER, CONTRACT, SPECULATION, RIVALRY, RESULT }

    public enum Tone { CALM, DEFENSIVE, HONEST, CRITICAL, MOTIVATIONAL, DIPLOMATIC }

    public enum Manner { SOBER, SENSATIONAL, ANALYTICAL }

    /** @param reputation 0-1, @param relation -1 to 1 with the user */
    public record Journalist(long id, String name, String publication, double reputation, Topic favourite, Manner manner, double relation) {}

    /**
     * Something that happened and can be asked about.
     *
     * @param weight 0-1 how much people talk about it
     * @param mood   -1 a problem, 1 good news
     * @param player the player concerned or null
     * @param source what it is based on, such as "fixture:12"
     */
    public record Fact(Topic topic, double weight, double mood, Long player, String playerName, String text, String source) {}

    public record Question(int number, long journalist, Topic topic, String text, Long player, double mood, String source) {}

    /** Picks the most talked-about facts and lets interested journalists ask about them. */
    public static List<Question> questions(List<Fact> facts, List<Journalist> room, int most, SplittableRandom r) {
        List<Question> out = new ArrayList<>();
        Set<Topic> asked = new HashSet<>();
        List<Journalist> free = new ArrayList<>(room);
        for (Fact f : facts.stream().sorted(Comparator.comparingDouble((Fact x) -> -x.weight).thenComparing(Fact::source)).toList()) {
            if (out.size() >= most || free.isEmpty()) break;
            if (!asked.add(f.topic)) continue;
            Journalist j = free.stream().max(Comparator.comparingDouble(x -> (x.favourite == f.topic ? 1 : 0) + .4 * x.reputation + .3 * r.nextDouble())).orElseThrow();
            free.remove(j);
            String ask = switch (j.manner) {
                case ANALYTICAL -> f.text + pick(r, " How do you explain it?", " What was behind it?", " What do you take from that?");
                case SENSATIONAL -> f.text + (f.mood < 0 ? pick(r, " Is this getting out of hand?", " Are you worried?", " Who is to blame?") : f.mood > 0 ? pick(r, " Can anyone stop you now?", " How far can this team go?", " Is it time to dream?") : pick(r, " Is that a gamble?", " Are you taking a risk?"));
                default -> f.text + pick(r, " What do you say to that?", " How do you see it?", " What does it mean for the team?");
            };
            out.add(new Question(out.size(), j.id, f.topic, f.topic == Topic.MATCH || f.topic == Topic.RIVALRY && f.mood == 0 && !f.text.startsWith("You drew") ? f.text + pick(r, " What do you expect?", " What will decide it?", " How do you approach it?") : ask, f.player, f.mood, f.source));
        }
        return out;
    }

    private static String pick(SplittableRandom r, String... s) { return s[r.nextInt(s.length)]; }

    /**
     * Consequences, all small. An answer matters less than a match.
     *
     * @param squad      morale of the whole squad
     * @param trust      of the player concerned
     * @param supporters opinion of the manager
     * @param board      pressure from the board; negative is good
     * @param press      relation with the journalist
     */
    public record Effect(double squad, double trust, double supporters, double board, double press, String reason) {}

    /**
     * @param who        character of the player asked about, or null
     * @param standing   0-1 supporters' opinion of the manager: popular managers are believed
     * @param repetition how often this tone was used in the last answers; repeating oneself convinces nobody
     */
    public static Effect answer(Question q, Tone tone, Personality who, double standing, int repetition) {
        boolean bad = q.mood < 0, about = who != null;
        double squad = 0, trust = 0, fans = 0, board = 0, press = 0;
        String why;
        switch (tone) {
            case CALM -> { squad = bad ? .008 : .003; board = -.004; why = bad ? "A calm answer takes some pressure off the team." : "Nothing in the answer makes headlines."; }
            case DEFENSIVE -> {
                press = -.05;
                if (about && bad) { trust = .03; why = "You shielded the player from the press."; }
                else { fans = bad ? -.008 : 0; why = "The journalists feel brushed off."; }
            }
            case HONEST -> {
                press = .04;
                if (about && bad) { trust = who.professionalism() > .5 ? .012 : -.025; why = who.professionalism() > .5 ? "The player respects your openness." : "The player would rather have heard it in private."; }
                else { fans = .008; why = "People appreciate a straight answer."; }
            }
            case CRITICAL -> {
                press = .03;
                if (about) { trust = -.05 + .035 * (who.determination() + who.temperament() - 1); why = trust > -.045 ? "The player is stung but takes it as a challenge." : "The player feels exposed in public."; }
                else if (bad) { squad = -.010; fans = .012; why = "Supporters share your view, the dressing room less so."; }
                else { squad = -.012; fans = -.006; why = "Criticism after good news confuses everyone."; }
            }
            case MOTIVATIONAL -> {
                squad = .010 * (.6 + standing);
                fans = standing > .45 ? .010 : -.004;
                if (about) trust = .015;
                why = standing > .45 ? "The message lifts the mood." : "Big words sound hollow to people who have lost faith.";
            }
            default -> { board = -.006; press = q.topic == Topic.TRANSFER || q.topic == Topic.CONTRACT ? 0 : -.015; why = "You gave little away and offended nobody."; }
        }
        double k = 1 / (1 + .6 * Math.max(0, repetition - 1));
        if (repetition >= 3) { why = "You have answered like this too often lately. It has lost its effect."; press -= .02; }
        return new Effect(squad * k, trust * k, fans * k, board * k, press, why);
    }
}
