package director.domain;

import java.util.EnumMap;
import java.util.Map;

/** Immutable attribute set. */
public final class Attributes {
    private static final Attr[] ALL = Attr.values();
    private final int[] values;

    private Attributes(int[] values) { this.values = values; }

    public static Attributes of(Map<Attr, Integer> map) {
        int[] v = new int[ALL.length];
        for (Attr a : ALL) v[a.ordinal()] = clamp(map.getOrDefault(a, 40));
        return new Attributes(v);
    }

    public static Attributes flat(int outfield, int goalkeeping) {
        int[] v = new int[ALL.length];
        for (Attr a : ALL) v[a.ordinal()] = clamp(a.group == Attr.Group.GOALKEEPING ? goalkeeping : outfield);
        return new Attributes(v);
    }

    public int get(Attr a) { return values[a.ordinal()]; }

    public Attributes with(Attr a, int value) {
        int[] v = values.clone();
        v[a.ordinal()] = clamp(value);
        return new Attributes(v);
    }

    public Map<Attr, Integer> asMap() {
        Map<Attr, Integer> m = new EnumMap<>(Attr.class);
        for (Attr a : ALL) m.put(a, get(a));
        return m;
    }

    private static int clamp(int v) { return Math.max(1, Math.min(100, v)); }
}
