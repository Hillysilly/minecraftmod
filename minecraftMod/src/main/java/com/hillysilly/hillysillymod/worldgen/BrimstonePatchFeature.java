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
 * A walled pool of crust on the sulfur flats, with a poison core in the middle.
 *
 * <p>Three rings laid on the seabed rather than cut into it: poison core at the
 * centre, brimstone crust out to the edge, and a rim of bleached reefrock that
 * stands one block higher than the crust so the patch reads as a basin with a
 * lip rather than as a stain on the floor. The lip is the whole point - a flat
 * disc of two colours is a texture, and a disc with a raised edge is a place.
 *
 * <h2>An ellipse, not a circle</h2>
 *
 * <p>The two radii are sampled separately from the one provider, so a patch is
 * as likely to be long as round, and {@link #WOBBLE} pushes the boundary off
 * the ellipse by a few percent on a sine of the bearing. Both for the same
 * reason the spikes are not cones: a field of true circles reads as a row of
 * coins somebody laid out.
 *
 * <h2>It follows the ground, and only ever adds to it</h2>
 *
 * <p>Every column gets its own {@link Window#floorAt}, so the pool drapes over
 * whatever relief the seabed has instead of cutting a level shelf, and every
 * block goes down through {@link Terrain#lay}. That keeps this inside the
 * package's one safety rule: water and air become rock, nothing else is touched,
 * and the sulfur underneath survives. The cost is that a patch straddling a
 * ridge comes out as a saddle - which is the correct outcome for something that
 * is meant to have been deposited rather than built.
 */
public class BrimstonePatchFeature extends Feature<BrimstonePatchFeature.Config> {

    /** How far the boundary wanders off the ellipse, as a fraction of radius. */
    private static final double WOBBLE = 0.14;

    /** How much of the patch, measured in from the edge, is rim. */
    private static final double RIM = 0.22;

    /**
     * How much of it, measured out from the middle, is core.
     *
     * <p>Kept small on purpose. A poison core is a light source that lets go of
     * a plume every twenty to thirty seconds, so this is the difference between
     * a hazard with a landmark in it and a gas trap - at these radii it is five
     * to thirteen of them, in the middle, where they can be seen and avoided.
     */
    private static final double CORE = 0.22;

    public record Config(IntProvider radius, BlockState core, BlockState crust,
                         BlockState rim) implements FeatureConfiguration {

        /** Comfortably inside the sixteen blocks a feature is guaranteed. */
        public static final int MAX_RADIUS = 9;

        public static final Codec<Config> CODEC = RecordCodecBuilder.create(
            instance -> instance.group(
                IntProviders.codec(3, MAX_RADIUS)
                    .optionalFieldOf("radius", UniformInt.of(4, 8))
                    .forGetter(Config::radius),
                BlockState.CODEC.fieldOf("core").forGetter(Config::core),
                BlockState.CODEC.fieldOf("crust").forGetter(Config::crust),
                BlockState.CODEC.fieldOf("rim").forGetter(Config::rim)
            ).apply(instance, Config::new));
    }

    public BrimstonePatchFeature(final Codec<Config> codec) {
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

        int spanX = config.radius().sample(random);
        int spanZ = config.radius().sample(random);
        if (window.roomAround(centreX, centreZ) < Math.max(spanX, spanZ) + 1) {
            return false;
        }

        int lobes = 3 + random.nextInt(3);
        double phase = random.nextDouble() * Math.PI * 2.0;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int placed = 0;

        for (int dx = -spanX; dx <= spanX; dx++) {
            for (int dz = -spanZ; dz <= spanZ; dz++) {
                // Normalised: one radius in either direction is 1.0, so the
                // three rings are the same fractions whatever shape was rolled.
                double u = dx / (double) spanX;
                double v = dz / (double) spanZ;
                double out = Math.sqrt(u * u + v * v);
                double edge = 1.0 + WOBBLE
                    * Math.sin(Math.atan2(v, u) * lobes + phase);
                if (out > edge) {
                    continue;
                }

                int x = centreX + dx;
                int z = centreZ + dz;
                int floor = window.floorAt(level, x, z);
                if (floor == Window.NO_COLUMN) {
                    continue;
                }

                boolean onRim = out > edge - RIM;
                BlockState state = onRim ? config.rim()
                    : out <= CORE ? config.core() : config.crust();

                cursor.set(x, floor + 1, z);
                if (Terrain.lay(level, cursor, state)) {
                    placed++;
                }

                // The lip. Laid as a second course on top of the first rather
                // than on its own, so the wall is two blocks of reefrock with no
                // seam of crust showing through at the waterline.
                if (onRim) {
                    cursor.set(x, floor + 2, z);
                    if (Terrain.lay(level, cursor, config.rim())) {
                        placed++;
                    }
                }
            }
        }
        return placed > 0;
    }
}
