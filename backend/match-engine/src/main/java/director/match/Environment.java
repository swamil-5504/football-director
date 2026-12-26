package director.match;

/**
 * Where and in what conditions the match is played. Every effect depends on the players: technique copes with a bad
 * surface, balance with a slippery one, and fitness with heat, altitude and travel.
 *
 * @param rain         0 dry to 1 downpour
 * @param snow         0 none to 1 covered
 * @param windMs       average wind in metres per second
 * @param pitchQuality 0-1; .85 is a normal professional pitch
 * @param atmosphere   0-1; .5 is an ordinary league crowd
 * @param travelKm     the away team's journey
 */
public record Environment(double temperatureC, double rain, double snow, double windMs, double pitchQuality, Surface surface, double lengthM, double widthM,
                          double altitudeM, double atmosphere, double travelKm) {
    public enum Surface { GRASS, HYBRID, ARTIFICIAL }

    public Environment {
        rain = Math.clamp(rain, 0, 1);
        snow = Math.clamp(snow, 0, 1);
        windMs = Math.clamp(windMs, 0, 25);
        pitchQuality = Math.clamp(pitchQuality, 0, 1);
        atmosphere = Math.clamp(atmosphere, 0, 1);
        // The laws allow 90-120 by 45-90 metres.
        lengthM = Math.clamp(lengthM, 90, 120);
        widthM = Math.clamp(widthM, 45, 90);
    }

    public static Environment mild() { return new Environment(15, 0, 0, 2, .85, Surface.HYBRID, 105, 68, 50, .5, 100); }

    public Environment weather(double temperatureC, double rain, double snow, double windMs) {
        return new Environment(temperatureC, rain, snow, windMs, pitchQuality, surface, lengthM, widthM, altitudeM, atmosphere, travelKm);
    }

    public Environment pitch(double quality, Surface surface, double lengthM, double widthM) {
        return new Environment(temperatureC, rain, snow, windMs, quality, surface, lengthM, widthM, altitudeM, atmosphere, travelKm);
    }

    public Environment occasion(double altitudeM, double atmosphere, double travelKm) {
        return new Environment(temperatureC, rain, snow, windMs, pitchQuality, surface, lengthM, widthM, altitudeM, atmosphere, travelKm);
    }

    /** Skill takes the edge off a problem but never removes it. */
    private static double cope(double z) { return Math.clamp(1 - .28 * z, .4, 1.6); }

    /** Uneven bounce, 0 on a normal pitch. An artificial pitch is always even. */
    private double bumps() { return surface == Surface.ARTIFICIAL ? 0 : Math.max(0, .85 - pitchQuality) + (pitchQuality < .5 ? .3 * rain : 0); }

    /** Loss of passing accuracy. */
    double passLoss(boolean inTheAir, double distance, double techniqueZ) {
        double gust = Math.max(0, windMs - 4);
        double loss = inTheAir ? .0075 * gust * Math.clamp(distance / 30, .5, 1.6) + .008 * rain : .05 * bumps() + .012 * rain + .05 * snow + .0008 * gust;
        return loss * cope(techniqueZ);
    }

    /** Loss of control when receiving the ball. */
    double controlLoss(double touchZ) { return (.035 * bumps() + .02 * rain + .05 * snow) * cope(touchZ); }

    /** Share of top speed lost to poor footing. */
    double slip(double balanceZ) { return (.035 * rain * (surface == Surface.ARTIFICIAL ? .4 : 1) + .08 * snow + .03 * bumps()) * cope(balanceZ); }

    /** Multiplier on energy use. Players used to altitude (the home side) are spared it. */
    double effort(double fitnessZ, boolean home) {
        double extra = .013 * Math.max(0, temperatureC - 21) + .10 * snow + .05 * rain * (surface == Surface.GRASS ? 1 : .4) + .06 * bumps();
        extra += .00008 * Math.max(0, altitudeM - 1000) * (home ? .25 : 1);
        return (1 + extra * cope(fitnessZ)) * Math.sqrt(area());
    }

    private double area() { return lengthM * widthM / (105 * 68); }

    /** Opponents are closer together on a small pitch. */
    double crowding() { return Math.pow(area(), -.7); }

    /** Condition the away side loses on the way. A short trip costs nothing. */
    double jetLag(double fitnessZ) { return Math.min(.05, .000012 * Math.max(0, travelKm - 300)) * cope(fitnessZ); }

    /** Multiplier on the engine's modest home advantage: half in silence, one and a half in a cauldron. */
    double homeLift() { return .5 + atmosphere; }

    /**
     * How loud the ground is, 0-1.
     *
     * @param enthusiasm supporters' mood 0-1
     * @param rivalry    0-1
     * @param importance 0-1
     * @param form       home side's recent points share 0-1
     */
    public static double atmosphere(int capacity, int attendance, double enthusiasm, double rivalry, double importance, double form) {
        if (attendance <= 0 || capacity <= 0) return 0;
        double full = Math.min(1, (double) attendance / capacity), size = Math.clamp(Math.log10(Math.max(100, attendance)) / 5, .4, 1);
        return Math.clamp((.30 * enthusiasm + .20 * rivalry + .20 * importance + .10 * form + .30 * full) * (.55 + .45 * size) * (.4 + .6 * full), 0, 1);
    }

    /**
     * Plausible weather for a place and date. The same arguments always give the same weather.
     *
     * @param latitude  degrees, negative in the south
     * @param dayOfYear 1-366
     */
    public Environment onDate(double latitude, int dayOfYear, long seed) {
        var r = new java.util.SplittableRandom(seed ^ 0x5DEECE66DL);
        double lat = Math.abs(latitude), season = Math.cos(2 * Math.PI * (dayOfYear - (latitude < 0 ? 22 : 204)) / 365.0);
        double mean = 28 - .0065 * altitudeM - .36 * Math.max(0, lat - 12) * 1.0 + season * Math.min(11, .22 * lat);
        double t = mean + r.nextGaussian() * 3.5;
        double wet = r.nextDouble() < .30 ? Math.min(1, .15 - .30 * Math.log(1 - r.nextDouble() * .97)) : 0;
        double wind = Math.min(18, 1 + 2.6 * Math.sqrt(-2 * Math.log(1 - r.nextDouble() * .999)));
        boolean freezing = t < 1;
        return weather(Math.round(t * 10) / 10.0, freezing ? 0 : wet, freezing ? wet : 0, Math.round(wind * 10) / 10.0);
    }
}
