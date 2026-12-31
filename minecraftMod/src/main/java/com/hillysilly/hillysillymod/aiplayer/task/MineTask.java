package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.Risk;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.aiplayer.path.Pathfinder;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;


import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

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
import java.util.function.Supplier;

/**
 * Mines things: either every block of a {@link Pattern}, or so many of some
 * kind of block, wherever they are around it. What drops is picked up block
 * by block, and whatever that left at the end of a vein and at the end.
 *
 * <p>It never opens a block with lava against it. For ore and obsidian it first
 * puts a block where the lava is; anything else is skipped, and the report
 * says how many.
 */
public final class MineTask extends Task {
    private static final double REACH = 4.0;
    /** Blocks in a row it can't get to before it gives up. */
    private static final int MAX_MISSES = 5;
    /** Steps it walks to where it can see a block within reach, rather than mine through what is in between. */
    private static final int ROUND = 14;
    private static final int LOOK_ROUND = 1500;
    /** Places in caves it goes to look for ore from, how far apart, and how far it searches for the next one. */
    private static final int CAVES = 20;
    private static final double APART = 7.0;
    private static final int CAVE_SEARCH = 12_000;
    /** Rock overhead that makes a place a cave. */
    private static final int ROOF = 4;
    private static final int LOOK_EVERY = 10;

    /** Where the next block comes from. */
    private interface Source {
        @Nullable BlockPos next();

        String describe();
    }

    private Source source;
    /** Works the shape out again from where the player is when its turn comes, which may not be where it was given the order. */
    private @Nullable Supplier<Pattern> fromHere;
    private final BlockPos ordered;
    private final boolean hadPickaxe;
    /** How many to mine; 0 is all there are. */
    private final int count;
    private final Set<BlockPos> skipped = new HashSet<>();
    private @Nullable BlockPos target;
    private @Nullable PathFollower path;
    private @Nullable CollectTask collecting;
    /** Picking up in between. */
    private @Nullable CollectTask picking;
    /** Drops not worth going for right away; it looks at them again when the vein is done. */
    private final Set<Integer> later = new HashSet<>();
    private @Nullable BlockPos vein;
    /** Looking for somewhere to see the target from. */
    private @Nullable Pathfinder around;
    /** It mines straight at the target now, whatever is in front. */
    private boolean through;
    private @Nullable String ending;
    private String unreached = "";
    private int misses;
    private int mined;
    private int lava;
    /** Putting a block where there is lava against what it is about to mine. */
    private @Nullable PlaceTask walling;
    private int walls;
    private int noTool;
    private boolean wayBack;
    private int sunken;
    /** Left alone because water would come in. */
    private int flooding;
    private String trouble = "";
    /** One it is digging that is in front of the target. */
    private @Nullable BlockPos inFront;
    private String nameInFront = "";
    /** Whether it goes through caves when there is nothing in sight, and where it has looked from. */
    private boolean caves;
    /** Into caves whatever state it is in. */
    private boolean anyway;
    /** Why it kept out of them. */
    private @Nullable String unfit;
    /** Plain rock, which is under the ground everywhere: with none in sight it digs down to it. */
    private boolean rock;
    private @Nullable MineTask down;
    private @Nullable PathFollower ashore;
    private int dugDown;
    /** Whether this one is mined standing in the water, and for how long it has been at it. */
    private boolean diving;
    private int dived;
    private int sinking;
    private static final int SINK = 80;
    private static final int DIVE = 700;
    private static final int MOST_WALLS = 8;
    private static final int DOWN = 16;
    private static final int DOWN_TRIES = 4;
    private final List<BlockPos> looked = new ArrayList<>();
    private @Nullable Pathfinder nextCave;
    private @Nullable PathFollower toCave;
    private int ticks;
    private int footing;
    /** Gold left alone for the piglins about. */
    private int guarded;
    /** What the block being mined is, and the ores got so far. */
    private String kind = "";
    private final Map<String, Integer> ores = new TreeMap<>();

