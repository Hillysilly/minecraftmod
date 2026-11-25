package com.hillysilly.hillysillymod.reef;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * An animal pretending to be scenery.
 *
 * <p>A starfish or a clam on the reef floor is a block until someone swims
 * close, and an entity afterwards. The block half is this: it sits on the
 * floor, it is always underwater, and it carries a {@link DormantBlockEntity}
 * whose only job is to watch for a player and then get out of the way.
 *
 * <p>Plain {@link Block} with {@link EntityBlock} bolted on rather than
 * {@code BaseEntityBlock}, for two reasons. That base class demands a
 * {@code codec()} this has no use for, and it also defaults the render shape
 * to invisible - which is precisely wrong here, because the whole point is
 * that the block is the thing you see.
 */
public class DormantBlock extends Block implements EntityBlock {
    /** Flat to the floor. Neither animal stands tall while it is hiding. */
    private static final VoxelShape SHAPE = Block.box(2.0D, 0.0D, 2.0D, 14.0D, 4.0D, 14.0D);

    private final ReefKind kind;

    public DormantBlock(ReefKind kind, Properties properties) {
        super(properties);
        this.kind = kind;
    }

    /** Which animal is asleep in here. */
    public ReefKind kind() {
        return this.kind;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos,
                                  CollisionContext context) {
        return SHAPE;
    }

    /**
     * Always a water source, never waterlogged.
     * <p>
     * Waterlogging is a property a block carries and can lose. These only ever
     * exist on the seafloor, so the water is not a state worth storing - and
     * storing it would mean a dry starfish is representable, which it is not.
     */
    @Override
    protected FluidState getFluidState(BlockState state) {
        return Fluids.WATER.getSource(false);
    }

    /** It needs a floor to sit on and water to sit in. */
    @Override
    protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos below = pos.below();
        return level.getBlockState(below).isFaceSturdy(level, below, net.minecraft.core.Direction.UP)
            && level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER);
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DormantBlockEntity(pos, state);
    }

    /**
     * Server side only. The wake-up check reads nearby players and spawns an
     * entity; a client doing either would be guessing, and the entity arrives
     * over the network anyway.
     */
    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        if (level.isClientSide()) {
            return null;
        }
        return (l, pos, s, be) -> {
            if (be instanceof DormantBlockEntity dormant) {
                dormant.serverTick(l, pos, s);
            }
        };
    }
}
