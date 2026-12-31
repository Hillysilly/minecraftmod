package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

/**
 * Out of lava by the shortest way, with a potion of fire resistance if that takes too long, and out of flames with a
 * bucket of water if it has one. A reflex: Claude would be seconds too late.
 */
public final class EscapeTask extends Task {
    private static final int LIMIT = 200;
    private static final int FAR = 8;
    /** The same with nothing to fear from the lava: it can swim to the far side of a lake. */
    private static final int LIMIT_PROOF = 1600;
    private static final int FAR_PROOF = 40;
    /** Steps up from the lava that it can climb by itself. */
    private static final int CLIMB = 1;
    /** Ticks without getting nearer to a shore before it tries another. */
    private static final int STUCK = 60;
    /** How near something has to be for a potion to break on and still reach it, and how long one thrown straight up is under way. */
    private static final double NEAR = 3.0;
    private static final int UP_AND_DOWN = 34;
    /** Ticks in lava, and health, at which a potion against it is worth more here than later. */
    private static final int LONG = 20;
    private static final float DIRE = 12.0F;

    private @Nullable BlockPos shore;
    private int ticks;
    private int doused;
    private int sunk;
    private int nextThrow;
    private boolean drinking;
    /** Until when it stays put, so that the potion comes down on its own head. */
    private int stillUntil;
    private final Set<BlockPos> barred = new HashSet<>();
    private double nearest;
    private int nearestAt;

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
        if (++this.ticks > (this.bot.hasEffect(MobEffects.FIRE_RESISTANCE) ? LIMIT_PROOF : LIMIT)) {
            return this.failed("it could not get out");
        }
        if (this.bot.isInLava()) {
            this.sunk++;
            if (!this.fireproofs(actions)) {
                this.climbOut(actions);
            }
            return Status.RUNNING;
        }
        if (!this.bot.onGround() && this.overLava()) {
            this.climbOut(actions); // only bobbed up: it would drop straight back in
            return Status.RUNNING;
        }
        this.endDrink(actions);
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

    private boolean overLava() {
        BlockPos feet = PathFollower.feet(this.bot);
        for (int down = 0; down <= 3; down++) {
            BlockPos pos = feet.below(down);
            if (this.bot.level().getFluidState(pos).is(FluidTags.LAVA)) {
                return true;
            }
            if (!this.bot.level().getBlockState(pos).getCollisionShape(this.bot.level(), pos).isEmpty()) {
                return false;
            }
        }
        return false;
    }

    /** The potion against fire, if it carries one and is not out by itself in good time. True while its eyes are needed for that. */
    private boolean fireproofs(ActionPack actions) {
        if (this.bot.hasEffect(MobEffects.FIRE_RESISTANCE)) {
            this.endDrink(actions);
            return false;
        }
        if (this.sunk <= LONG && this.bot.healthLeft() > DIRE && !this.deep()) {
            return false;
        }
        int splash = Kit.find(this.bot, stack -> stack.is(Items.SPLASH_POTION) && Kit.isFireproof(stack));
        if (splash >= 0) {
            if (this.ticks < this.nextThrow) {
                return false;
            }
            Kit.hold(this.bot, splash);
            // It has to break on something near, and lava doesn't count. With nothing there it goes straight up, and breaks on its own head.
            Vec3 wall = this.somethingNear();
            if (wall != null) {
                this.nextThrow = this.ticks + 20;
                actions.lookAt(wall);
            } else {
                this.nextThrow = this.ticks + UP_AND_DOWN;
                this.stillUntil = this.nextThrow;
                actions.look(this.bot.getYRot(), -90.0F);
                actions.setForward(0.0F);
            }
            actions.useHeld();
            return true;
        }
        if (!this.drinking && Kit.hold(this.bot, Kit.find(this.bot, Kit::isFireproof))) {
            this.drinking = true;
            actions.start(ActionPack.Type.USE, ActionPack.Action.continuous());
        }
        return false;
    }

    /** Lava over its head: it takes seconds just to get up to the air. */
    private boolean deep() {
        BlockPos head = BlockPos.containing(this.bot.getEyePosition()).above();
        return this.bot.level().getFluidState(head).is(FluidTags.LAVA);
    }

    /** Where to look for a potion to break so near that it reaches it; null if there is only lava about. */
    private @Nullable Vec3 somethingNear() {
        Vec3 eyes = this.bot.getEyePosition();
        for (Vec3 way : new Vec3[] {new Vec3(0, -1, 0), new Vec3(1, 0, 0), new Vec3(-1, 0, 0), new Vec3(0, 0, 1), new Vec3(0, 0, -1)}) {
            BlockHitResult hit = this.bot.level().clip(new ClipContext(eyes, eyes.add(way.scale(NEAR)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, this.bot));
            if (hit.getType() == HitResult.Type.BLOCK) {
                return hit.getLocation();
            }
        }
        return null;
    }

    private void endDrink(ActionPack actions) {
        if (this.drinking) {
            this.drinking = false;
            actions.stop(ActionPack.Type.USE);
        }
    }

    private void climbOut(ActionPack actions) {
        if (this.shore == null || this.ticks % 20 == 0) {
            BlockPos shore = this.nearestShore();
            if (shore == null || !shore.equals(this.shore)) {
                this.nearest = Double.MAX_VALUE;
                this.nearestAt = this.ticks;
            }
            this.shore = shore;
        }
        if (!actions.isRunning(ActionPack.Type.JUMP)) {
            actions.start(ActionPack.Type.JUMP, ActionPack.Action.continuous());
        }
        if (this.ticks < this.stillUntil && !this.bot.hasEffect(MobEffects.FIRE_RESISTANCE)) {
            actions.setForward(0.0F);
            return;
        }
        if (this.shore != null) {
            double distance = Vec3.atBottomCenterOf(this.shore).distanceTo(this.bot.position());
            if (distance < this.nearest - 0.5) {
                this.nearest = distance;
                this.nearestAt = this.ticks;
            } else if (this.ticks - this.nearestAt > STUCK) {
                this.barred.add(this.shore); // behind a wall, or too high up
                this.shore = null;
                return;
            }
            actions.lookAt(Vec3.atBottomCenterOf(this.shore).add(0.0, 1.0, 0.0));
            actions.setForward(1.0F);
        }
    }

    private @Nullable BlockPos nearestShore() {
        ServerLevel level = this.bot.level();
        BlockPos feet = PathFollower.feet(this.bot);
        BlockPos best = null;
        int far = this.bot.hasEffect(MobEffects.FIRE_RESISTANCE) ? FAR_PROOF : FAR;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-far, -1, -far), feet.offset(far, 3, far))) {
            if (best != null && this.bother(pos, feet) >= this.bother(best, feet) || !level.isLoaded(pos) || this.barred.contains(pos)) {
                continue;
            }
            if (level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                && !level.getFluidState(pos).is(FluidTags.LAVA)
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
                best = pos.immutable();
            }
        }
        return best;
    }

    /** How far it is, with what it can't step up onto last. */
    private double bother(BlockPos pos, BlockPos feet) {
        return pos.distSqr(feet) + (pos.getY() > feet.getY() + CLIMB ? FAR_PROOF * FAR_PROOF * 4.0 : 0.0);
    }

    @Override
    public String describe() {
        return "getting out of the fire";
    }
}
