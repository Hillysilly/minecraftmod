package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;


import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Mines things: either every block of a {@link Pattern}, or so many of some
 * kind of block, wherever they are around it. Then picks up what dropped.
 *
 * <p>It never opens a block with lava against it; those are skipped, and the
 * report says how many.
 */
public final class MineTask extends Task {
    private static final double REACH = 4.0;
    /** Blocks in a row it can't get to before it gives up. */
    private static final int MAX_MISSES = 12;

    /** Where the next block comes from. */
    private interface Source {
        @Nullable BlockPos next();

        String describe();
    }

    private final Source source;
    private final boolean hadPickaxe;
    /** How many to mine; 0 is all there are. */
    private final int count;
    private final Set<BlockPos> skipped = new HashSet<>();
    private @Nullable BlockPos target;
    private @Nullable PathFollower path;
    private @Nullable CollectTask collecting;
    private @Nullable String ending;
    private int misses;
    private int mined;
    private int lava;
    private int noTool;
    private int sunken;
    private int footing;
    /** What the block being mined is, and the ores got so far. */
    private String kind = "";
    private final Map<String, Integer> ores = new TreeMap<>();

    private MineTask(AiPlayer bot, Pattern pattern) {
        super(bot);
        this.hadPickaxe = goodPickaxe(bot);
        this.count = 0;
        this.source = new InPattern(pattern);
    }

    private MineTask(AiPlayer bot, BlockFilter kind, int count, int radius) {
        super(bot);
        this.hadPickaxe = goodPickaxe(bot);
        this.count = count;
        this.source = new OfKind(kind, radius);
    }

    public static MineTask pattern(AiPlayer bot, Pattern pattern) {
        return new MineTask(bot, pattern);
    }

    public static MineTask kind(AiPlayer bot, BlockFilter kind, int count, int radius) {
        return new MineTask(bot, kind, count, radius);
    }

    @Override
    public Status tick() {
        if (this.collecting != null) {
            if (this.collecting.tick() == Status.RUNNING) {
                return Status.RUNNING;
            }
            this.collecting.stop();
            this.collecting = null;
            return this.report();
        }
        if (this.target != null && this.gone(this.target)) {
            this.mined++;
            if (isOre(this.kind)) {
                this.ores.merge(this.kind, 1, Integer::sum);
            }
            this.misses = 0;
            this.target = null;
        }
        if (this.target == null) {
            if (this.count > 0 && this.mined >= this.count) {
                return this.finish("");
            }
            if (this.bot.getInventory().getFreeSlot() < 0 && !Kit.tidy(this.bot)) {
                return this.finish("its inventory is full");
            }
            if (this.misses >= MAX_MISSES) {
                return this.finish("it could not get to the rest");
            }
            this.target = this.source.next();
            this.kind = this.target == null ? "" : name(this.bot.level().getBlockState(this.target));
            if (this.target == null) {
                return this.finish(this.count > 0 ? "no more in sight" : "");
            }
            if (this.hadPickaxe && !goodPickaxe(this.bot)
                    && this.bot.level().getBlockState(this.target).requiresCorrectToolForDrops()) {
                return this.finish("its last pickaxe of stone or better broke; it needs a new one");
            }
            this.path = null;
            return Status.RUNNING;
        }
        if (Terrain.touchesLava(this.bot.level(), this.target)) {
            this.lava++;
            this.skip(false);
            return Status.RUNNING;
        }
        if (this.bot.inReach(this.target) && (this.bot.onGround() || this.bot.isInWater())) {
            if (this.path != null) {
                this.path.halt();
                this.path = null;
            }
            if (this.bot.holdsItUp(this.target)) {
                this.footing++;
                this.skip(false);
            } else if (!this.bot.dig(this.target)) {
                this.skip(true);
            }
            return Status.RUNNING;
        }
        if (this.path == null) {
            this.path = new PathFollower(this.bot, Goal.reach(this.target, REACH), PathOptions.ANYTHING);
        }
        if (this.path.tick() == PathFollower.Status.FAILED) {
            this.skip(true);
        }
        return Status.RUNNING;
    }

    private static boolean goodPickaxe(AiPlayer bot) {
        return Kit.canHarvest(bot, Blocks.IRON_ORE.defaultBlockState());
    }