    private MineTask(AiPlayer bot, Pattern pattern) {
        super(bot);
        this.hadPickaxe = goodPickaxe(bot);
        this.count = 0;
        this.source = new InPattern(pattern);
        this.ordered = PathFollower.feet(bot);
    }

    private MineTask(AiPlayer bot, BlockFilter kind, int count, int radius) {
        super(bot);
        this.hadPickaxe = goodPickaxe(bot);
        this.count = count;
        this.source = new OfKind(kind, radius);
        this.ordered = PathFollower.feet(bot);
        // Left over from an order that was cut short.
        this.picking = new CollectTask(bot, 10.0, PathOptions.WALK_ONLY).atMost(200);
    }

    private boolean askedFor(ItemStack stack) {
        return this.source instanceof OfKind kind && stack.getItem() instanceof BlockItem item
            && kind.kind.matches(item.getBlock().defaultBlockState());
    }

    /** Whether it is after some kind of block, rather than a shape to dig out whole. */
    private boolean picky() {
        return this.source instanceof OfKind;
    }

    public static MineTask pattern(AiPlayer bot, Pattern pattern) {
        return new MineTask(bot, pattern);
    }

    /** One that waits its turn, and starts from wherever the player is by then. */
    static MineTask pattern(AiPlayer bot, Supplier<Pattern> pattern) {
        MineTask task = new MineTask(bot, pattern.get());
        task.fromHere = pattern;
        return task;
    }

    /** @param caves whether to go through caves for ores that are not in sight */
    public static MineTask kind(AiPlayer bot, boolean caves, BlockFilter kind, int count, int radius) {
        MineTask task = new MineTask(bot, kind, count, radius);
        task.caves = caves && kind.ores();
        task.rock = kind.matches(Blocks.STONE.defaultBlockState()) && bot.level().dimension() == Level.OVERWORLD;
        return task;
    }

    public MineTask anyway(boolean anyway) {
        this.anyway = anyway;
        return this;
    }

