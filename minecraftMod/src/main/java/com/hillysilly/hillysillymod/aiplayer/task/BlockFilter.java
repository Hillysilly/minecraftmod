package com.hillysilly.hillysillymod.aiplayer.task;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;


import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Kinds of block, by id ({@code iron_ore}, which takes in
 * {@code deepslate_iron_ore}) or tag ({@code #logs}), and finding them.
 *
 * <p>Only blocks with a side showing count, and of those an AI player knows the
 * ones it has seen: {@link com.hillysilly.hillysillymod.aiplayer.Sight}.
 */
public final class BlockFilter {
    private final List<String> names;
    private final Set<Block> blocks = new HashSet<>();
    private final List<TagKey<Block>> tags = new ArrayList<>();
    private final Map<BlockState, Boolean> known = new IdentityHashMap<>();

    public BlockFilter(List<String> names) {
        if (names.isEmpty()) {
            throw new BadStep("no blocks named");
        }
        this.names = names;
        for (String name : names) {
            boolean tag = name.startsWith("#");
            Identifier id = Identifier.tryParse(tag ? name.substring(1) : name);
            if (id == null) {
                throw new BadStep("\"" + name + "\" is not a block id");
            }
            if (tag) {
                TagKey<Block> key = TagKey.create(Registries.BLOCK, id);
                if (BuiltInRegistries.BLOCK.get(key).isPresent()) {
                    this.tags.add(key);
                    continue;
                }
                if (!BuiltInRegistries.BLOCK.containsKey(id)) {
                    throw new BadStep("there is no tag called " + name);
                }
            }
            if (!BuiltInRegistries.BLOCK.containsKey(id)) {
                throw new BadStep("there is no block called " + name);
            }
            this.blocks.add(BuiltInRegistries.BLOCK.getValue(id));
            Identifier deep = id.withPrefix("deepslate_");
            if (id.getPath().endsWith("_ore") && BuiltInRegistries.BLOCK.containsKey(deep)) {
                this.blocks.add(BuiltInRegistries.BLOCK.getValue(deep));
            }
        }
    }

    public boolean matches(BlockState state) {
        return this.known.computeIfAbsent(state,
            key -> this.blocks.contains(key.getBlock()) || this.tags.stream().anyMatch(key::is));
    }

    /** What to call a block to Claude: its id, with what only runs from a source called flowing. */
    public static String name(BlockState state) {
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        return flowing(state) ? "flowing_" + id : id;
    }

    /** Water or lava that a bucket can't be filled with. */
    public static boolean flowing(BlockState state) {
        return state.getBlock() instanceof LiquidBlock && !state.getFluidState().isSource();
    }

    /** Whether these are all ores, which are worth going through caves for. */
    boolean ores() {
        return this.tags.isEmpty() && this.blocks.stream()
            .allMatch(block -> BuiltInRegistries.BLOCK.getKey(block).getPath().endsWith("_ore"));
    }

    /**
     * Every one of these round here with a side showing, nearest first. Of water and lava, only sources. Whether an
     * AI player has seen it is another matter: see {@code Sight}.
     */
    public List<BlockPos> exposed(ServerLevel level, BlockPos from, int radius, int height) {
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(from.offset(-radius, -height, -radius),
                from.offset(radius, height, radius))) {
            if (level.isLoaded(pos) && this.matches(level.getBlockState(pos)) && !flowing(level.getBlockState(pos))
                    && exposed(level, pos)) {
                found.add(pos.immutable());
            }
        }
        found.sort((a, b) -> Double.compare(a.distSqr(from), b.distSqr(from)));
        return found;
    }

    /** Whether any side of this block can be seen: not all of them have a full block against them. */
    public static boolean exposed(ServerLevel level, BlockPos pos) {
        for (Direction side : Direction.values()) {
            BlockPos beside = pos.relative(side);
            if (level.isLoaded(beside) && !level.getBlockState(beside).canOcclude()) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String toString() {
        return String.join("/", this.names);
    }
}
