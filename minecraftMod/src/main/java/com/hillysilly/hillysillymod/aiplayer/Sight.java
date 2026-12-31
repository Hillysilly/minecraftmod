package com.hillysilly.hillysillymod.aiplayer;

import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.task.BlockFilter;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.Predicate;

/**
 * What an AI player has seen: nothing is known to it through a wall. A block
 * counts as seen once a line from its eyes gets to one of its sides, and the
 * ones worth knowing about are remembered, as anybody would remember the coal
 * they walked past. A structure counts from the first bit of it in view.
 *
 * <p>It belongs to the agent and not to the body, so dying costs no memories.
 * Server thread only.
 */
public final class Sight {
    /** How far it takes note of ores and the like as it goes, and how often it looks. */
    private static final int AROUND = 20;
    private static final int UP = 10;
    private static final int EVERY = 20;
    private static final int KEPT = 6000;
    /** Blocks one search may check for being in sight. */
    private static final int LOOKS = 1500;
    /** How far it can make out ore, chests and portals, and how many chunk sections of that it looks through a tick. */
    private static final double FAR = 80.0;
    private static final int FAR_CHUNKS = 5;
    private static final int FAR_SECTIONS = 3;
    private static final int SWEEP = 4;
    /** What the update calls further off, and the most it lists: of one kind, and in all. */
    private static final double LISTED = 128.0;
    private static final int OF_A_KIND = 3;
    private static final int LISTED_AT_MOST = 14;
    /** As near as this to another, they are one vein. */
    private static final double VEIN = 6.0;
    /** How far a building shows; the fog of the Nether swallows it sooner. */
    private static final double STRUCTURE_RANGE = 160.0;
    private static final double STRUCTURE_RANGE_NETHER = 112.0;
    /** Looks at one structure at a time, each at another piece of it, and at them all together. */
    private static final int STRUCTURE_LOOKS = 24;
    private static final int STRUCTURE_RAYS = 240;

    /** A structure it has seen some of. */
    public record Place(String name, BoundingBox box) {
        /** Whether it is set down on the ground or the sea floor as it is built, so that the height given for it means nothing. */
        boolean settles() {
            return this.name.startsWith("shipwreck") || this.name.startsWith("ocean_ruin") || this.name.startsWith("buried")
                || this.name.startsWith("igloo") || this.name.startsWith("ruined_portal");
        }

        /** Where to look for what is in it. */
        public BoundingBox around(ServerLevel level) {
            BoundingBox near = this.box.inflatedBy(3);
            return this.settles() ? new BoundingBox(near.minX(), level.getMinY(), near.minZ(), near.maxX(), level.getMaxY(),
                near.maxZ()) : near;
        }
    }

    private final Map<ResourceKey<Level>, LongLinkedOpenHashSet> blocks = new HashMap<>();
    private final Map<ResourceKey<Level>, Map<String, Place>> places = new HashMap<>();
    private final Map<BlockState, Boolean> notable = new IdentityHashMap<>();

    /** The chunk sections round it, nearest first, and how far through them it is. */
    private static final List<int[]> SECTIONS = sections();
    private int swept;
    /** Where it stood when it began going through them, and whether it has been through them all from there. */
    private BlockPos sweptFrom = BlockPos.ZERO;
    private boolean tookItIn;
    private static final double SAME_VIEW = 2.0;
    /** Even from one spot, a look round now and then, for what has been dug open. */
    private static final int AGAIN = 600;

    private static List<int[]> sections() {
        List<int[]> sections = new ArrayList<>();
        for (int x = -FAR_CHUNKS; x <= FAR_CHUNKS; x++) {
            for (int y = -FAR_SECTIONS; y <= FAR_SECTIONS; y++) {
                for (int z = -FAR_CHUNKS; z <= FAR_CHUNKS; z++) {
                    sections.add(new int[] {x, y, z});
                }
            }
        }
        sections.sort(Comparator.comparingInt(at -> at[0] * at[0] + at[1] * at[1] + at[2] * at[2]));
        return sections;
    }

    void tick(AiPlayer bot) {
        this.lookFar(bot);
        if (bot.tickCount % EVERY == 0) {
            this.lookAround(bot);
        } else if (bot.tickCount % (2 * EVERY) == EVERY / 2) {
            this.lookForPlaces(bot);
        }
    }

    // ---- blocks ----------------------------------------------------------------

