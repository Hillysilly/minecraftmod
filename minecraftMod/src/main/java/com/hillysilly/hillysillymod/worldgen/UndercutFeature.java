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

import java.util.Optional;


/**
 * Rock you can swim under: one ellipsoid with a second one taken out of it.
 *
 * <p>An outcrop is raised on the seabed as a triaxial ellipsoid, and a smaller
 * ellipsoid whose centre is offset from it is left empty. Where the cavity
 * reaches past the shell it opens the side of the outcrop; where it does not,
 * the shell closes over it. What is left standing over that opening is the
 * overhang, and how deep it cuts is entirely the offset: the shell is thick on
 * the side the cavity moved away from and thin - or gone - on the side it moved
 * towards.
 *
 * <h2>Nothing is carved</h2>
 *
 * <p>"Hollow out the first with the second" is done by never filling the second,
 * not by removing anything. Every block goes down through {@link Terrain#lay},
 * so the cavity is water that was left as water and the ground underneath is
 * untouched. That matters more here than anywhere else in this package, because
 * this is the one shape whose whole point is a void: cutting one below the
 * waterline is what froze the dimension the first time round, and an empty
 * pocket that was never filled cannot do it - the water in there is still
 * water, still settled, and was never told to flow.
 *
 * <p>It also means the lower half of the outcrop costs nothing and does nothing.
 * The ellipsoid is centred on the seabed rather than above it, so about half of
 * it is inside the ground, where every write is refused because the block is
 * already rock. That is what keys the outcrop into the floor instead of
 * balancing it on top, and it is why the visible height is roughly one axis
 * rather than two.
 *
 * <h2>Three axes, not one</h2>
 *
 * <p>Each of x, y and z is sampled from the provider separately, so an outcrop
 * is as likely to be a squat dome as a standing egg, and the cavity inside it
 * has its own three. The outline is then pushed off true by a few percent on a
 * sine of the bearing, for the same reason the spikes are not cones: an exact
 * ellipsoid reads as something that was placed.
 *
 * <p>The shape itself - and the check that it actually opens - is
 * {@link Undercut}, shared with the boulders, which are this at three times the
 * size and have to be a structure to get it.
 */
public class UndercutFeature extends Feature<UndercutFeature.Config> {

    public record Config(IntProvider outer, IntProvider inner,
                         IntProvider offset) implements FeatureConfiguration {

        /**
         * The largest axis allowed, and it is a window limit rather than a taste
         * one: a feature is guaranteed sixteen blocks in every direction, and
         * ten plus the wobble leaves room to spare. The cavity's offset does not
         * count against it - the cavity is never written, only skipped.
         */
        public static final int MAX_AXIS = 10;

        public static final Codec<Config> CODEC = RecordCodecBuilder.create(
            instance -> instance.group(
                IntProviders.codec(2, MAX_AXIS)
                    .optionalFieldOf("outer", UniformInt.of(5, 10))
                    .forGetter(Config::outer),
                IntProviders.codec(1, MAX_AXIS)
                    .optionalFieldOf("inner", UniformInt.of(3, 8))
                    .forGetter(Config::inner),
                IntProviders.codec(0, MAX_AXIS)
                    .optionalFieldOf("offset", UniformInt.of(3, 4))
                    .forGetter(Config::offset)
            ).apply(instance, Config::new));
    }

    public UndercutFeature(final Codec<Config> codec) {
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
        boolean soil = Terrain.isSoil(body);

        Undercut shape = Undercut.roll(random, config.outer(),
            Optional.of(config.inner()), Optional.empty(), config.offset())
            .orElse(null);
        if (shape == null
                || window.roomAround(centreX, centreZ)
                    < Math.max(shape.reachX(), shape.reachZ())) {
            return false;
        }

        int minY = level.getMinY();
        int maxY = level.getMaxY();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int placed = 0;

        for (int dy = -shape.reachDown(); dy <= shape.reachUp(); dy++) {
            int y = floor + dy;
            if (y < minY || y > maxY) {
                continue;
            }
            for (int dx = -shape.reachX(); dx <= shape.reachX(); dx++) {
                for (int dz = -shape.reachZ(); dz <= shape.reachZ(); dz++) {
                    // The cavity is skipped rather than cleared - see the note.
                    if (!shape.solid(dx, dy, dz)) {
                        continue;
                    }
                    cursor.set(centreX + dx, y, centreZ + dz);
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
