package com.hillysilly.hillysillymod.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.util.valueproviders.IntProviders;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.FeatureConfiguration;
import net.minecraft.world.level.levelgen.feature.stateproviders.BlockStateProvider;

import java.util.HashSet;
import java.util.Set;

/**
 * A hydrothermal vent as a crack in the seabed: a slot one block wide cut
 * straight down, with scorching magma at the bottom and its walls lined in
 * volcanic rock.
 *
 * <p>The shape is a flat plate - {@link Config#length} long, {@link Config#depth}
 * deep, one thick - stood on edge and sunk into the ground, lying along x or z
 * at random. Its top follows each column's own seabed rather than one flat
 * line, so on sloping ground the crack still opens at the floor all the way
 * along and is the same depth everywhere.
 *
 * <h2>The one feature here that removes rock, and why that is safe</h2>
 *
 * <p>Everything else in this package only ever adds: water and air become rock,
 * never the other way. The rule exists because of what froze the dimension
 * once - features that left <em>air</em> under the sea, which the ocean then
 * flooded one neighbour update at a time, generating chunks on the server
 * thread as it went ({@code
 * agentinstructions/deep-sea/investigations/flooding-freeze.md}). The danger was never the removal; it was
 * the air. A slot cut into the seabed and filled with water source blocks is
 * as settled as the sea above it: a source block never flows, so nothing
 * updates, nothing spreads and nothing asks for a neighbouring chunk. So this
 * carves, into water and only into water, and only where the whole crack is
 * below sea level - on anything that stands clear of the sea it does nothing.
 *
 * <h2>What goes where</h2>
 *
 * <p>The slot is water. The strip under it is {@link Config#floor} - scorching
 * magma, whose bubble column then fills the slot and drags anything that
 * swims over it down onto the heat. Every solid block touching the slot or the
 * magma, plus a ring round the opening at floor level, becomes one of the
 * {@link Config#lining} blocks, picked block by block. Water beside the slot -
 * where the seabed falls away and the crack opens sideways - is left alone.
 * Bedrock and anything holding a block entity are never touched.
 */
public class FissureFeature extends Feature<FissureFeature.Config> {

    public record Config(IntProvider length, IntProvider depth, BlockState floor,
                         BlockStateProvider lining) implements FeatureConfiguration {

        /** Comfortably inside the sixteen blocks a feature may write. */
        public static final int MAX_LENGTH = 24;

        public static final Codec<Config> CODEC = RecordCodecBuilder.create(
            instance -> instance.group(
                IntProviders.codec(1, MAX_LENGTH).optionalFieldOf("length", UniformInt.of(8, 8))
                    .forGetter(Config::length),
                IntProviders.codec(1, 32).optionalFieldOf("depth", UniformInt.of(6, 6))
                    .forGetter(Config::depth),
                BlockState.CODEC.fieldOf("floor").forGetter(Config::floor),
                BlockStateProvider.CODEC.fieldOf("lining").forGetter(Config::lining)
            ).apply(instance, Config::new));
    }

    private static final BlockState WATER = Blocks.WATER.defaultBlockState();

    /**
     * The most the seabed may rise or fall along the crack's length. The slot
     * follows the ground, so a little roll is fine; more than this and it is
     * a staircase down a slope rather than a crack in a floor.
     */
    private static final int MAX_STEP = 3;

    public FissureFeature(final Codec<Config> codec) {
        super(codec);
    }

