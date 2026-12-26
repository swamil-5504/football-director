package director.world.training;

/** @param intensity 0-1; .7 is a normal session */
public record Session(SessionType type, int minutes, double intensity) {
    public Session {
        if (minutes < 0 || minutes > 180) throw new IllegalArgumentException("A session lasts up to three hours, got " + minutes + " minutes");
        intensity = Math.clamp(intensity, 0, 1);
    }

    /** Physical load, 1 = a full match. */
    public double load() { return type.load * minutes / 60.0 * (.15 + .7 * intensity); }

    /** Share of a full, normal session for learning purposes. */
    double dose() { return minutes / 75.0 * (.55 + .65 * intensity); }

    Session scaled(double k) { return new Session(type, minutes, intensity * k); }
}