    private static String name(BlockState state) {

        return ItemFilter.id(state.getBlock().asItem());
    }

    private static boolean isOre(String name) {
        return name.endsWith("_ore") || name.equals("ancient_debris");
    }

    private boolean gone(BlockPos pos) {
        BlockState state = this.bot.level().getBlockState(pos);
        return state.isAir() || !state.getFluidState().isEmpty() && state.canBeReplaced();
    }

    private void skip(boolean miss) {
        this.skipped.add(this.target);
        this.target = null;
        this.path = null;
        if (miss) {
            this.misses++;
        }
    }

    private Status finish(String why) {
        this.ending = why;
        this.bot.actions.stopAll();
        if (this.mined > 0) {
            this.collecting = new CollectTask(this.bot, 10.0, PathOptions.WALK_ONLY);
            return Status.RUNNING;
        }
        return this.report();
    }

    private Status report() {
        String report = "mined " + this.mined + " block(s)";
        if (this.source instanceof InPattern && !this.ores.isEmpty()) {
            List<String> parts = new ArrayList<>();
            this.ores.forEach((name, count) -> parts.add(count + " " + name));
            report += ", among them " + String.join(", ", parts);
        }
        if (this.lava > 0) {
            report += ", left " + this.lava + " with lava against them";
        }
        if (this.footing > 0) {
            report += ", left " + this.footing + " it was standing on, with a deadly drop, lava or a portal below";
        }
        if (this.noTool > 0) {
            report += this.source instanceof InPattern
                ? "; " + this.noTool + " of them slow and dropping nothing, for want of a good enough tool"
                : ", left " + this.noTool + " it has no good enough tool for";
        }
        if (this.ending != null && !this.ending.isEmpty()) {
            report += "; stopped because " + this.ending;
        }
        boolean enough = this.count > 0 ? this.mined >= this.count
            : this.ending == null || this.ending.isEmpty();
        return enough ? this.done(report) : this.failed(report);
    }

    @Override
    public void resume() {
        this.path = null;
        if (this.collecting != null) {
            this.collecting.resume();
        }
    }

    @Override
    public String describe() {
        return "mining " + this.source.describe() + ", " + this.mined
            + (this.count > 0 ? " of " + this.count : "") + " done"
            + (this.noTool > 0 ? " (" + this.noTool + " need a better tool than it has)" : "")
            + (this.sunken > 0 ? " (left out " + this.sunken + " under water)" : "")
            + (this.collecting != null ? ", picking up" : "");

    }

    /** The blocks of a shape. */
    private final class InPattern implements Source {
        private final Pattern pattern;
        private final LinkedHashSet<BlockPos> left;
        /** Ore seen in the walls of a tunnel: worth the detour. */
        private final Deque<BlockPos> veins = new ArrayDeque<>();
        private @Nullable BlockPos last;

        InPattern(Pattern pattern) {
            this.pattern = pattern;
            this.left = new LinkedHashSet<>(pattern.blocks());
        }

        @Override
        public @Nullable BlockPos next() {
            BlockPos ore = this.ore();
            if (ore != null) {
                this.last = ore;
                return ore;
            }
            BlockPos best = this.nextInShape();
            this.last = best;
            return best;
        }

        private @Nullable BlockPos ore() {
            ServerLevel level = MineTask.this.bot.level();
            if (this.last != null && this.pattern.tunnels()) {
                for (Direction side : Direction.values()) {
                    BlockPos beside = this.last.relative(side);
                    BlockState state = level.getBlockState(beside);
                    if (isOre(name(state)) && !this.veins.contains(beside) && !MineTask.this.skipped.contains(beside)
                        && Kit.canHarvest(MineTask.this.bot, state) && !Terrain.touchesLava(level, beside)) {
                        this.veins.add(beside);
                    }
                }
            }
            while (!this.veins.isEmpty()) {
                BlockPos ore = this.veins.poll();
                if (isOre(name(level.getBlockState(ore)))) {
                    return ore;
                }
            }
            return null;
        }

