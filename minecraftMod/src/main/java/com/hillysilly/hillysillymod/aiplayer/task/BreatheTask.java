package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;

/** Up for air, by the quickest way there is, digging included. A reflex. */
public final class BreatheTask extends Task {
    /** Of 300: with this much left, it is time to go. */
    private static final int LOW = 140;
    private static final int LOW_ROOFED = 260;
    private static final int LIMIT = 1200;
    /** Ticks of air to spare on a path under water, below which it looks for the nearest instead. */
    private static final int CLOSE_CALL = 30;

    private final PathFollower path;
    private boolean arrived;
    private int ticks;

    public BreatheTask(AiPlayer bot) {
        super(bot);
        ServerLevel level = bot.level();
        this.path = new PathFollower(bot, new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                BlockPos head = new BlockPos(x, y + 1, z);
                return level.getFluidState(head).isEmpty() && (open(level, head) || pocket(level, head));
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return 0.0; // no telling where there is air, so look every way alike
            }
        }, PathOptions.ANYTHING).bold().gasping();
    }

    private static boolean open(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    /** Rock that leaves a pocket of air once mined: water runs in from the sides and above, never from below. */
    private static boolean pocket(ServerLevel level, BlockPos pos) {
        if (level.getBlockState(pos).getDestroySpeed(level, pos) < 0.0F || Terrain.touchesLava(level, pos)) {
            return false;
        }
        for (Direction side : Direction.values()) {
            if (side != Direction.DOWN && !level.getFluidState(pos.relative(side)).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /** With nothing to do down there it comes up at once; otherwise when it has to. */
    public static boolean needed(AiPlayer bot, boolean idle) {
        if (!idle && bot.airPlan() >= 0) {
            // On its way to air already, and reckoning with it.
            return bot.isEyeInFluid(FluidTags.WATER) && bot.getAirSupply() < bot.airPlan() + CLOSE_CALL;
        }
        return bot.isEyeInFluid(FluidTags.WATER)
            && bot.getAirSupply() < (idle ? bot.getMaxAirSupply() - 20 : roofed(bot) ? LOW_ROOFED : LOW);
    }

    /** Whether swimming straight up ends at a ceiling, so that getting out means digging. */
    private static boolean roofed(AiPlayer bot) {
        ServerLevel level = bot.level();
        BlockPos.MutableBlockPos pos = BlockPos.containing(bot.getEyePosition()).mutable();
        for (int up = 0; up < 24; up++, pos.move(Direction.UP)) {
            if (!open(level, pos)) {
                return true;
            }
            if (level.getFluidState(pos).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    @Override
    public Status tick() {
        if (++this.ticks > LIMIT) {
            return this.failed("it found no air");
        }
        if (!this.arrived) {
            switch (this.path.tick()) {
                case FAILED -> {
                    return this.failed("there is no way to any air: " + this.path.problem());
                }
                case ARRIVED -> this.arrived = true;
                case MOVING -> {
                    return Status.RUNNING;
                }
            }
        }
        BlockPos head = PathFollower.feet(this.bot).above();
        if (!open(this.bot.level(), head)) {
            this.bot.dig(head);
        }
        if (this.bot.isInWater() && (open(this.bot.level(), head) || !this.bot.onGround())
            && !this.bot.actions.isRunning(ActionPack.Type.JUMP)) {

            this.bot.actions.start(ActionPack.Type.JUMP, ActionPack.Action.continuous());
        }
        return this.bot.getAirSupply() >= this.bot.getMaxAirSupply() - 10 ? this.done("got its breath back")
            : Status.RUNNING;
    }

    @Override
    public void stop() {
        this.path.halt();
        super.stop();
    }

    @Override
    public String describe() {
        return "coming up for air";
    }
}
