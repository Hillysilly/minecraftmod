package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;

/**
 * Fighting what flies and throws fire. Chasing it with a sword is hopeless,
 * so: shield up while something is on its way or a blaze burns, which it does
 * for three seconds before each volley; arrows in between; and the sword for
 * whatever comes close enough.
 */
final class FlyerFight {
    private static final double SWORD = 3.0;
    private static final double INCOMING = 16.0;
    /** Volleys come from every blaze that sees it, not only the one it is after. */
    private static final double WATCHED = 32.0;

    private final AiPlayer bot;
    private final LivingEntity target;
    private @Nullable UseItemTask shot;
    private @Nullable PathFollower path;
    private BlockPos aimed = BlockPos.ZERO;

    FlyerFight(AiPlayer bot, LivingEntity target) {
        this.bot = bot;
        this.target = target;
    }

    static boolean suits(LivingEntity target) {
        return target instanceof Blaze || target instanceof Ghast;
    }

    /** False when it can't get at it at all. */
    boolean tick() {
        Entity threat = this.threat();
        boolean close = this.target.getBoundingBox().distanceToSqr(this.bot.getEyePosition()) <= SWORD * SWORD;
        if (threat != null && this.bot.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS)
            && !(close && this.bot.getAttackStrengthScale(0.5F) >= 1.0F)) {
            this.block(threat);
            return true;
        }
        if (close) {
            this.endShot();
            this.lower();
            DragonFight.holdSword(this.bot);
            this.bot.actions.setForward(0.0F);
            if (this.bot.getAttackStrengthScale(0.5F) >= 1.0F) {
                this.bot.actions.lookAt(this.target.getBoundingBox().getCenter());
                this.bot.actions.hit(this.target);
            }
            return true;
        }
        return this.shoot() || this.chase();
    }

    void stop() {
        this.endShot();
        this.bot.actions.stopAll();
    }

    /** What to hold the shield towards: the nearest thing in the air, or else a blaze about to let fly. */
    private @Nullable Entity threat() {
        Entity incoming = this.bot.level().getEntitiesOfClass(Projectile.class,
                this.bot.getBoundingBox().inflate(INCOMING), shot -> shot.getOwner() != this.bot
                    && shot.getDeltaMovement().dot(this.bot.position().subtract(shot.position())) > 0.0)
            .stream().min(Comparator.comparingDouble(this.bot::distanceToSqr)).orElse(null);
        return incoming != null ? incoming : this.bot.level().getEntitiesOfClass(Blaze.class,
                this.bot.getBoundingBox().inflate(WATCHED), blaze -> blaze.isOnFire()
                    && blaze.getTarget() == this.bot && this.bot.hasLineOfSight(blaze))
            .stream().min(Comparator.comparingDouble(this.bot::distanceToSqr)).orElse(null);
    }

    private void block(Entity threat) {
        this.endShot();
        this.path = null;
        ActionPack actions = this.bot.actions;
        // A bow in hand would be drawn instead.
        DragonFight.holdSword(this.bot);
        actions.setForward(0.0F);
        actions.lookAt(threat.getBoundingBox().getCenter());
        if (!this.bot.isBlocking() && !actions.isRunning(ActionPack.Type.USE)) {
            actions.start(ActionPack.Type.USE, ActionPack.Action.continuous());
        }
    }

    private void lower() {
        this.bot.actions.stop(ActionPack.Type.USE);
    }

    private boolean shoot() {
        if (this.shot == null) {
            if (Kit.find(this.bot, stack -> stack.is(Items.BOW)) < 0 || !this.bot.onGround()
                || Kit.find(this.bot, stack -> stack.is(Items.ARROW) || stack.is(Items.SPECTRAL_ARROW)) < 0
                || !this.bot.hasLineOfSight(this.target)) {
                return false;
            }
            this.lower();
            this.path = null;
            this.shot = new UseItemTask(this.bot, new ItemFilter("bow"), null, null, null, Targets.only(this.target), null,
                0, 1);
        }
        if (this.shot.tick() != Task.Status.RUNNING) {
            this.endShot();
        }
        return true;
    }

    private void endShot() {
        if (this.shot != null) {
            this.shot.stop();
            this.shot = null;
        }
    }

    private boolean chase() {
        this.lower();
        Vec3 at = this.target.position();
        BlockPos to = BlockPos.containing(at);
        if (this.path == null || to.distSqr(this.aimed) > 9.0) {
            this.aimed = to;
            // It comes down to its prey now and then; being under it is what counts.
            this.path = new PathFollower(this.bot, Goal.column(to.getX(), to.getZ(), 1.5), PathOptions.WALK_ONLY);
        }
        PathFollower.Status status = this.path.tick();
        if (status == PathFollower.Status.MOVING) {
            return true;
        }
        this.path = null;
        return status == PathFollower.Status.ARRIVED;
    }
}
