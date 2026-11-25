package com.hillysilly.hillysillymod.dimension;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/**
 * The underwater dimension the {@link DeepSeaKeyItem} opens.
 * <p>
 * Nothing about it is defined in code: the dimension and its type are datapack
 * entries the generator writes, under {@code data/hillysillymod/dimension} and
 * {@code data/hillysillymod/dimension_type}. All this class holds is the key
 * needed to look the level up at runtime, which has to match the file name.
 * <p>
 * As it stands the dimension is a flat generator's output and nothing else: one
 * layer of bedrock at y=0 and water from y=1 to the build height. There is no
 * air in it anywhere, so arriving means arriving underwater.
 */
public final class DeepSea {
    /** Matches {@code data/hillysillymod/dimension/deep_sea.json}. */
    public static final ResourceKey<Level> LEVEL = ResourceKey.create(
        Registries.DIMENSION,
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "deep_sea"));

    private DeepSea() {}
}
