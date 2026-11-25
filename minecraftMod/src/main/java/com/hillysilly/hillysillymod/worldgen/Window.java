package com.hillysilly.hillysillymod.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The square of blocks a feature may read and write.
 *
 * <p>The {@code FEATURES} generation step is allowed the chunk being generated
 * and the eight around it, and <strong>a heightmap read past that line warns
 * just as loudly as a write does</strong> - {@code WorldGenRegion.getHeight}
 * calls {@code warnIfReadOutsideWriteZone}. So probing the terrain and
 * building on it share one budget, and from an origin placed anywhere in the
 * centre chunk that budget is at least sixteen blocks in every direction.
 *
 * <p>The reach is worked out by asking the region rather than by writing down
 * the one chunk the generation pyramid currently gives. If a future version
 * narrows it this narrows with it, instead of quietly filling the log with
 * "Detected setBlock in a far chunk"; if it widens, features get more room.
 * The probe uses {@code isWithinWriteZone}, which answers the same question
 * {@code ensureCanWrite} does <em>without logging</em> when the answer is no -
 * which is the whole reason it is usable as a test.
 *
 * <p>Shared by {@link OverhangFeature} and {@link VentFeature}, because both
 * have to look at the ground around them before they know what to build, and
 * getting this wrong is silent: the writes are simply dropped and the shape
 * comes out cut off along a chunk line.
 */
record Window(int minX, int minZ, int maxX, int maxZ) {
    /** Returned by {@link #floorAt} for a column that may not be read. */
    static final int NO_COLUMN = Integer.MIN_VALUE;

    /** More chunks than any generation step is ever going to be given. */
    private static final int SANITY = 8;

    static Window of(final WorldGenLevel level) {
        if (!(level instanceof WorldGenRegion region)) {
            // A harness, or some other level that does not police this.
            return new Window(Integer.MIN_VALUE / 2, Integer.MIN_VALUE / 2,
                Integer.MAX_VALUE / 2, Integer.MAX_VALUE / 2);
        }
        ChunkPos centre = region.getCenter();
        int chunks = 0;
        while (chunks < SANITY && region.isWithinWriteZone(new BlockPos(
                centre.getBlockX((chunks + 1) * 16), 0,
                centre.getBlockZ((chunks + 1) * 16)))) {
            chunks++;
        }
        int reach = chunks * 16;
        return new Window(
            centre.getMinBlockX() - reach, centre.getMinBlockZ() - reach,
            centre.getMaxBlockX() + reach, centre.getMaxBlockZ() + reach);
    }

    boolean has(final int x, final int z) {
        return x >= this.minX && x <= this.maxX
            && z >= this.minZ && z <= this.maxZ;
    }

    /**
     * The y of the topmost solid block in a column, or {@link #NO_COLUMN} if
     * that column is out of bounds.
     *
     * <p>Lives here rather than on the features because the bounds check and
     * the read are the same decision: a heightmap lookup outside the window is
     * exactly the call that warns.
     */
    int floorAt(final WorldGenLevel level, final int x, final int z) {
        if (!this.has(x, z)) {
            return NO_COLUMN;
        }
        return level.getHeight(Heightmap.Types.OCEAN_FLOOR_WG, x, z) - 1;
    }

    /** How many blocks of room there are heading {@code (dx, dz)}. */
    int room(final int x, final int z, final int dx, final int dz) {
        int alongX = dx > 0 ? this.maxX - x
            : dx < 0 ? x - this.minX : Integer.MAX_VALUE;
        int alongZ = dz > 0 ? this.maxZ - z
            : dz < 0 ? z - this.minZ : Integer.MAX_VALUE;
        return Math.min(alongX, alongZ);
    }

    /** How far something centred on {@code (x, z)} may reach any way. */
    int roomAround(final int x, final int z) {
        return Math.min(Math.min(x - this.minX, this.maxX - x),
            Math.min(z - this.minZ, this.maxZ - z));
    }
}
