package com.hillysilly.hillysillymod.aiplayer.path;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Step.Move;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * Walks an AI player to a {@link Goal}: searches for a path, plays it out on
 * the {@link ActionPack} one move at a time, and searches again when the path
 * runs out, the goal moves, or it ends up somewhere the path doesn't go.
 */
public final class PathFollower {
    public enum Status {
        MOVING, ARRIVED, FAILED
    }

    /** Positions searched a tick. */
    private static final int BUDGET = 1500;
    /** Ticks one move may take, mining aside, before it is stuck. */
    private static final int MOVE_LIMIT = 60;
    /** Searches in a row that get it nowhere before it gives up. */
    private static final int MAX_FAILURES = 4;

    private static final int FEW_BLOCKS = 32;
    /** Steps it looks ahead for a corner to cut. */
    private static final int AHEAD = 10;
    /** Blocks of clear run it takes to jump along the way, and food, since jumping costs four times as much. */
    private static final double RUN_UP = 6.0;
    private static final int WELL_FED = 18;

    private final AiPlayer bot;

    private final PathOptions options;
    private Goal goal;

    private @Nullable Pathfinder search;
    private List<Step> steps = List.of();
    private int index;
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

    public PathFollower(AiPlayer bot, Goal goal, PathOptions options) {
        this.bot = bot;
        this.goal = goal;
        this.options = options;
    }

    /** A new place to go. */
    public void retarget(Goal goal) {
        this.goal = goal;
        this.closest = Double.MAX_VALUE;
        this.failures = 0;
        this.replan();
    }

    /** Forgets the path, e.g. after something else has been moving the player. */
    public void replan() {
        this.search = null;
        this.steps = List.of();
        this.index = 0;
        this.moveTicks = 0;
        this.direct = -1;
    }

    /** Why it failed. */
    public String problem() {
        return this.problem;
    }

    /** The block its feet are in, taking the likes of farmland for the full block it nearly is. */
    public static BlockPos feet(AiPlayer bot) {
        return BlockPos.containing(bot.getX(), bot.getY() + 0.2, bot.getZ());
    }

    public Status tick() {
        BlockPos feet = feet(this.bot);
        boolean settled = this.bot.onGround() || this.bot.isInWater();
        if (settled && this.goal.reached(feet.getX(), feet.getY(), feet.getZ())) {
            this.halt();
            return Status.ARRIVED;
        }
        if (this.index >= this.steps.size()) {
            return this.plan(feet, settled);
        }

        this.advance(feet, settled);
        if (this.index >= this.steps.size()) {
            return Status.MOVING;
        }
        this.cutCorners(feet);
        Step step = this.steps.get(this.index);
        if (this.direct != this.index && this.lost(feet, step)) {
            this.again("it left the path");
        } else if (++this.moveTicks > MOVE_LIMIT) {
            this.again("it got stuck at " + feet.toShortString());
        } else {
            this.play(step, feet);
        }
        return Status.MOVING;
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
            } else if (++this.failures > MAX_FAILURES) {
                if (this.problem.isEmpty()) {
                    this.problem = "it kept getting no closer";
                }
                return Status.FAILED;
            }
            this.search = new Pathfinder(new Terrain(this.bot), feet, this.goal, this.options,
                this.options.mayPlace() ? Kit.throwaways(this.bot) : 0);
        }
        if (this.bot.isInWater()) {
            this.swimUp();
        }
        if (!this.search.run(BUDGET)) {
            return Status.MOVING;
        }
        Pathfinder.Path path = this.search.path();
        this.replan();
        if (path == null || path.steps().isEmpty()) {
            this.halt();
            int blocks = Kit.throwaways(this.bot);
            this.problem = "there is no way there" + (this.options.mayBreak() ? "" : " without breaking blocks")
                + (this.options.mayPlace() && blocks < FEW_BLOCKS ? " with only " + blocks
                    + " cheap blocks (cobblestone, dirt, netherrack) to build with" : "");
            return Status.FAILED;
        }
        this.steps = path.steps();
        return Status.MOVING;
    }

    private void again(String why) {
        this.problem = why;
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
            if (!flat && !settled || !flows && this.offCentre(step.to()) > 0.35) {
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
            if (footing.atEdge(Mth.floor(x), y, Mth.floor(z), 2)) {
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

    private boolean lost(BlockPos feet, Step step) {
        double off = Math.min(this.offCentre(step.from()), this.offCentre(step.to()));
        int low = Math.min(step.from().getY(), step.to().getY());
        int high = Math.max(step.from().getY(), step.to().getY());
        return off > 1.6 || feet.getY() < low - 1 || feet.getY() > high + 2;
    }

    private void play(Step step, BlockPos feet) {
        ActionPack pack = this.bot.actions;
        Move move = step.move();
        boolean wet = this.bot.isInWater();
        boolean onGround = this.bot.onGround();
        if (!wet) {
            pack.stop(ActionPack.Type.JUMP);
        }

        // Digging down and pillaring happen in the middle of the block.
        if ((move == Move.PILLAR || move == Move.DIG_DOWN) && onGround && this.offCentre(step.from()) > 0.25) {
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
                if (wet && !onGround) {
                    this.swimUp();
                } else {
                    pack.stop(ActionPack.Type.JUMP); // five times as fast with something underfoot
                }
                this.moveTicks--; // mining has its own limit

                if (!this.bot.dig(pos)) {
                    this.again("it can't break the block at " + pos.toShortString());
                }
                return;
            }
            pack.stop(ActionPack.Type.ATTACK);
        }

        switch (move) {
            case WALK, DIAGONAL -> {
                this.walkTo(step.to(), this.straightAhead() || this.direct == this.index && this.clear > 2.5);
                this.maybeJump(feet);
            }
            case FALL -> this.walkTo(step.to(), false);
            case ASCEND -> {
                this.walkTo(step.to(), false);
                if (wet) {
                    this.swimUp();
                } else if (onGround && feet.getY() < step.to().getY()) {
                    pack.start(ActionPack.Type.JUMP, ActionPack.Action.once());
                }
            }
            case SWIM -> {
                this.walkTo(step.to(), false);
                if (step.to().getY() < step.from().getY()) {
                    pack.stop(ActionPack.Type.JUMP); // it sinks by itself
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
        if (!Kit.holdThrowaway(this.bot)) {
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
        if (!Kit.holdThrowaway(this.bot)) {
            this.again("it ran out of blocks to pillar with");
            return;
        }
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
