package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;

import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

/**
 * Walks over everything lying about nearby. It waits for what is still falling, and if it may dig, it digs its way to
 * what lies in a hole it can't reach into.
 */
public final class CollectTask extends Task {
    private static final int LIMIT = 1200;
    /** Ticks standing on something that won't be picked up before leaving it. */
    private static final int PATIENCE = 30;
    /** Ticks a thing is given to come to rest. */
    private static final int FALLING = 40;
    /** Further below or above than this is not at hand. */
    private static final double LEVEL = 2.5;

    private final double radius;
    private final PathOptions options;
    /** What it can't get to. */
    private Set<Integer> given = new HashSet<>();
    /** Whether it sneaks, for the drop beside it. */
    private boolean careful;
    private int limit = LIMIT;
    private boolean atHand;
    /** On the way to the very block it lies in. */
    private boolean closer;
    private BlockPos aimed = BlockPos.ZERO;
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

    /** Gives up after this many ticks. */
    public CollectTask atMost(int ticks) {
        this.limit = ticks;
        return this;
    }

    /**
     * Only what it can see and just walk over to, for in between other things.
     *
     * @param given what it couldn't get to before, and adds to
     */
    public CollectTask atHand(Set<Integer> given) {
        this.atHand = true;
        this.given = given;
        return this;
    }

    @Override
    public Status tick() {
        if (this.target != null && !this.target.isAlive()) {
            this.collected++;
            this.target = null;
        }
        if (this.target == null) {
            this.standUp();
            if (this.bot.getInventory().getFreeSlot() < 0 && this.lying().anyMatch(CollectTask::good)) {
                Kit.tidy(this.bot, stack -> false);
            }
            List<Entity> things = this.things();
            if (things.isEmpty() || ++this.ticks > this.limit) {
                this.bot.actions.walk(0.0, 0.0, false);
                return this.done("picked up " + this.collected + " stack(s)" + this.left());
            }
            this.target = things.stream().filter(CollectTask::rests)
                .min(Comparator.comparing((Entity thing) -> !(thing instanceof ItemEntity item && good(item)))
                    .thenComparingDouble(this.bot::distanceToSqr)).orElse(null);
            if (this.target == null) {
                this.bot.actions.walk(0.0, 0.0, false);
                return Status.RUNNING; // on its way down
            }
            this.approach(false);
        } else if (++this.ticks > this.limit) {
            this.target = null;
            return Status.RUNNING;
        } else if (this.target.blockPosition().distManhattan(this.aimed) > 1) {
            this.approach(false); // it fell, or a stream took it along
        }
        PathFollower.Status status = this.path.tick();
        boolean stuck = status == PathFollower.Status.FAILED
            || status == PathFollower.Status.ARRIVED && ++this.waited > PATIENCE;
        if (stuck && this.target instanceof ItemEntity item && !this.fits(item)) {
            this.target = null; // something it walked over took the last slot: make room again
        } else if (stuck && !this.closer && this.options.mayBreak() && !this.deadly()) {
            this.approach(true);
        } else if (stuck || status == PathFollower.Status.ARRIVED && this.deadly()) {
            this.given.add(this.target.getId());
            this.target = null;
        } else if (status == PathFollower.Status.ARRIVED) {
            // The last step, onto the thing itself. Sneaking doesn't go over an edge.
            this.careful = this.brink();
            this.bot.actions.setSneaking(this.careful);
            this.bot.actions.turnTo(this.target.position(), ActionPack.Turn.EASY);
            this.bot.actions.walk(this.target.getX() - this.bot.getX(), this.target.getZ() - this.bot.getZ(), false);
        }
        return Status.RUNNING;
    }

    int collected() {
        return this.collected;
    }

    private void approach(boolean closer) {
        this.closer = closer;
        this.waited = 0;
        this.aimed = this.target.blockPosition();
        this.path = new PathFollower(this.bot, Goal.near(this.aimed, closer ? 0.0 : 1.0), this.options);
    }

    /** What it goes for first, before the slots are full of rubble. */
    private static boolean good(ItemEntity item) {
        return Kit.isGood(item.getItem());
    }

