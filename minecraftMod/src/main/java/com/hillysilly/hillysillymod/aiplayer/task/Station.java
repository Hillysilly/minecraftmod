package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

/**
 * Gets an AI player in front of an open crafting table or furnace: one
 * already nearby, or else one it carries, which it puts down and takes along
 * again afterwards, or else one it remembers from before ({@code Places}).
 */
final class Station {
    enum Status {
        GOING, OPEN, FAILED
    }

    private static final int NEARBY = 12;
    private static final int TRIES = 20;

    private final AiPlayer bot;
    private final Block block;
    private final Class<? extends AbstractContainerMenu> menu;
    private final Set<BlockPos> given = new HashSet<>();
    private @Nullable BlockPos pos;
    private @Nullable PathFollower path;
    private @Nullable CollectTask collecting;
    /** On its way to where there is room to put one down. */
    private @Nullable PathFollower toRoom;
    private boolean moved;
    private boolean placed;
    private int tries;
    private boolean unopened;
    private String problem = "";

    Station(AiPlayer bot, Block block, Class<? extends AbstractContainerMenu> menu) {
        this.bot = bot;
        this.block = block;
        this.menu = menu;
    }

    /** Whether there is one to use: near enough, or carried. */
    static boolean within(AiPlayer bot, Block block) {
        return within(bot, block, Set.of());
    }

    static boolean within(AiPlayer bot, Block block, Set<BlockPos> leaveAlone) {
        return nearest(bot, block, leaveAlone) != null || Kit.find(bot, stack -> stack.is(block.asItem())) >= 0
            || bot.agent().places().nearest(bot, block, leaveAlone) != null;
    }

    /** Those it could not get at, or was told to leave alone. */
    Set<BlockPos> given() {
        return Set.copyOf(this.given);
    }

    /** Not these ones. */
    Station avoiding(Set<BlockPos> others) {
        this.given.addAll(others);
        return this;
    }

    /** Where the one it uses is; null if it has none yet. */
    @Nullable BlockPos pos() {
        return this.pos;
    }

    /** Whether it put it there itself. */
    boolean own() {
        return this.placed;
    }

    String problem() {
        return this.problem;
    }

    /** Until its menu is open. */
    Status tick() {
        if (this.menu.isInstance(this.bot.containerMenu)) {
            if (this.pos != null) {
                this.bot.agent().places().add(this.bot, this.pos, this.bot.level().getBlockState(this.pos));
            }
            return Status.OPEN;
        }
        if (this.pos != null && !this.bot.level().getBlockState(this.pos).is(this.block)) {
            this.pos = null;
            this.placed = false;
        }
        if (this.pos == null) {
            this.pos = nearest(this.bot, this.block, this.given);
            this.path = null;
            if (this.pos == null && Kit.find(this.bot, stack -> stack.is(this.block.asItem())) < 0) {
                this.pos = this.bot.agent().places().nearest(this.bot, this.block, this.given); // one it remembers
            }
            if (this.pos == null) {
                return this.place();
            }
        }
        if (this.path == null) {
            this.path = new PathFollower(this.bot, Goal.sees(this.bot.level(), this.pos,
                Vec3.atCenterOf(this.pos), 4.0),
                this.pos.closerThan(this.bot.blockPosition(), NEARBY + 5.0) ? PathOptions.WALK_ONLY : PathOptions.ANYTHING);
        }
        switch (this.path.tick()) {
            case MOVING -> {
            }
            case FAILED -> {
                this.given.add(this.pos);
                this.pos = null;
                this.placed = false;
            }
            case ARRIVED -> {
                if (++this.tries > TRIES) {
                    if (this.unopened) {
                        return this.fail("it can't open the " + this.name());
                    }
                    this.unopened = true; // another one, then, or its own
                    this.tries = 0;
                    this.given.add(this.pos);
                    this.pos = null;
                    this.placed = false;
                    return Status.GOING;
                }
                if (!click(this.bot, this.pos) && this.tries < TRIES) {
                    this.bot.edgeToCentre(); // it is from the middle of the block that it can be seen
                } else {
                    this.bot.actions.stopAll();
                }
            }
        }
        return Status.GOING;
    }

    /** Closes it, and takes it along if it put it there. True once that is over. */
    boolean packed() {
        if (this.menu.isInstance(this.bot.containerMenu)) {
            this.bot.closeContainer();
        }
        if (this.collecting != null) {
            return this.collecting.tick() != Task.Status.RUNNING;
        }
        if (!this.placed || this.pos == null) {
            return true;
        }
        BlockState state = this.bot.level().getBlockState(this.pos);
        if (state.is(this.block)) {
            return !Kit.canHarvest(this.bot, state) || !this.bot.inReach(this.pos) || !this.bot.dig(this.pos);
        }
        this.bot.actions.stop(ActionPack.Type.ATTACK);
        this.collecting = new CollectTask(this.bot, 5.0, PathOptions.WALK_ONLY);
        return false;
    }

    /** The player may be somewhere else now. */
    void resume() {
        this.path = null;
        this.toRoom = null;

        if (this.collecting != null) {
            this.collecting.resume();
        }
    }

    private Status fail(String why) {
        this.problem = why;
        return Status.FAILED;
    }

    private String name() {
        return ItemFilter.id(this.block.asItem());
    }

