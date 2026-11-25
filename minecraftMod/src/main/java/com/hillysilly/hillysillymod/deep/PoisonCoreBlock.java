package com.hillysilly.hillysillymod.deep;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;

/**
 * The lit heart of a brimstone pool.
 *
 * <p>The pool around it is brimstone crust walled in bleached reefrock - see
 * {@code BrimstonePatchFeature} - and this is the one block in it that does
 * anything. Every twenty to thirty seconds it lets go of a plume - see
 * {@link PoisonCoreBlockEntity} - and the rest of the time it is a light source
 * that tells you which pool is still live.
 *
 * <p>It used to sit alone in a mound of basalt ringed with sulfur, the poison
 * vent; those were retired on 2026-09-27 and the pools are the only place
 * worldgen puts one now.
 *
 * <p>Plain {@link Block} with {@link EntityBlock} bolted on, for the same two
 * reasons {@code DormantBlock} is: {@code BaseEntityBlock} wants a
 * {@code codec()} nothing here needs, and it defaults the render shape to
 * invisible, which is wrong for a block whose job includes being seen.
 */
public class PoisonCoreBlock extends Block implements EntityBlock {
    public PoisonCoreBlock(Properties properties) {
        super(properties);
    }

    /**
     * Always a water source, never waterlogged - the same bargain the reef
     * animals make. A vent only ever exists on the deep seafloor, so "is it
     * wet" is not a state worth storing, and storing it would make a dry
     * poison core representable.
     */
    @Override
    protected FluidState getFluidState(BlockState state) {
        return Fluids.WATER.getSource(false);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new PoisonCoreBlockEntity(pos, state);
    }

    /**
     * Server side only. The plume picks its victims by a box query and hands
     * out an effect; a client doing either would be guessing, and the
     * particles it should draw arrive over the network anyway.
     */
    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) {
            return null;
        }
        return (l, pos, s, be) -> {
            if (be instanceof PoisonCoreBlockEntity core) {
                core.serverTick(l, pos);
            }
        };
    }
}
