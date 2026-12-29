package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Footing;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.List;

/**
 * Endermen hit hard, outrun it and teleport, but they can't jump at it. So it
 * stands on a pillar four blocks high, just out of their reach, looks one in
 * the eye to bring it over, and strikes down at its body. Never at its eyes
 * from close by: that makes it teleport away.
 */
public final class EndermanFight {
    /** They are 2.9 tall, but a hit makes them hop; from any higher the sword doesn't reach down. */
    private static final int HEIGHT = 4;
    /** Near enough to climb and call it over. */
    private static final double CALLING = 16.0;
    /** How far an angry one runs in the time it takes to climb. */
    static final double HEAD_START = 18.0;
    /** Near enough to be hitting it. */
    private static final double UPON_IT = 4.0;
    private static final double REACH = 3.0;
    /** Further up or down than this it hardly ever finds its way over, so there is no use in a pillar. */
    static final double LEVEL = 3.5;
    private static final int TRIES = 4;
    /** Ticks up there without anybody being hurt before it goes about it another way. */
    private static final int PATIENCE = 160;

    private final AiPlayer bot;
    private @Nullable BlockPos base;
    private @Nullable PathFollower climb;
    private @Nullable EatTask eating;
    /** On a slope a hit takes it down much further than the pillar is high: it once fell ten blocks, into the next two hits. */
    private static final int FLAT = 3;
    private @Nullable PathFollower toSite;
    private boolean sited;
    private int siteUntil;
    private int tries;
    private int quiet;
    private boolean caught;

    EndermanFight(AiPlayer bot) {
        this.bot = bot;
    }

    /** An enderman, blocks to climb with, and nothing else after it that a pillar would be no help against. */
    public static boolean suits(AiPlayer bot, @Nullable LivingEntity target) {
        return target instanceof EnderMan enderman && Kit.throwaways(bot) > HEIGHT && !bot.isInWater()
            && (enderman.getTarget() == bot || bot.distanceTo(enderman) < CALLING && bot.hasLineOfSight(enderman))
            && onlyEndermen(bot) && !tooHigh(bot, PathFollower.feet(bot))
            && (Math.abs(enderman.getY() - bot.getY()) <= LEVEL || perched(bot, PathFollower.feet(bot))) && (nearestAngry(bot) > HEAD_START || perched(bot, PathFollower.feet(bot)));
    }

    private static double nearestAngry(AiPlayer bot) {
        return bot.level().getEntitiesOfClass(EnderMan.class, bot.getBoundingBox().inflate(HEAD_START),
                enderman -> enderman.isAlive() && enderman.getTarget() == bot)
            .stream().mapToDouble(bot::distanceTo).min().orElse(Double.MAX_VALUE);
    }

    /** One got to it before it was up, and that needs a sword in its hand, not a block. */
    boolean caught() {
        return this.caught;
    }

    private static boolean onlyEndermen(AiPlayer bot) {
        return bot.level().getEntitiesOfClass(Mob.class, bot.getBoundingBox().inflate(CALLING),
            mob -> !(mob instanceof EnderMan) && mob.isAlive() && mob.getTarget() == bot).isEmpty();
    }

