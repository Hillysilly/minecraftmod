package com.hillysilly.hillysillymod.aiplayer.path;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.path.Step.Move;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BubbleColumnBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Swims the wet part of a path as a player does: flat out and head first, straight to the furthest step in the clear, and up for air before
 * it needs it. With the keys a player has, and at a player's speed: about four blocks a second, twice that of treading water.
 */
final class Swimmer {
    /** Blocks ahead it aims for. */
    private static final double AHEAD = 6.0;
    /** Of 300 ticks of air: with less at the surface it puts its head out until it has it all back. */
    private static final int LOW = 100;
    private static final int FULL = 290;
    /** Kept back for whatever goes wrong down there: what it goes under with, and what it turns round for before it has gone. */
    private static final int SPARE = 60;
    private static final int BARE = 25;
    /** Ticks for one step under water, reckoned with care. */
    private static final int PACE = 6;
    /** Degrees it turns in a tick. */
    private static final float TURN = 40.0F;
    /** Its feet this high in the block: lying in the water it takes up 0.6. */
    private static final double LIES = 0.3;
    /** Longer than this over one step, and it is not getting on as planned. */
    private static final int LATE = 40;

    private final AiPlayer bot;
    private boolean breathing;

    Swimmer(AiPlayer bot) {
        this.bot = bot;
    }

    static boolean gills(AiPlayer bot) {
        return bot.hasEffect(MobEffects.WATER_BREATHING) || bot.hasEffect(MobEffects.CONDUIT_POWER);
    }

    /** Whether a head in here gets no air. In a column of bubbles going up it does. */
    static boolean smothers(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getFluidState().is(FluidTags.WATER) && !(state.is(Blocks.BUBBLE_COLUMN) && !state.getValue(BubbleColumnBlock.DRAG_DOWN));
    }

    private boolean under(BlockPos feet) {
        return smothers(this.bot.level(), feet.above());
    }

    private boolean water(BlockPos pos) {
        return this.bot.level().getFluidState(pos).is(FluidTags.WATER);
    }

    /** Whether it can lie down in the water here, rather than wade. */
    private boolean deep(BlockPos feet) {
        return this.water(feet) && (this.water(feet.above()) || this.water(feet.below()));
    }

    /**
     * Ticks until the path from this step on has its head out of the water again: 0 if that is now, -1 if there is no telling, for
     * digging down there. Where the path ends under water, the way back to the last air counts.
     */
    int airless(List<Step> steps, int index) {
        // The first of them can be some way off.
        int ticks = (int) (PACE * Math.max(0.0, point(steps.get(index).to()).distanceTo(this.bot.position()) - 1.0));
        for (int i = index; i < steps.size(); i++) {
            Step step = steps.get(i);
            if (!this.under(step.to())) {
                return i == index ? 0 : ticks;
            }
            if (step.move() != Move.SWIM && step.move() != Move.FALL) {
                return -1;
            }
            for (BlockPos pos : step.clearance()) {
                if (!this.bot.level().getBlockState(pos).getCollisionShape(this.bot.level(), pos).isEmpty()) {
                    return -1;
                }
            }
            ticks += PACE;
        }
        for (int i = steps.size() - 1; i >= 0 && this.under(steps.get(i).to()); i--) {
            ticks += PACE;
        }
        return ticks;
    }

    /** Tells the reflex for breathing that this has been thought of. */
    void reckon(List<Step> steps, int index, int moveTicks) {
        int ticks = moveTicks > LATE ? -1 : this.airless(steps, index);
        if (ticks >= 0) {
            this.bot.airIn(ticks);
        }
    }

    /** True while it has to stay at the surface for the air it will need, or go along there with its head out. */
    boolean breathes(List<Step> steps, int index) {
        if (gills(this.bot) || this.bot.isUnderWater() && this.under(PathFollower.feet(this.bot))) {
            return this.breathing = false;
        }
        int air = this.bot.getAirSupply();
        int need = Math.max(0, this.airless(steps, index));
        // The first dip takes some of it: that is no reason to begin again.
        this.breathing = air < (need == 0 ? this.breathing ? FULL : LOW : Math.min(FULL, need + (this.breathing ? SPARE : BARE)));
        return this.breathing;
    }

