package com.hillysilly.hillysillymod.aiplayer.task;

import net.minecraft.world.effect.MobEffects;
import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Fighting what flies and throws fire. Chasing it with a sword is hopeless,
 * so: shield up while something is on its way or a blaze is about to let fly,
 * which is three seconds after it starts to burn; arrows in between; and the
 * sword for whatever comes close enough.
 */
final class FlyerFight {
    private static final double SWORD = 3.0;
    private static final double INCOMING = 16.0;
    /** Ticks a blaze burns before its first shot, less a few to get the shield up. */
    private static final int CHARGING = 48;
    private static final int LONGEST_CHARGE = 90;
    /** Volleys come from every blaze that sees it, not only the one it is after. */
    private static final double WATCHED = 32.0;

    private final AiPlayer bot;
    private final LivingEntity target;
    private @Nullable UseItemTask shot;
    private final Set<LivingEntity> struck = new HashSet<>();
    /** When each blaze about was first seen burning. */
    private final Map<Integer, Integer> burning = new HashMap<>();
    /** Whether digging may take it there, walking having failed. */
    private boolean digging;
    /** How far off it goes to a spawner of blazes, those about being out of reach, and how near to it. */
    private static final double SPAWNER = 32.0;
    private static final double BESIDE = 2.5;
    private final boolean hunting;
    private @Nullable BlockPos spawner;
    private boolean unshootable;
    private @Nullable PathFollower path;
    private BlockPos aimed = BlockPos.ZERO;
    private @Nullable Cover cover;

    /** @param hunting it was sent after them, and isn't only hitting back */
    FlyerFight(AiPlayer bot, LivingEntity target, boolean hunting) {
        this.bot = bot;
        this.target = target;
        this.hunting = hunting;
    }

    static boolean suits(LivingEntity target) {
        return target instanceof Blaze || target instanceof Ghast;
    }

