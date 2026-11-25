package com.hillysilly.hillysillymod.worldgen;

import com.hillysilly.hillysillymod.ring.Rings;
import com.mojang.datafixers.Products;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadType;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;

import java.util.Optional;

/**
 * Vanilla's {@code minecraft:random_spread}, but only in exploration ring
 * {@code min_ring} and beyond (see {@link Rings}). Same fields as vanilla's,
 * plus {@code min_ring}.
 *
 * <p>Used by the overrides of vanilla's {@code ocean_monuments} and
 * {@code woodland_mansions} structure sets, which put both in ring 3 and
 * beyond. Inside that, the grid, the salt and so every candidate position
 * are vanilla's; the inner rings just lose theirs. Density from ring 3 on is
 * unchanged.
 *
 * <p>A subclass rather than a wrapper on purpose: {@code /locate}, eyes of
 * ender and explorer maps only know how to search a placement that is a
 * {@code RandomSpreadStructurePlacement}. They walk vanilla's grid, then ask
 * whether a structure actually starts in each candidate chunk, which runs
 * this check. A dropped candidate has no start, so they move on to the next.
 */
public class RingSpreadPlacement extends RandomSpreadStructurePlacement {
    public static final MapCodec<RingSpreadPlacement> CODEC = RecordCodecBuilder.<RingSpreadPlacement>mapCodec(i -> {
        var base = placementCodec(i);
        var spread = i.group(
            Codec.intRange(0, 4096).fieldOf("spacing").forGetter(RingSpreadPlacement::spacing),
            Codec.intRange(0, 4096).fieldOf("separation").forGetter(RingSpreadPlacement::separation),
            RandomSpreadType.CODEC.optionalFieldOf("spread_type", RandomSpreadType.LINEAR)
                .forGetter(RingSpreadPlacement::spreadType),
            Codec.intRange(0, Rings.LAST).fieldOf("min_ring").forGetter(p -> p.minRing));
        return new Products.P9<>(base.t1(), base.t2(), base.t3(), base.t4(), base.t5(),
            spread.t1(), spread.t2(), spread.t3(), spread.t4())
            .apply(i, RingSpreadPlacement::new);
    }).validate(p -> p.spacing() <= p.separation()
        ? DataResult.error(() -> "Spacing has to be larger than separation")
        : DataResult.success(p));

    private final int minRing;

    public RingSpreadPlacement(final Vec3i locateOffset,
                               final FrequencyReductionMethod frequencyReductionMethod,
                               final float frequency,
                               final int salt,
                               final Optional<ExclusionZone> exclusionZone,
                               final int spacing,
                               final int separation,
                               final RandomSpreadType spreadType,
                               final int minRing) {
        super(locateOffset, frequencyReductionMethod, frequency, salt, exclusionZone,
            spacing, separation, spreadType);
        this.minRing = minRing;
    }

    @Override
    protected boolean isPlacementChunk(final ChunkGeneratorStructureState state,
                                       final int sourceX, final int sourceZ) {
        return Rings.ofChunk(sourceX, sourceZ) >= this.minRing
            && super.isPlacementChunk(state, sourceX, sourceZ);
    }

    @Override
    public StructurePlacementType<?> type() {
        return WorldgenContent.RING_SPREAD.get();
    }
}
