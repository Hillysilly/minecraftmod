package com.hillysilly.hillysillymod.worldgen;

import com.hillysilly.hillysillymod.ring.Rings;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import net.minecraft.world.level.levelgen.placement.PlacementFilter;
import net.minecraft.world.level.levelgen.placement.PlacementModifierType;

import java.util.List;

/**
 * Lets a feature generate only in the listed exploration rings (see
 * {@link Rings}): {@code {"type": "hillysillymod:in_rings", "rings": [3, 4]}}.
 *
 * <p>Written by the generator for any ore whose {@code worldgen.rings} is set.
 * An ore without it gets no filter and generates everywhere. Nothing here is
 * ore-specific, so vanilla's placed features can take it too.
 *
 * <p>Like {@link AwayFromSpawn}, it goes after {@code minecraft:in_square},
 * since before that the position is still the chunk corner.
 */
public class InRings extends PlacementFilter {
    public static final MapCodec<InRings> CODEC = RecordCodecBuilder.mapCodec(
        instance -> instance.group(
            ExtraCodecs.nonEmptyList(Codec.intRange(0, Rings.LAST).listOf())
                .fieldOf("rings").forGetter(filter -> filter.rings)
        ).apply(instance, InRings::new));

    private final List<Integer> rings;
    /** {@code allowed[i]} is whether ring {@code i} is listed. */
    private final boolean[] allowed = new boolean[Rings.LAST + 1];

    public InRings(final List<Integer> rings) {
        this.rings = List.copyOf(rings);
        for (int ring : rings) {
            this.allowed[ring] = true;
        }
    }

    @Override
    protected boolean shouldPlace(final PlacementContext context,
                                  final RandomSource random,
                                  final BlockPos origin) {
        return this.allowed[Rings.of(origin.getX(), origin.getZ())];
    }

    @Override
    public PlacementModifierType<?> type() {
        return WorldgenContent.IN_RINGS.get();
    }
}
