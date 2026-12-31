package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Footing;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

/**
 * An old trick: a boat takes aboard whatever stands right beside it, and a
 * monster can't get out again. So the boat goes down at its side: the game
 * doesn't allow it on top of one, and in front one steps up and over it. It can't walk, and an enderman doesn't teleport out either, so a
 * sword that reaches further than its arms kills it for free. Afterwards the
 * boat comes along again.
 */
final class BoatTrap {
    /** From its middle: past its arms, boat included, and within the sword's reach. */
    private static final double NEAREST = 2.3;
    private static final double FURTHEST = 2.9;
    private static final double BOAT = 1.375;
    /** How far off a boat still takes one aboard, and how near it may go down. */
    private static final double GRASP = 0.19;
    private static final double GAP = 0.01;
    /** What should be left between them a tick later: half way between climbing it and being out of its grasp. */
    private static final double AIM = 0.09;
    /** From the eyes. */
    private static final double ARM = 4.3;
    private static final double REACH = 3.0;
    /** Near enough to look an enderman in the eye and call it over. */
    private static final double CALLING = 16.0;
    /** Ticks it waits for one to come before going about it another way, and how long it then leaves it. */
    private static final int PATIENCE = 120;
    private static final int LATER = 300;
    private static final int PACKING = 100;
    /** How much of the ground round it has to be flat for a boat to find room beside one: of 49 places, with air for an enderman. */
    private static final int FLAT = 40;
    private static final int TALL = 3;
    private static final int LOOK_ROUND = 14;
    private static final int UP_DOWN = 5;
    /** Ticks for the walk there, and before it looks for such a place again. */
    private static final int WALK = 200;
    private static final int LOOK_AGAIN = 200;

    private static final Logger LOGGER = LogUtils.getLogger();

    private final AiPlayer bot;
    private @Nullable AbstractBoat boat;
    private boolean told = true;
    private @Nullable PathFollower path;
    /** On its way to flat ground, before it calls one over. */
    private @Nullable PathFollower walk;
    private int walkUntil;
    private int nextWalk;
    private int waited;
    private int packing;
    /** Ticks left to pick it up, broken. */
    private int lying;
    private int nextTry;
    private int nextBoat;
    /** When the boat went down: it gets a moment to walk in. */
    private int set = -100;

    BoatTrap(AiPlayer bot) {
        this.bot = bot;
    }

    static boolean has(AiPlayer bot) {
        return Kit.find(bot, stack -> stack.is(ItemTags.BOATS)) >= 0;
    }

    /** Those that hit so hard that it is worth it. For the rest a sword does. */
    private static boolean fits(Mob mob) {
        return mob instanceof EnderMan || mob instanceof WitherSkeleton || mob instanceof PiglinBrute
            || mob instanceof Vindicator;
    }

