package com.hillysilly.hillysillymod.aiplayer.path;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.deep.ScorchingMagmaBlock;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.MagmaBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * The world as a path sees it: each block boiled down to whether a body fits
 * in it, whether it can be stood on, and how long it takes to mine. Made
 * fresh for each search and remembered for the length of it.
 *
 * <p>Only loaded chunks are read. What lies beyond is {@link Kind#UNKNOWN},
 * and a path goes to the edge of it and is searched again from there.
 */
public final class Terrain {
    public enum Kind {
        /** Nothing in the way. */
        OPEN,
        /** Low enough to step onto without jumping: a slab, carpet, snow. */
        LOW,
        WATER,
        /** In the way. */
        SOLID,
        /** Hurts, or traps: lava, fire, cactus, cobweb. Never entered. */
        DANGER,
        /** Not loaded, or outside the world. */
        UNKNOWN
    }

    /**
     * @param floor     whether standing on top of it works
     * @param breakCost ticks to mine it with the best tool carried; infinite if it can't or shouldn't be
     * @param falls     sand and the like, which refills the hole
     * @param top       how high something low is, such as 0.5 for a slab; 0 for anything else
     * @param flows     running water, which pushes
     */
    public record Cell(Kind kind, boolean floor, double breakCost, boolean falls, double top, boolean flows) {
        Cell(Kind kind, boolean floor, double breakCost, boolean falls) {
            this(kind, floor, breakCost, falls, 0.0, false);
        }
    }

    /** Ticks of mining that are no way through: obsidian without a diamond pickaxe. */
    private static final double ENDLESS = 600.0;
    private static final double GUARDED = 200.0;
    private static final Cell UNKNOWN = new Cell(Kind.UNKNOWN, false, Double.POSITIVE_INFINITY, false);
    private static final Cell DANGER = new Cell(Kind.DANGER, false, Double.POSITIVE_INFINITY, false);
    private static final Cell WATER = new Cell(Kind.WATER, false, Double.POSITIVE_INFINITY, false);
    /** The same with bubbles going up in it, where a swimmer can breathe. */
    private static final Cell BUBBLES = new Cell(Kind.WATER, false, Double.POSITIVE_INFINITY, false);
    private static final Cell STREAM = new Cell(Kind.WATER, false, Double.POSITIVE_INFINITY, false, 0.0, true);
    private static final Cell OPEN = new Cell(Kind.OPEN, false, 0.0, false);

    private final AiPlayer bot;
    private final ServerLevel level;
    private final Long2ObjectOpenHashMap<Cell> cells = new Long2ObjectOpenHashMap<>();
    private final Map<BlockState, Double> breakCosts = new IdentityHashMap<>();
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private @Nullable LevelChunk chunk;

    private Set<BlockPos> hopeless = Set.of();

    /** Leaves these alone, having tried them. */
    Terrain without(Set<BlockPos> hopeless) {
        this.hopeless = hopeless;
        return this;
    }

    public Terrain(AiPlayer bot) {
        this.bot = bot;
        this.level = bot.level();
    }

    public Cell at(int x, int y, int z) {
        long key = BlockPos.asLong(x, y, z);
        Cell cell = this.cells.get(key);
        if (cell == null) {
            cell = this.read(x, y, z);
            this.cells.put(key, cell);
        }
        return cell;
    }

    private Cell read(int x, int y, int z) {
        if (y < this.level.getMinY()) {
            return DANGER;
        }
        if (y > this.level.getMaxY()) {
            return OPEN;
        }
        int cx = SectionPos.blockToSectionCoord(x);
        int cz = SectionPos.blockToSectionCoord(z);
        if (this.chunk == null || this.chunk.getPos().x() != cx || this.chunk.getPos().z() != cz) {
            this.chunk = this.level.getChunkSource().getChunkNow(cx, cz);
            if (this.chunk == null) {
                return UNKNOWN;
            }
        }
        this.cursor.set(x, y, z);
        return this.classify(this.chunk.getBlockState(this.cursor), this.cursor);
    }

    /** Whether a head in here gets no air. */
    boolean smothers(int x, int y, int z) {
        Cell cell = this.at(x, y, z);
        return cell.kind() == Kind.WATER && cell != BUBBLES;
    }

    private Cell classify(BlockState state, BlockPos pos) {
        if (state.isAir()) {
            return OPEN;
        }
        if (state.getFluidState().is(FluidTags.LAVA) || harmful(state)) {
            return DANGER;
        }
        VoxelShape shape = state.getCollisionShape(this.level, pos);
        if (shape.isEmpty()) {
            if (state.is(Blocks.BUBBLE_COLUMN)) {
                return Swimmer.smothers(this.level, pos) ? STREAM : BUBBLES; // one kind pulls down
            }
            return state.getFluidState().isEmpty() ? OPEN : state.getFluidState().isSource() ? WATER : STREAM;
        }
        if (shutByHand(state)) {
            return OPEN; // PathFollower sees to it that it is
        }
        double breakCost = this.breakCost(state, pos);
        boolean falls = state.getBlock() instanceof FallingBlock;
        AABB box = shape.bounds();
        boolean wide = box.minX <= 0.2 && box.maxX >= 0.8 && box.minZ <= 0.2 && box.maxZ >= 0.8;
        if (box.maxY <= 0.6 && box.minY <= 0.01 && wide) {
            return new Cell(Kind.LOW, false, breakCost, falls, box.maxY, false);
        }
        // Fences are a block and a half: in the way, and nothing to stand on.
        boolean floor = wide && box.maxY <= 1.0 && box.maxY > 0.8 && !burns(state);
        return new Cell(Kind.SOLID, floor, breakCost, falls);
    }

    /** A door or gate that anybody can open. */
    static boolean shutByHand(BlockState state) {
        return state.getBlock() instanceof DoorBlock door && door.type().canOpenByHand()
            || state.getBlock() instanceof FenceGateBlock;
    }

    private static boolean harmful(BlockState state) {
        return state.is(BlockTags.FIRE) || state.is(Blocks.CACTUS) || state.is(Blocks.SWEET_BERRY_BUSH)
            || state.is(Blocks.WITHER_ROSE) || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.COBWEB)
            || state.is(Blocks.NETHER_PORTAL) || state.is(Blocks.END_PORTAL)
            || state.is(BlockTags.CAMPFIRES) && state.getValue(CampfireBlock.LIT);
    }

    private static boolean burns(BlockState state) {
        Block block = state.getBlock();
        return block instanceof MagmaBlock || block instanceof ScorchingMagmaBlock;
    }

    private double breakCost(BlockState state, BlockPos pos) {
        // Chests and the rest hold things, and doors and beds are somebody's.
        float hardness = state.getDestroySpeed(this.level, pos);
        if (hardness < 0.0F || this.hopeless.contains(pos) || state.hasBlockEntity() || state.is(BlockTags.DOORS) || state.is(BlockTags.BEDS)) {
            return Double.POSITIVE_INFINITY;
        }
        // A path has no business taking gold: that turns every piglin within 16 blocks on it.
        double ticks = this.breakCosts.computeIfAbsent(state, key -> Kit.breakTicks(this.bot, key, hardness)
            + (key.is(BlockTags.GUARDED_BY_PIGLINS) && this.level.dimension() == Level.NETHER ? GUARDED : 0.0));
        return ticks > ENDLESS ? Double.POSITIVE_INFINITY : ticks;
    }

    /** Whether there is lava against any side of this block, so that mining it lets some out or opens a way in. */
    public static boolean touchesLava(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.values()) {
            if (level.getFluidState(pos.relative(side)).is(FluidTags.LAVA)) {
                return true;
            }
        }
        return false;
    }

    /** Whether mining this block would let water in. */
    private static final int SHALLOW = 3;

    public static boolean touchesWater(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.values()) {
            if (side != Direction.DOWN && level.getFluidState(pos.relative(side)).is(FluidTags.WATER)) {
                return true;
            }
        }
        return false;
    }

    /** Whether what is above this is still water no deeper than a short dive, with air on top. */
    public static boolean inShallows(ServerLevel level, BlockPos pos) {
        for (int up = 1; up <= SHALLOW + 1; up++) {
            BlockPos above = pos.above(up);
            FluidState fluid = level.getFluidState(above);
            if (fluid.isEmpty()) {
                return up > 1 && level.getBlockState(above).isAir();
            }
            if (!fluid.is(FluidTags.WATER) || !fluid.isSource()) {
                return false;
            }
        }
        return false;
    }

    /** Whether it is water, too deep to work in, that this can be got at from, and nothing else. */
    public static boolean sunk(ServerLevel level, BlockPos pos) {
        if (!touchesWater(level, pos) || inShallows(level, pos)) {
            return false;
        }
        for (Direction side : Direction.values()) {
            if (level.getBlockState(pos.relative(side)).isAir()) {
                return false;
            }
        }
        return true;
    }

    /** Whether there is lava close enough to this block, level with it or just below, to step or slip into. */
    public static boolean lavaBeside(ServerLevel level, BlockPos pos) {
        for (BlockPos near : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 0, 1))) {
            if (level.getFluidState(near).is(FluidTags.LAVA)) {
                return true;
            }
        }
        return false;
    }

    /** Whether mining this block would let a liquid in. */
    public boolean holdsBackLiquid(int x, int y, int z) {
        return this.liquid(x, y + 1, z) || this.liquid(x + 1, y, z) || this.liquid(x - 1, y, z)
            || this.liquid(x, y, z + 1) || this.liquid(x, y, z - 1);
    }

    /** The same for lava alone, which is all that matters to someone already in the water. */
    public boolean holdsBackLava(int x, int y, int z) {
        return this.lava(x, y + 1, z) || this.lava(x + 1, y, z) || this.lava(x - 1, y, z)
            || this.lava(x, y, z + 1) || this.lava(x, y, z - 1);
    }

    boolean lava(int x, int y, int z) {
        return this.at(x, y, z).kind() == Kind.DANGER
            && this.level.getFluidState(new BlockPos(x, y, z)).is(FluidTags.LAVA);
    }

    private boolean liquid(int x, int y, int z) {

        Kind kind = this.at(x, y, z).kind();
        return kind == Kind.WATER
            || kind == Kind.DANGER && this.level.getFluidState(new BlockPos(x, y, z)).is(FluidTags.LAVA);
    }
}