    @Override
    public Status tick() {
        if (this.fromHere != null) {
            Supplier<Pattern> pattern = this.fromHere;
            this.fromHere = null;
            if (!PathFollower.feet(this.bot).equals(this.ordered)) {
                try {
                    this.source = new InPattern(pattern.get());
                } catch (BadStep e) {
                    return this.failed(e.getMessage());
                }
            }
        }
        if (this.collecting != null) {
            if (this.collecting.tick() == Status.RUNNING) {
                return Status.RUNNING;
            }
            this.collecting.stop();
            String picked = this.collecting.result();
            this.collecting = null;
            int left = picked.indexOf(", could not");
            this.unreached = left < 0 ? "" : picked.substring(left);
            return this.report();
        }
        if (this.picking != null) {
            if (this.picking.tick() == Status.RUNNING) {
                return Status.RUNNING;
            }
            this.picking = null;
            this.path = null;
        }
        if (this.inFront != null && !this.inFront.equals(this.target) && this.gone(this.inFront)) {
            this.count(this.nameInFront);
            this.inFront = null;
        }
        if (this.target != null && this.gone(this.target)) {
            this.count(this.kind);
            this.inFront = this.target.equals(this.inFront) ? null : this.inFront; // counted
            this.misses = 0;
            this.vein = this.target;
            this.target = null;
            this.bot.actions.stopAll();
            if (this.picky() || isOre(this.kind)) {
                this.picking = new CollectTask(this.bot, 5.0, PathOptions.WALK_ONLY).atHand(this.later).atMost(100);
                return Status.RUNNING;
            }
        }
        if (this.target == null) {
            if (this.count > 0 && this.mined >= this.count) {
                return this.finish("");
            }
            if (this.bot.getInventory().getFreeSlot() < 0 && !Kit.tidy(this.bot, this::askedFor)) {
                return this.finish(Kit.full(this.bot));
            }
            if (this.misses >= MAX_MISSES) {
                return this.finish("it could not get to the rest" + (this.trouble.isEmpty() ? "" : ": " + this.trouble));
            }
            boolean still = this.toCave == null && this.nextCave == null && this.down == null && this.ashore == null;
            this.target = still || this.ticks++ % LOOK_EVERY == 0 ? this.source.next() : null;
            this.kind = this.target == null ? "" : name(this.bot.level().getBlockState(this.target));
            if (this.target == null) {
                if (this.caves && this.goThroughCaves() || this.rock && this.digDown()) {
                    return Status.RUNNING;
                }
                return this.finish(this.count <= 0 && !this.picky() ? "" : "no more in sight"
                    + (!this.caves ? "" : this.unfit != null ? ", and it did not go looking through caves"
                        + (this.looked.size() > 1 ? " any further" : "") + ": " + this.unfit + ". A strip mine of its own "
                        + "(mine_pattern) is safe in any state; anyway true sends it into the caves all the same"
                        : this.looked.size() > 1 ? ", having looked through the caves in "
                        + this.looked.size() + " places" : ", and there is no cave to walk into round here"));
            }
            if (this.toCave != null) {
                this.toCave.halt();
                this.toCave = null;
            }
            this.nextCave = null;
            this.leaveOffDown();
            if (this.hadPickaxe && !goodPickaxe(this.bot)
                    && this.bot.level().getBlockState(this.target).requiresCorrectToolForDrops()) {
                return this.finish("its last pickaxe of stone or better broke; it needs a new one");
            }
            this.path = null;
            this.walls = 0;
            this.around = null;
            this.diving = isOre(this.kind) && Terrain.inShallows(this.bot.level(), this.target);
            this.dived = 0;
            this.sinking = 0;
            this.through = !this.picky() || this.diving;
            if (this.picky() && this.vein != null && this.vein.distSqr(this.target) > 9.0) {
                // Off to somewhere else: first whatever is still lying here.
                this.vein = null;
                this.picking = new CollectTask(this.bot, 10.0, PathOptions.ANYTHING).atMost(400);
            }
            return Status.RUNNING;
        }
        if (this.wallOff()) {
            return Status.RUNNING;
        }
        if (Terrain.touchesLava(this.bot.level(), this.target)) {
            this.lava++;
            this.skip(false);
            return Status.RUNNING;
        }
        boolean wet = this.bot.isInWater();
        if (!wet && !this.picky() && Terrain.touchesWater(this.bot.level(), this.target)) {
            this.flooding++;
            this.skip(false);
            return Status.RUNNING;
        }
        // Not from the water if there is another way: it takes up to 25 times as long, and a stream carries it off
        // meanwhile. On the bottom of a pond it is 5 times, and an ore is worth that.
        boolean settled = this.bot.onGround() && (!wet || this.diving);
        if (this.diving && wet && ++this.dived > DIVE) {
            this.miss("mining the " + this.kind + " at " + this.target.toShortString() + " under water took too long");
            return Status.RUNNING;
        }
        if (this.diving && wet && !settled && this.bot.inReach(this.target) && this.sinking++ < SINK) {
            // Digging while afloat takes 5 times as long again, so down to the bottom first.
            if (this.path != null) {
                this.path.halt();
                this.path = null;
            }
            this.bot.actions.stopAll();
            this.bot.actions.setSneaking(true);
            return Status.RUNNING;
        }
        if (settled) {
            this.sinking = 0;
        }
        if (settled && this.bot.inReach(this.target) && this.bot.angersPiglins(this.target)) {
            this.guarded++;
            this.skip(false);
            return Status.RUNNING;
        }
        if (settled && (this.through ? this.bot.inReach(this.target) : this.bot.canHit(this.target))) {
            this.through = true; // now that it has begun
            if (this.path != null) {
                this.path.halt();
                this.path = null;
            }
            if (this.bot.holdsItUp(this.target)) {
                this.footing++;
                this.skip(false);
            } else if (!this.bot.dig(this.target)) {
                this.miss("the " + this.kind + " at " + this.target.toShortString() + " would not break");
            } else {
                BlockPos front = this.bot.digFront();
                if (front != null && !front.equals(this.inFront) && this.source instanceof OfKind kind
                    && kind.kind.matches(this.bot.level().getBlockState(front))) {
                    this.inFront = front; // one more of what it is after
                    this.nameInFront = name(this.bot.level().getBlockState(front));
                }
            }
            return Status.RUNNING;
        }
        if (this.path == null && !this.through && settled && this.bot.inReach(this.target)) {
            return this.lookRound();
        }
        if (this.path == null) {
            Goal goal = this.through ? Goal.reach(this.target, REACH)
                : Goal.hits(this.bot.level(), this.target, REACH);
            this.path = new PathFollower(this.bot, this.diving ? Goal.footing(this.bot.level(), goal) : Goal.dry(this.bot.level(), goal),
                PathOptions.ANYTHING);
        }
        PathFollower.Status status = this.path.tick();
        if (status != PathFollower.Status.MOVING && !this.through) {
            this.through = true; // there is no such place, or it doesn't see it from there after all
            this.path = null;
        } else if (status == PathFollower.Status.FAILED) {
            this.miss((this.diving ? "no way" : "no dry way") + " to the " + this.kind + " at " + this.target.toShortString() + ", " + this.path.problem());
        }
        return Status.RUNNING;
    }