    /** The furthest step from this one that it can swim straight at. */
    int furthest(List<Step> steps, int index) {
        int best = index;
        boolean under = this.under(steps.get(index).to());
        for (int i = index + 1; i < steps.size(); i++) {
            Step step = steps.get(i);
            if (point(step.to()).distanceTo(this.bot.position()) > AHEAD || step.move() != Move.SWIM || this.under(step.to()) != under || !this.deep(step.to())) {
                break; // going under, and coming up, are steps of their own
            }
            if (this.clear(point(step.to()))) {
                best = i;
            }
        }
        return best;
    }

    private static Vec3 point(BlockPos to) {
        return new Vec3(to.getX() + 0.5, to.getY() + LIES, to.getZ() + 0.5);
    }

    /** Whether there is water for all of its body the whole way. */
    private boolean clear(Vec3 to) {
        Vec3 from = this.bot.position();
        Vec3 way = to.subtract(from);
        int samples = Math.max(1, (int) Math.ceil(way.length() / 0.3));
        for (int i = 0; i <= samples; i++) {
            Vec3 at = from.add(way.scale((double) i / samples));
            for (int corner = 0; corner < 8; corner++) {
                BlockPos pos = BlockPos.containing(at.x + (corner % 2 == 0 ? 0.33 : -0.33), at.y + (corner < 4 ? 0.0 : 0.62),
                    at.z + (corner % 4 < 2 ? 0.33 : -0.33));
                BlockState state = this.bot.level().getBlockState(pos);
                if (!state.getCollisionShape(this.bot.level(), pos).isEmpty() || state.getFluidState().is(FluidTags.LAVA)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Whether it had better lie down and swim for this one, rather than tread water. */
    boolean suits(BlockPos to) {
        return this.deep(to) && (this.bot.isSwimming() || this.deep(PathFollower.feet(this.bot)))
            && (this.bot.getFoodData().getFoodLevel() > 6 || this.bot.getAbilities().mayfly);
    }

    /** One tick towards this block. */
    void swim(BlockPos to) {
        ActionPack pack = this.bot.actions;
        Vec3 way = point(to).subtract(this.bot.position());
        double along = way.horizontalDistance();
        boolean steep = Math.abs(way.y) > along && Math.abs(way.y) > 0.25;
        pack.setStrafing(0.0F);
        if (along < 0.5 && steep) {
            // Straight up or down: upright, with the keys for that.
            pack.setForward(0.0F);
            pack.setSprinting(false);
            this.lift(way.y);
            return;
        }
        float yaw = (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90.0F;
        // It goes ahead at the same speed wherever it looks, and up or down by as much as it looks that way.
        float pitch = (float) -Math.toDegrees(Math.asin(Mth.clamp(way.y / Math.max(along, 0.3), -1.0, 1.0)));
        pack.look(Mth.approachDegrees(this.bot.getYRot(), yaw, TURN), Mth.approachDegrees(this.bot.getXRot(), pitch, TURN));
        pack.setForward(1.0F);
        pack.setSprinting(true);
        if (this.bot.isSwimming()) {
            this.lift(steep ? way.y : 0.0);
        } else {
            this.lift(this.bot.isUnderWater() ? way.y : -1.0); // it takes a head under water to begin
        }
    }

    private void lift(double up) {
        ActionPack pack = this.bot.actions;
        pack.setSneaking(up < -0.1);
        if (up <= 0.1) {
            pack.stop(ActionPack.Type.JUMP);
        } else if (!pack.isRunning(ActionPack.Type.JUMP)) {
            pack.start(ActionPack.Type.JUMP, ActionPack.Action.continuous());
        }
    }

    /** Back upright, which takes letting go of the key for a tick. True while that is so. */
    boolean standsUp() {
        if (!this.bot.isSwimming()) {
            return false;
        }
        this.bot.actions.setForward(0.0F);
        this.bot.actions.setSprinting(false);
        this.lift(1.0);
        return true;
    }
}
