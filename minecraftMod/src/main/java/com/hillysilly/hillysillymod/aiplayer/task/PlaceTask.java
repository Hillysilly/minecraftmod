package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Puts one block somewhere, against whatever is beside it. */
public final class PlaceTask extends Task {
    private static final int TRIES = 20;

    private final String item;
    private final BlockPos pos;
    private final Goal goal;
    private PathFollower path;
    private boolean climbing;

    private boolean near;
    private int tries;

    public PlaceTask(AiPlayer bot, String item, BlockPos pos) {
        super(bot);
        this.item = item;
        this.pos = pos;
        Goal reach = Goal.reach(pos, 4.0);
        // Near enough to reach it, but not standing in it.
        this.goal = new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                return reach.reached(x, y, z)
                    && !(x == pos.getX() && z == pos.getZ() && (y == pos.getY() || y + 1 == pos.getY()));
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return reach.heuristic(x, y, z);
            }
        };
        this.path = new PathFollower(bot, this.goal, PathOptions.WALK_ONLY);
    }

    @Override
    public Status tick() {
        if (!this.near) {
            PathFollower.Status status = this.path.tick();
            if (status == PathFollower.Status.FAILED) {
                if (this.climbing) {
                    return this.failed(this.path.problem());
                }
                this.climbing = true;
                this.path = new PathFollower(this.bot, this.goal, PathOptions.CLIMB);
                return Status.RUNNING;
            }
            this.near = status == PathFollower.Status.ARRIVED;
            return Status.RUNNING;
        }
        if (!this.bot.level().getBlockState(this.pos).canBeReplaced()) {
            return this.failed("there is already a block there");
        }
        int slot = Kit.find(this.bot, Kit.named(this.item));
        if (slot < 0) {
            return this.failed("it has no " + this.item);
        }
        Kit.hold(this.bot, slot);
        if (++this.tries > TRIES || !this.bot.level().getEntities(null, new AABB(this.pos)).isEmpty()
            && this.tries > TRIES / 2) {
            return this.failed("something is in the way");
        }
        boolean against = false;
        for (Direction side : Direction.values()) {
            BlockPos beside = this.pos.relative(side);
            BlockState state = this.bot.level().getBlockState(beside);
            // Not against a chest or the like: that would open it.
            if (state.canBeReplaced() || state.hasBlockEntity()) {
                continue;
            }
            against = true;
            if (this.bot.actions.placeAgainst(beside, side.getOpposite())
                && !this.bot.level().getBlockState(this.pos).canBeReplaced()) {
                return this.done("placed");
            }
        }
        return against ? Status.RUNNING : this.failed("there is nothing there to place it against");
    }

    @Override
    public void resume() {
        this.near = false;
        this.path.replan();
    }

    @Override
    public String describe() {
        return "placing " + this.item + " at " + this.pos.toShortString();
    }
}
