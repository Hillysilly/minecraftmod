package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Walls itself in where it stands: a block on each side of its legs and head,
 * and one on top. In there it eats and heals, and comes out when it is well.
 * What anybody with a stack of cobblestone does rather than run with arrows in
 * their back.
 */
public final class BunkerTask extends Task {
    /** Below this it is worth it. */
    public static final float HURT = 14.0F;
    private static final float WELL = 18.0F;
    /** Only a stomach this full heals. */
    private static final int FED = 18;
    /** Ticks for the walls: about ten blocks, one every four. */
    private static final int BUILD_LIMIT = 100;
    private static final int EACH = 4;
    /** How far an angry one reaches, and how far it gets in a tick. */
    private static final double ARM = 2.0;
    private static final double PACE = 0.12;
    /** Ticks without getting any better before it gives up on that. */
    private static final int NO_BETTER = 200;
    /** Even with nothing to heal by it stays this long, for them to lose interest. */
    private static final int LIE_LOW = 160;
    private static final int LIMIT = 20 * 120;
    /** With one of them waiting outside it stays longer, fed or not: it once came out with 1 health, three blocks from what had driven it in. */
    private static final int BESIEGED = 20 * 300;
    private static final double OUTSIDE = 16.0;

    private final BlockPos feet;
    private boolean closed;
    private int ticks;
    private int inside;
    private float best;
    private int since;
    private @Nullable EatTask eating;
    private @Nullable Direction out;
    private boolean waiting;

    public BunkerTask(AiPlayer bot) {
        super(bot);
        this.feet = bot.blockPosition();
    }

    /** Whether there is time, room and stuff for it, right here. */
    public static boolean suits(AiPlayer bot) {
        if (bot.getHealth() >= HURT || !bot.onGround() || bot.isInWater() || bot.isInLava() || bot.isOnFire()
            || bot.level().dimension() == Level.END || bot.huntedByPlayer()) {
            return false;
        }
        BlockPos feet = bot.blockPosition();
        BlockPos floor = feet.below();
        if (!bot.level().getBlockState(floor).isFaceSturdy(bot.level(), floor, Direction.UP)
            || Kit.throwaways(bot) < open(bot, feet).size() + 1) {
            return false;
        }
        int walls = open(bot, feet).size();
        int biters = 0;
        double closest = Double.MAX_VALUE;
        for (Mob mob : bot.level().getEntitiesOfClass(Mob.class, bot.getBoundingBox().inflate(12.0),
                mob -> mob instanceof Enemy && mob.isAlive() && mob.getTarget() == bot)) {
            // An arrow stops at the first block; what bites has to be further off for there to be time.
            double near = mob instanceof Creeper creeper ? Danger.lit(creeper) ? 8.0 : 5.0 : Danger.shoots(mob) ? 1.8 : 3.0;
            // Endermen are there before the walls are up. Standing up to them went better: 16 of 16 lived, against 11 of 16 with walls.
            if (mob instanceof EnderMan || bot.distanceTo(mob) < near) {
                return false; // that one would be in the way, or has to be dealt with first
            }
            if (!Danger.shoots(mob)) {
                biters++;
                closest = Math.min(closest, bot.distanceTo(mob));
            }
        }
        // One of them the first wall keeps out. Of several, one comes round the side while the others are still to be built.
        return biters < 2 || closest > ARM + walls * EACH * PACE;
    }

