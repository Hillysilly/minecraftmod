package com.hillysilly.hillysillymod.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.util.valueproviders.IntProviders;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

/**
 * Spires of rock standing up off the seabed.
 *
 * <p>Deliberately uncommon - about one in six chunks. A spike is a landmark
 * and the point of a landmark is that it is not everywhere; the slabs are what
 * give the flats their texture, and these are what you steer by.
 *
 * <p>Built the same way as everything else in this package: the rock is copied
 * from the ground it stands on, and every block goes through
 * {@link Terrain#lay}, so the feature can only ever turn water into stone. It
 * cannot cut a seafloor or move one.
 *
 * <p>With one exception, and it is about the spawn island. Copying the ground
 * is right on a stone seabed and wrong on soil: four blocks down an island is
 * dirt, so a spire there came out as a tower of dirt standing in the sea.
 * Ground a shovel would dig is built out of {@link Terrain#builtStone} instead -
 * see {@link Terrain#isSoil} for what counts as soil and why the substitute is
 * two blocks rather than one. The undercuts do the same.
 */
public class SpikeFeature extends Feature<SpikeFeature.Config> {

    /** How far off vertical a spike may lean, per block of height. */
    private static final double MAX_LEAN = 0.22;

    /**
     * How much the radius wobbles around the taper.
     *
     * <p>Without it a spike is a cone, and a cone reads as something that was
     * placed rather than something that grew.
     */
    private static final double ROUGHNESS = 0.35;

    public record Config(IntProvider radius, IntProvider height)
            implements FeatureConfiguration {

        /** Well inside the sixteen blocks a feature is guaranteed. */
        public static final int MAX_RADIUS = 8;

        public static final Codec<Config> CODEC = RecordCodecBuilder.create(
            instance -> instance.group(
                IntProviders.codec(1, MAX_RADIUS)
                    .optionalFieldOf("radius", UniformInt.of(2, 4))
                    .forGetter(Config::radius),
                IntProviders.codec(2, 48)
                    .optionalFieldOf("height", UniformInt.of(7, 13))
                    .forGetter(Config::height)
            ).apply(instance, Config::new));
    }

    public SpikeFeature(final Codec<Config> codec) {
        super(codec);
    }

    @Override
    public boolean place(final FeaturePlaceContext<Config> context) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        Config config = context.config();
        BlockPos origin = context.origin();
        Window window = Window.of(level);

        int baseX = origin.getX();
        int baseZ = origin.getZ();
        int floor = window.floorAt(level, baseX, baseZ);
        if (floor == Window.NO_COLUMN) {
            return false;
        }

        BlockState body = Terrain.bodyAt(level, baseX, floor, baseZ);
        if (body == null) {
            return false;
        }

        // Dirt cannot hold a spire up, and the spawn island is dirt well past
        // the depth the body rock is read from.
        boolean soil = Terrain.isSoil(body);

        int radius = config.radius().sample(random);
        int height = config.height().sample(random);
        double leanX = (random.nextDouble() * 2.0 - 1.0) * MAX_LEAN;
        double leanZ = (random.nextDouble() * 2.0 - 1.0) * MAX_LEAN;

        // The lean carries the tip sideways, so the room needed is the base
        // radius plus however far the top wanders.
        int reach = radius + (int) Math.ceil(height
            * Math.max(Math.abs(leanX), Math.abs(leanZ))) + 1;
        if (window.roomAround(baseX, baseZ) < reach) {
            return false;
        }

        int lobes = 3 + random.nextInt(4);
        double phase = random.nextDouble() * Math.PI * 2.0;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int maxY = level.getMaxY();
        int placed = 0;

        // Start a block below the floor so the spike is keyed into the ground
        // rather than balanced on it - that block is already rock, so it costs
        // one refused write and buys a join that cannot look like a seam.
        for (int step = -1; step <= height; step++) {
            int y = floor + step;
            if (y > maxY) {
                break;
            }
            double along = Math.max(step, 0) / (double) height;
            double taper = radius * (1.0 - along);
            if (taper <= 0.0) {
                break;
            }
            double centreX = baseX + leanX * step;
            double centreZ = baseZ + leanZ * step;
            int span = (int) Math.ceil(taper) + 1;

            for (int dx = -span; dx <= span; dx++) {
                for (int dz = -span; dz <= span; dz++) {
                    double offX = baseX + dx - centreX;
                    double offZ = baseZ + dz - centreZ;
                    double distance = Math.sqrt(offX * offX + offZ * offZ);
                    double edge = taper * (1.0 + ROUGHNESS
                        * Math.sin(Math.atan2(offZ, offX) * lobes + phase));
                    // Always keep the core column, or a tapering spike loses
                    // its tip to the wobble and ends in a ragged stump.
                    if (distance > Math.max(edge, 0.6)) {
                        continue;
                    }
                    cursor.set(baseX + dx, y, baseZ + dz);
                    if (Terrain.lay(level, cursor,
                            soil ? Terrain.builtStone(random) : body)) {
                        placed++;
                    }
                }
            }
        }
        return placed > 0;
    }
}