    /** Where the boat goes: beside it, where it will still be beside it a tick later. Null when there is no such place. */
    private @Nullable Vec3 beside(Mob target) {
        if (!target.onGround()) {
            return null;
        }
        double dx = target.getX() - target.xo;
        double dz = target.getZ() - target.zo;
        double touching = (BOAT + target.getBbWidth()) * 0.5;
        Vec3 best = null;
        double least = GRASP - AIM - 0.02;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            // It goes on the way it is going. What it gets nearer the boat by has to be left free now.
            double nears = dx * side.getStepX() + dz * side.getStepZ();
            double gap = Math.max(GAP, nears + AIM);
            double wrong = Math.abs(gap - nears - AIM) + Math.abs(nears) * 0.1; // straight at it, any change of pace counts
            double off = touching + gap;
            Vec3 spot = target.position().add(side.getStepX() * off, 0.0, side.getStepZ() * off);
            Vec3 on = wrong < least ? this.landing(spot) : null;
            if (on != null) {
                least = wrong;
                best = on;
            }
        }
        return best;
    }

    /**
     * What to click on to have it go down there; null if it can't. Roots and
     * sprouts, which cover the floor of a warped forest, catch the click: the
     * boat appears on top of them and drops from there.
     */
    private @Nullable Vec3 landing(Vec3 spot) {
        Level level = this.bot.level();
        BlockPos floor = BlockPos.containing(spot.x, spot.y - 0.1, spot.z);
        VoxelShape plant = level.getBlockState(floor.above()).getShape(level, floor.above());
        Vec3 on = plant.isEmpty() ? spot : new Vec3(spot.x, floor.getY() + 1.0 + plant.max(Direction.Axis.Y), spot.z);
        AABB boat = AABB.ofSize(on.add(0.0, 0.29, 0.0), BOAT, 0.56, BOAT);
        BlockHitResult seen = level.clip(new ClipContext(this.bot.getEyePosition(), on.subtract(0.0, 0.01, 0.0),
            ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, this.bot));
        return this.bot.getEyePosition().distanceTo(on) < ARM && !boat.intersects(this.bot.getBoundingBox())
            && level.noCollision(boat) && seen.getType() == HitResult.Type.BLOCK && seen.getLocation().distanceToSqr(on) < 0.0016
            && level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP) ? on : null;
    }

    /** False when there is nothing in it at the moment, and the fight goes on some other way. */
    boolean tick(Mob target) {
        if (target.getVehicle() instanceof AbstractBoat under) {
            this.boat = under;
            this.packing = 0;
            this.tell("caught", target);
            if (this.othersClose(target)) {
                this.halt();
                return false; // this one can wait, it isn't going anywhere
            }
            this.strike(target);
            return true;
        }
        this.halt();
        if (this.bot.tickCount > this.set + 10) {
            this.tell("missed", target);
        }
        if (this.boat != null && this.bot.tickCount < this.set + 4 && !this.othersClose(target)) {
            this.bot.stopFighting();
            this.bot.actions.setForward(0.0F);
            this.bot.actions.setStrafing(0.0F);
            Kit.holdWeapon(this.bot);
            this.bot.actions.lookAt(target.position());
            return true;
        }
        if (this.bot.tickCount < this.nextTry || !fits(target) || !has(this.bot) || this.bot.isInWater()
            || this.othersClose(target)) {
            return false;
        }
        double distance = this.bot.distanceTo(target);
        boolean angry = target.getTarget() == this.bot;
        if (angry && this.walk != null) {
            this.walk.halt(); // it is coming already
            this.walk = null;
        }
        Vec3 spot = angry && this.bot.tickCount >= this.nextBoat && this.bot.hasLineOfSight(target)
            ? this.beside(target) : null;
        if (spot != null) {
            this.nextBoat = this.bot.tickCount + 40; // each try costs it the swing of its sword
            if (this.put(spot)) {
                this.waited = 0;
                return true;
            }
        }
        if (!(target instanceof EnderMan)) {
            return false; // the others come by themselves, and meanwhile there is a sword
        }
        if (!angry && this.goesToFlatGround(target)) {
            return true;
        }
        if (distance > CALLING || !this.bot.onGround() || !angry && !this.bot.hasLineOfSight(target)) {
            return false;
        }
        if (distance < 1.8 || ++this.waited > PATIENCE) {
            this.waited = 0;
            this.nextTry = this.bot.tickCount + (distance < 1.8 ? 10 : LATER);
            return false;
        }
        this.bot.stopFighting();
        this.bot.actions.setForward(0.0F);
        this.bot.actions.setStrafing(0.0F);
        if (angry) {
            this.bot.actions.lookAt(target.position()); // looked in the face, it stands still
        } else {
            this.bot.stare();
            this.bot.actions.lookAt(target.getEyePosition());
        }
        return true;
    }

    /**
     * It comes to wherever it is called from, so that had better be a place
     * with room for a boat. On a ledge there is none, and it is down to blows.
     */
    private boolean goesToFlatGround(Mob target) {
        if (this.walk != null) {
            if (this.bot.tickCount < this.walkUntil && this.walk.tick() == PathFollower.Status.MOVING) {
                return true;
            }
            this.walk.halt();
            this.walk = null;
            return false;
        }
        if (this.bot.tickCount < this.nextWalk || !this.bot.onGround() || this.bot.distanceTo(target) > CALLING
            || !this.bot.hasLineOfSight(target)) {
            return false;
        }
        this.nextWalk = this.bot.tickCount + LOOK_AGAIN;
        Footing footing = new Footing(new Terrain(this.bot));
        BlockPos feet = PathFollower.feet(this.bot);
        if (footing.flatness(feet, TALL) >= FLAT) {
            return false;
        }
        BlockPos flat = footing.flatGround(feet, LOOK_ROUND, UP_DOWN, TALL, FLAT, pos -> {
            Vec3 eyes = Vec3.atBottomCenterOf(pos).add(0.0, this.bot.getEyeHeight(), 0.0);
            return eyes.distanceTo(target.position()) < CALLING - 2.0 && !footing.atEdge(pos.getX(), pos.getY(), pos.getZ(), 4)
                && this.bot.level().clip(new ClipContext(eyes, target.getEyePosition(), ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, this.bot)).getType() == HitResult.Type.MISS;
        });
        LOGGER.debug("{}: boat trap: {}", this.bot.getGameProfile().name(), flat == null ? "no flat ground about"
            : "calls it over from flat ground at " + flat.toShortString());
        if (flat == null) {
            return false;
        }
        this.bot.stopFighting();
        this.walk = new PathFollower(this.bot, Goal.near(flat, 0.0), PathOptions.WALK_ONLY).bold();
        this.walkUntil = this.bot.tickCount + WALK;
        return true;
    }

    /** What came of the last boat, once. */
    private void tell(String what, Mob target) {
        if (!this.told) {
            this.told = true;
            LOGGER.debug("{}: boat trap: {} {} at {} blocks", this.bot.getGameProfile().name(), what, target.getName().getString(),
                String.format(java.util.Locale.ROOT, "%.1f", this.bot.distanceTo(target)));
        }
    }

    private boolean put(Vec3 spot) {
        Kit.hold(this.bot, Kit.find(this.bot, stack -> stack.is(ItemTags.BOATS)));
        this.bot.actions.stopAll();
        this.bot.actions.lookAt(spot);
        if (!this.bot.actions.useHeld()) {
            return false;
        }
        this.boat = this.bot.level().getEntitiesOfClass(AbstractBoat.class, new AABB(spot, spot).inflate(1.0)).stream()
            .findFirst().orElse(null);
        this.set = this.bot.tickCount;
        this.told = false;
        return true;
    }

    /** From where it can't be reached itself. */
    private void strike(Mob target) {
        this.bot.stopFighting();
        Kit.holdWeapon(this.bot);
        Vec3 apart = this.bot.position().subtract(target.position()).horizontal();
        double distance = apart.length();
        if (distance > FURTHEST + 1.5) {
            if (this.path == null) {
                this.path = new PathFollower(this.bot, Goal.near(target.blockPosition(), 3.0), PathOptions.ANYTHING).bold();
            }
            if (this.path.tick() != PathFollower.Status.MOVING) {
                this.halt();
            }
            return;
        }
        this.halt();
        this.bot.actions.setSneaking(false);
        this.bot.actions.lookAt(target.position().add(0.0, Math.min(0.9, target.getBbHeight() * 0.5), 0.0));
        if (distance > FURTHEST) {
            this.bot.actions.walk(-apart.x, -apart.z, false);
        } else if (distance < NEAREST) {
            this.bot.actions.walk(apart.x, apart.z, false);
        } else {
            this.bot.actions.walk(0.0, 0.0, false);
        }
        if (this.bot.getAttackStrengthScale(0.5F) >= 1.0F
            && target.getBoundingBox().distanceToSqr(this.bot.getEyePosition()) <= REACH * REACH) {
            this.bot.actions.hit(target);
        }
    }

    private boolean othersClose(Mob target) {
        return !this.bot.level().getEntitiesOfClass(Mob.class, this.bot.getBoundingBox().inflate(6.0, 3.0, 6.0),
            mob -> mob != target && mob.isAlive() && mob.getTarget() == this.bot
                && !(mob.getVehicle() instanceof AbstractBoat)).isEmpty();
    }

    /** Takes the boat along again once it is empty. True while it is at it. */
    boolean packsUp() {
        if (this.boat != null && (this.bot.tickCount < this.set + 12 || this.boat.getPassengers().isEmpty()
            && !this.bot.level().getEntitiesOfClass(Mob.class, this.bot.getBoundingBox().inflate(10.0),
                mob -> mob.isAlive() && mob.getTarget() == this.bot).isEmpty())) {
            return false; // first things first
        }
        if (this.boat != null && !this.boat.getPassengers().isEmpty()
            && this.boat.getPassengers().stream().noneMatch(Entity::isAlive)) {
            return true; // it is just falling over
        }
        if (this.boat != null && this.boat.isRemoved() && this.lying-- > 0) {
            Vec3 to = this.boat.position().subtract(this.bot.position());
            this.bot.actions.walk(to.x, to.z, false);
            return to.horizontalDistance() > 0.5;
        }
        if (this.boat == null || this.boat.isRemoved() || !this.boat.getPassengers().isEmpty()
            || this.bot.distanceTo(this.boat) > 8.0F || ++this.packing > PACKING) {
            this.boat = null;
            this.packing = 0;
            return false;
        }
        if (this.boat.getBoundingBox().distanceToSqr(this.bot.getEyePosition()) > REACH * REACH) {
            Vec3 to = this.boat.position().subtract(this.bot.position());
            this.bot.actions.lookAt(this.boat.position());
            this.bot.actions.walk(to.x, to.z, false);
        } else if (this.holds() && this.bot.getAttackStrengthScale(0.5F) >= 1.0F) {
            this.bot.actions.walk(0.0, 0.0, false);
            this.bot.actions.lookAt(this.boat.position().add(0.0, 0.3, 0.0));
            this.bot.actions.hit(this.boat);
            this.lying = 30;
        }
        return true;
    }

    private boolean holds() {
        Kit.holdWeapon(this.bot);
        return true;
    }

    private void halt() {
        if (this.path != null) {
            this.path.halt();
            this.path = null;
        }
    }

    void stop() {
        if (this.walk != null) {
            this.walk.halt();
            this.walk = null;
        }
        this.halt();
    }
}