    /** Diamonds lie next to lava, and obsidian always does: that is worth a block for every side with lava to it. */
    private boolean wallOff() {
        if (this.walling != null) {
            Status status = this.walling.tick();
            if (status == Status.RUNNING) {
                return true;
            }
            this.walling.stop();
            this.walling = null;
            this.path = null;
            return status != Status.FAILED;
        }
        if (!this.picky() || !isOre(this.kind) && !this.kind.equals("obsidian") || this.walls >= MOST_WALLS
            || Kit.throwaways(this.bot) < MOST_WALLS) {
            return false;
        }
        for (Direction side : Direction.values()) {
            BlockPos beside = this.target.relative(side);
            if (this.bot.level().getFluidState(beside).is(FluidTags.LAVA)) {
                if (this.path != null) {
                    this.path.halt();
                }
                this.walls++;
                this.walling = new PlaceTask(this.bot, Kit.filler(this.bot), beside);
                return true;
            }
        }
        return false;
    }

    /** One it couldn't mine. Once can happen; when it happens again the operator had better know. */
    private void miss(String why) {
        this.trouble = why;
        this.skip(true);
        if (this.misses == 2) {
            this.bot.agent().snag(why);
        }
    }

    /**
     * Nothing in sight: on to the nearest place under the rock that it can
     * walk to and hasn't looked round from, which leads it through a cave bit
     * by bit. False once there is none, or it has been to enough of them.
     */
    private boolean goThroughCaves() {
        if (this.toCave != null) {
            if (this.toCave.tick() == PathFollower.Status.MOVING) {
                return true;
            }
            this.toCave.halt();
            this.toCave = null;
            this.looked.add(this.bot.blockPosition());
            return true; // and look
        }
        if (this.nextCave == null) {
            this.unfit = this.anyway ? null : Risk.against(this.bot, Risk.cavesAt(this.bot.blockPosition()));
            if (this.unfit != null) {
                return false;
            }
            if (this.looked.isEmpty()) {
                this.looked.add(this.bot.blockPosition());
            }
            if (this.looked.size() > CAVES) {
                return false;
            }
            if (!this.bot.onGround() && !this.bot.isInWater()) {
                return true; // on its way down
            }
            this.nextCave = new Pathfinder(new Terrain(this.bot), PathFollower.feet(this.bot), this.unseenCave(),
                PathOptions.WALK_ONLY, 0).atMost(CAVE_SEARCH);
        }
        if (!this.nextCave.run(LOOK_ROUND)) {
            return true;
        }
        Pathfinder.Path way = this.nextCave.path();
        this.nextCave = null;
        if (way == null || way.steps().isEmpty()) {
            return false;
        }
        BlockPos to = way.steps().getLast().to();
        this.looked.add(to); // whether or not it gets there
        this.toCave = new PathFollower(this.bot, Goal.near(to, 1.5), PathOptions.WALK_ONLY);
        return true;
    }

