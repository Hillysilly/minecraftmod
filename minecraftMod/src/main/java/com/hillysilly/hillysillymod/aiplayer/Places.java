package com.hillysilly.hillysillymod.aiplayer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Where an AI player has put down, or used, a crafting table, a furnace, a
 * chest or a bed. Kept in its memory file, so neither a death nor a restart
 * makes it forget. One that turns out to be gone is struck off when it is near
 * enough to see that. Server thread only.
 */
public final class Places {
    /** So far it walks back to one rather than making another. */
    private static final double WORTH_THE_WALK = 32.0;
    /** What the update still mentions. */
    private static final double FAR = 500.0;
    private static final int EACH = 3;
    private static final double FIELD = 16.0;

    private final AiMemory memory;

    Places(AiMemory memory) {
        this.memory = memory;
    }

    private static boolean counts(BlockState state) {
        return state.is(Blocks.CRAFTING_TABLE) || state.is(BlockTags.BEDS) || state.getBlock() instanceof ChestBlock
            || state.getBlock() instanceof BarrelBlock || state.getBlock() instanceof AbstractFurnaceBlock
            || state.is(Blocks.ENCHANTING_TABLE) || state.is(Blocks.BREWING_STAND) || state.is(Blocks.LECTERN)
            || state.is(BlockTags.ANVIL);
    }

    /** It has just put this down, or opened it. Does nothing for a block not worth remembering. */
    public void add(AiPlayer bot, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.HEAD) {
            pos = pos.relative(state.getValue(BedBlock.FACING).getOpposite()); // one bed, one entry
        }
        if (counts(state)) {
            this.memory.place(new AiMemory.Place(dimension(bot), pos, name(state)));
        }
    }

    /** It has sown something here. One entry does for the whole field. */
    public void field(AiPlayer bot, BlockPos soil) {
        BlockState state = bot.level().getBlockState(soil);
        String what = name(state);
        if (this.here(bot).stream().noneMatch(place -> place.what.equals(what) && place.pos().closerThan(soil, FIELD))) {
            this.memory.place(new AiMemory.Place(dimension(bot), soil, what));
        }
    }

    /** Whether it has put this one down or been at it before. */
    public boolean knows(AiPlayer bot, BlockPos pos) {
        return this.here(bot).stream().anyMatch(place -> place.pos().equals(pos));
    }

    /** The nearest of these that is worth walking to; null if there is none. */
    public @Nullable BlockPos nearest(AiPlayer bot, Block block, Set<BlockPos> not) {
        String what = name(block.defaultBlockState());
        return this.here(bot).stream().filter(place -> place.what.equals(what) && !not.contains(place.pos()))
            .map(AiMemory.Place::pos).filter(pos -> away(bot, pos) <= WORTH_THE_WALK)
            .min(Comparator.comparingDouble(pos -> away(bot, pos))).orElse(null);
    }

    /** The nearest few of each kind in this dimension, in words; empty if there are none. */
    String describe(AiPlayer bot) {
        Map<String, List<AiMemory.Place>> kinds = this.here(bot).stream().filter(place -> away(bot, place.pos()) <= FAR)
            .collect(Collectors.groupingBy(place -> place.what, TreeMap::new, Collectors.toList()));
        return kinds.entrySet().stream().map(kind -> kind.getKey() + " at " + kind.getValue().stream()
            .sorted(Comparator.comparingDouble(place -> away(bot, place.pos()))).limit(EACH)
            .map(place -> place.x + " " + place.y + " " + place.z + " (" + WorldUpdate.where(bot, Vec3.atCenterOf(place.pos())) + ")")
            .collect(Collectors.joining(", "))).collect(Collectors.joining("; "));
    }

    /** Those in this dimension, less any that it can tell are no longer there. */
    private List<AiMemory.Place> here(AiPlayer bot) {
        String dimension = dimension(bot);
        this.memory.places().removeIf(place -> place.dimension.equals(dimension) && bot.level().isLoaded(place.pos())
            && !name(bot.level().getBlockState(place.pos())).equals(place.what));
        return this.memory.places().stream().filter(place -> place.dimension.equals(dimension)).toList();
    }

    private static double away(AiPlayer bot, BlockPos pos) {
        return Math.sqrt(pos.distToCenterSqr(bot.position()));
    }

    static String dimension(AiPlayer bot) {
        return bot.level().dimension().identifier().toString();
    }

    private static String name(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
    }
}
