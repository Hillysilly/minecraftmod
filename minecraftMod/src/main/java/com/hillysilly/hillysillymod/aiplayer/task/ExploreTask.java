package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.Sight;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.entity.animal.fish.Cod;
import net.minecraft.world.entity.animal.fish.Salmon;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Walks one way until it sees something it is looking for: a block, a
 * creature, a structure or a biome. Saves Claude checking every update of a
 * long walk.
 */
public final class ExploreTask extends Task {
    private static final int LOOK_EVERY = 20;
    private static final int BLOCKS = 20;
    private static final int SIGHT = 72;
    private static final int STRUCTURES = 128;
    /** In the Nether: how near each leg has to end, and the free height above that makes a cavern. */
    private static final double AIRY = 12.0;
    private static final int HEADROOM = 8;
    /** Blocks walked before the next bit is planned. */
    private static final int LEG = 48;
    /** With fewer blocks to build with than this it stops to dig, for this many. */
    private static final double CLIMB_TICKS = 5.0;
    private static final int FEW_BLOCKS = 40;
    private static final int STOCK = 48;
    private static final List<String> ROCK = List.of("netherrack", "blackstone", "basalt");

    /** What Claude calls them, and what the game does. */
    private static final Map<String, String> STRUCTURES_CALLED = Map.ofEntries(Map.entry("nether_fortress", "fortress"),
        Map.entry("nether_bastion", "bastion"), Map.entry("desert_temple", "desert_pyramid"),
        Map.entry("jungle_temple", "jungle_pyramid"), Map.entry("woodland_mansion", "mansion"),
        Map.entry("ocean_monument", "monument"), Map.entry("witch_hut", "swamp_hut"),
        Map.entry("abandoned_mineshaft", "mineshaft"));
    /** Blocks that are the sign of a structure, which shows from much further off than one block does. */
    private static final Map<String, String> SIGNS = Map.of("nether_bricks", "fortress", "nether_brick_fence", "fortress",
        "nether_brick_stairs", "fortress", "polished_blackstone_bricks", "bastion", "end_portal_frame", "stronghold",
        "end_portal", "stronghold");