    private void leaveOffDown() {
        if (this.down != null) {
            this.down.stop();
            this.down = null;
        }
        if (this.ashore != null) {
            this.ashore.halt();
            this.ashore = null;
        }
    }

    /** A staircase down until there is rock to be seen, from dry land and not towards water. False once that is no use. */
    private boolean digDown() {
        if (this.down != null) {
            if (this.down.tick() != Status.RUNNING) {
                this.leaveOffDown();
            }
            return true;
        }
        if (this.ashore != null) {
            if (this.ashore.tick() != PathFollower.Status.MOVING) {
                this.leaveOffDown();
            }
            return true;
        }
        if (this.dugDown >= DOWN_TRIES || !Kit.canHarvest(this.bot, Blocks.STONE.defaultBlockState())) {
            return false;
        }
        ServerLevel level = this.bot.level();
        if (this.bot.isInWater()) {
            this.dugDown++;
            this.ashore = new PathFollower(this.bot, Goal.dry(level, new Goal() {
                @Override
                public boolean reached(int x, int y, int z) {
                    return !Terrain.touchesWater(level, new BlockPos(x, y - 1, z));
                }

                @Override
                public double heuristic(int x, int y, int z) {
                    return 0.0;
                }
            }), PathOptions.WALK_ONLY);
            return true;
        }
        if (!this.bot.onGround()) {
            return true;
        }
        BlockPos feet = PathFollower.feet(this.bot);
        Direction ahead = this.bot.getDirection();
        for (int turn = 0; turn < 4; turn++) {
            Direction way = ahead;
            ahead = ahead.getClockWise();
            boolean dry = true;
            for (int i = 0; i <= DOWN && dry; i++) {
                BlockPos at = feet.relative(way, i);
                BlockPos ground = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE, at).below();
                dry = level.getFluidState(ground).isEmpty() || ground.getY() > feet.getY() + 4;
            }
            if (dry) {
                this.dugDown++;
                this.down = pattern(this.bot, Pattern.stairs(feet, way, feet.getY() - DOWN));
                return true;
            }
        }
        return false;
    }

    private Goal unseenCave() {
        ServerLevel level = this.bot.level();
        List<BlockPos> looked = List.copyOf(this.looked);
        return Goal.dry(level, new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                return y < level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - ROOF
                    && looked.stream().allMatch(place -> place.distToCenterSqr(x + 0.5, y + 0.5, z + 0.5) > APART * APART);
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return 0.0; // whichever is nearest
            }
        });
    }

    /** In reach, but behind something: a few steps to one side may be all it takes. */
    private Status lookRound() {
        Goal goal = Goal.dry(this.bot.level(), Goal.hits(this.bot.level(), this.target, REACH));
        if (this.around == null) {
            this.bot.actions.stopAll();
            this.around = new Pathfinder(new Terrain(this.bot), PathFollower.feet(this.bot), goal,
                PathOptions.WALK_ONLY, 0).atMost(LOOK_ROUND);
        }
        if (this.around.run(LOOK_ROUND / 3)) {
            Pathfinder.Path found = this.around.path();
            this.around = null;
            if (found != null && found.complete() && found.steps().size() <= ROUND) {
                this.path = new PathFollower(this.bot, goal, PathOptions.WALK_ONLY);
            } else {
                this.through = true;
            }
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

    private void count(String kind) {
        this.mined++;
        if (isOre(kind)) {
            this.ores.merge(kind, 1, Integer::sum);
        }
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
            this.collecting = new CollectTask(this.bot, 16.0, this.picky() ? PathOptions.ANYTHING : PathOptions.WALK_ONLY);
            return Status.RUNNING;
        }
        return this.report();
    }

    private Status report() {
        String report = "mined " + this.mined + " block(s)" + this.unreached;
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
        if (this.flooding > 0) {
            report += ", left " + this.flooding + " with water behind them";
        }
        if (this.guarded > 0) {
            report += ", left " + this.guarded + " because piglins are within 16 blocks, and all of those would turn on it for taking gold, seen or not: "
                + "look for gold further from them";
        }
        if (this.noTool > 0) {
            report += this.source instanceof InPattern
                ? "; " + this.noTool + " of them slow and dropping nothing, for want of a good enough tool"
                : ", left " + this.noTool + " alone that would drop nothing with the tools it has (goto with dig true and mine_pattern still get through them by hand, only slowly)";
        }
        if (this.wayBack) {
            report += ", left the bed by the End portal: it is where you come back to when you die, a few steps from the End,"
                + " and without it that is the world spawn, maybe thousands of blocks from here";
        }
        if (this.ending != null && !this.ending.isEmpty()) {
            report += "; stopped because " + this.ending;
        }
        boolean enough = this.count > 0 ? this.mined >= this.count
            : this.ending == null || this.ending.isEmpty();
        return enough ? this.done(report) : this.failed(report);
    }

    private static boolean byEndPortal(Level level, BlockPos bed) {
        for (BlockPos pos : BlockPos.betweenClosed(bed.offset(-24, -8, -24), bed.offset(24, 8, 24))) {
            if (level.getBlockState(pos).is(Blocks.END_PORTAL_FRAME)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void resume() {
        this.path = null;
        this.around = null;
        this.nextCave = null;
        this.toCave = null;
        this.ashore = null;
        if (this.down != null) {
            this.down.resume();
        }
        this.through = !this.picky();
        if (this.picking != null) {
            this.picking.resume();
        }
        if (this.collecting != null) {
            this.collecting.resume();
        }
    }

    @Override
    public String describe() {
        return "mining " + this.source.describe() + ", " + this.mined
            + (this.count > 0 ? " of " + this.count : "") + " done"
            + (this.noTool <= 0 ? "" : this.source instanceof InPattern
                ? " (" + this.noTool + " of them without the right tool: slow, about 8 s each for stone, and dropping nothing, but they do come out)"
                : " (left " + this.noTool + " alone that would drop nothing with the tools it has)")
            + (this.wayBack ? " (left the bed by the End portal)" : "")
            + (this.sunken > 0 ? " (left out " + this.sunken + " in or beside water)" : "")
            + (this.toCave != null || this.nextCave != null ? ", looking through caves" : "")
            + (this.down != null ? ", digging down to it" : "")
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
                    // Copper comes in heaps that fill the pack. It is there for whoever asks for it.
                    if (isOre(name(state)) && !name(state).endsWith("copper_ore") && !this.veins.contains(beside) && !MineTask.this.skipped.contains(beside)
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
                    // Those at an angle only if they show: it doesn't know what is behind the rock.
                    if (this.good(pos) && (pos.distManhattan(this.last) <= 1
                        || BlockFilter.exposed(MineTask.this.bot.level(), pos)) && (best == null || this.bother(pos) < this.bother(best))) {
                        best = pos.immutable();
                    }
                }
                if (best != null && this.bother(best) < WET) {
                    return this.take(best);
                }
            }
            this.found.removeIf(pos -> !this.good(pos));
            if (this.found.isEmpty()) {
                this.found = MineTask.this.bot.agent().sight().find(MineTask.this.bot, this.kind, this.radius,
                    Math.min(this.radius, 24), 64);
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
            if (state.is(BlockTags.BEDS) && byEndPortal(MineTask.this.bot.level(), pos)) {
                MineTask.this.wayBack = true;
                MineTask.this.skipped.add(pos.immutable());
                return false;
            }
            if (!Kit.canHarvest(MineTask.this.bot, state)) {
                MineTask.this.noTool++;
                MineTask.this.skipped.add(pos.immutable());
                return false;
            }
            // Water comes in after it, and then it is in for a swim. Ore and wood are worth that; stone is everywhere.
            boolean worth = isOre(name(state)) || state.is(BlockTags.LOGS);
            if (MineTask.this.bot.level().getFluidState(pos.above()).is(FluidTags.WATER)
                    && !(isOre(name(state)) && Terrain.inShallows(MineTask.this.bot.level(), pos))
                || worth && Terrain.sunk(MineTask.this.bot.level(), pos)
                || !worth && Terrain.touchesWater(MineTask.this.bot.level(), pos)) {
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
