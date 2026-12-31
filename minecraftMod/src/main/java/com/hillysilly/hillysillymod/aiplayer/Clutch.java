package com.hillysilly.hillysillymod.aiplayer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LiquidBlockContainer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.function.Predicate;

/**
 * Breaks a fall that would hurt, at the last moment, with whatever it carries:
 * a bucket of water (not in the Nether), a slime block, a boat to land in, or
 * a hay bale. Water and boat come along again afterwards. A person needs luck
 * for this; for a body that thinks every tick it is only a matter of looking
 * down in time.
 */
final class Clutch {
    /** Damage worth it, unless less would already kill. */
    private static final double HURTS = 4.0;
    /** Blocks one falls without harm. */
    private static final double FREE = 3.0;
    private static final int DEEPEST = 80;
    /** Half a boat, and a little. */
    private static final double WIDE = 0.7;
    /** Ticks to get the water or the boat back. */
    private static final int AFTER = 100;

    private final AiPlayer bot;
    private @Nullable BlockPos water;
    private @Nullable AbstractBoat boat;
    private int after;
    /** Ticks left to pick the boat up. */
    private int dropped;
    /** Whether it is on its way down to the last thing it put there. */
    private boolean ready;

    Clutch(AiPlayer bot) {
        this.bot = bot;
    }

    void tick() {
        if (this.bot.getVehicle() instanceof AbstractBoat under && under == this.boat) {
            if (this.boat.onGround() || this.boat.isInWater()) {
                this.bot.actions.dismount();
            }
            return;
        }
        if (this.bot.onGround() || this.bot.isInWater()) {
            this.ready = false;
            this.takeBack();
            return;
        }
        if (this.ready || this.bot.isPassenger() || this.bot.isInLava() || this.bot.getDeltaMovement().y > -0.5) {
            return;
        }
        BlockPos floor = this.floor();
        if (floor == null) {
            return;
        }
        double top = floor.getY() + this.height(floor);
        double damage = this.bot.fallDistance + this.bot.getY() - top - FREE;
        if (damage < HURTS && damage < this.bot.getHealth() - 1.0F) {
            return;
        }
        Vec3 land = new Vec3(Mth.clamp(this.bot.getX(), floor.getX() + 0.1, floor.getX() + 0.9), top,
            Mth.clamp(this.bot.getZ(), floor.getZ() + 0.1, floor.getZ() + 0.9));
        if (this.bot.getEyePosition().distanceTo(land) > this.bot.blockInteractionRange() - 0.05) {
            return;
        }
        String with = this.put(floor, land);
        if (with != null) {
            this.ready = true;
            this.after = 0;
            this.bot.agent().event("Broke a fall of " + Math.round(this.bot.fallDistance + this.bot.getY() - top) + " blocks with " + with);
        }
    }

    /** Whether it carries anything to land on. */
    boolean softens() {
        return Kit.find(this.bot, stack -> stack.is(ItemTags.BOATS) || stack.is(Items.SLIME_BLOCK) || stack.is(Items.HAY_BLOCK)
            || stack.is(Items.WATER_BUCKET) && this.bot.level().dimension() != Level.NETHER) >= 0;
    }

    /** What it did it with; null if it has nothing that works here. */
    private @Nullable String put(BlockPos floor, Vec3 land) {
        BlockState ground = this.bot.level().getBlockState(floor);
        // Water goes into a slab or into leaves, not on top of them.
        if (this.bot.level().dimension() != Level.NETHER && !(ground.getBlock() instanceof LiquidBlockContainer)
            && this.holds(stack -> stack.is(Items.WATER_BUCKET))) {
            this.bot.actions.lookAt(land);
            if (this.bot.actions.useHeld()) {
                this.water = floor.above();
                return "a bucket of water";
            }
        }
        if (this.holds(stack -> stack.is(Items.SLIME_BLOCK)) && this.bot.actions.placeAgainst(floor, Direction.UP)) {
            this.bot.actions.setSneaking(false);
            return "a slime block";
        }
        if (this.holds(stack -> stack.is(ItemTags.BOATS))) {
            this.bot.actions.lookAt(this.room(land));
            if (this.bot.actions.useHeld()) {
                for (Entity entity : this.bot.level().getEntities(this.bot, new AABB(floor.above()).inflate(1.5),
                        entity -> entity instanceof AbstractBoat && entity.getPassengers().isEmpty())) {
                    if (this.bot.startRiding(entity, true, true)) {
                        this.boat = (AbstractBoat) entity;
                        return "a boat";
                    }
                }
            }
        }
        if (this.holds(stack -> stack.is(Items.HAY_BLOCK)) && this.bot.actions.placeAgainst(floor, Direction.UP)) {
            return "a hay bale";
        }
        return null;
    }