    /** False when it can't get at it at all. */
    boolean tick() {
        if (this.target instanceof Blaze) {
            if (this.cover == null) {
                this.cover = new Cover(this.bot);
            }
            if (this.cover.tick(this.inReach())) {
                this.endShot();
                this.path = null;
                return true;
            }
            if (this.cover.spent() != null) {
                return false;
            }
        }
        if (this.leaveFlames()) {
            return true;
        }
        Entity threat = this.threat();
        LivingEntity near = this.inReach();
        boolean close = near != null;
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
                this.bot.actions.lookAt(near.getBoundingBox().getCenter());
                this.bot.actions.hit(near);
                if (near != this.target) {
                    this.struck.add(near);
                }
            }
            return true;
        }
        return this.shoot() || this.chase();
    }

    boolean takesCover() {
        return this.cover != null && this.cover.hiding();
    }

    /** Why it is no use going on, if it isn't. */
    @Nullable String spent() {
        return this.cover == null ? null : this.cover.spent();
    }

    /** What they throw sets the ground alight, and no shield helps against standing in that. */
    private boolean leaveFlames() {
        ServerLevel level = this.bot.level();
        AABB body = this.bot.getBoundingBox();
        if (BlockPos.betweenClosedStream(body).noneMatch(pos -> level.getBlockState(pos).is(BlockTags.FIRE))) {
            return false;
        }
        BlockPos feet = this.bot.blockPosition();
        BlockPos to = null;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-3, -1, -3), feet.offset(3, 1, 3))) {
            BlockPos floor = pos.below();
            if (level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir()
                && level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)
                && !level.getBlockState(floor).is(Blocks.MAGMA_BLOCK)
                && (to == null || pos.distSqr(feet) < to.distSqr(feet))) {
                to = pos.immutable();
            }
        }
        if (to == null) {
            return false;
        }
        this.endShot();
        this.lower();
        this.path = null;
        this.bot.actions.setSneaking(false);
        this.bot.actions.walk(to.getX() + 0.5 - this.bot.getX(), to.getZ() + 0.5 - this.bot.getZ(), false);
        if (to.getY() > feet.getY() && this.bot.onGround()) {
            this.bot.actions.start(ActionPack.Type.JUMP, ActionPack.Action.once());
        }
        return true;
    }

    /** Others it has killed in passing, each told once. */
    List<LivingEntity> takeFallen() {
        List<LivingEntity> fallen = this.struck.stream().filter(LivingEntity::isDeadOrDying).toList();
        this.struck.removeIf(other -> other.isRemoved() || other.isDeadOrDying());
        return fallen;
    }

    void stop() {
        if (this.cover != null) {
            this.cover.stop();
        }
        this.endShot();
        this.bot.actions.stopAll();
    }

    /** The one it is after if the sword reaches it, or else any other that has come too close. */
    private @Nullable LivingEntity inReach() {
        Vec3 eyes = this.bot.getEyePosition();
        if (this.target.getBoundingBox().distanceToSqr(eyes) <= SWORD * SWORD) {
            return this.target;
        }
        return this.bot.level().getEntitiesOfClass(Blaze.class, this.bot.getBoundingBox().inflate(SWORD + 1.0),
                blaze -> blaze.isAlive() && blaze.getBoundingBox().distanceToSqr(eyes) <= SWORD * SWORD
                    && this.bot.hasLineOfSight(blaze))
            .stream().min(Comparator.comparingDouble(this.bot::distanceToSqr)).orElse(null);
    }

    /** Whether a blaze has burnt for long enough to shoot any moment now. */
    private boolean aboutToShoot(Blaze blaze) {
        int now = this.bot.tickCount;
        if (!blaze.isOnFire()) {
            this.burning.remove(blaze.getId());
            return false;
        }
        int burnt = now - this.burning.computeIfAbsent(blaze.getId(), id -> now);
        return burnt >= CHARGING && burnt < LONGEST_CHARGE;
    }

    /** What to hold the shield towards: the nearest thing in the air, or else a blaze about to let fly. */
    private @Nullable Entity threat() {
        Entity incoming = this.bot.level().getEntitiesOfClass(Projectile.class,
                this.bot.getBoundingBox().inflate(INCOMING), shot -> shot.getOwner() != this.bot
                    && shot.getDeltaMovement().dot(this.bot.position().subtract(shot.position())) > 0.0)
            .stream().min(Comparator.comparingDouble(this.bot::distanceToSqr)).orElse(null);
        return incoming != null ? incoming : this.bot.level().getEntitiesOfClass(Blaze.class,
                this.bot.getBoundingBox().inflate(WATCHED), blaze -> this.aboutToShoot(blaze)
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
                || this.unshootable || !this.bot.hasLineOfSight(this.target)) {
                return false;
            }
            this.lower();
            this.path = null;
            this.shot = new UseItemTask(this.bot, new ItemFilter("bow"), null, null, null, Targets.only(this.target), null,
                0, 1);
        }
        Task.Status status = this.shot.tick();
        if (status != Task.Status.RUNNING) {
            this.unshootable = status == Task.Status.FAILED;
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
        if (this.cover != null && this.cover.tooFar(this.target)) {
            return this.cover.waitAtHome();
        }
        Vec3 at = this.target.position();
        BlockPos to = BlockPos.containing(at);
        if (this.spawner != null) {
            return this.toSpawner();
        }
        if (this.path == null || to.distSqr(this.aimed) > 9.0) {
            this.aimed = to;
            // It comes down to its prey now and then; being under it is what counts.
            this.path = new PathFollower(this.bot, Goal.column(to.getX(), to.getZ(), 1.5),
                this.digging ? PathOptions.DIG : PathOptions.WALK_ONLY).bold();
        }
        PathFollower.Status status = this.path.tick();
        if (status == PathFollower.Status.MOVING) {
            return true;
        }
        this.path = null;
        if (status == PathFollower.Status.FAILED && !this.digging) {
            this.digging = true;
            return true;
        }
        if (status == PathFollower.Status.FAILED && this.target instanceof Blaze && this.hunting
            && (this.bot.hasEffect(MobEffects.FIRE_RESISTANCE) || Kit.find(this.bot, Kit::isFireproof) >= 0)) {
            this.spawner = SpawnerTask.blazes(this.bot, SPAWNER);
            return this.spawner != null;
        }
        return status == PathFollower.Status.ARRIVED;
    }

    /**
     * To the floor by the spawner, building if need be, as that ends on firm ground. It once went after the blazes themselves,
     * on a bridge twelve blocks above it, and was shot off that. They only rise as high as what they are after, and new ones
     * come out beside it.
     */
    private boolean toSpawner() {
        if (this.path == null) {
            Goal beside = Goal.near(this.spawner, BESIDE);
            BlockPos feet = PathFollower.feet(this.bot);
            if (beside.reached(feet.getX(), feet.getY(), feet.getZ())) {
                this.bot.actions.setForward(0.0F);
                return true;
            }
            this.path = new PathFollower(this.bot, beside, PathOptions.ANYTHING).bold();
        }
        PathFollower.Status status = this.path.tick();
        if (status != PathFollower.Status.MOVING) {
            this.path = null;
        }
        return status != PathFollower.Status.FAILED;
    }
}
