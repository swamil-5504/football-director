package director.app.match;

import director.app.ApiException;
import director.app.model.*;
import director.app.model.Repositories.Clubs;
import director.app.model.Rows.FixtureRow;
import director.app.world.ResultService;
import director.app.world.SquadService;
import director.domain.*;
import director.match.TeamSheet;
import director.tactics.*;
import director.world.squad.*;

import org.springframework.stereotype.Service;

import java.util.*;

/** Match preparation: the opponent's expected team and the facts that should shape a plan against it. */
@Service
public class OppositionService {
    private final MatchdayService matchday;
    private final ResultService results;
    private final SquadService squads;
    private final Clubs clubs;

    public OppositionService(MatchdayService matchday, ResultService results, SquadService squads, Clubs clubs) { this.matchday = matchday; this.results = results; this.squads = squads; this.clubs = clubs; }

    public record Man(long id, String name, int shirt, String role, double x, double y, double rating) {}

    public record Matchup(String area, double ours, double theirs) {}

    public record Report(long clubId, String club, String philosophy, String formation, String attackShape, String defendShape, TeamInstructions instructions, List<Man> players, List<Matchup> matchups, List<String> notes) {}

    public Report report(Career c, long fixtureId) {
        FixtureRow f = results.fixture(fixtureId);
        if (f.homeId() != c.clubId && f.awayId() != c.clubId) throw ApiException.invalid("That is not one of your matches");
        long them = f.homeId() == c.clubId ? f.awayId() : f.homeId();
        var p = matchday.prepare(c, List.of(f), false).getFirst();
        TeamSheet opp = f.homeId() == them ? p.home() : p.away(), us = f.homeId() == them ? p.away() : p.home();
        Tactic t = opp.tactic();
        TeamPlan plan = new TeamPlan(t);
        List<Man> men = new ArrayList<>();
        for (int i = 0; i < 11; i++) {
            var s = t.slots().get(i);
            var m = opp.starters().get(i);
            men.add(new Man(m.id(), m.name(), m.shirt(), s.role().code, s.x(), s.y(), Math.round(Ability.in(m.attributes(), s.position()) * 10) / 10.0));
        }
        List<Matchup> ups = List.of(
                new Matchup("Your attack pace v their defence", mean(us, 56, 100, Attr.SPRINT_SPEED, Attr.ACCELERATION), mean(opp, 10, 42, Attr.SPRINT_SPEED, Attr.ACCELERATION)),
                new Matchup("Their attack pace v your defence", mean(us, 10, 42, Attr.SPRINT_SPEED, Attr.ACCELERATION), mean(opp, 56, 100, Attr.SPRINT_SPEED, Attr.ACCELERATION)),
                new Matchup("Midfield passing", mean(us, 30, 70, Attr.PASSING, Attr.VISION, Attr.DECISIONS), mean(opp, 30, 70, Attr.PASSING, Attr.VISION, Attr.DECISIONS)),
                new Matchup("Your build-up v their pressing", mean(us, 0, 42, Attr.PASSING, Attr.COMPOSURE, Attr.FIRST_TOUCH), mean(opp, 42, 100, Attr.WORK_RATE, Attr.STAMINA, Attr.ANTICIPATION)),
                new Matchup("Aerial ability", mean(us, 10, 100, Attr.HEADING, Attr.JUMPING), mean(opp, 10, 100, Attr.HEADING, Attr.JUMPING)),
                new Matchup("Stamina", mean(us, 10, 100, Attr.STAMINA), mean(opp, 10, 100, Attr.STAMINA)));
        TeamInstructions ti = t.instructions();
        List<String> notes = new ArrayList<>();
        double paceEdge = ups.get(0).ours - ups.get(0).theirs, speedRisk = ups.get(1).theirs - ups.get(1).ours, buildEdge = ups.get(3).ours - ups.get(3).theirs;
        if (ti.line() == TeamInstructions.DefensiveLine.HIGH) notes.add(String.format(Locale.ROOT, "They defend with a high line. Your forwards are %.0f points %s than their defenders, so balls in behind are %s.", Math.abs(paceEdge), paceEdge >= 0 ? "quicker" : "slower", paceEdge >= 0 ? "worth trying" : "less certain"));
        if (ti.block() == TeamInstructions.Block.HIGH || ti.pressing() >= 4) notes.add(String.format(Locale.ROOT, "They press hard (intensity %d of 5). Your back players' passing under pressure rates %.0f against their pressing at %.0f%s.", ti.pressing(), ups.get(3).ours, ups.get(3).theirs, buildEdge < 0 ? "; going longer reduces the risk" : ""));
        if (ti.block() == TeamInstructions.Block.LOW) notes.add("They sit in a low block. Space will be wide and in front of them, not behind.");
        if (ti.onWin() == TeamInstructions.OnWin.COUNTER) notes.add("They break quickly after winning the ball" + (speedRisk > 0 ? String.format(Locale.ROOT, ", with forwards %.0f points quicker than your defence. Keep cover behind the ball.", speedRisk) : ", though your defenders have the pace to cope."));
        long wide = t.slots().stream().filter(s -> s.y() < 17 || s.y() > 51).count();
        if (wide <= 2) notes.add("Their shape has little width, which leaves room for your full-backs.");
        men.stream().filter(m -> !m.role.equals("GK")).max(Comparator.comparingDouble(Man::rating)).ifPresent(m -> notes.add(m.name + " is their strongest player (" + Math.round(m.rating) + ", estimated)."));
        return new Report(them, clubs.findById(them).orElseThrow().name, squads.philosophy(c.id, them).label, t.formation(), plan.shape(Phase.ATTACK).label(), plan.shape(Phase.DEFEND).label(), ti, men, ups, notes);
    }

    private static double mean(TeamSheet s, double from, double to, Attr... attrs) {
        double v = 0;
        int n = 0;
        for (int i = 0; i < 11; i++) {
            double x = s.tactic().slots().get(i).x();
            if (x >= from && x < to) for (Attr a : attrs) { v += s.starters().get(i).attributes().get(a); n++; }
        }
        return n == 0 ? 0 : Math.round(10 * v / n) / 10.0;
    }
}
