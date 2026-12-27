package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;

import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;

/** Walks over everything lying about nearby. */
public final class CollectTask extends Task {
    private static final int LIMIT = 1200;
    /** Ticks standing on something that won't be picked up before leaving it. */
    private static final int PATIENCE = 30;

    private final double radius;
    private final PathOptions options;
    private final Set<Integer> given = new HashSet<>();
    private @Nullable Entity target;
    private @Nullable PathFollower path;
    private int ticks;
    private int waited;
    private int collected;

    public CollectTask(AiPlayer bot, double radius, PathOptions options) {
        super(bot);
        this.radius = radius;
        this.options = options;
    }

    @Override
    public Status tick() {
        if (this.target != null && !this.target.isAlive()) {
            this.collected++;
            this.target = null;
        }
        if (this.target == null) {
            this.target = this.nearest();
            if (this.target == null || this.ticks > LIMIT) {
                return this.done("picked up " + this.collected + " stack(s)");
            }
            this.waited = 0;
            this.path = new PathFollower(this.bot, Goal.near(this.target.blockPosition(), 1.0), this.options);
        }
        this.ticks++;
        PathFollower.Status status = this.path.tick();
        if (status == PathFollower.Status.FAILED
            || status == PathFollower.Status.ARRIVED && (++this.waited > PATIENCE || this.deadly())) {
            this.given.add(this.target.getId());
            this.target = null;
        } else if (status == PathFollower.Status.ARRIVED) {
            // The last step, onto the thing itself.
            this.bot.actions.turnTo(this.target.position(), ActionPack.Turn.EASY);
            this.bot.actions.walk(this.target.getX() - this.bot.getX(), this.target.getZ() - this.bot.getZ(), false);
        }
        return Status.RUNNING;
    }

    /** The last step is a straight line, not a path, so it isn't taken anywhere near lava. */
    private boolean deadly() {
        return Terrain.lavaBeside(this.bot.level(), this.target.blockPosition())
            || Terrain.lavaBeside(this.bot.level(), PathFollower.feet(this.bot));
    }

    private @Nullable Entity nearest() {
        return this.bot.level().getEntitiesOfClass(Entity.class, this.bot.getBoundingBox().inflate(this.radius),
                thing -> thing.isAlive() && !this.given.contains(thing.getId())
                    && (thing instanceof ItemEntity item && this.fits(item) || thing instanceof AbstractArrow arrow
                        && arrow.pickup == AbstractArrow.Pickup.ALLOWED && arrow.getOwner() == this.bot
                        && arrow.getDeltaMovement().lengthSqr() < 0.01))
            .stream().min(Comparator.comparingDouble(this.bot::distanceToSqr)).orElse(null);
    }

    private boolean fits(ItemEntity item) {
        if (Kit.isSurplus(this.bot, item.getItem()) || this.bot.threwOut(item)) {

            return false;
        }
        return this.bot.getInventory().getFreeSlot() >= 0
            || this.bot.getInventory().getSlotWithRemainingSpace(item.getItem()) >= 0;
    }

    @Override
    public void resume() {
        this.target = null;
    }

    @Override
    public String describe() {
        return "picking up items";
    }
}
