package com.hillysilly.hillysillymod.reef;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Watches for a swimmer, then hands the block over to an entity.
 *
 * <p>Checked once a second rather than every tick. Twenty times a second is
 * twenty player lookups per starfish, and a reef has a lot of starfish; once a
 * second is quicker than anyone can swim {@link #WAKE_RADIUS} blocks, so
 * nothing is missed that would have been seen.
 *
 * <p>The scan is deliberately offset by the block's own position, so a field
 * of them does not all check on the same tick and wake in a visible wave.
 */
public class DormantBlockEntity extends BlockEntity {
    /** How close a player has to get, in blocks. */
    private static final double WAKE_RADIUS = 5.0D;

    /** Ticks between checks. */
    private static final int INTERVAL = 20;

    public DormantBlockEntity(BlockPos pos, BlockState state) {
        super(ReefContent.DORMANT_BLOCK_ENTITY.get(), pos, state);
    }

    void serverTick(Level level, BlockPos pos, BlockState state) {
        if ((level.getGameTime() + Math.floorMod(pos.hashCode(), INTERVAL)) % INTERVAL != 0) {
            return;
        }
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        if (!(state.getBlock() instanceof DormantBlock dormant)) {
            return;
        }
        if (server.getNearestPlayer(pos.getX() + 0.5D, pos.getY() + 0.5D, pos.getZ() + 0.5D,
                                    WAKE_RADIUS, false) == null) {
            return;
        }
        wake(server, pos, dormant.kind());
    }

    /**
     * Replace the block with its animal.
     *
     * <p>The block goes first. Spawning into a space still occupied by a
     * collision-less block would be harmless, but removing it afterwards would
     * race with the entity's own settle-back check, and the animal would
     * occasionally eat itself.
     */
    private static void wake(ServerLevel level, BlockPos pos, ReefKind kind) {
        EntityType<? extends ReefCreature> type = ReefContent.entityFor(kind).get();
        level.setBlock(pos, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
        ReefCreature creature = type.create(level, EntitySpawnReason.TRIGGERED);
        if (creature == null) {
            return;
        }
        creature.snapTo(pos.getX() + 0.5D, pos.getY(), pos.getZ() + 0.5D,
                        level.getRandom().nextFloat() * 360.0F, 0.0F);
        creature.startStartled();
        level.addFreshEntity(creature);
    }
}
