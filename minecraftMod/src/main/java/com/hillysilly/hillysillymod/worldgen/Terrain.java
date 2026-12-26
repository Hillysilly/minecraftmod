package com.hillysilly.hillysillymod.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Reading the ground, and adding to it without damaging it.
 *
 * <p>Shared by every feature in this package that builds out of whatever rock
 * it happens to be standing on - the shelves on the cliffs, the slabs on the
 * flats, the spikes, the undercuts and the crust pools. One copy so that "what
 * is this made of", "what do I build with where it will not do" and "may I write
 * here" cannot drift apart between them.
 */
final class Terrain {

    /**
     * How far below a column's top the body rock starts.
     *
     * <p>The surface rules lay one block of skin and three of subsoil, so four
     * down is the first block guaranteed to be rock proper rather than bone,
     * mud or sand.
     */
    static final int SKIN_DEPTH = 4;

    /** What {@link #builtStone} mixes, and how much of it is the mossy one. */
    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState MOSSY_STONE =
        Blocks.MOSSY_COBBLESTONE.defaultBlockState();
    private static final float MOSSY = 0.3F;

    private Terrain() {}

    /**
     * Whether a block is worth building out of.
     *
     * <p>Ores are screened out even though these features run at
     * {@code LOCAL_MODIFICATIONS}, which is before this chunk's own ore step.
     * The chunk being generated is the only one at that stage: its neighbours
     * are already finished, ores and all, and anything anchored near a chunk
     * line reads from them. Measured at about one in two hundred before the
     * screen went in - rare enough to miss in play, often enough to be worth a
     * line, because a slab capped in coal is not subtle.
     *
     * <p>Screened by tag <em>and</em> by name because the two halves of the
     * ore list are tagged differently: vanilla's are in {@code forge:ores} and
     * this mod's come out of the generator without it. The name is what both
     * agree on, the same way {@code CrushTable.materialOf} reads a material
     * off an armour id.
     */
    static boolean copyable(final BlockState state) {
        if (!state.isSolidRender() || state.hasBlockEntity()) {
            return false;
        }
        if (state.is(net.minecraftforge.common.Tags.Blocks.ORES)) {
            return false;
        }
        Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return id == null || !id.getPath().endsWith("_ore");
    }

    /**
     * The rock under a column's skin, or null if there is none to copy.
     *
     * <p>Searched over a few blocks rather than taken from a fixed depth,
     * because a carver may have opened the column out right where the body
     * should be.
     */
    static BlockState bodyAt(final WorldGenLevel level, final int x,
                             final int top, final int z) {
        int bottom = level.getMinY();
        for (int depth = SKIN_DEPTH; depth <= SKIN_DEPTH + 3; depth++) {
            int y = top - depth;
            if (y <= bottom) {
                return null;
            }
            BlockState state = level.getBlockState(new BlockPos(x, y, z));
            if (copyable(state)) {
                return state;
            }
        }
        return null;
    }

    /** A column's top block if it is worth copying, else the given fallback. */
    static BlockState skinAt(final WorldGenLevel level, final int x,
                             final int top, final int z,
                             final BlockState fallback) {
        BlockState state = level.getBlockState(new BlockPos(x, top, z));
        return copyable(state) ? state : fallback;
    }

    /**
     * What a feature standing on this ground should build out of, where the
     * ground itself will not do.
     *
     * <p>{@link #bodyAt} says what the ground is made of; these two say what to
     * build with, and they differ over soil. Copying the ground is right on a
     * stone seabed and wrong on the spawn island, where four blocks down is
     * still dirt: a spire or an outcrop of dirt standing in the sea is not a
     * landform. The tag is the one that decides a shovel digs it, so it covers
     * this mod's own soft seabeds - sea dirt, tanglepeat, grave silt - as well
     * as vanilla's soil.
     *
     * <p>Stone <em>and</em> mossy cobblestone because one block is not enough: a
     * clean stone outcrop on a green island reads as something that was built
     * there, and the moss is what ties it to the ground it stands in. Vanilla
     * blocks rather than any of this mod's own, because soil is where the
     * dimension is meant to look like ordinary land.
     */
    static boolean isSoil(final BlockState state) {
        return state.is(BlockTags.MINEABLE_WITH_SHOVEL);
    }

    /** One block of the stone-and-moss mix. See {@link #isSoil}. */
    static BlockState builtStone(final RandomSource random) {
        return random.nextFloat() < MOSSY ? MOSSY_STONE : STONE;
    }

    /**
     * Put one block down, if the space is genuinely empty.
     *
     * <p><strong>Additive only, and that is the whole safety story for these
     * features.</strong> Nothing here can move a seafloor off its level or cut
     * into anything, because it only ever turns water and air into rock:
     *
     * <ul>
     * <li>Replacing rock would eat the ore veins and carved passages already
     *     there, and could take a bite out of a floor the depth-zone rule
     *     fixes in place.
     * <li>Replacing water with <em>air</em> is what froze the dimension the
     *     first time round - below the waterline an air pocket sets the
     *     surrounding water flowing at generation time and the generating
     *     thread stops. See {@code
     *     agentinstructions/deep-sea/investigations/flooding-freeze.md}.
     * </ul>
     *
     * <p>Flag 2 rather than 3 on purpose: no neighbour update, so laying rock
     * in the sea does not set the sea re-flowing around it.
     */
    static boolean lay(final WorldGenLevel level, final BlockPos pos,
                       final BlockState state) {
        BlockState existing = level.getBlockState(pos);
        if (!existing.isAir() && !existing.is(Blocks.WATER)) {
            return false;
        }
        level.setBlock(pos, state, 2);
        return true;
    }
}
