package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

/** Gets an AI player within arm's reach of a creature that wanders about, in full view of it. */
final class Visit {
    enum Status {
        GOING, THERE, FAILED
    }

    private static final double NEAR = 2.0;
    /** Ticks it has the creature in reach but not in view before it goes closer. */
    private static final int PATIENCE = 20;

    private final AiPlayer bot;
    private final Entity whom;
    private PathFollower path;
    private BlockPos aimed;
    private int unseen;
    private String problem = "";

    Visit(AiPlayer bot, Entity whom) {
        this.bot = bot;
        this.whom = whom;
        this.aimed = whom.blockPosition();
        this.path = new PathFollower(bot, Goal.near(this.aimed, NEAR), PathOptions.WALK_ONLY);
    }

    Entity whom() {
        return this.whom;
    }

    String problem() {
        return this.problem;
    }

    Status tick() {
        if (this.whom.isRemoved() || !this.whom.isAlive() || this.whom.level() != this.bot.level()) {
            this.problem = "it is gone";
            return Status.FAILED;
        }
        if (this.bot.isWithinEntityInteractionRange(this.whom, 0.0) && this.bot.hasLineOfSight(this.whom)
            && (this.bot.onGround() || this.bot.isInWater())) {
            this.path.halt();
            this.bot.actions.stopAll();
            this.unseen = 0;
            return Status.THERE;
        }
        BlockPos now = this.whom.blockPosition();
        if (this.whom.onGround() && now.distSqr(this.aimed) > 4.0) {
            this.aimed = now;
            this.path.retarget(Goal.near(now, NEAR));
        }
        switch (this.path.tick()) {
            case MOVING -> {
            }
            case ARRIVED -> {
                if (++this.unseen > PATIENCE) {
                    this.unseen = 0;
                    this.aimed = now;
                    this.path = new PathFollower(this.bot, Goal.near(now, 1.0), PathOptions.WALK_ONLY);
                }
            }
            case FAILED -> {
                this.problem = this.path.problem();
                return Status.FAILED;
            }
        }
        return Status.GOING;
    }

    void resume() {
        this.path.replan();
    }
}