    /** What still has to be closed. */
    private static List<BlockPos> open(AiPlayer bot, BlockPos feet) {
        List<BlockPos> open = new ArrayList<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            for (int up = 0; up <= 1; up++) {
                BlockPos pos = feet.relative(side).above(up);
                if (!shuts(bot, pos)) {
                    open.add(pos);
                }
            }
        }
        if (!shuts(bot, feet.above(2))) {
            open.add(feet.above(2));
        }
        return open;
    }

    private static boolean shuts(AiPlayer bot, BlockPos pos) {
        BlockState state = bot.level().getBlockState(pos);
        return state.isCollisionShapeFullBlock(bot.level(), pos);
    }

    @Override
    public Status tick() {
        if (++this.ticks > (this.closed && this.out == null && this.besieged() ? BESIEGED : LIMIT)) {
            return this.leave("it has been in here long enough");
        }
        if (this.out != null) {
            return this.breakOut();
        }
        if (!this.bot.blockPosition().equals(this.feet)) {
            return this.failed("it was pushed out of its walls");
        }
        return this.closed ? this.heal() : this.build();
    }

    private Status build() {
        List<BlockPos> open = open(this.bot, this.feet);
        if (open.isEmpty()) {
            this.closed = true;
            this.bot.actions.stopAll();
            return Status.RUNNING;
        }
        if (this.ticks > BUILD_LIMIT) {
            return this.failed("it could not get its walls up in time");
        }
        if (this.bot.hurtTime > 0 && this.bot.getLastDamageSource() != null
            && this.bot.getLastDamageSource().getDirectEntity() instanceof Mob) {
            return this.failed("they are at it before the walls are up, so it has to fight"); // it once stood there building until it was dead
        }
        double dx = this.feet.getX() + 0.5 - this.bot.getX();
        double dz = this.feet.getZ() + 0.5 - this.bot.getZ();
        if (Math.max(Math.abs(dx), Math.abs(dz)) > 0.19) { // it is in the way of a wall itself
            this.bot.actions.setSneaking(true);
            this.bot.actions.walk(dx, dz, false);
            return Status.RUNNING;
        }
        this.bot.actions.stopAll();
        if (this.ticks % EACH != 0 || !Kit.holdThrowaway(this.bot)) {
            return Kit.throwaways(this.bot) == 0 ? this.failed("it ran out of blocks") : Status.RUNNING;
        }
        // Where the nearest of them is first; from the ground up, or there is nothing to put the upper ones on.
        Mob foe = this.bot.level().getEntitiesOfClass(Mob.class, this.bot.getBoundingBox().inflate(24.0),
                mob -> mob instanceof Enemy && mob.isAlive() && mob.getTarget() == this.bot)
            .stream().min(Comparator.comparingDouble(this.bot::distanceToSqr)).orElse(null);
        open.sort(Comparator.comparingDouble(pos -> foe == null ? 0.0
            : pos.distToCenterSqr(foe.getX(), pos.getY() + 0.5, foe.getZ())));
        for (BlockPos pos : open) {
            if (this.put(pos)) {
                return Status.RUNNING;
            }
        }
        // Only the lid is left, with nothing beside it: one more on top of a wall holds it.
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (this.put(this.feet.relative(side).above(2))) {
                return Status.RUNNING;
            }
        }
        return Status.RUNNING;
    }

    private boolean put(BlockPos pos) {
        if (!this.bot.level().getBlockState(pos).canBeReplaced()
            || !this.bot.level().getEntities(this.bot, new AABB(pos)).isEmpty()) {
            return false;
        }
        for (Direction side : Direction.values()) {
            BlockPos beside = pos.relative(side);
            if (this.bot.level().getBlockState(beside).isFaceSturdy(this.bot.level(), beside, side.getOpposite())
                && this.bot.actions.placeAgainst(beside, side.getOpposite())) {
                return true;
            }
        }
        return false;
    }

    private Status heal() {
        this.inside++;
        if (this.inside % 20 == 0 && !open(this.bot, this.feet).isEmpty()) {
            this.closed = false; // something made a hole in it
            this.ticks = 0;
            this.stopEating();
            return Status.RUNNING;
        }
        if (this.eating != null) {
            if (this.eating.tick() == Status.RUNNING) {
                return Status.RUNNING;
            }
            this.stopEating();
        }
        int food = this.bot.getFoodData().getFoodLevel();
        if (food < 20 && Kit.foodSlot(this.bot) >= 0 && (food < FED || this.bot.getHealth() < WELL)) {
            this.eating = new EatTask(this.bot);
            return Status.RUNNING;
        }
        if (this.bot.getHealth() > this.best) {
            this.best = this.bot.getHealth();
            this.since = 0;
        }
        this.since++;
        if (this.bot.getHealth() >= WELL) {
            return this.leave("it is well again");
        }
        if (this.besieged()) {
            return Status.RUNNING;
        }
        if (food < FED && this.inside > LIE_LOW) {
            return this.leave("it has nothing to eat, and heals on a full stomach only"
                + (Kit.count(this.bot, stack -> stack.has(DataComponents.FOOD)) > 0 ? " (what it has is not fit to eat)" : ""));
        }
        return this.since > NO_BETTER ? this.leave("it is not getting any better") : Status.RUNNING;
    }

    /** Whether it is too hurt to meet what is still waiting for it out there. */
    private boolean besieged() {
        if (this.bot.getHealth() >= HURT) {
            return false;
        }
        if (this.inside % 20 == 0) {
            this.waiting = !this.bot.level().getEntitiesOfClass(Mob.class, this.bot.getBoundingBox().inflate(OUTSIDE),
                mob -> mob instanceof Enemy && mob.isAlive() && mob.getTarget() == this.bot).isEmpty();
        }
        return this.waiting;
    }

    /**
     * Walled in, hurt, and with nothing that would heal it: waiting changes nothing. Whether to wait for them to lose
     * interest or to dig its way out is for whoever gives the orders. It once sat there with 2 health for ten
     * minutes, and turned down every one of them.
     */
    public boolean hopeless() {
        return this.closed && this.out == null && this.eating == null && this.bot.getHealth() < WELL
            && this.bot.getFoodData().getFoodLevel() < FED && Kit.foodSlot(this.bot) < 0;
    }

    private void stopEating() {
        if (this.eating != null) {
            this.eating.stop();
            this.eating = null;
            this.bot.actions.stopAll();
        }
    }

    /** Opens the side away from them. */
    private Status leave(String why) {
        this.stopEating();
        this.why = why;
        List<Mob> foes = this.bot.level().getEntitiesOfClass(Mob.class, this.bot.getBoundingBox().inflate(16.0),
            mob -> mob instanceof Enemy && mob.isAlive());
        this.out = Direction.Plane.HORIZONTAL.stream()
            .filter(side -> this.bot.level().getBlockState(this.feet.relative(side)).getDestroySpeed(this.bot.level(),
                this.feet.relative(side)) >= 0.0F)
            .max(Comparator.comparingDouble(side -> foes.stream().mapToDouble(mob -> mob.position()
                .distanceTo(net.minecraft.world.phys.Vec3.atCenterOf(this.feet.relative(side, 2)))).min().orElse(0.0))).orElse(Direction.NORTH);
        this.ticks = 0;
        return Status.RUNNING;
    }

    private String why = "";

    private Status breakOut() {
        for (BlockPos pos : List.of(this.feet.relative(this.out).above(), this.feet.relative(this.out))) {
            if (shuts(this.bot, pos)) {
                if (this.ticks > 1200 || !this.bot.dig(pos)) {
                    return this.failed(this.why + ", but it can't get its wall open again");
                }
                return Status.RUNNING;
            }
        }
        return this.done(String.format(java.util.Locale.ROOT, "%s: out again with %.0f health", this.why, this.bot.getHealth()));
    }

    @Override
    public void stop() {
        this.stopEating();
        this.bot.actions.stopAll();
        super.stop();
    }

    @Override
    public String describe() {
        return this.out != null ? "coming out of its walls"
            : this.hopeless() ? "walled in with nothing to eat, so it does not heal in here; the next order takes it out (a tunnel dug away from them, goto)"
            : this.closed ? "walled in, eating and healing; orders wait until it comes out" : "walling itself in to heal; orders wait until then";
    }
}
