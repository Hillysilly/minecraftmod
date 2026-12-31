package com.hillysilly.hillysillymod.aiplayer.path;

import com.hillysilly.hillysillymod.aiplayer.path.Step.Move;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain.Cell;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain.Kind;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * A* over the moves a player can make, each costed in ticks: the idea behind
 * Baritone, written fresh and much smaller. Because walking round, mining
 * through and bridging over are all just ticks, it picks between them by
 * itself.
 *
 * <p>A search is spread over ticks: {@link #run} does so many positions and
 * says whether it is finished. When the goal is too far to reach in one search
 * (or past the loaded chunks), the answer is the path to the most promising
 * place it found, marked incomplete, and the next search starts from there.
 *
 * <p>As in Baritone, a search does not track the blocks its own path would
 * change. The moves are made so that rarely matters, and whoever walks the
 * path searches again when it does.
 */
public final class Pathfinder {
    /** Positions looked at before settling for the best so far. */
    private static final int MAX_NODES = 30_000;
    private static final int SAFE_FALL = 3;
    /** Furthest it drops when well, if there is no better way: that costs three health. */
    private static final int HARD_FALL = 6;
    /** Ticks it takes to heal one, about. */
    private static final double HEAL = 60.0;
    /** Furthest it drops into water. */
    private static final int WATER_FALL = 20;
    /** Ticks closer to the goal a partial path has to get to be worth walking. */
    private static final double WORTH_IT = 8.0;

    private static final double WALK = Goal.TICKS_PER_BLOCK;
    private static final double DIAGONAL = WALK * 1.4142;
    private static final double JUMP = 4.0;
    /** A block of treading water or wading, and of swimming flat out. */
    private static final double TREAD = 10.0;
    private static final double SWIM = 6.0;
    /** Added under a ceiling: there is no coming up at will. */
    private static final double ROOFED = 3.0;
    /** Added for running water: it pushes, off the path as often as not. */
    private static final double STREAM = 9.0;
    /** Added for a place it got stuck at before. */
    private static final double SHUNNED = 150.0;
    /** Highest it gets up with a jump, and the headroom it takes up beyond a whole two blocks if it stands on more than this. */
    private static final double LEAP = 1.2;
    private static final double HEADROOM = 0.2;
    /** How many times longer mining takes in water with nothing underfoot: five for each of the two. */
    public static final double AFLOAT = 25.0;
    private static final double UNDER_WATER = 5.0;
    /** Ticks in a row with its head under water, digging and sinking included, out of the 300 of a breath. */
    private static final int DIVE = 240;
    /**
     * Under water a place is looked at again if it can be got to with more air left, though it takes longer: that is how a way with
     * a stop for air is found. This many ticks of breath count as the same, and past the last level all do.
     */
    private static final int LEVEL = 40;
    private static final int LEVELS = 6;
    /** Ticks it takes to get one tick's worth of air back. */
    private static final double REFILL = 0.25;
    /** The same when it starts out down there, and has to get out somehow. */
    private static final int DIVE_OUT = 720;
    /** How far up it looks for air. */
    private static final int DEEP = 10;
    /** Sneaking to the edge and placing. */
    private static final double BRIDGE = 16.0;
    /** Bridging where a fall ends in lava or nothing: worth a good way round. */
    private static final double BRIDGE_DEADLY = 48.0;
    /** Added beside such a drop: one push is enough. */
    private static final double EDGE = 10.0;
    /** Added where lava is level with its feet or its head to any side: half a step off the middle is in it. */
    private static final double SCORCH = 40.0;
    private static final double PILLAR = 14.0;
    /** Added to each block mined: turning to it, and the world is better left alone. */
    private static final double BREAK = 4.0;

    private static final double NO = Double.POSITIVE_INFINITY;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[][] CORNERS = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    /** The way there, and whether it goes all of it. */
    public record Path(List<Step> steps, boolean complete) {
    }

    private static final class Node {
        final int x;
        final int y;
        final int z;
        double cost = NO;
        double toGo;
        @Nullable Node from;
        @Nullable Move move;
        int placed;
        /** What standing here costs extra; -1 is not looked at yet. */
        double edge = -1.0;
        /** Ticks since its head was last out of the water. */
        int under;
        /** Whether it still is on the breath that it set out with, under water. */
        boolean first;
        boolean done;

        Node(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        BlockPos pos() {
            return new BlockPos(this.x, this.y, this.z);
        }
    }

    private record Open(Node node, double total) {
    }

    private final Terrain terrain;
    private final Footing footing;
    private final Goal goal;
    private final PathOptions options;
    /** Blocks it has to build with. */
    private final int blocks;
    /** By the breath they take, from none on. */
    @SuppressWarnings("unchecked")
    private final Long2ObjectOpenHashMap<Node>[] nodes = new Long2ObjectOpenHashMap[LEVELS];
    private final PriorityQueue<Open> open =
        new PriorityQueue<>((a, b) -> Double.compare(a.total, b.total));
    private final Node start;
    private Node best;
    private int looked;
    private @Nullable Path path;
    private boolean finished;
    /** Whether the position being expanded is in water, and how much longer that makes mining. */
    private boolean wet;
    private double slower = 1.0;
    /** Ticks it may stay under: on the breath it has, and on every one after that. */
    private int firstDive = DIVE_OUT;
    private int dive = DIVE;
    private double swim = SWIM;

    private int furthest = SAFE_FALL;
    private Foes foes = Foes.NONE;
    private Clouds clouds = Clouds.NONE;
    private Set<BlockPos> shunned = Set.of();
    private int most = MAX_NODES;
    private int ceiling = Integer.MAX_VALUE;

    public Pathfinder(Terrain terrain, BlockPos start, Goal goal, PathOptions options, int blocks) {
        this.terrain = terrain;
        this.footing = new Footing(terrain);
        this.goal = goal;
        this.options = options;
        this.blocks = blocks;
        for (int level = 0; level < LEVELS; level++) {
            this.nodes[level] = new Long2ObjectOpenHashMap<>();
        }
        this.start = this.node(start.getX(), start.getY(), start.getZ(), 0);
        this.start.cost = 0.0;
        this.start.first = terrain.smothers(start.getX(), start.getY() + 1, start.getZ());
        this.best = this.start;
        this.open.add(new Open(this.start, this.start.toGo));
    }

    /** Has it keep away from these. */
    public Pathfinder avoiding(Foes foes) {
        this.foes = foes;
        return this;
    }

    /**
     * @param air   ticks of air it has now; any number if it gets out of there whatever that takes
     * @param gills whether it breathes under water
     * @param flat  whether it is fit to swim flat out, and not only to tread water
     */
    public Pathfinder breath(int air, boolean gills, boolean flat) {
        this.firstDive = gills ? Integer.MAX_VALUE : Math.min(DIVE_OUT, Math.max(0, air - 40));
        this.dive = gills ? Integer.MAX_VALUE : DIVE;
        this.swim = flat ? SWIM : TREAD;
        return this;
    }

    public Pathfinder avoiding(Clouds clouds) {
        this.clouds = clouds;
        return this;
    }

    /** Has it go by these places only if there is no other way. */
    public Pathfinder shunning(Set<BlockPos> places) {
        this.shunned = places;
        return this;
    }

    /** Settles for the best so far after this many positions. */
    public Pathfinder atMost(int nodes) {
        this.most = nodes;
        return this;
    }

    /** Has it stay at this height or below. */
    public Pathfinder below(int y) {
        this.ceiling = y;
        return this;
    }

    /** Lets it drop further than is free, taking a little harm. */
    public Pathfinder fallingHard(boolean hard) {
        this.furthest = hard ? HARD_FALL : SAFE_FALL;
        return this;
    }

    private double fallen(int down) {
        return down > this.furthest ? NO : 2.0 + down * 2.0 + Math.max(0, down - SAFE_FALL) * HEAL;
    }

    /** Looks at up to this many more positions. True once finished, when {@link #path} has the answer. */
    public boolean run(int budget) {
        while (!this.finished && budget-- > 0) {
            Open next = this.open.poll();
            if (next == null || this.looked >= this.most) {
                this.settle();
                break;
            }
            Node node = next.node;
            if (node.done) {
                continue;
            }
            node.done = true;
            this.looked++;
            if (this.livable(node) && this.goal.reached(node.x, node.y, node.z)) {
                this.path = this.trace(node, true);
                this.finished = true;
                break;
            }
            // Half a path never ends under a ceiling: nobody knows that there is a way on.
            if (node.toGo < this.best.toGo && (node.under == 0 || this.airAbove(node.x, node.y + 1, node.z))) {
                this.best = node;
            }
            this.expand(node);
        }
        return this.finished;
    }

    /** Whether it can end up there and still get back to the air. */
    private boolean livable(Node node) {
        return node.under == 0 || node.first || node.under <= this.dive / 2 || this.airAbove(node.x, node.y + 1, node.z);
    }

    /** The path found; null if there is no way to get usefully closer. */
    public @Nullable Path path() {
        return this.path;
    }

    private void settle() {
        this.finished = true;
        if (this.start.toGo - this.best.toGo >= WORTH_IT) {
            this.path = this.trace(this.best, false);
        }
    }

    private Path trace(Node end, boolean complete) {
        List<Step> steps = new ArrayList<>();
        for (Node node = end; node.from != null; node = node.from) {
            steps.add(new Step(node.move, node.from.pos(), node.pos()));
        }
        Collections.reverse(steps);
        return new Path(steps, complete);
    }

    private Node node(int x, int y, int z, int level) {
        long key = BlockPos.asLong(x, y, z);
        Node node = this.nodes[level].get(key);
        if (node == null) {
            node = new Node(x, y, z);
            node.toGo = this.goal.heuristic(x, y, z);
            this.nodes[level].put(key, node);
        }
        return node;
    }

    // ---- moves -------------------------------------------------------------

    private void reach(Node from, int x, int y, int z, Move move, double cost) {
        if (!(cost < NO) || y > this.ceiling) {
            return;
        }
        boolean smothered = this.terrain.smothers(x, y + 1, z);
        int under = smothered ? from.under + (int) cost + (this.terrain.at(x, y, z).flows() ? (int) STREAM : 0) : 0;
        boolean first = smothered && from.first;
        if (under > (first ? this.firstDive : this.dive)) {
            return;
        }
        int level = smothered ? Math.min(LEVELS - 1, 1 + under / LEVEL) : 0;
        Node to = this.node(x, y, z, level);
        double total = from.cost + cost + (to.done ? 0.0 : this.edge(to)) + (smothered ? 0.0 : from.under * REFILL);
        int placed = from.placed + (move == Move.BRIDGE || move == Move.PILLAR ? 1 : 0);
        if (to.done || total >= to.cost || placed > this.blocks) {
            return;
        }
        for (int better = 1; better < level; better++) {
            Node known = this.nodes[better].get(BlockPos.asLong(x, y, z));
            if (known != null && known.cost <= total) {
                return; // there sooner, and with more air left
            }
        }
        to.cost = total;
        to.from = from;
        to.move = move;
        to.placed = placed;
        to.under = under;
        to.first = first;
        this.open.add(new Open(to, total + to.toGo));
    }

    /** Whether swimming straight up from here ends in air before long, rather than at a ceiling. */
    private boolean airAbove(int x, int y, int z) {
        for (int up = 0; up <= DEEP; up++) {
            Kind kind = this.terrain.at(x, y + up, z).kind();
            if (kind != Kind.WATER || !this.terrain.smothers(x, y + up, z)) {
                return kind == Kind.OPEN || kind == Kind.WATER;
            }
        }
        return false;
    }

    private double edge(Node node) {
        if (node.edge < 0.0) {
            node.edge = 0.0;
            double foes = this.foes.isEmpty() ? 0.0 : this.foes.cost(node.x, node.y, node.z);
            for (int[] side : SIDES) {
                if (this.footing.deadly(node.x + side[0], node.y, node.z + side[1])) {
                    node.edge = EDGE;
                    break;
                }
            }
            for (int[] side : SIDES) {
                if (this.terrain.lava(node.x + side[0], node.y, node.z + side[1])
                    || this.terrain.lava(node.x + side[0], node.y + 1, node.z + side[1])) {
                    node.edge = SCORCH;
                    break;
                }
            }
            node.edge += foes;
            if (!this.clouds.isEmpty()) {
                node.edge += this.clouds.cost(node.x, node.y, node.z);
            }
            if (this.terrain.at(node.x, node.y, node.z).flows()) {
                node.edge += STREAM;
            }
            if (this.terrain.smothers(node.x, node.y + 1, node.z) && !this.airAbove(node.x, node.y + 1, node.z)) {
                node.edge += ROOFED;
            }
            if (!this.shunned.isEmpty() && this.shunned.contains(node.pos())) {
                node.edge += SHUNNED;
            }
        }
        return node.edge;
    }

    private void expand(Node n) {
        int x = n.x;
        int y = n.y;
        int z = n.z;
        Cell here = this.terrain.at(x, y, z);
        Cell under = this.terrain.at(x, y - 1, z);
        boolean wet = here.kind() == Kind.WATER;
        this.wet = wet;
        // Slow for having nothing to stand on, and again for having its head in it; with its head in a pocket of air it is not so bad.
        boolean head = this.terrain.at(x, y + 1, z).kind() == Kind.WATER;
        this.slower = !wet ? 1.0 : (under.floor() ? 1.0 : UNDER_WATER) * (head ? UNDER_WATER : 1.0);
        // Standing on something it put there itself counts: the world doesn't show it yet.
        boolean built = n.move == Move.BRIDGE || n.move == Move.PILLAR;
        boolean firm = !wet && here.kind() != Kind.LOW && (under.floor() || built);
        double slow = wet ? TREAD - WALK : 0.0;

        for (int[] side : SIDES) {
            int nx = x + side[0];
            int nz = z + side[1];
            Cell feet = this.terrain.at(nx, y, nz);
            if (feet.kind() == Kind.UNKNOWN) {
                continue;
            }
            Cell floor = this.terrain.at(nx, y - 1, nz);
            double clear = this.clear(nx, y, nz, true) + this.clear(nx, y + 1, nz, false);
            if (Math.max(here.top(), feet.top()) > HEADROOM && !(this.open(nx, y + 2, nz) && this.open(x, y + 2, z))) {
                clear = NO; // on a bed or a slab it is taller than two blocks
            }
            if (clear < NO) {
                if (feet.kind() == Kind.WATER) {
                    this.reach(n, nx, y, nz, Move.SWIM, this.swims(nx, y, nz) + clear);
                } else if (feet.kind() == Kind.LOW || floor.floor()) {
                    this.reach(n, nx, y, nz, Move.WALK, WALK + slow + clear);
                } else {
                    this.fall(n, nx, nz, WALK + slow + clear);
                    if (this.options.mayPlace() && firm
                        && (floor.kind() == Kind.OPEN || floor.kind() == Kind.WATER)) {
                        this.reach(n, nx, y, nz, Move.BRIDGE,
                            (this.footing.deadly(nx, y - 2, nz) ? BRIDGE_DEADLY : BRIDGE) + clear);
                    }
                }
            }
            // A bed or a slab on top of a block is out of reach, but for someone standing on another one.
            double rise = 1.0 + this.terrain.at(nx, y + 1, nz).top() - here.top();
            if (feet.floor() && rise <= LEAP) {
                this.reach(n, nx, y + 1, nz, Move.ASCEND, WALK + JUMP + slow + this.clear(x, y + 2, z, false)
                    + this.clear(nx, y + 2, nz, false) + this.clear(nx, y + 1, nz, true));
            }
        }

        for (int[] corner : CORNERS) {
            int nx = x + corner[0];
            int nz = z + corner[1];
            if (wet) {
                if (this.terrain.at(nx, y, nz).kind() == Kind.WATER && this.roomy(nx, y, nz) && this.roomy(nx, y, z) && this.roomy(x, y, nz)) {
                    this.reach(n, nx, y, nz, Move.SWIM, this.swims(nx, y, nz) * 1.4142);
                }
                continue;
            }
            Kind feet = this.terrain.at(nx, y, nz).kind();
            boolean stands = feet == Kind.LOW && this.terrain.at(nx, y, nz).top() <= HEADROOM || feet == Kind.OPEN && this.terrain.at(nx, y - 1, nz).floor();
            if (stands && here.top() <= HEADROOM && this.open(nx, y + 1, nz) && this.passable(nx, y, z) && this.passable(x, y, nz)) {
                this.reach(n, nx, y, nz, Move.DIAGONAL, DIAGONAL);
            }
        }

        if (wet) {
            if (this.terrain.at(x, y + 1, z).kind() == Kind.WATER) {
                this.reach(n, x, y + 1, z, Move.SWIM, this.swim + this.clear(x, y + 2, z, false));
            }
            if (this.terrain.at(x, y - 1, z).kind() == Kind.WATER) {
                this.reach(n, x, y - 1, z, Move.SWIM, 1.2 * this.swim);
            }
            return;
        }
        if (this.options.mayPlace() && firm) {
            this.reach(n, x, y + 1, z, Move.PILLAR, PILLAR + this.clear(x, y + 2, z, false));
        }
        if (here.kind() != Kind.LOW && under.floor() && this.terrain.at(x, y - 2, z).floor()) {
            this.reach(n, x, y - 1, z, Move.DIG_DOWN, JUMP + this.mine(x, y - 1, z, under));
        }
    }

    /** Ticks to swim into this block of water; where it is only knee-deep it wades. */
    private double swims(int x, int y, int z) {
        return this.terrain.at(x, y + 1, z).kind() == Kind.WATER || this.terrain.at(x, y - 1, z).kind() == Kind.WATER ? this.swim : TREAD;
    }

    /** Water or air, for all of its body. */
    private boolean roomy(int x, int y, int z) {
        Kind feet = this.terrain.at(x, y, z).kind();
        Kind head = this.terrain.at(x, y + 1, z).kind();
        return (feet == Kind.WATER || feet == Kind.OPEN) && (head == Kind.WATER || head == Kind.OPEN);
    }

    /** Off the edge at (nx, nz): down to whatever is there, if it is near enough or water. */
    private void fall(Node n, int nx, int nz, double cost) {
        for (int down = 1; down <= WATER_FALL; down++) {
            int y = n.y - down;
            Cell cell = this.terrain.at(nx, y, nz);
            if (cell.kind() == Kind.WATER) {
                this.reach(n, nx, y, nz, Move.FALL, cost + down * 2.0);
                return;
            }
            if (cell.kind() == Kind.LOW) {
                this.reach(n, nx, y, nz, Move.FALL, cost + this.fallen(down));
                return;
            }
            if (cell.floor()) {
                // It lands on top of this one, so its feet end up in the block above.
                this.reach(n, nx, y + 1, nz, Move.FALL, cost + this.fallen(down - 1));
                return;
            }
            if (cell.kind() != Kind.OPEN) {
                return;
            }
        }
    }

    // ---- blocks --------------------------------------------------------------

    /** Ticks to have room here for feet (or a head): nothing if there already is. */
    private double clear(int x, int y, int z, boolean feet) {
        Cell cell = this.terrain.at(x, y, z);
        return switch (cell.kind()) {
            case OPEN, WATER -> 0.0;
            case LOW -> feet ? 0.0 : this.mine(x, y, z, cell);
            case SOLID -> this.mine(x, y, z, cell);
            case DANGER, UNKNOWN -> NO;
        };
    }

    private double mine(int x, int y, int z, Cell cell) {
        if (!this.options.mayBreak() || !(cell.breakCost() < NO)
            || (this.wet ? this.terrain.holdsBackLava(x, y, z) : this.terrain.holdsBackLiquid(x, y, z))) {
            return NO;
        }
        double cost = cell.breakCost() * this.slower + BREAK;

        // Everything loose above comes down after it.
        for (int up = 1; up <= 8 && this.terrain.at(x, y + up, z).falls(); up++) {
            cost += this.terrain.at(x, y + up, z).breakCost() + BREAK;
        }
        return cost;
    }

    private boolean open(int x, int y, int z) {
        return this.terrain.at(x, y, z).kind() == Kind.OPEN;
    }

    /** A corner a diagonal brushes past: clear for the whole body, and no lava to clip. */
    private boolean passable(int x, int y, int z) {
        return this.open(x, y, z) && this.open(x, y + 1, z)
            && this.terrain.at(x, y - 1, z).kind() != Kind.DANGER;
    }
}
