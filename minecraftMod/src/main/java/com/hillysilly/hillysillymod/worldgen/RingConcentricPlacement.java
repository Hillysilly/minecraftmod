package com.hillysilly.hillysillymod.worldgen;

import com.hillysilly.hillysillymod.ring.Rings;
import com.mojang.datafixers.Products;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryCodecs;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.level.levelgen.structure.placement.StructurePlacementType;

import java.util.Optional;

/**
 * Vanilla's {@code minecraft:concentric_rings} (strongholds), minus every
 * position inside exploration ring {@code min_ring}. Same fields as vanilla's,
 * plus {@code min_ring}.
 *
 * <p>The positions are vanilla's own: the same seed, the same circles and the
 * same count. Those inside the ring are simply not built. With vanilla's
 * stronghold numbers and {@code min_ring} 3 (r &lt; 7,500), that drops the
 * first two circles (3 + 6 strongholds, about 1,400 - 2,700 and 4,500 - 5,800
 * blocks out). The third circle, at about 7,550 - 8,830, survives, unless the
 * biome nudge pulls one of its positions back over the line.
 *
 * <p>The positions are not taken out of vanilla's list. {@code /locate} and
 * eyes of ender read that list directly, but before answering they ask
 * whether a structure actually starts at each position, which runs this
 * check, so a dropped position is skipped and they find the next one out.
 *
 * <p>A subclass because vanilla only computes ring positions for a placement
 * that {@code instanceof ConcentricRingsStructurePlacement}.
 */
public class RingConcentricPlacement extends ConcentricRingsStructurePlacement {
    public static final MapCodec<RingConcentricPlacement> CODEC = RecordCodecBuilder.mapCodec(i -> {
        var base = placementCodec(i);
        var rings = i.group(
            Codec.intRange(0, 1023).fieldOf("distance").forGetter(RingConcentricPlacement::distance),
            Codec.intRange(0, 1023).fieldOf("spread").forGetter(RingConcentricPlacement::spread),
            Codec.intRange(1, 4095).fieldOf("count").forGetter(RingConcentricPlacement::count),
            RegistryCodecs.homogeneousList(Registries.BIOME).fieldOf("preferred_biomes")
                .forGetter(RingConcentricPlacement::preferredBiomes),
            Codec.intRange(0, Rings.LAST).fieldOf("min_ring").forGetter(p -> p.minRing));
        return new Products.P10<>(base.t1(), base.t2(), base.t3(), base.t4(), base.t5(),
            rings.t1(), rings.t2(), rings.t3(), rings.t4(), rings.t5())
            .apply(i, RingConcentricPlacement::new);
    });

    private final int minRing;

    public RingConcentricPlacement(final Vec3i locateOffset,
                                   final FrequencyReductionMethod frequencyReductionMethod,
                                   final float frequency,
                                   final int salt,
                                   final Optional<ExclusionZone> exclusionZone,
                                   final int distance,
                                   final int spread,
                                   final int count,
                                   final HolderSet<Biome> preferredBiomes,
                                   final int minRing) {
        super(locateOffset, frequencyReductionMethod, frequency, salt, exclusionZone,
            distance, spread, count, preferredBiomes);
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
        return WorldgenContent.RING_CONCENTRIC.get();
    }
}
