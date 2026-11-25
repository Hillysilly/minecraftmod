package com.hillysilly.hillysillymod.ring;

/**
 * What time it looks like in each exploration ring: nights get longer the
 * further out you are.
 *
 * <p>Take the day as {@code t} in [0, 1), measured from <strong>midnight</strong>
 * (vanilla tick 18000), so 0.25 is sunrise, 0.5 noon and 0.75 sunset. In ring
 * {@code i}, with {@code n = i + 1}, the time it looks like is
 *
 * <pre>    t' = t^n / (t^n + (1 - t)^n)</pre>
 *
 * <p>Ring 0 is {@code t' = t}, vanilla. Further out the curve is flat around
 * midnight and steep around noon: the sky lingers in the dark and rushes
 * through the day. Midnight, noon and the length of a whole day never move.
 *
 * <p>Measuring from midnight is what makes the curve lengthen nights. Measured
 * from vanilla's tick 0 (sunrise) instead, the flat parts would sit at dawn and
 * ring 1's nights would be shorter than vanilla's.
 *
 * <p>How much of the day is night (vanilla's 13000 to 23000, sky light at its
 * floor):
 *
 * <table>
 * <tr><th>ring</th><th>night</th></tr>
 * <tr><td>0</td><td>42%</td></tr>
 * <tr><td>1</td><td>68%</td></tr>
 * <tr><td>2</td><td>78%</td></tr>
 * <tr><td>3</td><td>83%</td></tr>
 * <tr><td>5</td><td>89%</td></tr>
 * <tr><td>10</td><td>94%</td></tr>
 * </table>
 */
public final class RingTime {
    /** Ticks in a day. */
    public static final int DAY = 24000;
    /** Vanilla's tick for midnight, where {@code t} is 0. */
    public static final int MIDNIGHT = 18000;
    /** Vanilla's sunrise, tick 0, as a fraction of the day from midnight. */
    private static final double SUNRISE = 0.25;

    private RingTime() {}

    /** {@code t^n / (t^n + (1 - t)^n)}, for t in [0, 1]. */
    public static double curve(double t, int ring) {
        int n = ring + 1;
        if (t <= 0.0) {
            return 0.0;
        }
        if (t >= 1.0) {
            return 1.0;
        }
        double a = Math.pow(t, n);
        double b = Math.pow(1.0 - t, n);
        return a / (a + b);
    }

    /** The slope of {@link #curve}: how fast the time it looks like moves. */
    public static double slope(double t, int ring) {
        int n = ring + 1;
        if (t <= 0.0 || t >= 1.0) {
            return n == 1 ? 1.0 : 0.0;
        }
        double a = Math.pow(t, n);
        double b = Math.pow(1.0 - t, n);
        double sum = a + b;
        return n * Math.pow(t, n - 1) * Math.pow(1.0 - t, n - 1) / (sum * sum);
    }

    /** The inverse of {@link #curve}: {@code y^(1/n) / (y^(1/n) + (1 - y)^(1/n))}. */
    public static double inverse(double y, int ring) {
        int n = ring + 1;
        if (y <= 0.0) {
            return 0.0;
        }
        if (y >= 1.0) {
            return 1.0;
        }
        double a = Math.pow(y, 1.0 / n);
        double b = Math.pow(1.0 - y, 1.0 / n);
        return a / (a + b);
    }

    /** Where in the day these clock ticks are, as {@code t} from midnight. */
    private static double fromMidnight(double ticks) {
        return Math.floorMod((long) Math.floor(ticks) - MIDNIGHT, DAY) / (double) DAY
            + (ticks - Math.floor(ticks)) / DAY;
    }

    /**
     * The clock as it looks in this ring. The day count is kept, and the
     * shift is zero at midnight and noon, so it is continuous across days and
     * the moon's phases change on the same nights as in vanilla.
     */
    public static double apparent(double ticks, int ring) {
        if (ring == 0) {
            return ticks;
        }
        double t = fromMidnight(ticks);
        return ticks + (curve(t, ring) - t) * DAY;
    }

    /** How many apparent ticks pass per real tick at this point of the day. */
    public static double rate(double ticks, int ring) {
        return ring == 0 ? 1.0 : slope(fromMidnight(ticks), ring);
    }

    /**
     * The first real clock time after {@code now} at which it looks like
     * vanilla's sunrise (tick 0) in this ring: where sleeping through the
     * night should wake you.
     */
    public static long nextSunrise(long now, int ring) {
        double t = inverse(SUNRISE, ring);
        long dayTick = Math.floorMod(MIDNIGHT + Math.round(t * DAY), DAY);
        long candidate = now - Math.floorMod(now, DAY) + dayTick;
        return candidate <= now ? candidate + DAY : candidate;
    }
}
