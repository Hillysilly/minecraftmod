package com.hillysilly.hillysillymod.aiplayer.path;

import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.ClipContext;
import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Step.Move;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Walks an AI player to a {@link Goal}: searches for a path, plays it out on
 * the {@link ActionPack} one move at a time, and searches again when the path
 * runs out, the goal moves, or it ends up somewhere the path doesn't go.
 *
 * <p>Monsters push it aside as it walks ({@link Foes#push}), every tick, unless
 * that would take it near lava or a deep drop. When one is in the way of the
 * path itself, a short search finds a way round and back onto the path, while
 * it walks on. When there is none, it is {@link #blocked}, which is for whoever
 * sent it to do something about.
 */
public final class PathFollower {
    public enum Status {
        MOVING, ARRIVED, FAILED
    }

    /** Positions searched a tick. */
    private static final int BUDGET = 1500;
    /** Ticks one move may take, mining aside, before it is stuck. */
    private static final int MOVE_LIMIT = 60;
    /** So far below the open counts as under ground, and so far up it may go to stay there. */
    private static final int DEEP = 10;
    private static final int HEADWAY = 8;
    /** Searches in a row that get it nowhere before it gives up. */
    private static final int MAX_FAILURES = 3;
    /** Ticks without getting anywhere new, mining aside, before it gives up. */
    /** So long it waits for a cloud to go. */
    private static final int HELD = 300;
    private static final int GOING_NOWHERE = 300;
    private static final int MAX_BEEN = 400;

    private static final int FEW_BLOCKS = 32;
    /** Steps it looks ahead for a corner to cut. */
    private static final int AHEAD = 10;
    /** Blocks of clear run it takes to jump along the way, and food, since jumping costs four times as much. */
    private static final double RUN_UP = 6.0;
    private static final int WELL_FED = 18;
    /** Steps ahead it looks for monsters, and past the last of them that it gets back on the path. */
    private static final int WARY = 16;
    private static final int BEYOND = 6;
    /** Ticks between two searches for a way round, and the positions one may look at. */
    private static final int ASIDE_EVERY = 10;
    private static final int ASIDE_NODES = 4000;
    /** Distances ahead at which it looks what it is being pushed into: a body's width, and as far as it slides. */
    private static final double[] FEELERS = {0.6, 1.2, 1.9};
    /** Ticks of being pushed without getting nearer: stuck, and then stuck for good unless it stops minding them. */
    private static final int STUCK = 60;
    private static final int STUCK_FAST = 120;
    /** This near to where it is going, in blocks, it is as good as there. */
    private static final double THERE = 8.0;

    private final AiPlayer bot;

    private final PathOptions options;
    private Goal goal;

    private @Nullable Pathfinder search;
    /** A path out into the open from one place under ground to another, while it looks for one that stays down. */
    private Pathfinder.@Nullable Path out;
    private List<Step> steps = List.of();
    private int index;
    /** With more health than this it may take a small fall to get somewhere. */
    private static final float WELL = 14.0F;
    private int moveTicks;
    private int failures;
    /** The least {@link Goal#heuristic} seen, to tell progress from pacing about. */
    private double closest = Double.MAX_VALUE;
    private String problem = "";
    /** The step it can walk straight to, and how far that is; -1 while it has to follow them one by one. */
    private int direct = -1;
    private double clear;
    /** Beside a deadly drop, where it looks exactly where it goes. */
    private boolean careful;
    private BlockPos lookedFrom = BlockPos.ZERO;

    /** Off for walking up to a monster on purpose. */
    private boolean wary = true;
    private Foes foes = Foes.NONE;
    /** Looking for a way round, and the step that leads back to; -1 when it is for a whole new path. */
    private @Nullable Pathfinder aside;
    private int rejoin;
    private int nextAside;
    /** What stands in the way, there being no way round it. */
    private @Nullable Mob blocker;
    /** Whether this move can go a little to one side. */
    private boolean bends;
    private int pushedAt = -1000;
    private int walkedAt = -1000;
    /** Ticks it has been pushed about since it last got nearer, and how near that was. */
    private int stalled;
    private double nearest = Double.MAX_VALUE;
    private int unafraidUntil;
    private boolean gaveUp;
    /** What went wrong before, so as not to try the very same thing again: blocks it couldn't break, places it got stuck. */
    private final Set<BlockPos> hopeless = new HashSet<>();
    private final Set<BlockPos> shunned = new HashSet<>();
    private final Set<BlockPos> been = new HashSet<>();
    private int nowhere;
    /** The door it opened last, and ticks it has stood before one. */
    private @Nullable BlockPos opened;
    private int doorTicks;
    private final Swimmer swimmer;
    /** Out of breath: any way to the air will do, however long it takes. */
    private boolean gasping;

    public PathFollower(AiPlayer bot, Goal goal, PathOptions options) {
        this.bot = bot;
        this.goal = goal;
        this.options = options;
        this.swimmer = new Swimmer(bot);
    }

    /** Looks for ways that take longer than the air it has: there may be no other. */
    public PathFollower gasping() {
        this.gasping = true;
        return this;
    }

    /** Doesn't mind monsters: it is on its way to one, or has worse to get away from. */
    public PathFollower bold() {
        this.wary = false;
        return this;
    }

    /** A new place to go, walking on the old way until it knows the new one. */
    public void redirect(Goal goal) {
        if (this.index >= this.steps.size() || !this.bot.onGround()) {
            this.retarget(goal);
            return;
        }
        this.goal = goal;
        this.closest = Double.MAX_VALUE;
        this.nearest = Double.MAX_VALUE;
        this.failures = 0;
        this.aside = this.search(feet(this.bot), goal, this.options).atMost(2 * ASIDE_NODES);
        this.rejoin = -1;
    }

    /** A new place to go. */
    public void retarget(Goal goal) {
        this.goal = goal;
        this.closest = Double.MAX_VALUE;
        this.nearest = Double.MAX_VALUE;
        this.failures = 0;
        this.fresh();
        this.replan();
    }

    private void fresh() {
        this.hopeless.clear();
        this.shunned.clear();
        this.been.clear();
        this.nowhere = 0;
    }

    /** Forgets the path, e.g. after something else has been moving the player. */
    public void replan() {
        this.search = null;
        this.steps = List.of();
        this.index = 0;
        this.moveTicks = 0;
        this.direct = -1;
        this.aside = null;
        this.blocker = null;
    }

    /** Ends in failure, for this reason. */
    public void giveUp(String why) {
        this.problem = why;
        this.gaveUp = true;
    }

    /** Whether it is on the move and keeping clear of monsters by itself, rather than digging, building or searching. */
    public boolean dodges() {
        return this.wary && this.bot.tickCount - this.walkedAt < 8;
    }

    /** Whether monsters keep it from getting any further. */
    public boolean blocked() {
        return this.wary && (this.stalled > STUCK
            || this.blocker != null && this.blocker.isAlive() && this.bot.distanceTo(this.blocker) < 5.0F);
    }

    /** Whether the only way there was found to be leads into a monster, near or far. */
    public boolean leadsIntoOne() {
        return this.blocker != null && this.blocker.isAlive();
    }

    /** Starts over from here, wherever that is by now: how near it once was doesn't count any more. */
    public void restart() {
        this.closest = Double.MAX_VALUE;
        this.failures = 0;
        this.fresh();
        this.replan();
        this.unblock();
    }

    /** Who does; null if it is nobody in particular. */
    public @Nullable Mob blocker() {
        return this.blocker != null && this.blocker.isAlive() ? this.blocker : this.foes.nearest(this.bot, 8.0);
    }

    /** Has it try again from here, after somebody has dealt with what blocked it. */
    public void unblock() {
        this.stalled = 0;
        this.nearest = Double.MAX_VALUE;
        this.blocker = null;
    }

    /** Whether it is about where it is going. */
    public boolean nearlyThere() {
        BlockPos feet = feet(this.bot);
        return this.goal.heuristic(feet.getX(), feet.getY(), feet.getZ()) <= THERE * Goal.TICKS_PER_BLOCK;
    }

    /** The nearest monster in sight within so many blocks. */
    public @Nullable Mob company(double range) {
        return this.foes.nearest(this.bot, range);
    }

    /** Why it failed. */
    /**
     * How far along it is, for whoever watches the coordinates and wonders: the way often leads away from the goal first, and
     * digging by hand looks like standing still.
     */
    public String progress() {
        int left = this.steps.size() - this.index;
        if (left <= 0) {
            return "";
        }
        BlockPos here = feet(this.bot);
        BlockPos end = this.steps.get(this.steps.size() - 1).to();
        int digs = 0;
        BlockPos away = null;
        for (int i = this.index; i < this.steps.size(); i++) {
            Step step = this.steps.get(i);
            for (BlockPos pos : step.clearance()) {
                BlockState state = this.bot.level().getBlockState(pos);
                digs += state.blocksMotion() && !Terrain.shutByHand(state) ? 1 : 0;
            }
            if (step.to().distSqr(end) > here.distSqr(end) + 100.0 && (away == null || step.to().distSqr(end) > away.distSqr(end))) {
                away = step.to();
            }
        }
        return left + " steps to go" + (digs > 0 ? ", " + digs + " blocks of them to dig" : "")
            + (away == null ? "" : ", on a worked-out way that leads away from the goal first, round by " + away.toShortString()
                + ": that is right, let it go on");
    }

    public String problem() {
        return this.problem;
    }

    /** The block its feet are in, taking the likes of farmland for the full block it nearly is. */
    public static BlockPos feet(AiPlayer bot) {
        return BlockPos.containing(bot.getX(), bot.getY() + 0.2, bot.getZ());
    }

    public Status tick() {
        if (this.gaveUp) {
            this.halt();
            return Status.FAILED;
        }
        this.bot.onPath();
        BlockPos feet = feet(this.bot);
        boolean settled = this.bot.onGround() || this.bot.isInWater();
        if (settled && this.goal.reached(feet.getX(), feet.getY(), feet.getZ())) {
            this.halt();
            return Status.ARRIVED;
        }
        this.lookOut(feet);
        if (this.been.size() >= MAX_BEEN) {
            this.been.clear();
        }
        if (this.been.add(feet)) {
            this.nowhere = 0;
        } else if (++this.nowhere > GOING_NOWHERE && !this.pushed()) {
            this.halt();
            this.problem = (this.problem.isEmpty() ? "" : this.problem + "; ") + "it got nowhere for "
                + GOING_NOWHERE / 20 + " seconds" + (this.bot.isInWater() ? ", in water" : "");
            return Status.FAILED;
        }
        if (this.index >= this.steps.size()) {
            return this.plan(feet, settled);
        }

        this.advance(feet, settled);
        if (this.index < this.steps.size()) {
            this.goRound(feet, settled);
        }
        if (this.index >= this.steps.size()) {
            return Status.MOVING;
        }
        if (settled && this.beforeCloud()) {
            return Status.MOVING;
        }
        this.cutCorners(feet);
        Step step = this.steps.get(this.index);
        if (this.bot.isInWater()) {
            this.swimmer.reckon(this.steps, this.index, this.moveTicks);
        }
        if (this.careful && this.floorGone(step)) {
            this.halt();
            this.again("the floor ahead is gone");
        } else if (this.direct != this.index && this.lost(feet, step) && !(this.pushed() && this.aside != null)) {
            this.again("it left the path");
        } else if (++this.moveTicks > MOVE_LIMIT) {
            this.again("it got stuck at " + feet.toShortString());
        } else if (!this.doors(feet)) {
            this.play(step, feet);
        }
        return Status.MOVING;
    }

    // ---- doors ---------------------------------------------------------------

    /** Opens the next door or gate on the way, and shuts the last one behind it. True while it stands before one. */
    private boolean doors(BlockPos feet) {
        if (this.opened != null && !this.opened.closerToCenterThan(this.bot.position(), 1.7)) {
            BlockPos behind = this.opened;
            this.opened = null;
            if (this.bot.level().getBlockState(behind).getOptionalValue(BlockStateProperties.OPEN).orElse(false)
                && this.bot.level().getEntities(this.bot, new AABB(behind).inflate(0.5)).isEmpty()) {
                this.push(behind);
            }
        }
        BlockPos from = this.index > 0 ? this.steps.get(this.index - 1).to() : feet;
        for (int i = this.index; i < Math.min(this.steps.size(), this.index + 3); i++) {
            BlockPos to = this.steps.get(i).to();
            for (BlockPos pos : List.of(from, to)) {
                BlockState state = this.bot.level().getBlockState(pos);
                if (Terrain.shutByHand(state) && pos.closerToCenterThan(this.bot.getEyePosition(), 3.0) && shut(state, from, to)) {
                    if (this.doorTicks++ % 6 == 0) {
                        this.push(pos);
                        this.opened = pos;
                    }
                    if (shut(this.bot.level().getBlockState(pos), from, to)) {
                        this.halt();
                        return this.doorTicks < MOVE_LIMIT; // past that it counts as being stuck
                    }
                }
            }
            from = to;
        }
        this.doorTicks = 0;
        return false;
    }

    /** Whether this door, as it stands, is across the way from one block to the other. */
    private static boolean shut(BlockState state, BlockPos from, BlockPos to) {
        boolean open = state.getValue(BlockStateProperties.OPEN);
        if (state.getBlock() instanceof FenceGateBlock) {
            return !open;
        }
        boolean along = state.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis() == Direction.Axis.X
            ? from.getX() != to.getX() : from.getZ() != to.getZ();
        return along != open;
    }

    private void push(BlockPos door) {
        Vec3 eyes = this.bot.getEyePosition();
        BlockState state = this.bot.level().getBlockState(door);
        Vec3 middle = state.getShape(this.bot.level(), door).bounds().getCenter().add(Vec3.atLowerCornerOf(door));
        BlockHitResult hit = this.bot.level().clip(new ClipContext(eyes, middle, ClipContext.Block.OUTLINE,
            ClipContext.Fluid.NONE, this.bot));
        if (hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(door) || hit.getBlockPos().equals(door.above())) {
            this.bot.actions.click(hit.getBlockPos(), hit.getDirection(), hit.getLocation());
        }
    }

    /** Lets go of the keys it holds. */
    public void halt() {
        ActionPack pack = this.bot.actions;
        pack.setForward(0.0F);
        pack.setStrafing(0.0F);
        pack.setSprinting(false);
        pack.setSneaking(false);
        pack.stop(ActionPack.Type.JUMP);
        pack.stop(ActionPack.Type.ATTACK);
    }

    // ---- monsters ------------------------------------------------------------

    private void lookOut(BlockPos feet) {
        if (!this.wary || this.bot.tickCount < this.unafraidUntil) {
            this.foes = Foes.NONE;
            return;
        }
        if (this.bot.tickCount % 5 == 0) {
            this.foes = Foes.near(this.bot);
        }
        if (this.foes.isEmpty()) {
            this.unblock();
            return;
        }
        double toGo = this.goal.heuristic(feet.getX(), feet.getY(), feet.getZ());
        if (toGo < this.nearest - 2.0) {
            this.nearest = toGo;
            this.stalled = 0;
        } else if (this.pushedAt >= this.bot.tickCount - 1 && ++this.stalled > STUCK_FAST) {
            // They can't get at it, or it would be in a fight by now; nor will they go away.
            this.unafraidUntil = this.bot.tickCount + 100;
            this.unblock();
        }
    }

    /** Ticks it has stood before a cloud that lies across its way. */
    private int held;
    private int roundAt;

    /** True while it had better stand still: the next step leads into something harmful that wasn't there when it set out. */
    private boolean beforeCloud() {
        Clouds clouds = Clouds.near(this.bot);
        if (clouds.isEmpty() || clouds.at(this.bot.position())) {
            this.held = 0;
            return false; // none, or in it already: then on, and out
        }
        for (int i = this.index; i < Math.min(this.steps.size(), this.index + 4); i++) {
            if (!clouds.at(this.steps.get(i).to())) {
                continue;
            }
            if (this.bot.tickCount >= this.roundAt) {
                this.roundAt = this.bot.tickCount + 20;
                this.replan();
                return true;
            }
            if (i > this.index + 1) {
                return false;
            }
            this.halt();
            this.moveTicks = 0;
            this.nowhere = 0;
            if (++this.held > HELD) {
                this.gaveUp = true;
                this.problem = "a harmful cloud lies across the way and stays";
            }
            return true;
        }
        return false;
    }

    private boolean pushed() {
        return this.bot.tickCount - this.pushedAt < 20;
    }

    private Pathfinder search(BlockPos from, Goal goal, PathOptions options) {
        return new Pathfinder(new Terrain(this.bot).without(this.hopeless), from, goal, options,
            options.mayPlace() ? Kit.toBuildWith(this.bot) : 0)
            .shunning(this.shunned)
            .breath(this.gasping ? Integer.MAX_VALUE : this.bot.getAirSupply(), Swimmer.gills(this.bot),
                this.bot.getFoodData().getFoodLevel() > 6)
            .fallingHard(this.bot.getHealth() > WELL)
            .avoiding(Clouds.near(this.bot))
            .avoiding(this.wary && this.bot.tickCount >= this.unafraidUntil ? Foes.near(this.bot) : Foes.NONE);
    }

    /** Looks for a way round what is ahead, and back onto the path, a bit each tick; and takes it once found. */
    private void goRound(BlockPos feet, boolean settled) {
        if (this.aside != null) {
            if (this.aside.run(BUDGET)) {
                this.take(this.aside.path());
            }
            return;
        }
        if (this.foes.isEmpty() || !settled || this.bot.tickCount < this.nextAside) {
            return;
        }
        int threatened = -1;
        for (int i = this.index; i < Math.min(this.steps.size(), this.index + WARY); i++) {
            if (this.foes.threatens(this.steps.get(i).to())) {
                threatened = i;
            }
        }
        if (threatened < 0) {
            this.blocker = null;
            if (!this.pushed() || this.direct == this.index || !this.lost(feet, this.steps.get(this.index))) {
                return;
            }
        }
        this.nextAside = this.bot.tickCount + ASIDE_EVERY;
        this.rejoin = Math.min(this.steps.size() - 1, Math.max(threatened, this.index) + BEYOND);
        this.aside = this.search(feet, Goal.near(this.steps.get(this.rejoin).to(), 0.0), PathOptions.WALK_ONLY)
            .atMost(ASIDE_NODES);
        if (this.aside.run(BUDGET)) {
            this.take(this.aside.path());
        }
    }

    private void take(Pathfinder.@Nullable Path path) {
        this.aside = null;
        if (this.rejoin < 0) { // somewhere else altogether
            this.replan();
            if (path != null) {
                this.steps = path.steps();
                this.blocker = this.inTheWay();
            }
            return;
        }
        if (this.rejoin >= this.steps.size() || this.rejoin < this.index) {
            return;
        }
        if (path != null && path.complete()) {
            List<Step> steps = new ArrayList<>(path.steps());
            steps.addAll(this.steps.subList(this.rejoin + 1, this.steps.size()));
            this.steps = steps;
            this.index = 0;
            this.moveTicks = 0;
            this.direct = -1;
        }
        this.blocker = this.inTheWay();
    }

    /** What the path leads right into. */
    private @Nullable Mob inTheWay() {
        for (int i = this.index; i < Math.min(this.steps.size(), this.index + WARY); i++) {
            BlockPos to = this.steps.get(i).to();
            Mob mob = this.foes.inTheWay(to);
            // One right beside it already is no reason not to walk off.
            if (mob != null && Math.sqrt(mob.distanceToSqr(to.getX() + 0.5, mob.getY(), to.getZ() + 0.5))
                    < this.bot.distanceTo(mob) - 0.5) {
                return mob;
            }
        }
        return null;
    }

    /** Which way to go, wanting to go this way: aside, if monsters push it and there is room. */
    private Vec3 bend(double dx, double dz) {
        double length = Math.hypot(dx, dz);
        Vec3 way = new Vec3(dx / length, 0.0, dz / length);
        if (!this.bends || this.careful || this.foes.isEmpty() || length < 0.1) {
            return way;
        }
        Terrain terrain = new Terrain(this.bot);
        Footing footing = new Footing(terrain);
        for (boolean turned : new boolean[] {false, true}) {
            Vec3 push = this.foes.push(this.bot, way.x, way.z, turned);
            if (push.lengthSqr() < 0.01) {
                return way;
            }
            Vec3 bent = way.add(push);
            if (bent.lengthSqr() > 0.04 && this.roomFor(terrain, footing, bent.normalize())) {
                this.pushedAt = this.bot.tickCount;
                return bent.normalize();
            }
        }
        return way; // better past a monster than into lava
    }

    /** Whether it can go a few steps this way, up or down a little, without coming near lava or a deep drop. */
    private boolean roomFor(Terrain terrain, Footing footing, Vec3 way) {
        BlockPos feet = feet(this.bot);
        for (double side : new double[] {0.0, 0.3, -0.3}) {
            int y = feet.getY();
            for (double far : FEELERS) {
                int x = Mth.floor(this.bot.getX() + way.x * far - way.z * side);
                int z = Mth.floor(this.bot.getZ() + way.z * far + way.x * side);
                Terrain.Cell cell = terrain.at(x, y, z);
                if (cell.kind() == Terrain.Kind.SOLID) {
                    if (cell.floor() && terrain.at(x, y + 1, z).kind() == Terrain.Kind.OPEN
                        && terrain.at(x, y + 2, z).kind() == Terrain.Kind.OPEN) {
                        y++;
                    } else if (far > 1.5) {
                        break; // a wall, but not yet
                    } else {
                        return false;
                    }
                } else if (cell.kind() == Terrain.Kind.DANGER || cell.kind() == Terrain.Kind.UNKNOWN) {
                    return false;
                } else if (cell.kind() == Terrain.Kind.OPEN) {
                    int down = 0;
                    while (down <= 3 && terrain.at(x, y - 1, z).kind() == Terrain.Kind.OPEN) {
                        y--;
                        down++;
                    }
                    if (down > 3) {
                        return false;
                    }
                }
                if (footing.atEdge(x, y, z, 1)) {
                    return false;
                }
            }
        }
        return true;
    }

    // ---- planning ----------------------------------------------------------

    private Status plan(BlockPos feet, boolean settled) {
        if (this.search == null) {
            this.halt();
            if (!settled) {
                return Status.MOVING; // still falling: plan from where it lands
            }
            double toGo = this.goal.heuristic(feet.getX(), feet.getY(), feet.getZ());
            if (toGo < this.closest - 1.0) {
                this.closest = toGo;
                this.failures = 0;
            } else if (!this.pushed() && ++this.failures > MAX_FAILURES) {
                if (this.problem.isEmpty()) {
                    this.problem = "it kept getting no closer";
                }
                return Status.FAILED;
            }
            if (this.failures == 2 && !this.problem.isEmpty()) {
                this.bot.agent().snag(this.problem);
            }
            this.search = this.search(feet, this.goal, this.options);
        }
        if (this.bot.isInWater()) {
            this.swimUp();
        }
        if (!this.search.run(BUDGET)) {
            return Status.MOVING;
        }
        Pathfinder.Path path = this.search.path();
        if (this.out != null) {
            path = path == null || path.steps().isEmpty() ? this.out : path;
            this.out = null;
        } else if (path != null && !path.complete() && !path.steps().isEmpty() && this.options.mayBreak()) {
            int lid = this.lid(feet, path.steps().getLast().to());
            if (lid < Integer.MAX_VALUE) {
                this.out = path;
                this.search = this.search(feet, this.goal, this.options).below(lid);
                return Status.MOVING;
            }
        }
        this.replan();
        if (path == null || path.steps().isEmpty()) {
            this.halt();
            int blocks = Kit.toBuildWith(this.bot);
            this.problem = "there is no way there" + (this.options.mayBreak() ? "" : " without breaking blocks")
                + (this.options.mayPlace() && blocks < FEW_BLOCKS ? " with only " + blocks
                    + " blocks (cobblestone, dirt, netherrack, basalt; away from the Overworld planks and logs too) to build with" : "");
            return Status.FAILED;
        }
        this.steps = path.steps();
        this.blocker = this.inTheWay();
        return Status.MOVING;
    }

    /**
     * How high it should stay when half a path leads up although it is under ground, and where it wants to go is far
     * below the end of that: the ground above is near it, and no way in. No limit otherwise.
     */
    private int lid(BlockPos feet, BlockPos end) {
        if (end.getY() < feet.getY() + DEEP || this.bot.level().canSeeSky(feet)) {
            return Integer.MAX_VALUE;
        }
        int goal = end.getY();
        for (int y = end.getY(); y >= this.bot.level().getMinY(); y--) {
            if (this.goal.heuristic(end.getX(), y, end.getZ()) < this.goal.heuristic(end.getX(), goal, end.getZ())) {
                goal = y;
            }
        }
        return goal > end.getY() - DEEP ? Integer.MAX_VALUE : Math.max(goal, feet.getY()) + HEADWAY;
    }

    private void again(String why) {
        this.problem = why;
        if (this.index < this.steps.size()) {
            this.shunned.add(this.steps.get(this.index).to());
        }
        this.replan();
    }

    // ---- walking the path ----------------------------------------------------

    /** Moves on past every step already behind it. */
    private void advance(BlockPos feet, boolean settled) {
        for (int i = Math.min(this.steps.size(), this.index + 4) - 1; i >= this.index; i--) {
            Step step = this.steps.get(i);
            if (!feet.equals(step.to())) {
                continue;
            }
            boolean flat = step.move() == Move.WALK || step.move() == Move.DIAGONAL;
            // Turning early can clip a corner or miss the edge past it; carrying straight on can't.
            boolean flows = i + 1 < this.steps.size() && step.flowsInto(this.steps.get(i + 1));
            double near = step.move() == Move.SWIM && i + 1 < this.steps.size() && this.steps.get(i + 1).move() == Move.SWIM ? 0.6 : 0.35;
            if (!flat && !settled || !flows && this.offCentre(step.to()) > near) {
                return;
            }
            this.index = i + 1;
            this.moveTicks = 0;
            this.bot.actions.stop(ActionPack.Type.ATTACK);
            this.bot.actions.setSneaking(false);
            return;
        }
    }

    /**
     * A path goes from block to block; a person heads for the far corner. So:
     * the furthest step on this level with nothing but good floor in between.
     */
    private void cutCorners(BlockPos feet) {
        if (!this.bot.actions.isHuman() || !this.bot.onGround() || this.bot.isInWater()) {
            return; // in the middle of a jump it carries on to where it was going
        }
        Terrain terrain = new Terrain(this.bot);
        Footing footing = new Footing(terrain);
        if (!feet.equals(this.lookedFrom)) {
            this.lookedFrom = feet;
            this.careful = footing.atEdge(feet.getX(), feet.getY(), feet.getZ(), 2);
        }
        this.direct = -1;
        this.clear = 0.0;
        if (this.careful) {
            return;
        }
        for (int i = this.index; i < Math.min(this.steps.size(), this.index + AHEAD); i++) {
            Step step = this.steps.get(i);
            if (step.move() != Move.WALK && step.move() != Move.DIAGONAL || step.to().getY() != feet.getY()) {
                break;
            }
            if (this.straight(terrain, footing, step.to())) {
                this.direct = i;
            }
        }
        if (this.direct > this.index) {
            this.index = this.direct;
            this.moveTicks = 0;
        }
        if (this.direct >= 0) {
            this.clear = this.offCentre(this.steps.get(this.direct).to());
        }
    }

    /** Whether there is good floor and room for all of its body the whole way, and no deadly drop beside it. */
    private boolean straight(Terrain terrain, Footing footing, BlockPos to) {
        double dx = to.getX() + 0.5 - this.bot.getX();
        double dz = to.getZ() + 0.5 - this.bot.getZ();
        int samples = Math.max(1, (int) Math.ceil(Math.hypot(dx, dz) / 0.3));
        int y = to.getY();
        for (int i = 0; i <= samples; i++) {
            double x = this.bot.getX() + dx * i / samples;
            double z = this.bot.getZ() + dz * i / samples;
            for (int corner = 0; corner < 4; corner++) {
                int cx = Mth.floor(x + (corner % 2 == 0 ? 0.35 : -0.35));
                int cz = Mth.floor(z + (corner < 2 ? 0.35 : -0.35));
                if (terrain.at(cx, y, cz).kind() != Terrain.Kind.OPEN
                    || terrain.at(cx, y + 1, cz).kind() != Terrain.Kind.OPEN || !terrain.at(cx, y - 1, cz).floor()) {
                    return false;
                }
            }
            if (footing.atEdge(Mth.floor(x), y, Mth.floor(z), 2)
                || !this.foes.isEmpty() && this.foes.threatens(new BlockPos(Mth.floor(x), y, Mth.floor(z)))) {
                return false;
            }
        }
        return true;
    }

    /** On a long clear run it jumps along, as anybody does who has eaten well. */
    private void maybeJump(BlockPos feet) {
        if (this.bot.actions.isHuman() && this.direct == this.index && this.clear > RUN_UP && this.bot.onGround()
            && this.bot.isSprinting() && this.bot.actions.facing(8.0F)
            && this.bot.getFoodData().getFoodLevel() >= WELL_FED && this.bot.getRandom().nextInt(4) == 0
            && !this.blocked(feet.above(2), false)) {
            this.bot.actions.start(ActionPack.Type.JUMP, ActionPack.Action.once());
        }
    }

    /** Something took away what the next step was to stand on, and it is a long way down. */
    private boolean floorGone(Step step) {
        if (step.move() != Move.WALK && step.move() != Move.DIAGONAL && step.move() != Move.ASCEND) {
            return false;
        }
        Terrain terrain = new Terrain(this.bot);
        BlockPos to = step.to();
        return terrain.at(to.getX(), to.getY(), to.getZ()).kind() == Terrain.Kind.OPEN
            && !terrain.at(to.getX(), to.getY() - 1, to.getZ()).floor()
            && new Footing(terrain).deadly(to.getX(), to.getY() - 1, to.getZ());
    }

    private boolean lost(BlockPos feet, Step step) {
        double off = Math.min(this.offCentre(step.from()), this.offCentre(step.to()));
        int low = Math.min(step.from().getY(), step.to().getY());
        int high = Math.max(step.from().getY(), step.to().getY());
        return off > 1.6 || feet.getY() < low - 1 || feet.getY() > high + 2;
    }

    private void play(Step step, BlockPos feet) {
        ActionPack pack = this.bot.actions;
        Move move = step.move();
        boolean wet = this.bot.isAfloat();
        boolean onGround = this.bot.onGround();
        this.bends = false;
        if (!wet) {
            pack.stop(ActionPack.Type.JUMP);
        }

        // Digging down and pillaring happen in the middle of the block: over 0.2 out, and a shoulder catches on the next.
        if ((move == Move.PILLAR || move == Move.DIG_DOWN) && onGround && this.offCentre(step.from()) > 0.15) {
            this.walkTo(step.from(), false);
            return;
        }
        if (onGround || wet) {
            for (BlockPos pos : step.clearance()) {
                if (!this.blocked(pos, pos.equals(step.to()) && move != Move.DIG_DOWN)) {
                    continue;
                }
                pack.setForward(0.0F);
                pack.setSprinting(false);
                BlockPos floor = step.from().below();
                if (wet && !onGround && !this.bot.level().getBlockState(floor).isFaceSturdy(this.bot.level(), floor,
                        Direction.UP)) {
                    this.swimUp();
                } else {
                    pack.stop(ActionPack.Type.JUMP); // five times as fast with something underfoot
                }
                this.moveTicks--; // mining has its own limit
                if (this.bot.dig(pos)) {
                    this.nowhere--;
                    if (wet) {
                        this.holdOn(step.from());
                    }
                } else {
                    this.hopeless.add(pos);
                    this.again("it can't break the block at " + pos.toShortString());
                }
                return;
            }
            pack.stop(ActionPack.Type.ATTACK);
        }

        if (move != Move.BRIDGE && move != Move.PILLAR && move != Move.DIG_DOWN && !this.bot.isUnderWater()) {
            this.bends = true;
            this.walkedAt = this.bot.tickCount;
        }
        if (move != Move.SWIM && this.bot.isInWater() && this.swimmer.standsUp()) {
            return;
        }
        switch (move) {
            case WALK, DIAGONAL -> {
                this.walkTo(step.to(), this.straightAhead() || this.direct == this.index && this.clear > 2.5);
                this.maybeJump(feet);
                if (onGround && this.pushedAt == this.bot.tickCount && this.bot.horizontalCollision) {
                    pack.start(ActionPack.Type.JUMP, ActionPack.Action.once()); // pushed against a step
                }
            }
            case FALL -> this.walkTo(step.to(), false);
            case ASCEND -> {
                this.walkTo(step.to(), false);
                if (wet) {
                    this.swimUp();
                } else if (onGround && feet.getY() < step.to().getY()
                    && (this.pushedAt != this.bot.tickCount || this.bot.horizontalCollision)) {
                    pack.start(ActionPack.Type.JUMP, ActionPack.Action.once());
                }
            }
            case SWIM -> {
                if (this.swimmer.breathes(this.steps, this.index)) {
                    this.moveTicks--;
                    this.nowhere--;
                    if (this.swimmer.standsUp()) {
                        return;
                    }
                    if (this.swimmer.airless(this.steps, this.index) == 0) {
                        this.walkTo(step.to(), false); // on along the surface meanwhile
                    } else {
                        pack.setForward(0.0F);
                        this.holdOn(step.from());
                    }
                    this.swimUp();
                    return;
                }
                if (this.swimmer.suits(step.to())) {
                    int far = this.swimmer.furthest(this.steps, this.index);
                    if (far > this.index) {
                        this.index = far;
                        this.moveTicks = 0;
                    }
                    this.direct = this.index;
                    this.swimmer.swim(this.steps.get(far).to());
                    return;
                }
                if (this.swimmer.standsUp()) {
                    return;
                }
                this.walkTo(step.to(), false);
                boolean down = step.to().getY() < step.from().getY();
                // Going along under water it keeps its depth, or it ends up against the ceiling, above the way through.
                boolean high = step.to().getY() == step.from().getY() && this.bot.getY() > step.to().getY() + 0.15
                    && !this.bot.level().getFluidState(step.to().above()).isEmpty();
                pack.setSneaking(down);
                if (down || high) {
                    pack.stop(ActionPack.Type.JUMP); // it sinks by itself, and faster with that key held
                } else {
                    this.swimUp();
                }
            }

            case BRIDGE -> this.bridge(step);
            case PILLAR -> this.pillar(step);
            case DIG_DOWN -> pack.setForward(0.0F);
        }
    }

    private void bridge(Step step) {
        BlockPos floor = step.to().below();
        if (!this.bot.level().getBlockState(floor).canBeReplaced()) {
            this.walkTo(step.to(), false);
            return;
        }
        if (!Kit.holdToBuild(this.bot)) {
            this.again("it ran out of blocks to bridge with");
            return;
        }
        // Sneak out until the side of the block underfoot is in view, then place against it.
        Direction toward = Direction.getApproximateNearest(step.to().getX() - step.from().getX(), 0.0,
            step.to().getZ() - step.from().getZ());
        this.walkTo(step.to(), false);
        this.bot.actions.setSneaking(true);
        double out = (this.bot.getX() - step.from().getX() - 0.5) * toward.getStepX()
            + (this.bot.getZ() - step.from().getZ() - 0.5) * toward.getStepZ();
        if (out > 0.5) {
            this.bot.actions.placeAgainst(step.from().below(), toward);
        }
    }

    private void pillar(Step step) {
        ActionPack pack = this.bot.actions;
        pack.setForward(0.0F);
        pack.setSprinting(false);
        if (!Kit.holdToBuild(this.bot)) {
            this.again("it ran out of blocks to pillar with");
            return;
        }
        BlockState feet = this.bot.level().getBlockState(step.from());
        if (this.bot.onGround() && !feet.canBeReplaced() && !this.blocked(step.from(), true)) {
            // A mushroom or the like, in the very place the block has to go.
            pack.stop(ActionPack.Type.JUMP);
            this.moveTicks--;
            if (!this.bot.dig(step.from())) {
                this.again("it can't break the plant it stands in");
            }
            return;
        }
        pack.stop(ActionPack.Type.ATTACK);
        if (this.bot.onGround()) {
            pack.look(this.bot.getYRot(), 90.0F);
            pack.start(ActionPack.Type.JUMP, ActionPack.Action.once());
        } else if (this.bot.getY() >= step.from().getY() + 1.05
            && this.bot.level().getBlockState(step.from()).canBeReplaced()) {
            pack.placeAgainst(step.from().below(), Direction.UP);
        }
    }

    // ---- small helpers ---------------------------------------------------------

    private void walkTo(BlockPos to, boolean sprint) {
        ActionPack pack = this.bot.actions;
        double dx = to.getX() + 0.5 - this.bot.getX();
        double dz = to.getZ() + 0.5 - this.bot.getZ();
        pack.setSneaking(false);
        pack.setStrafing(0.0F);
        if (dx * dx + dz * dz < 0.01) {
            pack.setForward(0.0F);
            return;
        }
        Vec3 way = this.bend(dx, dz);
        if (this.pushedAt == this.bot.tickCount) {
            dx = way.x;
            dz = way.z;
            sprint = true;
        }
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
        if (this.careful || !pack.isHuman()) {
            pack.look(yaw, 10.0F);
            pack.setForward(1.0F);
            pack.setSprinting(sprint);
            return;
        }
        // Up a hill it looks up, and down it looks down. It turns in its own time, and the keys make up for that.
        int rise = this.steps.isEmpty() ? 0 : this.steps.get(Math.min(this.steps.size() - 1, this.index + 5)).to()
            .getY() - PathFollower.feet(this.bot).getY();
        pack.turnTo(yaw, Mth.clamp(8.0F - 5.0F * rise, -30.0F, 40.0F), ActionPack.Turn.EASY);
        pack.walk(dx, dz, sprint);
    }

    /** Against the current, which would carry it off while it mines. */
    private void holdOn(BlockPos at) {
        double dx = at.getX() + 0.5 - this.bot.getX();
        double dz = at.getZ() + 0.5 - this.bot.getZ();
        if (dx * dx + dz * dz > 0.02) {
            this.bot.actions.walk(dx, dz, false);
        }
    }

    private void swimUp() {
        if (!this.bot.actions.isRunning(ActionPack.Type.JUMP)) {
            this.bot.actions.start(ActionPack.Type.JUMP, ActionPack.Action.continuous());
        }
    }

    /** Sprints when the next two moves go the way this one does. */
    private boolean straightAhead() {
        for (int i = this.index; i < this.index + 2; i++) {
            if (i + 1 >= this.steps.size() || !this.steps.get(i).flowsInto(this.steps.get(i + 1))) {
                return false;
            }
        }
        return true;
    }

    private double offCentre(BlockPos pos) {
        return Math.hypot(this.bot.getX() - pos.getX() - 0.5, this.bot.getZ() - pos.getZ() - 0.5);
    }

    /** Whether something is in the way here; a slab isn't, for feet. */
    private boolean blocked(BlockPos pos, boolean feet) {
        VoxelShape shape = this.bot.level().getBlockState(pos).getCollisionShape(this.bot.level(), pos);
        return !shape.isEmpty() && !(feet && shape.bounds().maxY <= 0.6);
    }
}
