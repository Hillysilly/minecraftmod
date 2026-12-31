package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Fighting blazes with its back to the tunnel, as a player does: it stays near
 * something to step behind, and does so in good time. Blazes don't come after
 * what they can't see, so behind a corner there is all the time in the world
 * to eat and heal.
 */
final class Cover {
    /** Health, less the fire still to burn, at which it goes, and at which it comes back. A volley costs up to 8. */
    private static final float GO = 12.0F;
    private static final float WELL = 17.0F;
    private static final int FED = 18;
    private static final double SIGHT = 40.0;
    private static final double APART = 3.0;
    /** How far from its cover it goes after one, and how long it waits there for them to come nearer. */
    private static final double LEASH = 12.0;
    private static final int PATIENCE = 100;
    private static final int LOOK = 20;
    /** Without getting any better. */
    private static final int NO_BETTER = 300;
    private static final int NO_COVER = 200;

    private final AiPlayer bot;
    private @Nullable BlockPos home;
    private @Nullable PathFollower path;
    private @Nullable EatTask eating;
    private boolean hiding;
    private boolean there;
    private boolean anywhere;
    private int notBefore;
    private int ticks;
    private int waited;
    private float best;
    private int since;
    private @Nullable String spent;

    Cover(AiPlayer bot) {
        this.bot = bot;
        // Where it comes from is mostly the way in, out of their sight.
        if (this.eyes().stream().allMatch(eye -> !bot.hasLineOfSight(eye))) {
            this.home = bot.blockPosition();
        }
    }

    boolean hiding() {
        return this.hiding;
    }

    @Nullable String spent() {
        return this.spent;
    }

    /** True while it is seeing to itself, and the fight has to wait. */
    boolean tick(@Nullable LivingEntity near) {
        if (!this.hiding) {
            if (this.bot.healthLeft() >= GO || this.bot.tickCount < this.notBefore) {
                return false;
            }
            this.hiding = true;
            this.anywhere = false;
            this.there = false;
            this.ticks = 0;
            this.best = 0.0F;
            this.since = 0;
            this.path = null;
            this.bot.actions.stopAll();
        }
        List<Vec3> eyes = this.eyes().stream().map(LivingEntity::getEyePosition).toList();
        if (this.ticks++ % LOOK == 0) {
            Goal hidden = Goal.hidden(this.bot.level(), this.anywhere ? eyes : Goal.drifting(this.bot.level(), eyes), APART);
            BlockPos feet = PathFollower.feet(this.bot);
            this.there = hidden.reached(feet.getX(), feet.getY(), feet.getZ());
            if (this.there) {
                this.home = feet;
                this.path = null;
            } else if (this.path == null) {
                this.stopEating();
                this.path = new PathFollower(this.bot, hidden, PathOptions.WALK_ONLY).bold();
            } else {
                this.path.redirect(hidden);
            }
        }
        if (this.path != null) {
            PathFollower.Status status = this.path.tick();
            if (status == PathFollower.Status.FAILED && !this.anywhere) {
                this.anywhere = true; // out of sight for the moment is better than nothing
                this.path = null;
                this.ticks = 0;
                return true;
            }
            if (status == PathFollower.Status.FAILED) {
                this.end();
                this.notBefore = this.bot.tickCount + NO_COVER; // nothing to hide behind; the reflexes see to the rest
                return false;
            }
            if (status == PathFollower.Status.ARRIVED) {
                this.path = null;
                this.ticks = 0;
            }
            return true;
        }
        return this.heal(near);
    }

    private boolean heal(@Nullable LivingEntity near) {
        if (near != null) {
            this.stopEating();
            DragonFight.holdSword(this.bot);
            this.bot.actions.setForward(0.0F);
            if (this.bot.getAttackStrengthScale(0.5F) >= 1.0F) {
                this.bot.actions.lookAt(near.getBoundingBox().getCenter());
                this.bot.actions.hit(near);
            }
            return true;
        }
        if (this.eating != null) {
            if (this.eating.tick() == Task.Status.RUNNING) {
                return true;
            }
            this.stopEating();
        }
        this.bot.actions.setForward(0.0F);
        int food = this.bot.getFoodData().getFoodLevel();
        boolean meal = Kit.foodSlot(this.bot) >= 0;
        if (meal && food < 20 && (food < FED || this.bot.getHealth() < WELL)) {
            this.eating = new EatTask(this.bot);
            return true;
        }
        if (this.bot.getHealth() >= WELL && !this.bot.isOnFire()) {
            this.end();
            return false;
        }
        if (this.bot.getHealth() > this.best) {
            this.best = this.bot.getHealth();
            this.since = 0;
        }
        if (!this.bot.isOnFire() && (food < FED && !meal || ++this.since > NO_BETTER)) {
            this.end();
            this.spent = "stopped, out of the blazes' sight, with " + Math.round(this.bot.getHealth()) + " health and "
                + food + " food" + (meal ? "" : " and nothing left to eat, so it doesn't heal")
                + ". They don't come after it here. Get food first, then go on";
            return false;
        }
        return true;
    }

    /** Whether going after this one would take it too far from cover; for a while, that is, since they may come nearer. */
    boolean tooFar(LivingEntity target) {
        if (this.home == null || Math.hypot(target.getX() - this.home.getX(), target.getZ() - this.home.getZ()) <= LEASH) {
            this.waited = 0;
            return false;
        }
        return this.waited < PATIENCE;
    }

    boolean waitAtHome() {
        this.waited++;
        this.bot.actions.setForward(0.0F);
        return true;
    }

    private List<Blaze> eyes() {
        return this.bot.level().getEntitiesOfClass(Blaze.class, this.bot.getBoundingBox().inflate(SIGHT), LivingEntity::isAlive);
    }

    private void end() {
        this.hiding = false;
        this.stop();
    }

    private void stopEating() {
        if (this.eating != null) {
            this.eating.stop();
            this.eating = null;
            this.bot.actions.stopAll();
        }
    }

    void stop() {
        this.stopEating();
        if (this.path != null) {
            this.path.halt();
            this.path = null;
        }
    }
}
