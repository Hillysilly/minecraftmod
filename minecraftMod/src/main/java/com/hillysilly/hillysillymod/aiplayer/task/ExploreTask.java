package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;

import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Walks one way until it sees something it is looking for: a block, a
 * creature, a structure or a biome. Saves Claude checking every update of a
 * long walk.
 */
public final class ExploreTask extends Task {
    private static final int LOOK_EVERY = 20;
    private static final int BLOCKS = 20;
    private static final int SIGHT = 72;
    private static final int STRUCTURES = 7;
    /** Blocks walked before the next bit is planned. */
    private static final int LEG = 48;
    /** With fewer blocks to build with than this it stops to dig, for this many. */
    private static final double CLIMB_TICKS = 5.0;
    private static final int FEW_BLOCKS = 64;
    private static final int STOCK = 96;
    private static final List<String> ROCK = List.of("netherrack", "blackstone", "basalt");

    private final List<String> names;
    private final @Nullable BlockFilter blocks;
    private final Direction direction;
    private final int distance;
    private final BlockPos start;
    private @Nullable PathFollower path;
    private @Nullable MineTask digging;
    private int stockedOn = -1;
    private int leg;
    private int aside;
    private int misses;
    private int ticks;

    public ExploreTask(AiPlayer bot, List<String> names, Direction direction, int distance) {
        super(bot);
        this.names = names.stream().map(name -> name.strip().toLowerCase(Locale.ROOT).replace(' ', '_')
            .replace("minecraft:", "")).toList();
        List<String> blocks = this.names.stream().filter(name -> name.startsWith("#")
            || Identifier.tryParse(name) != null && BuiltInRegistries.BLOCK.containsKey(Identifier.parse(name)))
            .toList();
        this.blocks = blocks.isEmpty() ? null : new BlockFilter(blocks);
        this.direction = direction;
        this.distance = distance;
        this.start = bot.blockPosition();
    }

    @Override
    public Status tick() {
        if (this.ticks++ % LOOK_EVERY == 0) {
            String found = this.look();
            if (found != null) {
                return this.done("found " + found);
            }
        }
        if (this.digging != null) {
            if (this.digging.tick() == Status.RUNNING) {
                return Status.RUNNING;
            }
            this.digging.stop();
            this.digging = null;
        }
        if (this.path == null && this.stockedOn != this.leg && this.shortOfBlocks()) {
            this.stockedOn = this.leg; // once a leg: there may be nothing to dig here
            this.digging = MineTask.kind(this.bot, new BlockFilter(ROCK), STOCK, 12);
            return Status.RUNNING;
        }
        if (this.path == null) {
            if (this.walked()
 >= this.distance - 5) { // each leg ends within 4 blocks of where it was going

                return this.failed("went " + this.walked() + " blocks " + this.direction.getName()
                    + " and saw none of " + String.join(", ", this.names));
            }
            this.leg++;
            BlockPos to = this.start.relative(this.direction, Math.min(this.distance, this.walked() + LEG))
                .relative(this.direction.getClockWise(), this.aside);
            this.path = new PathFollower(this.bot, this.leg(to), PathOptions.ANYTHING);
        }
        switch (this.path.tick()) {
            case MOVING -> {
            }
            case ARRIVED -> {
                this.path = null;
                this.misses = 0;
            }
            case FAILED -> {
                // Blocked: try again further to one side, then the other.
                if (++this.misses > 6) {
                    return this.failed("it can't get any further " + this.direction.getName() + ": "
                        + this.path.problem());
                }
                this.aside += (this.misses % 2 == 0 ? -1 : 1) * this.misses * 24;
                this.path = null;
            }
        }
        return Status.RUNNING;
    }

    /** In the Nether, being out of blocks on the wrong side of a lava sea is the end of it. */
    private boolean shortOfBlocks() {
        return this.bot.level().dimensionType().hasCeiling() && Kit.throwaways(this.bot) < FEW_BLOCKS;
    }

