package director.world.training;

import director.domain.Attr;
import director.domain.Attributes;
import director.domain.Position;
import director.tactics.understanding.Understanding;

import java.util.Map;

/**
 * Everything training can change about a player.
 *
 * @param potential       0-100 ceiling on the same scale as ability
 * @param professionalism 0-1
 * @param progress        unfinished points per attribute, between -1 and 1
 * @param positionWork    0-1 per position being learned; 1 is natural
 * @param weakFoot        0-1
 * @param traitWork       0-1 towards the current trait
 */
public record Trainee(long id, int age, Position position, Attributes attributes, double potential, double professionalism, Workload workload, Understanding understanding,
                      Map<Attr, Double> progress, Map<Position, Double> positionWork, double weakFoot, double traitWork, boolean injured) {
    public Trainee {
        progress = Map.copyOf(progress);
        positionWork = Map.copyOf(positionWork);
    }

    public static Trainee of(long id, int age, Position position, Attributes attributes, double potential, double professionalism, Workload workload, Understanding understanding) {
        return new Trainee(id, age, position, attributes, potential, professionalism, workload, understanding, Map.of(), Map.of(), .3, 0, false);
    }
}
