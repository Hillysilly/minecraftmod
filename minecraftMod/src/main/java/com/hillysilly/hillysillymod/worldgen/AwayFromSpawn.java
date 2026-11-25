package com.hillysilly.hillysillymod.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementFilter;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;

/**
 * Keeps a feature off the spawn island: drops every position inside a radius
 * of the world origin.
 *
 * <p>The spawn island is the one piece of hand-made ground in the dimension -
 * a smooth grass dome at 0,0 that a player is guaranteed to arrive on. The
 * seabed clutter features are written for open seabed and do not know that:
 * {@link SlantedSlabFeature} in particular exists precisely to decorate
 * <em>flat</em> ground, so the island's deck is the best terrain it has ever
 * been offered and it paves the lawn with tilted slabs.
 *
 * <p>A placement modifier rather than a check inside the feature, because
 * "where may this be placed" is what the placement chain is for, and because
 * it makes the exclusion one line of JSON. If the spikes or the overhangs want
 * the same treatment later, they want this same modifier, not another copy of
 * a private constant.
 *
 * <h2>Where it goes in the chain</h2>
 *
 * <p>After {@code minecraft:in_square}, which is what scatters the position
 * within its chunk. Before that the position is still the chunk corner, and
 * the test would be up to sixteen blocks out.
 *
 * <h2>The radius</h2>
 *
 * <p>Belongs in the JSON, not here, because the island's size lives in
 * {@code density_function/deep_sea/spawn_island.json} and the two have to
 * agree. That spline raises the floor out to a radius of 185 and contributes
 * nothing past it, so a little over 185 covers the whole raised footprint -
 * the above-water deck, which is about 106 blocks across, and the flank that
 * runs down from it to the shelf.
 */
public class AwayFromSpawn extends PlacementFilter {
    public static final MapCodec<AwayFromSpawn> CODEC = RecordCodecBuilder.mapCodec(
        instance -> instance.group(
            Codec.DOUBLE.fieldOf("radius").forGetter(filter -> filter.radius)
        ).apply(instance, AwayFromSpawn::new));

    private final double radius;
    private final double radiusSquared;

    public AwayFromSpawn(final double radius) {
        this.radius = radius;
        this.radiusSquared = radius * radius;
    }

    @Override
    protected boolean shouldPlace(final PlacementContext context,
                                  final RandomSource random,
                                  final BlockPos origin) {
        double x = origin.getX();
        double z = origin.getZ();
        return x * x + z * z >= this.radiusSquared;
    }

    @Override
    public PlacementModifierType<?> type() {
        return WorldgenContent.AWAY_FROM_SPAWN.get();
    }
}
