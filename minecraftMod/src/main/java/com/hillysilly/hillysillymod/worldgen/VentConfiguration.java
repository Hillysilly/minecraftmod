package com.hillysilly.hillysillymod.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.util.valueproviders.IntProviders;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

import java.util.Optional;

/**
 * What one vent is made of. See {@link VentFeature} for the shape.
 *
 * <p>A configuration rather than a hard-coded block list because there were two
 * vents: a hydrothermal vent, a patch of scorching magma ringed in scoria, and
 * a poison vent, basalt ringed in sulfur with a single core in the middle. The
 * poison vent was retired on 2026-09-27; the only structural difference between
 * them was whether {@link #core} is there at all, and that option stays.
 *
 * @param vent     what the rounded patch is paved with
 * @param core     the one block at the dead centre, if this kind of vent has
 *                 one. It is an {@code Optional} and not a count on purpose -
 *                 see {@link VentFeature} for why a poison vent gets exactly
 *                 one and not a patch of them
 * @param rim      the raised ring, laid one block above the ground the patch
 *                 sits in
 * @param radius   how wide the patch is before the rim wobble
 * @param rimWidth how many blocks thick the ring is
 */
public record VentConfiguration(BlockState vent, Optional<BlockState> core,
                                BlockState rim, IntProvider radius,
                                int rimWidth) implements FeatureConfiguration {

    /**
     * Caps, so that {@code radius * (1 + wobble) + rimWidth} cannot leave the
     * sixteen blocks a feature is guaranteed around its origin. See
     * {@link Window}.
     */
    public static final int MAX_RADIUS = 8;

    /** @see #MAX_RADIUS */
    public static final int MAX_RIM_WIDTH = 3;

    public static final Codec<VentConfiguration> CODEC = RecordCodecBuilder.create(
        instance -> instance.group(
            BlockState.CODEC.fieldOf("vent").forGetter(VentConfiguration::vent),
            BlockState.CODEC.optionalFieldOf("core")
                .forGetter(VentConfiguration::core),
            BlockState.CODEC.fieldOf("rim").forGetter(VentConfiguration::rim),
            IntProviders.codec(1, MAX_RADIUS)
                .optionalFieldOf("radius", UniformInt.of(2, 4))
                .forGetter(VentConfiguration::radius),
            Codec.intRange(0, MAX_RIM_WIDTH).optionalFieldOf("rim_width", 1)
                .forGetter(VentConfiguration::rimWidth)
        ).apply(instance, VentConfiguration::new));
}