    private int walked() {
        BlockPos here = this.bot.blockPosition().subtract(this.start);
        return here.getX() * this.direction.getStepX() + here.getZ() * this.direction.getStepZ();
    }

    private @Nullable String look() {
        String biome = this.bot.level().getBiome(this.bot.blockPosition()).getRegisteredName()
            .replace("minecraft:", "");
        if (this.names.contains(biome)) {
            return "the biome " + biome;
        }
        for (Entity entity : this.bot.level().getEntities(this.bot, this.bot.getBoundingBox().inflate(SIGHT),
                Entity::isAlive)) {
            String kind = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString().replace("minecraft:", "");
            if (this.names.contains(kind) && this.bot.hasLineOfSight(entity)) {
                return kind + " #" + entity.getId() + " at " + entity.blockPosition().toShortString();
            }
        }
        if (this.blocks != null) {
            List<BlockPos> found = this.blocks.find(this.bot.level(), this.bot.blockPosition(), BLOCKS, 12);
            if (!found.isEmpty()) {
                BlockPos pos = found.getFirst();
                return BuiltInRegistries.BLOCK.getKey(this.bot.level().getBlockState(pos).getBlock()).getPath()
                    + " at " + pos.toShortString();
            }
        }
        return this.structure();
    }

    private @Nullable String structure() {
        Registry<Structure> registry = this.bot.level().registryAccess().lookupOrThrow(Registries.STRUCTURE);
        int cx = SectionPos.blockToSectionCoord(this.bot.getBlockX());
        int cz = SectionPos.blockToSectionCoord(this.bot.getBlockZ());
        for (int x = cx - STRUCTURES; x <= cx + STRUCTURES; x++) {
            for (int z = cz - STRUCTURES; z <= cz + STRUCTURES; z++) {
                LevelChunk chunk = this.bot.level().getChunkSource().getChunkNow(x, z);
                if (chunk == null) {
                    continue;
                }
                for (StructureStart start : chunk.getAllStarts().values()) {
                    Identifier id = start.isValid() ? registry.getKey(start.getStructure()) : null;
                    if (id != null && this.names.stream().anyMatch(name -> id.getPath().contains(name))) {
                        return id.getPath() + " around " + start.getBoundingBox().getCenter().toShortString();
                    }
                }
            }
        }
        return null;
    }

    @Override
    public @Nullable PathFollower travel() {
        return this.digging == null ? this.path : null;
    }

    @Override
    public void resume() {
        this.path = null;
        if (this.digging != null) {
            this.digging.resume();
        }
    }

    /** Anywhere under the open sky. */
    private Goal outside(ServerLevel level) {
        return new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                return y >= level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return Math.max(0, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - y)
                    * CLIMB_TICKS;
            }
        };
    }

    /** Trees, animals and villages are up in the open, however deep down it starts out; ore and lava are not. */
    private Goal leg(BlockPos to) {
        ServerLevel level = this.bot.level();
        boolean above = level.dimensionType().hasSkyLight() && !level.dimensionType().hasCeiling()
            && this.names.stream().noneMatch(name -> name.contains("ore") || name.contains("lava")
                || name.contains("debris") || name.contains("mineshaft") || name.contains("stronghold")
                || name.contains("spawner") || name.contains("end_portal") || name.contains("diamond"));
        if (above && this.bot.getY() < level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, this.bot.getBlockX(),
                this.bot.getBlockZ()) - 8.0) {
            return this.outside(level); // first of all, and not through the caves in between
        }
        if (above && level.isLoaded(to)) {
            BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, to);
            if (top.getY() > this.bot.getY() + 6.0) {
                return Goal.near(top, 5.0);
            }
        }
        return Goal.column(to.getX(), to.getZ(), 4.0);
    }

    @Override
    public String describe() {
        List<String> names = new ArrayList<>(this.names);
        return "exploring " + this.direction.getName() + " for " + String.join(" or ", names) + ", " + this.walked()
            + " of " + this.distance + " blocks" + (this.digging != null ? "; " + this.digging.describe() : "");

    }
}
