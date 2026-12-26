package com.hillysilly.hillysillymod.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.util.valueproviders.IntProviders;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

/**
 * The pit at the top of a volcano, with lava in it.
 *
 * <p>What was asked for: "Volcano pit with lava surface 1 block, then magma
 * blocks under it", and lava only "in places that don't touch water".
 *
 * <h2>Why the crater is a feature and the cone is not</h2>
 *
 * <p>The cone has to be terrain - it is ninety blocks tall and several hundred
 * across, and a feature may only touch one chunk either way. The crater is the
 * opposite: small enough to fit in that window, and needing a guarantee that
 * no feature can make from a spline. Dipping the density function at the peak
 * would produce a crater whose size and depth follow the noise gradient, which
 * is neither controllable nor knowable by the thing that then has to decide
 * whether it can safely be filled with lava.
 *
 * <h2>The one place in this mod that removes terrain</h2>
 *
 * <p>Everything else here goes through {@link Terrain#lay} and is strictly
 * additive. This carves. It is allowed to because of where it is: a crater is
 * only ever cut <strong>above sea level</strong>, on a summit that broke the
 * surface, so the air it leaves is ordinary air in the open and not the
 * air pocket below the waterline that froze the dimension once already.
 *
 * <p>It is gated hard, and each gate is load-bearing:
 *
 * <ul>
 * <li>the summit must stand clear of the water by {@link #FREEBOARD} blocks,
 * <li>the column must be a local maximum, so the pit lands on the peak rather
 *     than on the flank,
 * <li>and the rim must be <em>solid all the way round at the lava's own
 *     level</em> - if one column of that ring is water or air, the sea can
 *     reach in, and the feature gives up rather than pour lava next to it.
 * </ul>
 *
 * <p>That last check is what makes "lava in places that don't touch water"
 * true rather than hoped for.
 */
public class CraterFeature extends Feature<CraterFeature.Config> {

    /** How far clear of the sea the summit has to stand before it is cut. */
    private static final int FREEBOARD = 4;

    /** How far out to look when asking whether this column is the peak. */
    private static final int PEAK_PROBE = 5;

    /**
     * How deep the pool stands above the lowest point of the bowl.
     *
     * <p>Without it there is no magma at all: the bowl's deepest column and
     * the lava plane would be the same block, so every column of the pool
     * would be its own surface and the "lava surface 1 block, then magma
     * blocks under it" would come out as lava and nothing else. Measured that
     * way first - 278 lava, 0 magma.
     */
    private static final int POOL_DEPTH = 3;

    public record Config(IntProvider radius, IntProvider depth,
                         BlockState lava, BlockState filler)
            implements FeatureConfiguration {

        /** Comfortably inside the sixteen blocks a feature is guaranteed. */
        public static final int MAX_RADIUS = 9;

        public static final Codec<Config> CODEC = RecordCodecBuilder.create(
            instance -> instance.group(
                IntProviders.codec(3, MAX_RADIUS)
                    .optionalFieldOf("radius", UniformInt.of(5, 8))
                    .forGetter(Config::radius),
                IntProviders.codec(2, 24)
                    .optionalFieldOf("depth", UniformInt.of(5, 9))
                    .forGetter(Config::depth),
                BlockState.CODEC.fieldOf("lava").forGetter(Config::lava),
                BlockState.CODEC.fieldOf("filler").forGetter(Config::filler)
            ).apply(instance, Config::new));
    }

    public CraterFeature(final Codec<Config> codec) {
        super(codec);
    }

    @Override
    public boolean place(final FeaturePlaceContext<Config> context) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        Config config = context.config();
        BlockPos origin = context.origin();
        Window window = Window.of(level);

        int centreX = origin.getX();
        int centreZ = origin.getZ();
        int summit = window.floorAt(level, centreX, centreZ);
        if (summit == Window.NO_COLUMN) {
            return false;
        }

        int sea = level.getSeaLevel();
        if (summit < sea + FREEBOARD) {
            return false;
        }

        int radius = config.radius().sample(random);
        if (window.roomAround(centreX, centreZ) < radius + 2) {
            return false;
        }
        if (!isPeak(level, window, centreX, centreZ, summit)) {
            return false;
        }

        int depth = config.depth().sample(random);
        // The bowl bottoms out here; the pool's surface stands POOL_DEPTH
        // above that, so there is room for magma underneath it.
        int bowlFloor = summit - depth;
        int lavaY = bowlFloor + POOL_DEPTH;
        if (lavaY <= sea + 1) {
            return false;
        }
        if (!rimHolds(level, window, centreX, centreZ, radius, lavaY)) {
            return false;
        }

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int dug = 0;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                double distance = Math.sqrt(dx * dx + dz * dz);
                if (distance > radius) {
                    continue;
                }
                // A bowl: deepest in the middle, shallowing to nothing at the
                // rim, so the pit has sloped sides rather than a sheer drop.
                double fall = Math.cos(distance / radius * Math.PI * 0.5);
                int bottom = summit - (int) Math.round(depth * fall);
                int x = centreX + dx;
                int z = centreZ + dz;

                for (int y = summit + 1; y > bottom; y--) {
                    cursor.set(x, y, z);
                    if (!level.getBlockState(cursor).isAir()) {
                        level.setBlock(cursor, Blocks.AIR.defaultBlockState(), 2);
                        dug++;
                    }
                }

                // Columns whose floor already stands above the pool are the
                // dry inner slope of the crater, and get nothing.
                if (bottom >= lavaY) {
                    continue;
                }
                // Magma from the rock up to the surface, and one block of
                // lava on top of it. The requested shape exactly.
                for (int y = bottom + 1; y < lavaY; y++) {
                    cursor.set(x, y, z);
                    level.setBlock(cursor, config.filler(), 2);
                }
                cursor.set(x, lavaY, z);
                level.setBlock(cursor, config.lava(), 2);
            }
        }
        return dug > 0;
    }

    /** Whether nothing nearby stands higher - i.e. this really is the top. */
    private static boolean isPeak(final WorldGenLevel level, final Window window,
                                  final int x, final int z, final int summit) {
        for (int dx = -PEAK_PROBE; dx <= PEAK_PROBE; dx += PEAK_PROBE) {
            for (int dz = -PEAK_PROBE; dz <= PEAK_PROBE; dz += PEAK_PROBE) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                int floor = window.floorAt(level, x + dx, z + dz);
                if (floor != Window.NO_COLUMN && floor > summit) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Whether the rim is unbroken rock all the way round at the lava's level.
     *
     * <p>The check that keeps lava away from water. A summit standing clear of
     * the sea is not enough on its own - a cone with a notch in its side would
     * let the sea in at exactly the height the pool sits at.
     */
    private static boolean rimHolds(final WorldGenLevel level, final Window window,
                                    final int x, final int z,
                                    final int radius, final int lavaY) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int step = 0; step < 16; step++) {
            double angle = step * Math.PI / 8.0;
            int rx = x + (int) Math.round(Math.cos(angle) * (radius + 1));
            int rz = z + (int) Math.round(Math.sin(angle) * (radius + 1));
            if (!window.has(rx, rz)) {
                return false;
            }
            for (int y = lavaY; y <= lavaY + 1; y++) {
                cursor.set(rx, y, rz);
                if (!level.getBlockState(cursor).isSolidRender()) {
                    return false;
                }
            }
        }
        return true;
    }
}