    /** All that lies about, whether it has room for it or not, but for what it threw out. */
    private Stream<ItemEntity> lying() {
        return this.bot.level().getEntitiesOfClass(ItemEntity.class, this.bot.getBoundingBox().inflate(this.radius),
            item -> item.isAlive() && !this.given.contains(item.getId()) && !this.bot.threwOut(item)
                && !Kit.isSurplus(this.bot, item.getItem())).stream();
    }

    private static boolean rests(Entity thing) {
        return thing.onGround() || thing.isInWater() || thing.tickCount > FALLING;
    }

    /** What it had to leave, for the report. */
    private String left() {
        if (this.atHand) {
            return "";
        }
        this.given.clear();
        Set<String> left = new TreeSet<>();
        this.things().forEach(thing -> {
            if (thing instanceof ItemEntity item) {
                left.add(item.getItem().getCount() + " " + ItemFilter.id(item.getItem().getItem())
                    + " at " + item.blockPosition().toShortString());
            }
        });
        String unreached = left.isEmpty() ? "" : ", could not get to " + String.join(" or ", left.stream().limit(4).toList());
        List<String> over = this.bot.getInventory().getFreeSlot() >= 0 ? List.of() : this.lying()
            .filter(item -> !this.fits(item)).sorted(Comparator.comparing(item -> !good(item)))
            .map(item -> ItemFilter.id(item.getItem().getItem())).distinct().limit(8).toList();
        String thrown = this.bot.level().getEntitiesOfClass(ItemEntity.class, this.bot.getBoundingBox().inflate(this.radius),
            item -> item.isAlive() && this.bot.threwOut(item)).stream().map(item -> ItemFilter.describe(item.getItem())).distinct().limit(6)
            .collect(java.util.stream.Collectors.joining(", "));
        unreached += thrown.isEmpty() ? "" : ", left what you threw away yourself: " + thrown + " (back: an item id takes that up again)";
        return unreached + (over.isEmpty() ? "" : ", HAD NO ROOM for " + String.join(", ", over)
            + ": " + Kit.full(this.bot) + ". Drop some of that and collect_items again");
    }

    /** Whether the ground falls away right beside it, further than one can drop unhurt. */
    private boolean brink() {
        BlockPos feet = PathFollower.feet(this.bot);
        for (BlockPos beside : BlockPos.betweenClosed(feet.offset(-1, 0, -1), feet.offset(1, 0, 1))) {
            boolean floor = false;
            for (int down = 0; down <= 4 && !floor; down++) {
                BlockPos pos = beside.below(down);
                floor = !this.bot.level().getBlockState(pos).getCollisionShape(this.bot.level(), pos).isEmpty()
                    || !this.bot.level().getFluidState(pos).isEmpty();
            }
            if (!floor) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void stop() {
        this.standUp();
        super.stop();
    }

    private void standUp() {
        if (this.careful) {
            this.careful = false;
            this.bot.actions.setSneaking(false);
        }
    }

    /** The last step is a straight line, not a path, so it isn't taken anywhere near lava. */
    private boolean deadly() {
        return Terrain.lavaBeside(this.bot.level(), this.target.blockPosition())
            || Terrain.lavaBeside(this.bot.level(), PathFollower.feet(this.bot));
    }

    private List<Entity> things() {
        return this.bot.level().getEntitiesOfClass(Entity.class, this.bot.getBoundingBox().inflate(this.radius),
                thing -> thing.isAlive() && !this.given.contains(thing.getId())
                    && (!this.atHand || this.isAtHand(thing))
                    && (thing instanceof ItemEntity item && this.fits(item) || thing instanceof AbstractArrow arrow
                        && arrow.pickup == AbstractArrow.Pickup.ALLOWED && arrow.getOwner() == this.bot
                        && arrow.getDeltaMovement().lengthSqr() < 0.01));
    }

    private boolean isAtHand(Entity thing) {
        if (!rests(thing)) {
            return true;
        }
        if (Math.abs(thing.getY() - this.bot.getY()) > LEVEL || !this.bot.hasLineOfSight(thing)) {
            return false;
        }
        // Within its grasp already: that takes no walking, only the half second before anything can be picked up.
        return !(thing instanceof ItemEntity item && item.hasPickUpDelay()
            && this.bot.getBoundingBox().inflate(0.8, 0.4, 0.8).intersects(thing.getBoundingBox()));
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