        private @Nullable BlockPos nextInShape() {
            BlockPos best = null;
            for (Iterator<BlockPos> it = this.left.iterator(); it.hasNext(); ) {
                BlockPos pos = it.next();
                ServerLevel level = MineTask.this.bot.level();
                if (!level.isLoaded(pos)) {
                    continue;
                }
                if (MineTask.this.gone(pos) || level.getBlockState(pos).getDestroySpeed(level, pos) < 0.0F) {
                    it.remove(); // nothing there, or bedrock
                    continue;
                }
                if (this.pattern.ordered()) {
                    best = pos;
                    break;
                }
                // Sorted from the top down: the nearest in the top layer that has any left.
                if (best != null && pos.getY() < best.getY()) {
                    break;
                }
                if (best == null || pos.distToCenterSqr(MineTask.this.bot.position())
                    < best.distToCenterSqr(MineTask.this.bot.position())) {
                    best = pos;
                }
            }
            if (best != null) {
                this.left.remove(best);
                if (!Kit.canHarvest(MineTask.this.bot, MineTask.this.bot.level().getBlockState(best))) {
                    MineTask.this.noTool++;
                }
            } else if (!this.left.isEmpty()) {
                // What's left is too far off to be loaded: walk that way.
                best = this.left.removeFirst();
            }
            return best;
        }

        @Override
        public String describe() {
            return "a " + this.pattern.name() + " of " + this.pattern.blocks().size() + " blocks";
        }
    }

    /** Blocks of a kind, the ones touching the last one first: a vein, a tree. */
    private final class OfKind implements Source {
        /** What water beside it is worth in blocks of distance. */
        private static final double WET = 24.0;

        private final BlockFilter kind;
        private final int radius;
        private List<BlockPos> found = new ArrayList<>();
        private @Nullable BlockPos last;

        OfKind(BlockFilter kind, int radius) {
            this.kind = kind;
            this.radius = radius;
        }

        @Override
        public @Nullable BlockPos next() {
            if (this.last != null) {
                BlockPos best = null;
                for (BlockPos pos : BlockPos.betweenClosed(this.last.offset(-1, -1, -1), this.last.offset(1, 1, 1))) {
                    if (this.good(pos) && (best == null || this.bother(pos) < this.bother(best))) {
                        best = pos.immutable();
                    }
                }
                if (best != null && this.bother(best) < WET) {
                    return this.take(best);
                }
            }
            this.found.removeIf(pos -> !this.good(pos));
            if (this.found.isEmpty()) {
                BlockPos here = MineTask.this.bot.blockPosition();
                this.found = this.kind.find(MineTask.this.bot.level(), here, this.radius,
                    Math.min(this.radius, 24));
                this.found.removeIf(pos -> !this.good(pos));
                this.found = new ArrayList<>(this.found);
                this.found.sort(Comparator.comparingDouble(this::bother));
            }
            return this.found.isEmpty() ? null : this.take(this.found.removeFirst());
        }

        /** How much trouble a block is to get: near, dry and not underfoot is best, or it digs itself into a pit. */
        private double bother(BlockPos pos) {
            ServerLevel level = MineTask.this.bot.level();
            BlockPos feet = MineTask.this.bot.blockPosition();
            double bother = Math.sqrt(pos.distSqr(feet)) + 2.0 * Math.max(0, feet.getY() - pos.getY());
            for (Direction side : Direction.values()) {
                if (level.getFluidState(pos.relative(side)).is(FluidTags.WATER)) {
                    return bother + WET;
                }
            }
            return bother;
        }

        private BlockPos take(BlockPos pos) {
            this.last = pos;
            return pos;
        }

        private boolean good(BlockPos pos) {
            BlockState state = MineTask.this.bot.level().getBlockState(pos);
            if (!this.kind.matches(state) || MineTask.this.skipped.contains(pos)) {
                return false;
            }
            if (!Kit.canHarvest(MineTask.this.bot, state)) {
                MineTask.this.noTool++;
                MineTask.this.skipped.add(pos.immutable());
                return false;
            }
            // Mining takes 25 times as long afloat: longer than a breath, for anything as hard as ore.
            if (MineTask.this.bot.level().getFluidState(pos.above()).is(FluidTags.WATER)) {
                MineTask.this.sunken++;
                MineTask.this.skipped.add(pos.immutable());
                return false;
            }
            return true;
        }

        @Override
        public String describe() {
            return this.kind.toString();
        }
    }
}
