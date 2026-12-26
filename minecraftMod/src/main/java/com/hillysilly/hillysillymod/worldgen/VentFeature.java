package com.hillysilly.hillysillymod.worldgen;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;

/**
 * A vent in the seabed: a rounded patch set into the ground, ringed by a lip
 * one block above it.
 *
 * <p>No configuration uses it any more. There were two: the poison vent, basalt
 * inside a ring of sulfur with a single poison core at the centre, retired in
 * favour of the brimstone pools, and the hydrothermal vent, a patch of
 * scorching magma inside a ring of scoria, which became a crack cut into the
 * seabed - {@link FissureFeature} - the same day (2026-09-27).
 *
 * <p>This replaced a pair of hand-written {@code block_column} stacks, which
 * built chimneys. Chimneys were the wrong read of "in the ground": these sit
 * flush and the ring is what you see from a distance.
 *
 * <h2>Why it could not be JSON</h2>
 *
 * <p>The patch is paved at each column's <em>own</em> floor and the ring is
 * laid one above each column's own floor, so the whole thing follows the
 * seabed's four blocks of roll instead of cutting a flat disc through it. That
 * needs a heightmap lookup per column, which no vanilla feature type does -
 * {@code disk} works off a fixed centre height, so on sloping ground it either
 * buries one side or leaves the other floating.
 *
 * <h2>One core, not a patch of them</h2>
 *
 * <p>The request describes the patch as being made of cores, but every
 * core is a {@link com.hillysilly.hillysillymod.deep.PoisonCoreBlockEntity} -
 * a ticking block entity that runs a timer and hands out Poison IV in a
 * radius. Twenty of them in a five-block circle would be twenty timers
 * stacking the same effect on the same player, which is both a waste and a
 * worse mechanic than one core with a clear rhythm. So the patch is paved in
 * the vent block and exactly one core goes in the middle, which is also how
 * the plan puts it: "poison vents each have a poison core".
 *
 * <h2>What it will and will not overwrite</h2>
 *
 * <p>The patch <em>replaces</em> the top block of each column - it has to, a
 * vent set into the ground is made of the ground. The ring only ever fills
 * water or air. Nothing here creates air below the waterline, which is the
 * rule from {@code
 * agentinstructions/deep-sea/investigations/flooding-freeze.md}: an air pocket down there sets the sea flowing at
 * generation time and stops the generating thread.
 */
public class VentFeature extends Feature<VentConfiguration> {

    /**
     * How far the patch edge wanders from a circle, as a fraction of the
     * radius. Enough that no two vents are the same stamp, small enough that
     * "rounded patch" still describes it.
     */
    private static final double WOBBLE = 0.22;

    public VentFeature(final Codec<VentConfiguration> codec) {
        super(codec);
    }

    @Override
    public boolean place(final FeaturePlaceContext<VentConfiguration> context) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        VentConfiguration config = context.config();
        BlockPos origin = context.origin();
        Window window = Window.of(level);

        int centreX = origin.getX();
        int centreZ = origin.getZ();
        int centreFloor = window.floorAt(level, centreX, centreZ);
        if (centreFloor == Window.NO_COLUMN) {
            return false;
        }

        // A vent that would put its core where another vent already put one is
        // not a second vent, it is the same vent twice - and the loser's core
        // is simply overwritten, so the count of cores stops matching the
        // count of vents. Measured at about one collision in a hundred and
        // twenty, which is exactly the odds of two of a chunk's two tries
        // landing on the same column.
        if (config.core().isPresent() && level.getBlockState(
                new BlockPos(centreX, centreFloor, centreZ)).hasBlockEntity()) {
            return false;
        }

        int radius = config.radius().sample(random);
        int rimWidth = config.rimWidth();
        // The wobble can push the edge out past the nominal radius, so the
        // room needed is the wobbled edge plus the ring, not radius + ring.
        int reach = (int) Math.ceil(radius * (1.0 + WOBBLE)) + rimWidth;
        if (window.roomAround(centreX, centreZ) < reach) {
            // Shrinking a vent would just make a smaller vent somewhere the
            // player cannot tell it was meant to be bigger, but a clipped one
            // ends in a straight edge along a chunk line. Skip it instead.
            return false;
        }

        int lobes = 3 + random.nextInt(3);
        double phase = random.nextDouble() * Math.PI * 2.0;

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int paved = 0;

        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                double distance = Math.sqrt(dx * dx + dz * dz);
                double edge = radius * (1.0
                    + WOBBLE * Math.sin(Math.atan2(dz, dx) * lobes + phase));
                if (distance > edge + rimWidth) {
                    continue;
                }

                int x = centreX + dx;
                int z = centreZ + dz;
                int floor = window.floorAt(level, x, z);
                if (floor == Window.NO_COLUMN) {
                    continue;
                }

                if (distance <= edge) {
                    cursor.set(x, floor, z);
                    if (pave(level, cursor, config.vent())) {
                        paved++;
                    }
                } else {
                    cursor.set(x, floor + 1, z);
                    raise(level, cursor, config.rim());
                }
            }
        }

        if (paved == 0) {
            return false;
        }

        // The core last, so it is not paved over by its own patch. The centre
        // column's top block is solid by definition of floorAt, so the core
        // always lands in the ground rather than floating over it.
        if (config.core().isPresent()) {
            level.setBlock(new BlockPos(centreX, centreFloor, centreZ),
                config.core().get(), 2);
        }
        return true;
    }

    /**
     * Pave one column of the patch, replacing the ground block.
     *
     * <p>Block entities are left alone so that two vents landing on top of
     * each other cannot swallow the other's core; everything else solid is
     * fair game, including the odd ore, because a patch with holes punched in
     * it where a vein happened to surface would read as a mistake.
     */
    private static boolean pave(final WorldGenLevel level, final BlockPos pos,
                                final BlockState state) {
        BlockState existing = level.getBlockState(pos);
        if (!existing.isSolidRender() || existing.hasBlockEntity()) {
            return false;
        }
        level.setBlock(pos, state, 2);
        return true;
    }

    /**
     * Lay one block of the ring, on top of whatever ground is there.
     *
     * <p>Additive: water and air only. Flag 2 rather than 3 so that dropping
     * rock into the sea does not set the sea re-flowing around it.
     */
    private static void raise(final WorldGenLevel level, final BlockPos pos,
                              final BlockState state) {
        BlockState existing = level.getBlockState(pos);
        if (existing.isAir() || existing.is(Blocks.WATER)) {
            level.setBlock(pos, state, 2);
        }
    }
}