    /** Whether a block is worth remembering, and a word in an update. */
    static boolean ofNote(BlockState state) {
        return isOre(state) || state.hasBlockEntity() || state.is(BlockTags.LOGS)
            || state.is(BlockTags.BEDS) || state.is(Blocks.CRAFTING_TABLE) || state.is(Blocks.LAVA)
            || state.is(Blocks.OBSIDIAN) || state.is(Blocks.NETHER_PORTAL)
            || state.is(Blocks.END_PORTAL) || state.is(Blocks.END_PORTAL_FRAME) || state.is(Blocks.GILDED_BLACKSTONE)
            || state.is(Blocks.GOLD_BLOCK) || state.is(Blocks.PUMPKIN) || state.is(Blocks.MELON) || state.is(Blocks.HAY_BLOCK);
    }

    private static boolean isOre(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().endsWith("_ore")
            || state.is(Blocks.ANCIENT_DEBRIS);
    }

    private LongLinkedOpenHashSet seen(AiPlayer bot) {
        return this.blocks.computeIfAbsent(bot.level().dimension(), key -> new LongLinkedOpenHashSet());
    }

    private void lookAround(AiPlayer bot) {
        ServerLevel level = bot.level();
        BlockPos from = bot.blockPosition();
        LongLinkedOpenHashSet seen = this.seen(bot);
        for (BlockPos pos : BlockPos.betweenClosed(from.offset(-AROUND, -UP, -AROUND), from.offset(AROUND, UP, AROUND))) {
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!state.isAir() && this.notable.computeIfAbsent(state, Sight::ofNote) && !seen.contains(pos.asLong())
                && sees(bot, pos)) {
                this.remember(seen, pos);
            }
        }
    }

    /** Trees and lava are for close by: there is no end to them. */
    private boolean farNotable(BlockState state) {
        return this.notable.computeIfAbsent(state, Sight::ofNote) && !state.is(BlockTags.LOGS) && !state.is(Blocks.LAVA);
    }

    /** A few chunk sections a tick, so that it takes in everything round it every few seconds. */
    private void lookFar(AiPlayer bot) {
        if (this.tookItIn && bot.tickCount % AGAIN != 0 && bot.blockPosition().closerThan(this.sweptFrom, SAME_VIEW)) {
            return;
        }
        if (this.tookItIn) {
            this.tookItIn = false;
            this.swept = 0;
            this.sweptFrom = bot.blockPosition();
        }
        ServerLevel level = bot.level();
        LongLinkedOpenHashSet seen = this.seen(bot);
        SectionPos here = SectionPos.of(bot.blockPosition());
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < SWEEP; i++) {
            if (this.swept >= SECTIONS.size()) {
                this.tookItIn = true;
                return;
            }
            int[] at = SECTIONS.get(this.swept++);
            SectionPos there = here.offset(at[0], at[1], at[2]);
            LevelChunk chunk = level.getChunkSource().getChunkNow(there.x(), there.z());
            int index = level.getSectionIndexFromSectionY(there.y());
            if (chunk == null || index < 0 || index >= chunk.getSectionsCount()) {
                continue;
            }
            LevelChunkSection section = chunk.getSection(index);
            if (section.hasOnlyAir() || !section.maybeHas(this::farNotable)) {
                continue;
            }
            for (int n = 0; n < 4096; n++) {
                int x = n & 15;
                int y = n >> 8;
                int z = n >> 4 & 15;
                if (this.farNotable(section.getBlockState(x, y, z))) {
                    pos.set(there.minBlockX() + x, there.minBlockY() + y, there.minBlockZ() + z);
                    if (!seen.contains(pos.asLong()) && pos.closerToCenterThan(bot.position(), FAR) && sees(bot, pos)) {
                        this.remember(seen, pos);
                    }
                }
            }
        }
    }

    /** The chests and barrels it has seen in there, nearest first. */
    public List<BlockPos> containers(AiPlayer bot, BoundingBox in) {
        return this.remembered(bot, state -> state.getBlock() instanceof ChestBlock && !state.is(Blocks.ENDER_CHEST)
            || state.is(Blocks.BARREL)).stream().filter(in::isInside).toList();
    }

    /** The end portal frames it has seen that are this near. */
    List<BlockPos> frames(AiPlayer bot, double range) {
        return this.remembered(bot, state -> state.is(Blocks.END_PORTAL_FRAME)).stream()
            .filter(pos -> pos.closerToCenterThan(bot.position(), range)).toList();
    }

    /** The spawners it has seen in this dimension and that are still there. */
    public List<BlockPos> spawners(AiPlayer bot) {
        return this.remembered(bot, state -> state.is(Blocks.SPAWNER));
    }

    /** What it remembers of these, nearest first. Forgets what is no longer there. */
    private List<BlockPos> remembered(AiPlayer bot, Predicate<BlockState> wanted) {
        List<BlockPos> found = new ArrayList<>();
        for (LongIterator it = this.seen(bot).iterator(); it.hasNext(); ) {
            BlockPos pos = BlockPos.of(it.nextLong());
            if (!pos.closerToCenterThan(bot.position(), LISTED) || !bot.level().isLoaded(pos)) {
                continue;
            }
            BlockState state = bot.level().getBlockState(pos);
            if (!ofNote(state)) {
                it.remove();
            } else if (wanted.test(state)) {
                found.add(pos);
            }
        }
        found.sort(Comparator.comparingDouble(pos -> pos.distSqr(bot.blockPosition())));
        return found;
    }

    /** Ores, chests and the like that it has seen beyond what an update lists as near, vein by vein. */
    String farOff(AiPlayer bot) {
        Map<String, List<BlockPos>> veins = new LinkedHashMap<>();
        Map<BlockPos, Integer> sizes = new HashMap<>();
        for (BlockPos pos : this.remembered(bot, this::farNotable)) {
            if (WorldUpdate.near(bot.blockPosition(), pos) || Terrain.sunk(bot.level(), pos)) {
                continue;
            }
            List<BlockPos> same = veins.computeIfAbsent(BlockFilter.name(bot.level().getBlockState(pos)),
                key -> new ArrayList<>());
            BlockPos vein = same.stream().filter(other -> other.closerThan(pos, VEIN)).findFirst().orElse(pos);
            if (vein == pos) {
                same.add(pos);
            }
            sizes.merge(vein, 1, Integer::sum);
        }
        List<String> lines = new ArrayList<>();
        veins.forEach((name, places) -> places.stream().limit(OF_A_KIND).forEach(pos -> {
            if (lines.size() < LISTED_AT_MOST) {
                lines.add(name + (sizes.get(pos) > 1 ? " x" + sizes.get(pos) : "") + " at " + pos.getX() + " " + pos.getY()
                    + " " + pos.getZ());
            }
        }));
        return String.join("; ", lines);
    }

    /** The same as {@link #find}, and then those it saw further off. */
    List<BlockPos> findAnywhere(AiPlayer bot, BlockFilter filter, int radius, int height, int most) {
        List<BlockPos> found = this.find(bot, filter, radius, height, most);
        for (BlockPos pos : this.remembered(bot, filter::matches)) {
            if (found.size() < most && !found.contains(pos)) {
                found.add(pos);
            }
        }
        return found;
    }

    private void remember(LongLinkedOpenHashSet seen, BlockPos pos) {
        if (seen.size() >= KEPT) {
            seen.removeFirstLong();
        }
        seen.add(pos.asLong());
    }

    /** Whether it can see this block, or the empty space there, from where it stands. */
    public static boolean sees(AiPlayer bot, BlockPos pos) {
        ServerLevel level = bot.level();
        Vec3 eyes = bot.getEyePosition();
        if (level.getBlockState(pos).isAir()) {
            return Goal.clear(level, eyes, Vec3.atCenterOf(pos), pos);
        }
        return BlockFilter.exposed(level, pos) && Goal.bare(level, eyes, pos);
    }

    /** Whether it sees this block now, or has before. */
    public boolean knows(AiPlayer bot, BlockPos pos) {
        LongLinkedOpenHashSet seen = this.seen(bot);
        if (seen.contains(pos.asLong())) {
            return true;
        }
        if (!sees(bot, pos)) {
            return false;
        }
        if (this.notable.computeIfAbsent(bot.level().getBlockState(pos), Sight::ofNote)) {
            this.remember(seen, pos);
        }
        return true;
    }

    /** The nearest of these that it knows of, nearest first. Of water and lava, only sources. */
    public List<BlockPos> find(AiPlayer bot, BlockFilter filter, int radius, int height, int most) {
        List<BlockPos> found = new ArrayList<>();
        int looks = 0;
        for (BlockPos pos : filter.exposed(bot.level(), bot.blockPosition(), radius, height)) {
            if (found.size() >= most || ++looks > LOOKS) {
                break;
            }
            if (this.knows(bot, pos)) {
                found.add(pos);
            }
        }
        return found;
    }

    // ---- structures --------------------------------------------------------------

    /** Those it has seen in this dimension. */
    public List<Place> places(AiPlayer bot) {
        return List.copyOf(this.places.getOrDefault(bot.level().dimension(), Map.of()).values());
    }

    /** The parts of those of this name that it has seen some of and that lie about. */
    List<BoundingBox> parts(AiPlayer bot, String name) {
        Set<String> known = this.places.getOrDefault(bot.level().dimension(), Map.of()).keySet();
        List<BoundingBox> parts = new ArrayList<>();
        for (Optional<Standing> met : this.standing.getOrDefault(bot.level().dimension(), Map.of()).values()) {
            met.filter(one -> one.name.contains(name) && known.contains(one.key)
                    && one.start.getBoundingBox().inflatedBy(64).isInside(bot.blockPosition()))
                .ifPresent(one -> one.start.getPieces().forEach(piece -> parts.add(piece.getBoundingBox())));
        }
        return parts;
    }

    /** One that some part of lies about, whether it has seen any of it or not. */
    private record Standing(String key, String name, StructureStart start) {
    }

    /** Those met so far: looking one up can mean reading the chunk it starts in from disk. */
    private final Map<ResourceKey<Level>, Map<String, Optional<Standing>>> standing = new HashMap<>();

    private void lookForPlaces(AiPlayer bot) {
        ServerLevel level = bot.level();
        Map<String, Place> known = this.places.computeIfAbsent(level.dimension(), key -> new LinkedHashMap<>());
        double range = level.dimension() == Level.NETHER ? STRUCTURE_RANGE_NETHER : STRUCTURE_RANGE;
        List<Standing> about = new ArrayList<>(this.about(bot, (int) (range / 16.0)));
        Random random = new Random(bot.getRandom().nextLong());
        Collections.shuffle(about, random);
        int rays = STRUCTURE_RAYS;
        for (Standing one : about) {
            if (known.containsKey(one.key)) {
                continue;
            }
            List<BoundingBox> pieces = new ArrayList<>();
            for (StructurePiece piece : one.start.getPieces()) {
                BoundingBox box = piece.getBoundingBox();
                if (box.isInside(bot.blockPosition())) {
                    pieces.clear();
                    known.put(one.key, new Place(one.name, one.start.getBoundingBox()));
                    break;
                }
                if (bot.position().distanceTo(Vec3.atCenterOf(box.getCenter())) <= range) {
                    pieces.add(box);
                }
            }
            Collections.shuffle(pieces, random);
            for (BoundingBox box : pieces.subList(0, Math.min(STRUCTURE_LOOKS, pieces.size()))) {
                if (--rays < 0) {
                    return; // the rest another time
                }
                if (this.glimpses(bot, box)) {
                    known.put(one.key, new Place(one.name, one.start.getBoundingBox()));
                    break;
                }
            }
        }
    }

    /** Every chunk knows which structures reach into it, wherever those start. */
    private Collection<Standing> about(AiPlayer bot, int chunks) {
        ServerLevel level = bot.level();
        Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        Map<String, Optional<Standing>> met = this.standing.computeIfAbsent(level.dimension(), key -> new HashMap<>());
        Map<String, Standing> about = new LinkedHashMap<>();
        int cx = SectionPos.blockToSectionCoord(bot.getBlockX());
        int cz = SectionPos.blockToSectionCoord(bot.getBlockZ());
        for (int x = cx - chunks; x <= cx + chunks; x++) {
            for (int z = cz - chunks; z <= cz + chunks; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) {
                    continue;
                }
                chunk.getAllReferences().forEach((structure, starts) -> {
                    Identifier id = registry.getKey(structure);
                    if (id == null) {
                        return;
                    }
                    for (long at : starts) {
                        String key = id + "@" + ChunkPos.getX(at) + "," + ChunkPos.getZ(at);
                        met.computeIfAbsent(key, unmet -> {
                            List<StructureStart> found = new ArrayList<>();
                            level.structureManager().fillStartsForStructure(structure, LongSet.of(at), found::add);
                            return found.stream().findFirst().map(start -> new Standing(key, id.getPath(), start));
                        }).ifPresent(one -> about.put(key, one));
                    }
                });
            }
        }
        return about.values();
    }

    /** One look at some point of it, a different one each time. */
    boolean glimpses(AiPlayer bot, BoundingBox box) {
        Vec3 point = new Vec3(box.minX() + bot.getRandom().nextDouble() * box.getXSpan(),
            box.minY() + bot.getRandom().nextDouble() * box.getYSpan(),
            box.minZ() + bot.getRandom().nextDouble() * box.getZSpan());
        BlockHitResult hit = bot.level().clip(new ClipContext(bot.getEyePosition(), point, ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS || box.isInside(hit.getBlockPos());
    }
}