    /** False when this isn't working. */
    boolean tick(EnderMan target) {
        if (this.tries > TRIES || this.quiet > PATIENCE
            || this.bot.tickCount % 10 == 0 && !onlyEndermen(this.bot)) {
            return false;
        }
        if (this.toSite != null) {
            // No time for walks once one is coming.
            if (this.bot.tickCount < this.siteUntil && nearestAngry(this.bot) > HEAD_START
                && this.toSite.tick() == PathFollower.Status.MOVING) {
                return true;
            }
            this.toSite.halt();
            this.toSite = null;
        }
        if (this.base == null || this.fallen()) {
            if (!this.bot.onGround()) {
                return true;
            }
            if (!this.sited && nearestAngry(this.bot) > HEAD_START && !perched(this.bot, PathFollower.feet(this.bot))) {
                this.sited = true;
                Footing footing = new Footing(new Terrain(this.bot));
                BlockPos feet = PathFollower.feet(this.bot);
                BlockPos site = footing.isLevel(feet, FLAT) ? null : footing.levelGround(feet, 10, FLAT, HEIGHT + 2);
                if (site != null) {
                    this.toSite = new PathFollower(this.bot, Goal.near(site, 0.0), PathOptions.WALK_ONLY).bold();
                    this.siteUntil = this.bot.tickCount + 160;
                    return true;
                }
            }
            this.tries++;
            this.base = PathFollower.feet(this.bot);
            if (tooHigh(this.bot, this.base)) {
                return false; // on a cliff, say: neither can hit the other from here
            }
            if (perched(this.bot, this.base)) {
                this.base = this.base.below(HEIGHT); // out of reach here already
            } else {
                this.climb = this.climbing();
            }
        }
        if (this.climb != null && this.bot.getY() < this.base.getY() + HEIGHT - 1.5
            && nearestAngry(this.bot) < UPON_IT) {
            this.caught = true;
            return false;
        }
        if (this.climb != null) {
            PathFollower.Status status = this.climb.tick();
            if (status == PathFollower.Status.MOVING) {
                return true;
            }
            this.climb.halt();
            this.climb = null;
            if (status == PathFollower.Status.FAILED) {
                this.base = null;
            }
            return true;
        }
        this.quiet++;
        this.bot.actions.setForward(0.0F);
        if (this.eat()) {
            return true;
        }
        DragonFight.holdSword(this.bot);
        EnderMan near = this.inReach();
        if (near != null) {
            Vec3 body = near.position().add(0.0, 0.8, 0.0);
            this.bot.actions.lookAt(body);
            if (this.bot.getAttackStrengthScale(0.5F) >= 1.0F) {
                this.bot.actions.hit(near);
                this.quiet = 0;
            }
        } else if (target.getTarget() != this.bot && this.bot.hasLineOfSight(target)) {
            this.bot.stare();
            this.bot.actions.lookAt(target.getEyePosition());
        } else {
            // Not at its face: it stands still for as long as it is looked at.
            this.bot.actions.lookAt(target.position());
        }
        return true;
    }

    void stop() {
        if (this.toSite != null) {
            this.toSite.halt();
        }
        if (this.climb != null) {
            this.climb.halt();
        }
        if (this.eating != null) {
            this.eating.stop();
            this.eating = null;
        }
        this.bot.actions.stopAll();
    }

    private PathFollower climbing() {
        return new PathFollower(this.bot, Goal.near(this.base.above(HEIGHT), 0.0), PathOptions.ANYTHING).bold();
    }

    /** Whether there is nothing for an enderman to stand on within reach of here. */
    private static boolean perched(AiPlayer bot, BlockPos feet) {
        Terrain terrain = new Terrain(bot);
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-2, -HEIGHT, -2), feet.offset(2, 1, 2))) {
            boolean own = pos.getX() == feet.getX() && pos.getZ() == feet.getZ();
            if (!own && terrain.at(pos.getX(), pos.getY(), pos.getZ()).floor()) {
                return false;
            }
        }
        return true;
    }

    /** Out of their reach, but with nothing for them to stand on where the sword gets down to either. */
    private static boolean tooHigh(AiPlayer bot, BlockPos feet) {
        if (!perched(bot, feet)) {
            return false;
        }
        Terrain terrain = new Terrain(bot);
        int ground = feet.getY() - HEIGHT - 1;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-2, -HEIGHT - 1, -2), feet.offset(2, -HEIGHT - 1, 2))) {
            if (terrain.at(pos.getX(), ground, pos.getZ()).floor()) {
                return false;
            }
        }
        return true;
    }

    /** Pushed off, or never got up. */
    private boolean fallen() {
        double x = this.bot.getX() - this.base.getX() - 0.5;
        double z = this.bot.getZ() - this.base.getZ() - 0.5;
        return x * x + z * z > 2.0 || this.climb == null && this.bot.onGround()
            && this.bot.getY() < this.base.getY() + HEIGHT - 0.5;
    }

    /** There is time for it up here, and it heals on a full stomach only. */
    private boolean eat() {
        if (this.eating == null && this.bot.getHealth() < this.bot.getMaxHealth() * 0.7F
            && this.bot.getFoodData().getFoodLevel() < 18 && Kit.foodSlot(this.bot) >= 0) {
            this.eating = new EatTask(this.bot);
        }
        if (this.eating != null && this.eating.tick() != Task.Status.RUNNING) {
            this.eating.stop();
            this.eating = null;
        }
        return this.eating != null;
    }

    private @Nullable EnderMan inReach() {
        Vec3 eyes = this.bot.getEyePosition();
        List<EnderMan> near = this.bot.level().getEntitiesOfClass(EnderMan.class,
            this.bot.getBoundingBox().inflate(REACH + 2.0), enderman -> enderman.isAlive()
                && enderman.getTarget() == this.bot
                && enderman.getBoundingBox().distanceToSqr(eyes) <= REACH * REACH);
        return near.stream().min(Comparator.comparingDouble(this.bot::distanceToSqr)).orElse(null);
    }
}