    private static @Nullable BlockPos nearest(AiPlayer bot, Block block, Set<BlockPos> not) {
        BlockPos from = bot.blockPosition();
        BlockPos best = null;
        for (BlockPos pos : BlockPos.betweenClosed(from.offset(-NEARBY, -5, -NEARBY), from.offset(NEARBY, 5, NEARBY))) {
            if (bot.level().isLoaded(pos) && bot.level().getBlockState(pos).is(block) && !not.contains(pos)
                && (best == null || pos.distSqr(from) < best.distSqr(from))) {
                best = pos.immutable();
            }
        }
        return best;
    }

    // ---- putting one down ------------------------------------------------------

    private Status place() {
        int slot = Kit.find(this.bot, stack -> stack.is(this.block.asItem()));
        if (slot < 0) {
            return this.fail("it has no " + this.name() + " and there is none it can get to within " + NEARBY
                + " blocks");
        }
        if (this.toRoom != null) {
            PathFollower.Status status = this.toRoom.tick();
            if (status == PathFollower.Status.MOVING) {
                return Status.GOING;
            }
            this.toRoom.halt();
            this.toRoom = null;
        }
        boolean wet = this.bot.isInWater();
        if (!this.bot.onGround() && !wet) {
            return ++this.tries > 200 ? this.fail("there is nowhere to put the " + this.name()) : Status.GOING;
        }
        BlockPos spot = wet ? null : spot(this.bot);
        if (spot == null) {
            if (!this.moved) {
                this.moved = true;
                this.toRoom = new PathFollower(this.bot, room(this.bot.level()), PathOptions.ANYTHING);
                return Status.GOING;
            }
            return this.makeRoom();
        }
        this.bot.actions.stopAll();
        Kit.hold(this.bot, slot);
        if (this.bot.actions.placeAgainst(spot.below(), Direction.UP)
            && this.bot.level().getBlockState(spot).is(this.block)) {
            this.pos = spot;
            this.placed = true;
            this.path = null;
            this.tries = 0;
        } else if (++this.tries > TRIES) {
            return this.fail("it could not put the " + this.name() + " down");
        }
        return Status.GOING;
    }

    /** Anywhere dry with a floor, and a free place beside it to put something down. */
    private static Goal room(ServerLevel level) {
        return new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                BlockPos feet = new BlockPos(x, y, z);
                return free(level, feet) && level.getBlockState(feet.above()).isAir()
                    && Direction.Plane.HORIZONTAL.stream().anyMatch(side -> free(level, feet.relative(side)));
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return 0.0;
            }
        };
    }

    private static boolean free(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).canBeReplaced() && level.getFluidState(pos).isEmpty()
            && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }

    /** Digs into a wall beside it when it is shut in too tightly to put anything down. */
    private Status makeRoom() {
        ServerLevel level = this.bot.level();
        BlockPos feet = PathFollower.feet(this.bot);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos wall = feet.relative(side);
            BlockState state = level.getBlockState(wall);
            if (!state.isAir() && !state.hasBlockEntity() && !Terrain.touchesLava(level, wall)
                && level.getBlockState(wall.below()).isFaceSturdy(level, wall.below(), Direction.UP)
                && this.bot.dig(wall)) {
                return Status.GOING;
            }
        }
        return this.fail("there is nowhere to put the " + this.name());
    }

    /** Somewhere close by with a floor and nothing in it, that it can see; null if there is none. */
    static @Nullable BlockPos spot(AiPlayer bot) {
        ServerLevel level = bot.level();
        BlockPos feet = PathFollower.feet(bot);
        BlockPos best = null;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-3, -1, -3), feet.offset(3, 1, 3))) {
            BlockPos floor = pos.below();
            if (level.getBlockState(pos).canBeReplaced() && level.getFluidState(pos).isEmpty()
                && level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)
                && !level.getBlockState(floor).hasBlockEntity()
                && bot.getEyePosition().distanceTo(Vec3.atBottomCenterOf(pos)) < 4.0
                && level.getEntities((Entity) null, new AABB(pos)).isEmpty()
                && (best == null || pos.distSqr(feet) < best.distSqr(feet)) && seen(bot, pos, floor)) {
                best = pos.immutable();
            }
        }
        return best;
    }

    private static boolean seen(AiPlayer bot, BlockPos pos, BlockPos floor) {
        BlockHitResult hit = bot.level().clip(new ClipContext(bot.getEyePosition(), Vec3.atBottomCenterOf(pos),
            ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, bot));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(floor) || hit.getBlockPos().equals(pos);
    }

    // ---- clicking --------------------------------------------------------------

    /** A right click on the side of this block it can see. */
    static boolean click(AiPlayer bot, BlockPos pos) {
        BlockHitResult hit = bot.level().clip(new ClipContext(bot.getEyePosition(), middle(bot.level(), pos),
            ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, bot));
        return hit.getType() != HitResult.Type.MISS && hit.getBlockPos().equals(pos)
            && bot.actions.click(pos, hit.getDirection(), hit.getLocation());
    }

    /** The middle of what there is of a block: a slab's is lower than a full one's. */
    static Vec3 middle(ServerLevel level, BlockPos pos) {
        var shape = level.getBlockState(pos).getShape(level, pos);
        return shape.isEmpty() ? Vec3.atCenterOf(pos)
            : shape.bounds().getCenter().add(pos.getX(), pos.getY(), pos.getZ());
    }
}
