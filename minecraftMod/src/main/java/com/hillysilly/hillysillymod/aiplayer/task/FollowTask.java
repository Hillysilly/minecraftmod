package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

/** Stays near somebody until told to do something else. */
public final class FollowTask extends Task {
    private final Entity target;
    private final double distance;
    private final PathFollower path;
    private BlockPos aimed;
    private boolean there;

    public FollowTask(AiPlayer bot, Entity target, double distance) {
        super(bot);
        this.target = target;
        this.distance = distance;
        this.aimed = target.blockPosition();
        this.path = new PathFollower(bot, Goal.near(this.aimed, distance), PathOptions.WALK_ONLY);
    }

    @Override
    public Status tick() {
        if (this.target.isRemoved() || !this.target.isAlive() || this.target.level() != this.bot.level()) {
            return this.failed("they are gone");
        }
        BlockPos now = this.target.blockPosition();
        // Only look for a new way once they have really moved, and not in mid-air.
        if (this.target.onGround() && now.distSqr(this.aimed) > (this.there ? 4.0 : 9.0)) {
            this.aimed = now;
            this.there = false;
            this.path.retarget(Goal.near(now, this.distance));
        }
        if (this.there) {
            return Status.RUNNING;
        }
        return switch (this.path.tick()) {
            case MOVING -> Status.RUNNING;
            case ARRIVED -> {
                this.there = true;
                yield Status.RUNNING;
            }
            case FAILED -> this.failed(this.path.problem());
        };
    }

    @Override
    public void resume() {
        this.there = false;
        this.path.replan();
    }

    @Override
    public String describe() {
        return "following " + this.target.getDisplayName().getString();
    }
}
