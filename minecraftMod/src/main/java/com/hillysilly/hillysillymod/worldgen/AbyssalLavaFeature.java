package com.hillysilly.hillysillymod.worldgen;

import com.hillysilly.hillysillymod.fluid.FluidContent;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;

/**
 * Turns the lava at the bottom of the world into abyssal lava.
 *
 * <h2>Where that lava comes from</h2>
 *
 * <p>Not from this mod. {@code NoiseBasedChunkGenerator} hard-codes it:
 *
 * <pre>
 *   FluidStatus lava = new FluidStatus(-54, Blocks.LAVA.defaultBlockState());
 *   ...
 *   y &lt; Math.min(-54, seaLevel) ? lava : sea
 * </pre>
 *
 * <p>Every chunk generator in the game fills open space below y=-54 with lava,
 * whatever the dimension's {@code default_fluid} says and whether or not
 * aquifers are on. The abyss floor is y=-50 carrying about ten blocks of
 * deviation, so every dip past -54 comes out as a lava pool - which is exactly
 * the "giant lava pools at the bottom of the abyss", and also why deep worm
 * caves elsewhere in the dimension find lava too.
 *
 * <p>There is no setting for it. Changing it properly means replacing the
 * generator's fluid picker, which is a mixin. Swapping the blocks afterwards
 * costs one pass over eleven layers of a chunk and cannot break anything else,
 * so that is what this does.
 *
 * <h2>Why a whole-chunk sweep</h2>
 *
 * <p>Unlike the other two features here this one ignores where it was placed
 * except for which chunk that is. It has no shape to build and nothing to look
 * for: every block of vanilla lava below the cut has to go, and missing one
 * leaves a pool that still skins over to obsidian. Placement is therefore a
 * bare {@code count: 1} with no biome filter, so it runs once per chunk in
 * every biome that lists it.
 *
 * <p>It stays inside its own chunk, which is always the centre of the write
 * window, so the sixteen-block budget that constrains {@link OverhangFeature}
 * and {@link VentFeature} never comes near binding here.
 */
public class AbyssalLavaFeature extends Feature<AbyssalLavaFeature.Config> {

    /**
     * Below this, vanilla fills open space with lava.
     *
     * <p>Configurable only because it mirrors a number hard-coded in
     * {@code NoiseBasedChunkGenerator}; if Mojang moves theirs, this one
     * follows without a rebuild.
     */
    public record Config(int maxY) implements FeatureConfiguration {
        public static final Codec<Config> CODEC = RecordCodecBuilder.create(
            instance -> instance.group(
                Codec.intRange(-2048, 2048).optionalFieldOf("max_y", -55)
                    .forGetter(Config::maxY)
            ).apply(instance, Config::new));
    }

    public AbyssalLavaFeature(final Codec<Config> codec) {
        super(codec);
    }

    @Override
    public boolean place(final FeaturePlaceContext<Config> context) {
        WorldGenLevel level = context.level();
        BlockPos origin = context.origin();
        ChunkPos chunk = new ChunkPos(origin.getX() >> 4, origin.getZ() >> 4);
        BlockState source = FluidContent.ABYSSAL_LAVA_BLOCK.get().defaultBlockState();

        int minY = level.getMinY();
        int maxY = Math.min(context.config().maxY(), level.getMaxY());
        if (maxY < minY) {
            return false;
        }

        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        int swapped = 0;
        for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) {
            for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
                for (int y = minY; y <= maxY; y++) {
                    cursor.set(x, y, z);
                    BlockState existing = level.getBlockState(cursor);
                    if (!existing.is(Blocks.LAVA)) {
                        continue;
                    }
                    // Worldgen only ever places source blocks, but carry the
                    // level across rather than assume it: the property is the
                    // same one on both blocks, and a flowing block turned into
                    // a source would quietly grow the pool.
                    level.setBlock(cursor,
                        source.setValue(LiquidBlock.LEVEL,
                            existing.getValue(LiquidBlock.LEVEL)),
                        2);
                    swapped++;
                }
            }
        }
        return swapped > 0;
    }
}
