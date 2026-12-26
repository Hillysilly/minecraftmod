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
 * Slabs of rock driven into the seabed at an angle, like tilted paving.
 *
 * <p>{@link OverhangFeature} only fires where the ground falls away, so the
 * cliffs got shelves and the flats - which is most of the dimension - got
 * nothing. This is the flat-ground answer, and it is a different shape
 * because a ledge needs a wall to grow out of and open seabed has none. An
 * ellipse tipped up on its edge does not: half of it is buried and the other
 * half stands out of the ground on its own.
 *
 * <p>The shape is the one asked for, to the number: an ellipse of 50 to 150
 * blocks of area, rotated to somewhere between thirty and seventy degrees off
 * horizontal, one to three blocks thick.
 *
 * <h2>It cannot damage the terrain</h2>
 *
 * <p>Every block goes through {@link Terrain#lay}, which writes only into
 * water and air. The buried half of the slab therefore costs a few reads and
 * places nothing, the exposed half is what you see, and no floor anywhere can
 * move off the level the depth-zone rule fixes it at. That is also what
 * anchors it: the slab passes through the ground rather than resting on it, so
 * the part standing up is held by the part that is inside the rock.
 */
public class SlantedSlabFeature extends Feature<SlantedSlabFeature.Config> {

    /**
     * How much longer the slab is than it is wide, picked per slab.
     *
     * <p>Constants rather than config because the area is the dial that
     * matters and these only decide whether a given area comes out as a
     * lozenge or nearly a disc. Never one: a circular slab on its edge reads
     * as a wheel.
     */
    private static final double MIN_ASPECT = 1.2;
    private static final double MAX_ASPECT = 2.2;

    /** How far the rim wanders from a true ellipse, as a fraction of it. */
    private static final double RIM = 0.14;

    /** Below this the ellipse is too small to read as a slab at all. */
    private static final int MIN_SEMI_MINOR = 2;

    public record Config(IntProvider area, IntProvider thickness,
                         int minTilt, int maxTilt) implements FeatureConfiguration {

        /**
         * The biggest slab the chunk window can hold.
         *
         * <p>A feature may touch one chunk either way, which guarantees
         * sixteen blocks around an origin placed anywhere in the centre chunk.
         * The longest half-axis of a 150-block ellipse at the widest aspect is
         * about ten and a half, so the cap is not close to binding - but it is
         * checked at runtime anyway, because the arithmetic that says so is
         * exactly the sort that stops being true when somebody edits the JSON.
         */
        public static final int MAX_AREA = 150;

        public static final Codec<Config> CODEC = RecordCodecBuilder.create(
            instance -> instance.group(
                IntProviders.codec(12, MAX_AREA)
                    .optionalFieldOf("area", UniformInt.of(50, MAX_AREA))
                    .forGetter(Config::area),
                IntProviders.codec(1, 5)
                    .optionalFieldOf("thickness", UniformInt.of(1, 3))
                    .forGetter(Config::thickness),
                Codec.intRange(0, 90).optionalFieldOf("min_tilt", 30)
                    .forGetter(Config::minTilt),
                Codec.intRange(0, 90).optionalFieldOf("max_tilt", 70)
                    .forGetter(Config::maxTilt)
            ).apply(instance, Config::new));
    }

    public SlantedSlabFeature(final Codec<Config> codec) {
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
        int floor = window.floorAt(level, centreX, centreZ);
        if (floor == Window.NO_COLUMN) {
            return false;
        }

        BlockState body = Terrain.bodyAt(level, centreX, floor, centreZ);
        if (body == null) {
            return false;
        }
        BlockState skin = Terrain.skinAt(level, centreX, floor, centreZ, body);

        // Area to axes: pi*a*b is the area, and the aspect decides how that
        // splits between them.
        double area = config.area().sample(random);
        double aspect = MIN_ASPECT + random.nextDouble() * (MAX_ASPECT - MIN_ASPECT);
        double semiMinor = Math.sqrt(area / (Math.PI * aspect));
        double semiMajor = semiMinor * aspect;
        if (semiMinor < MIN_SEMI_MINOR) {
            return false;
        }

        int thickness = config.thickness().sample(random);
        double half = thickness / 2.0;
        int lowTilt = Math.min(config.minTilt(), config.maxTilt());
        int highTilt = Math.max(config.minTilt(), config.maxTilt());
        double tilt = Math.toRadians(lowTilt
            + random.nextDouble() * (highTilt - lowTilt));
        double yaw = random.nextDouble() * Math.PI * 2.0;

        double sinT = Math.sin(tilt);
        double cosT = Math.cos(tilt);
        double sinY = Math.sin(yaw);
        double cosY = Math.cos(yaw);

        // An orthonormal frame for the slab. `minor` stays horizontal, `major`
        // is tipped up out of the horizontal by the tilt, and the normal
        // follows from the two.
        double majorX = cosY * cosT, majorY = sinT, majorZ = sinY * cosT;
        double minorX = -sinY, minorZ = cosY;
        double normX = -cosY * sinT, normY = cosT, normZ = -sinY * sinT;

        // Exact half-extents of the box the slab lives in, rather than a
        // guess: each axis contributes its own length times its component.
        int reachX = (int) Math.ceil(semiMajor * Math.abs(majorX)
            + semiMinor * Math.abs(minorX) + half * Math.abs(normX)) + 1;
        int reachZ = (int) Math.ceil(semiMajor * Math.abs(majorZ)
            + semiMinor * Math.abs(minorZ) + half * Math.abs(normZ)) + 1;
        int reachY = (int) Math.ceil(semiMajor * Math.abs(majorY)
            + half * Math.abs(normY)) + 1;

        if (window.roomAround(centreX, centreZ) < Math.max(reachX, reachZ)) {
            // A clipped slab ends in a flat face along a chunk line, which
            // looks like a mistake rather than a smaller slab. Skip it.
            return false;
        }

        // Centred on the floor, so the slab runs through the ground: the lower
        // half is buried and holds up the half that is not.
        int centreY = floor + random.nextInt(3);
        int lobes = 3 + random.nextInt(3);
        double phase = random.nextDouble() * Math.PI * 2.0;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int minY = level.getMinY();
        int maxY = level.getMaxY();
        int placed = 0;

        for (int dx = -reachX; dx <= reachX; dx++) {
            for (int dz = -reachZ; dz <= reachZ; dz++) {
                for (int dy = -reachY; dy <= reachY; dy++) {
                    // Project into the slab's own frame.
                    double u = dx * majorX + dy * majorY + dz * majorZ;
                    double w = dx * normX + dy * normY + dz * normZ;
                    if (Math.abs(w) > half) {
                        continue;
                    }
                    double v = dx * minorX + dz * minorZ;

                    double nu = u / semiMajor;
                    double nv = v / semiMinor;
                    double distance = Math.sqrt(nu * nu + nv * nv);
                    double edge = 1.0
                        + RIM * Math.sin(Math.atan2(nv, nu) * lobes + phase);
                    if (distance > edge) {
                        continue;
                    }

                    int y = centreY + dy;
                    if (y < minY || y > maxY) {
                        continue;
                    }
                    cursor.set(centreX + dx, y, centreZ + dz);
                    // The skin only on the upper face, so a slab in the
                    // graveyard is bone over stone the way the ground is.
                    boolean top = thickness > 1 && w >= half - 1.0;
                    if (Terrain.lay(level, cursor, top ? skin : body)) {
                        placed++;
                    }
                }
            }
        }
        return placed > 0;
    }
}