    private final List<String> names;
    /** Structures those names are signs of. Ones it knew of before it set out don't count: it wants something in there. */
    private final Set<String> signsOf;
    private final Set<Sight.Place> knownBefore;
    private final @Nullable BlockFilter blocks;
    /** Which way, one block long and flat, and in words. */
    private final Vec3 way;
    private final String heading;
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
        this(bot, names, Vec3.atLowerCornerOf(direction.getUnitVec3i()), direction.getName(), distance);
    }

    /** Towards a place, looking about on the way. */
    public static ExploreTask towards(AiPlayer bot, List<String> names, int x, int z) {
        Vec3 off = new Vec3(x + 0.5 - bot.getX(), 0.0, z + 0.5 - bot.getZ());
        return new ExploreTask(bot, names, off.lengthSqr() < 1.0 ? new Vec3(1.0, 0.0, 0.0) : off.normalize(),
            "towards x " + x + " z " + z, Math.max(16, (int) Math.round(off.length())));
    }

    private ExploreTask(AiPlayer bot, List<String> names, Vec3 way, String heading, int distance) {
        super(bot);
        this.names = names.stream().map(name -> name.strip().toLowerCase(Locale.ROOT).replace(' ', '_')
            .replace("minecraft:", "")).map(name -> STRUCTURES_CALLED.getOrDefault(name, name)).distinct().toList();
        List<String> unknown = this.names.stream().filter(name -> !exists(bot, name)).toList();
        if (!unknown.isEmpty()) {
            throw new BadStep("explore can't find " + String.join(", ", unknown) + ": the game has no block, creature, structure "
                + "or biome of that name. Leave it out, or name what is there, such as stone, iron_ore, cow, village or plains");
        }
        this.signsOf = this.names.stream().filter(SIGNS::containsKey).map(SIGNS::get).collect(Collectors.toSet());
        this.knownBefore = Set.copyOf(bot.agent().sight().places(bot));
        List<String> blocks = this.names.stream().filter(name -> name.startsWith("#")
            || Identifier.tryParse(name) != null && BuiltInRegistries.BLOCK.containsKey(Identifier.parse(name)))
            .toList();
        this.blocks = blocks.isEmpty() ? null : new BlockFilter(blocks);
        this.way = way;
        this.heading = heading;
        this.distance = distance;
        this.start = bot.blockPosition();
    }

    /** Whether there is anything of that name to be found. */
    private static boolean exists(AiPlayer bot, String name) {
        Identifier id = Identifier.tryParse(name);
        RegistryAccess registries = bot.level().registryAccess();
        return name.startsWith("#") || id != null && (BuiltInRegistries.BLOCK.containsKey(id) || BuiltInRegistries.ENTITY_TYPE.containsKey(id)
            || registries.lookupOrThrow(Registries.BIOME).containsKey(id))
            || registries.lookupOrThrow(Registries.STRUCTURE).keySet().stream().anyMatch(structure -> structure.getPath().contains(name)
                && (!structure.getPath().startsWith("ruined_portal") || name.startsWith("ruined"))); // "mountain" is not a wish for one of those
    }

    private static final Set<String> MEAT = Set.of("cow", "sheep", "pig", "chicken", "rabbit");
    private @Nullable BlockPos fishAt;
    private String fishKind = "";

    @Override
    public Status tick() {
        if (this.ticks++ % LOOK_EVERY == 0) {
            this.lookForFish();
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
            this.digging = MineTask.kind(this.bot, false, new BlockFilter(ROCK), STOCK, 12);
            return Status.RUNNING;
        }
        if (this.path == null) {
            // Each leg ends within 4 blocks of where it was going, or in the Nether within 12.
            if (this.walked() >= this.distance - (this.bot.level().dimensionType().hasCeiling() ? AIRY + 2.0 : 5.0)) {

                return this.failed("went " + this.walked() + " blocks " + this.heading
                    + " and saw none of " + String.join(", ", this.names) + this.fish());
            }
            this.leg++;
            int on = Math.min(this.distance, this.walked() + LEG);
            BlockPos to = this.start.offset((int) Math.round(this.way.x * on - this.way.z * this.aside), 0,
                (int) Math.round(this.way.z * on + this.way.x * this.aside));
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
                    return this.failed("it can't get any further " + this.heading + ": "
                        + this.path.problem());
                }
                this.aside += (this.misses % 2 == 0 ? -1 : 1) * this.misses * 24;
                this.path = null;
            }
        }
        return Status.RUNNING;
    }

    /** Meat is what it goes looking for; that the river it wades through is full of it goes unnoticed. */
    private void lookForFish() {
        if (this.names.stream().anyMatch(MEAT::contains)) {
            for (AbstractFish fish : this.bot.level().getEntitiesOfClass(AbstractFish.class, this.bot.getBoundingBox().inflate(24.0),
                    fish -> (fish instanceof Salmon || fish instanceof Cod) && this.bot.hasLineOfSight(fish))) {
                this.fishAt = fish.blockPosition();
                this.fishKind = fish instanceof Salmon ? "salmon" : "cod";
            }
        }
    }

    private String fish() {
        return this.fishAt == null ? "" : ". But there was " + this.fishKind + " in the water at " + this.fishAt.toShortString()
            + ", and cooked that is as good as meat: attack [\"" + this.fishKind + "\"] there, half a dozen or more, and smelt them on land";
    }

    /** In the Nether, being out of blocks on the wrong side of a lava sea is the end of it. */
    private boolean shortOfBlocks() {
        return this.bot.level().dimensionType().hasCeiling() && Kit.throwaways(this.bot) < FEW_BLOCKS;
    }

    private int walked() {
        BlockPos here = this.bot.blockPosition().subtract(this.start);
        return (int) Math.round(here.getX() * this.way.x + here.getZ() * this.way.z);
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
            // One at the bottom of a lake is no use to anybody.
            BlockPos pos = this.bot.agent().sight().find(this.bot, this.blocks, BLOCKS, 12, 16).stream()
                .filter(at -> !Terrain.sunk(this.bot.level(), at)).findFirst().orElse(null);
            if (pos != null) {
                return BuiltInRegistries.BLOCK.getKey(this.bot.level().getBlockState(pos).getBlock()).getPath()
                    + " at " + pos.toShortString();
            }
        }
        return this.structure();
    }

    private @Nullable String structure() {
        return this.bot.agent().sight().places(this.bot).stream()
            .filter(place -> (this.names.stream().anyMatch(place.name()::contains)
                    || !this.knownBefore.contains(place) && this.signsOf.stream().anyMatch(place.name()::contains))
                && place.box().getCenter().closerThan(this.bot.blockPosition(), STRUCTURES))
            .findFirst().map(place -> place.name() + " around " + place.box().getCenter().toShortString()).orElse(null);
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

    /** Only where there is a cavern overhead: from a tunnel there is nothing to be seen. */
    private Goal airy(ServerLevel level, Goal goal) {
        return new Goal() {
            @Override
            public boolean reached(int x, int y, int z) {
                if (!goal.reached(x, y, z)) {
                    return false;
                }
                BlockPos.MutableBlockPos up = new BlockPos.MutableBlockPos();
                for (int off = 2; off < HEADROOM; off++) {
                    if (!level.getBlockState(up.set(x, y + off, z)).getCollisionShape(level, up).isEmpty()) {
                        return false;
                    }
                }
                return true;
            }

            @Override
            public double heuristic(int x, int y, int z) {
                return goal.heuristic(x, y, z);
            }
        };
    }

    /** Trees, animals and villages are up in the open, however deep down it starts out; ore and lava are not. */
    private Goal leg(BlockPos to) {
        ServerLevel level = this.bot.level();
        boolean open = this.names.stream().noneMatch(name -> name.contains("ore") || name.contains("lava")
                || name.contains("debris") || name.contains("mineshaft") || name.contains("stronghold")
                || name.contains("spawner") || name.contains("end_portal") || name.contains("diamond"));
        if (open && level.dimensionType().hasCeiling()) {
            return this.airy(level, Goal.column(to.getX(), to.getZ(), AIRY));
        }
        boolean above = open && level.dimensionType().hasSkyLight();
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
        return "exploring " + this.heading + " for " + String.join(" or ", names) + ", " + this.walked()
            + " of " + this.distance + " blocks" + (this.digging != null
            ? "; first getting blocks to bridge lava with (keep them, it goes on by itself after): " + this.digging.describe() : "");

    }
}
