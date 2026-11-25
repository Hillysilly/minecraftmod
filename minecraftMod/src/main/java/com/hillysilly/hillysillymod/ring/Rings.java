package com.hillysilly.hillysillymod.ring;

/**
 * The exploration rings: how far a place is from the world origin, as a
 * progression step.
 *
 * <p>Ring {@code i} is every column with {@code 2500 i <= r < 2500 (i + 1)},
 * where {@code r} is the horizontal distance from (0, 0). Ring 0 is the spawn
 * disc; rings 1 to 10 are the ten rings a player works outward through. The
 * rings stop at 10, so ring 10 runs on to the world border.
 *
 * <p>Every dimension uses its own coordinates. In the Nether that means ring 1
 * starts 2500 Nether blocks out, which is 20000 in the Overworld.
 *
 * <p>This class only answers "which ring is this". Each system that changes
 * with the ring (mob health in {@link RingHealth}, and ores, structures and
 * spawns once they are gated) reads it from here, so the ring width or the
 * last ring is changed in one place.
 */
public final class Rings {
    /** Width of one ring, in blocks. */
    public static final double WIDTH = 2500.0;
    /** The outermost ring. Anything further out counts as this one. */
    public static final int LAST = 10;

    private Rings() {}

    /** The ring the column at this x and z is in, 0 to {@link #LAST}. */
    public static int of(double x, double z) {
        double r = Math.sqrt(x * x + z * z);
        return (int) Math.min(LAST, Math.floor(r / WIDTH));
    }

    /** The ring the centre of this chunk is in. */
    public static int ofChunk(int chunkX, int chunkZ) {
        return of(chunkX * 16 + 8, chunkZ * 16 + 8);
    }

    /**
     * How much tougher mobs are in this ring: {@code (i + 1)^2}. Ring 0 is
     * x1, ring 1 x4, ring 5 x36 and ring 10 x121.
     */
    public static double healthMultiplier(int ring) {
        double step = ring + 1.0;
        return step * step;
    }
}