    @Override
    public boolean place(final FeaturePlaceContext<Config> context) {
        WorldGenLevel level = context.level();
        RandomSource random = context.random();
        Config config = context.config();
        BlockPos origin = context.origin();
        Window window = Window.of(level);

        int length = config.length().sample(random);
        int depth = config.depth().sample(random);
        Direction along = random.nextBoolean() ? Direction.EAST : Direction.SOUTH;
        if (window.roomAround(origin.getX(), origin.getZ()) < length / 2 + 2) {
            return false;
        }

        // Where each column's slot runs, top to bottom, before anything moves.
        int start = -(length / 2);
        int[] tops = new int[length];
        int sea = level.getSeaLevel();
        for (int i = 0; i < length; i++) {
            int x = origin.getX() + along.getStepX() * (start + i);
            int z = origin.getZ() + along.getStepZ() * (start + i);
            int top = window.floorAt(level, x, z);
            // Carving is only safe under the sea - see the note on the class.
            if (top == Window.NO_COLUMN || top >= sea - 1
                    || top - depth <= level.getMinY()) {
                return false;
            }
            tops[i] = top;
        }

        // Only in ground that can hold a crack: roughly level along its length,
        // and rock on both sides of the mouth. On the lip of a drop the slot
        // opens sideways into the sea and what is left is a lined groove down a
        // cliff face - which is not a crack in anything.
        int lowest = Integer.MAX_VALUE, highest = Integer.MIN_VALUE;
        for (int top : tops) {
            lowest = Math.min(lowest, top);
            highest = Math.max(highest, top);
        }
        if (highest - lowest > MAX_STEP) {
            return false;
        }
        Direction side = along.getClockWise();
        int open = 0;
        for (int i = 0; i < length; i++) {
            BlockPos mouth = new BlockPos(origin.getX() + along.getStepX() * (start + i),
                tops[i], origin.getZ() + along.getStepZ() * (start + i));
            if (!solidGround(level, mouth.relative(side))
                    || !solidGround(level, mouth.relative(side.getOpposite()))) {
                open++;
            }
        }
        if (open * 4 > length) {
            return false;
        }

        Set<BlockPos> slot = new HashSet<>();
        Set<BlockPos> floor = new HashSet<>();
        for (int i = 0; i < length; i++) {
            int x = origin.getX() + along.getStepX() * (start + i);
            int z = origin.getZ() + along.getStepZ() * (start + i);
            for (int d = 0; d < depth; d++) {
                slot.add(new BlockPos(x, tops[i] - d, z));
            }
            floor.add(new BlockPos(x, tops[i] - depth, z));
        }

        // The lining is worked out before anything is carved, so that it is
        // measured against the ground as it was: a wall block is one that was
        // solid next to where the slot is going.
        Set<BlockPos> lining = new HashSet<>();
        for (BlockPos p : slot) {
            for (Direction dir : Direction.values()) {
                lining.add(p.relative(dir));
            }
        }
        for (BlockPos p : floor) {
            for (Direction dir : Direction.values()) {
                lining.add(p.relative(dir));
            }
        }
        // A ring round the mouth, diagonals included, so the opening is framed
        // rather than notched at the corners.
        for (int i = 0; i < length; i++) {
            BlockPos mouth = new BlockPos(origin.getX() + along.getStepX() * (start + i),
                tops[i], origin.getZ() + along.getStepZ() * (start + i));
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    lining.add(mouth.offset(dx, 0, dz));
                }
            }
        }
        lining.removeAll(slot);
        lining.removeAll(floor);

        // Air anywhere in or around the crack means a cave runs under this
        // stretch of seabed, and cutting the slot would join the sea to it -
        // the flooding the note on the class is about. Skipped, not attempted.
        for (Set<BlockPos> part : java.util.List.of(slot, floor, lining)) {
            for (BlockPos p : part) {
                if (level.getBlockState(p).isAir()) {
                    return false;
                }
            }
        }

        int changed = 0;
        for (BlockPos p : lining) {
            if (solidGround(level, p)) {
                level.setBlock(p, config.lining().getState(level, random, p), 2);
                changed++;
            }
        }
        for (BlockPos p : floor) {
            if (solidGround(level, p)) {
                level.setBlock(p, config.floor(), 2);
                changed++;
            }
        }
        for (BlockPos p : slot) {
            if (solidGround(level, p)) {
                level.setBlock(p, WATER, 2);
                changed++;
            }
        }
        return changed > 0;
    }

    /**
     * Rock that may be recoloured or cut: solid, not a fluid, not bedrock, and
     * not holding a block entity that replacing it would orphan.
     */
    private static boolean solidGround(final WorldGenLevel level, final BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return !state.isAir()
            && state.getFluidState().isEmpty()
            && !state.hasBlockEntity()
            && state.getDestroySpeed(level, pos) >= 0.0F;
    }
}