    /** The nearest spot beside there that a boat fits on: mostly one falls along a wall, and right beside that it doesn't. */
    private Vec3 room(Vec3 land) {
        for (double off : new double[] {0.0, 0.3, 0.6, 0.9}) {
            for (int turn = 0; turn < (off == 0.0 ? 1 : 8); turn++) {
                Vec3 spot = land.add(off * Math.cos(turn * Math.PI / 4.0), 0.0, off * Math.sin(turn * Math.PI / 4.0));
                if (this.bot.getEyePosition().distanceTo(spot) < this.bot.blockInteractionRange()
                    && this.bot.level().noCollision(this.bot, new AABB(spot.x - WIDE, spot.y + 0.01, spot.z - WIDE,
                        spot.x + WIDE, spot.y + 0.57, spot.z + WIDE))
                    && !this.bot.level().getBlockState(BlockPos.containing(spot.x, spot.y - 0.01, spot.z)).isAir()) {
                    return spot;
                }
            }
        }
        return land;
    }

    private boolean holds(Predicate<ItemStack> what) {
        int slot = Kit.find(this.bot, what);
        return slot >= 0 && Kit.hold(this.bot, slot);
    }

    /** The highest block under any corner of its body; null if there is none, or something wet or hot comes first. */
    private @Nullable BlockPos floor() {
        AABB box = this.bot.getBoundingBox().move(this.bot.getDeltaMovement().horizontal());
        BlockPos best = null;
        for (double x : new double[] {box.minX, box.maxX}) {
            for (double z : new double[] {box.minZ, box.maxZ}) {
                for (int down = 0; down < DEEPEST; down++) {
                    BlockPos pos = BlockPos.containing(x, this.bot.getY() - 0.01 - down, z);
                    if (!this.bot.level().getFluidState(pos).isEmpty()) {
                        if (this.bot.level().getFluidState(pos).is(FluidTags.WATER)) {
                            return null; // soft enough
                        }
                        break;
                    }
                    if (!this.bot.level().getBlockState(pos).getCollisionShape(this.bot.level(), pos).isEmpty()) {
                        if (best == null || pos.getY() > best.getY()) {
                            best = pos;
                        }
                        break;
                    }
                }
            }
        }
        return best;
    }

    private double height(BlockPos pos) {
        return this.bot.level().getBlockState(pos).getCollisionShape(this.bot.level(), pos).max(Direction.Axis.Y);
    }

    private void takeBack() {
        if (this.water == null && this.boat == null) {
            return;
        }
        if (++this.after > AFTER) {
            this.water = null;
            this.boat = null;
            return;
        }
        if (this.water != null && this.after >= 3) {
            if (!this.bot.level().getFluidState(this.water).isSource()) {
                this.water = null;
            } else if (this.holds(stack -> stack.is(Items.BUCKET))) {
                this.bot.actions.lookAt(Vec3.atCenterOf(this.water));
                this.bot.actions.useHeld();
            }
        }
        if (this.boat != null) {
            Vec3 to = this.boat.position().subtract(this.bot.position());
            if (this.boat.isRemoved()) {
                // It lies there as an item now, a step away.
                if (this.dropped-- <= 0 || to.horizontalDistance() < 0.4) {
                    this.boat = null;
                    this.bot.actions.walk(0.0, 0.0, false);
                } else {
                    this.bot.actions.walk(to.x, to.z, false);
                }
            } else {
                // A boat mends by itself, so it takes blows in quick succession, or a good one.
                this.dropped = 25;
                Kit.holdWeapon(this.bot);
                if (this.bot.getAttackStrengthScale(0.5F) >= 1.0F) {
                    this.bot.actions.lookAt(this.boat.position().add(0.0, 0.3, 0.0));
                    this.bot.actions.hit(this.boat);
                }
            }
        }
    }
}
