package com.hillysilly.hillysillymod.deep;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;

/**
 * The bubble column over scorching magma, and why it drags a player down three
 * times as hard as the one over ordinary magma.
 *
 * <p>The column itself is vanilla's. Scorching magma is in
 * {@code #minecraft:enables_bubble_column_drag_down}, which is the tag water
 * checks when it decides whether to become a downward column, so it forms,
 * breaks and reforms exactly as it does over magma - and its block properties
 * copy magma's {@code postProcess}, which is what makes a column appear over a
 * vent that worldgen placed rather than one a player did. Mobs and items feel
 * the vanilla pull; this adds the rest, for players only.
 *
 * <h2>Why a multiplier and not an extra push</h2>
 *
 * <p>Vanilla's column does two things to a falling entity every tick: adds
 * {@code 0.03} of downward speed, and clamps that speed to {@code 0.3}. The clamp
 * runs every tick, so adding speed on top of it only survives until the next
 * tick resets it - an extra push of twice vanilla's lands at barely a fifth
 * faster. So this runs after vanilla has had its turn and scales what vanilla
 * left: {@link #STRENGTH} times its acceleration, up to {@link #STRENGTH} times
 * its top speed. Measured on paper that reaches full speed in four ticks where
 * vanilla takes ten, and falls three times as far a second once it is there.
 *
 * <h2>Both sides</h2>
 *
 * <p>A player's movement is worked out on their own client, so the client is
 * the side this has to act on to be felt at all; the server runs it too so the
 * two agree about where the player is.
 */
public final class ScorchingColumn {
    /** How many times vanilla's pull this is - acceleration and top speed both. */
    private static final double STRENGTH = 3.0;

    /** Vanilla's top downward speed inside a drag-down column. */
    private static final double VANILLA_LIMIT = 0.3;

    /** Vanilla's downward acceleration inside one, for someone still rising. */
    private static final double VANILLA_PULL = 0.03;

    private ScorchingColumn() {}

    public static void register() {
        TickEvent.PlayerTickEvent.Post.BUS.addListener(ScorchingColumn::onPlayerTick);
    }

    private static void onPlayerTick(final TickEvent.PlayerTickEvent.Post event) {
        Player player = event.player();
        if (player.isSpectator() || player.getAbilities().flying) {
            return;
        }
        Level level = player.level();
        BlockPos feet = player.blockPosition();
        BlockState here = level.getBlockState(feet);
        if (!here.is(Blocks.BUBBLE_COLUMN) || !here.getValue(BubbleColumnBlock.DRAG_DOWN)
                || !overScorchingMagma(level, feet)) {
            return;
        }

        Vec3 motion = player.getDeltaMovement();
        double y = motion.y < 0.0
            // falling: scale what vanilla's pull left, up to three times its cap
            ? Math.max(-VANILLA_LIMIT * STRENGTH, motion.y * STRENGTH)
            // still rising: vanilla has pulled once this tick, pull the rest
            : motion.y - VANILLA_PULL * (STRENGTH - 1.0);
        player.setDeltaMovement(motion.x, y, motion.z);
    }

    /**
     * Whether the column this block is part of stands on scorching magma: walk
     * down through the column to the block it rises from. Only ever done for a
     * player already inside a downward column, and bounded by the world's
     * height.
     */
    private static boolean overScorchingMagma(final Level level, final BlockPos start) {
        BlockPos.MutableBlockPos cursor = start.mutable();
        int bottom = level.getMinY();
        while (cursor.getY() > bottom) {
            cursor.move(0, -1, 0);
            BlockState state = level.getBlockState(cursor);
            if (!state.is(Blocks.BUBBLE_COLUMN)) {
                return state.is(DeepContent.SCORCHING_MAGMA.get());
            }
        }
        return false;
    }
}
