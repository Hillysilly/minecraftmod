package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Out of lava by the shortest way, and out of flames with a bucket of water if
 * it has one. A reflex: Claude would be seconds too late.
 */
public final class EscapeTask extends Task {
    private static final int LIMIT = 200;
    private static final int FAR = 8;

    private @Nullable BlockPos shore;
    private int ticks;
    private int doused;

    public EscapeTask(AiPlayer bot) {
        super(bot);
    }

    /** Whether there is anything to do about how it is burning. */
    public static boolean needed(AiPlayer bot) {
        return bot.isInLava() || bot.isOnFire() && !bot.isInWater() && canDouse(bot);
    }

    private static boolean canDouse(AiPlayer bot) {
        return bot.level().dimension() != Level.NETHER && Kit.find(bot, stack -> stack.is(Items.WATER_BUCKET)) >= 0;
    }

    @Override
    public Status tick() {
        ActionPack actions = this.bot.actions;
        if (++this.ticks > LIMIT) {
            return this.failed("it could not get out");
        }
        if (this.bot.isInLava()) {
            this.climbOut(actions);
            return Status.RUNNING;
        }
        actions.setForward(0.0F);
        actions.stop(ActionPack.Type.JUMP);
        if (this.doused > 0) {
            if (++this.doused < 8) {
                return Status.RUNNING;
            }
            // Take the water along again.
            actions.look(this.bot.getYRot(), 90.0F);
            if (Kit.hold(this.bot, Kit.find(this.bot, stack -> stack.is(Items.BUCKET)))) {
                actions.useHeld();
            }
            return this.done("put itself out");
        }
        if (!this.bot.isOnFire() || !canDouse(this.bot)) {
            return this.done("out of it");
        }
        if (this.bot.onGround()) {
            Kit.hold(this.bot, Kit.find(this.bot, stack -> stack.is(Items.WATER_BUCKET)));
            actions.look(this.bot.getYRot(), 90.0F);
            if (actions.useHeld()) {
                this.doused = 1;
            }
        }
        return Status.RUNNING;
    }

    private void climbOut(ActionPack actions) {
        if (this.shore == null || this.ticks % 20 == 0) {
            this.shore = this.nearestShore();
        }
        if (!actions.isRunning(ActionPack.Type.JUMP)) {
            actions.start(ActionPack.Type.JUMP, ActionPack.Action.continuous());
        }
        if (this.shore != null) {
            actions.lookAt(Vec3.atBottomCenterOf(this.shore).add(0.0, 1.0, 0.0));
            actions.setForward(1.0F);
        }
    }

    private @Nullable BlockPos nearestShore() {
        ServerLevel level = this.bot.level();
        BlockPos feet = PathFollower.feet(this.bot);
        BlockPos best = null;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-FAR, -1, -FAR), feet.offset(FAR, 3, FAR))) {
            if (level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                && !level.getFluidState(pos).is(FluidTags.LAVA)
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                && (best == null || pos.distSqr(feet) < best.distSqr(feet))) {
                best = pos.immutable();
            }
        }
        return best;
    }

    @Override
    public String describe() {
        return "getting out of the fire";
    }
}
