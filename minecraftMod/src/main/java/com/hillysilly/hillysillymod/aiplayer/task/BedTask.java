package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

/**
 * Puts a bed down. A bed takes two blocks in a row, the far one in the
 * direction it is looking, so where it stands matters as much as where it
 * clicks: it looks for a place near by to do it from.
 */
public final class BedTask extends Task {
    private static final int AROUND = 7;
    private static final int CANDIDATES = 8;
    private static final int CENTRING = 20;

    /** Where to stand, and which way to look. */
    private record Spot(BlockPos feet, Direction way) {
        BlockPos foot() {
            return this.feet.relative(this.way);
        }
    }

    private final ItemFilter bed;
    private final BlockPos near;
    private @Nullable Deque<Spot> spots;
    private @Nullable PathFollower path;
    private int centring;
    /** The foot of it once it stands, and the ticks spent on making it count. */
    private @Nullable BlockPos placed;
    private int using;
    private static final int USING = 40;

    BedTask(AiPlayer bot, ItemFilter bed, @Nullable BlockPos near) {
        super(bot);
        this.bed = bed;
        this.near = near == null ? PathFollower.feet(bot) : near;
    }

    /**
     * By day that is all there is to it; by night it lies down, too. Not in the
     * same tick: it may still be sneaking from getting to the middle of its
     * block, and whoever sneaks with a shield on the arm doesn't use the bed.
     */
    private Status makeHome(BlockPos foot) {
        boolean home = this.bot.getRespawnConfig() != null
            && this.bot.getRespawnConfig().respawnData().pos().closerThan(foot, 3.0);
        if (home) {
            return this.done("the bed is at " + foot.toShortString() + ", and it is where you come back to now");
        }
        this.bot.actions.stopAll();
        if (++this.using > USING) {
            return this.done("the bed is at " + foot.toShortString() + ", but it does NOT count as where you come back to yet: "
                + "use_item on it with no item");
        }
        if (this.using % 5 == 0 && !this.bot.isShiftKeyDown()) {
            this.bot.actions.click(foot, Direction.UP, Vec3.atCenterOf(foot));
        }
        return Status.RUNNING;
    }

    @Override
    public Status tick() {
        if (this.placed != null) {
            return this.makeHome(this.placed);
        }
        int slot = Kit.find(this.bot, this.bed);
        if (slot < 0) {
            return this.failed("it has no " + this.bed);
        }
        if (this.spots == null) {
            this.spots = this.find();
        }
        Spot spot = this.spots.peek();
        if (spot == null) {
            return this.failed("a bed takes two free blocks in a row on solid ground with room to stand at the end of "
                + "them, and there is no such place it can walk to near " + this.near.toShortString()
                + ": dig one, or go into the open");
        }
        if (this.path == null) {
            this.path = new PathFollower(this.bot, Goal.near(spot.feet, 0.0), PathOptions.WALK_ONLY);
            this.centring = 0;
        }
        if (this.centring == 0) {
            PathFollower.Status status = this.path.tick();
            if (status == PathFollower.Status.MOVING) {
                return Status.RUNNING;
            }
            if (status == PathFollower.Status.FAILED) {
                return this.next();
            }
        }
        if (this.centring++ < CENTRING && this.bot.edgeToCentre()) {
            return Status.RUNNING;
        }
        this.bot.actions.stopAll();
        Kit.hold(this.bot, slot);
        BlockPos floor = spot.foot().below();
        this.bot.actions.click(floor, Direction.UP, Vec3.atCenterOf(floor).add(0.0, 0.5, 0.0));
        if (this.bot.level().getBlockState(spot.foot()).is(BlockTags.BEDS)) {
            // Two blocks at once, which the event that records the others does not cover.
            this.bot.agent().places().add(this.bot, spot.foot(), this.bot.level().getBlockState(spot.foot()));
            if (this.bot.level().dimension() != Level.OVERWORLD) {
                return this.done("the bed is at " + spot.foot().toShortString() + ". It EXPLODES when used here");
            }
            this.placed = spot.foot();
            return Status.RUNNING;
        }
        return this.next();
    }

    private Status next() {
        this.spots.poll();
        this.path = null;
        return Status.RUNNING;
    }

    private Deque<Spot> find() {
        List<Spot> found = new ArrayList<>();
        for (BlockPos at : BlockPos.betweenClosed(this.near.offset(-AROUND, -3, -AROUND),
                this.near.offset(AROUND, 3, AROUND))) {
            if (!this.free(at) || !this.free(at.above()) || !this.solid(at.below())) {
                continue;
            }
            for (Direction way : Direction.Plane.HORIZONTAL) {
                BlockPos foot = at.relative(way);
                BlockPos head = foot.relative(way);
                if (this.free(foot) && this.free(foot.above()) && this.solid(foot.below())
                    && this.free(head) && this.free(head.above()) && this.solid(head.below())) {
                    found.add(new Spot(at.immutable(), way));
                }
            }
        }
        BlockPos from = PathFollower.feet(this.bot);
        found.sort(Comparator.comparingDouble(spot -> spot.foot().distSqr(this.near) + 0.1 * spot.feet.distSqr(from)));
        return new ArrayDeque<>(found.subList(0, Math.min(CANDIDATES, found.size())));
    }

    private boolean free(BlockPos pos) {
        ServerLevel level = this.bot.level();
        BlockState state = level.getBlockState(pos);
        return state.canBeReplaced() && state.getFluidState().isEmpty() && !state.is(BlockTags.FIRE);
    }

    private boolean solid(BlockPos pos) {
        ServerLevel level = this.bot.level();
        return level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP);
    }

    @Override
    public @Nullable PathFollower travel() {
        return this.path;
    }

    @Override
    public String describe() {
        return "putting down a bed";
    }

    @Override
    public void stop() {
        if (this.path != null) {
            this.path.halt();
        }
        this.bot.actions.stopAll();
    }
}
