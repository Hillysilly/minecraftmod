package com.hillysilly.hillysillymod.aiplayer;

import com.hillysilly.hillysillymod.AiOnly;
import com.hillysilly.hillysillymod.aiplayer.task.BlockFilter;
import com.hillysilly.hillysillymod.jarvis.JarvisStatus;
import com.hillysilly.hillysillymod.ring.Rings;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * What an AI player can see and feel right now, as text for Claude: where it
 * is, how it is, what it carries, who and what is around, and any structures.
 *
 * <p>Short on purpose, since one goes out every few seconds and stays in the
 * conversation. It is also meant to be fair: creatures have to be in sight or
 * very close, and blocks have to have a side showing.
 */
final class WorldUpdate {
    private static final double SIGHT = 32.0;
    /** Near enough to hear through a wall. */
    private static final double HEARING = 8.0;
    private static final int MAX_CREATURES = 12;
    private static final int BLOCKS_AROUND = 16;
    private static final int BLOCKS_UP = 8;
    private static final int STRUCTURE_CHUNKS = 6;

    private WorldUpdate() {
    }

    static String of(AiPlayer bot) {
        StringBuilder out = new StringBuilder();
        out.append("You: ").append(JarvisStatus.of(bot)).append('\n');
        out.append("Place: ").append(place(bot)).append('\n');
        String activity = bot.activity();
        out.append("Doing: ").append(bot.doing()).append(activity.isEmpty() ? "" : "; right now: " + activity)
            .append('\n');

        out.append("Creatures: ").append(creatures(bot)).append('\n');
        String dragon = dragon(bot);
        if (!dragon.isEmpty()) {
            out.append("The End: ").append(dragon).append('\n');
        }
        String items = items(bot);
        if (!items.isEmpty()) {
            out.append("On the ground: ").append(items).append('\n');
        }
        String blocks = blocks(bot);
        if (!blocks.isEmpty()) {
            out.append("Blocks of note: ").append(blocks).append('\n');
        }
        String structures = structures(bot);
        if (!structures.isEmpty()) {
            out.append("Structures: ").append(structures).append('\n');
        }
        return out.toString();
    }

    private static String place(AiPlayer bot) {
        ServerLevel level = bot.level();
        BlockPos pos = bot.blockPosition();
        long time = Math.floorMod(level.getDefaultClockTime(), 24000L);
        String biome = level.getBiome(pos).getRegisteredName();
        int ring = Rings.of(pos.getX(), pos.getZ());
        String tougher = AiOnly.ON ? "" : String.format(Locale.ROOT, ", ring %d (monsters have %.0fx health)", ring,
            Rings.healthMultiplier(ring));
        return String.format(Locale.ROOT, "x=%d y=%d z=%d, %s, %s%s, facing %s, "
                + "%s (time %d)%s, on %s%s",
            pos.getX(), pos.getY(), pos.getZ(), shorten(level.dimension().identifier().toString()), shorten(biome),
            tougher, bot.getDirection().getName(),
            time < 12500 ? "day" : time < 13500 ? "dusk" : time < 23000 ? "night" : "dawn", time,
            level.isThundering() ? ", thunderstorm" : level.isRaining() ? ", raining" : "",
            shorten(BuiltInRegistries.BLOCK.getKey(level.getBlockState(bot.getOnPos()).getBlock()).toString()),
            bot.isInWater() ? ", in water" : level.canSeeSky(pos) ? "" : ", under cover");
    }

    private static String creatures(AiPlayer bot) {
        List<LivingEntity> near = bot.level().getEntitiesOfClass(LivingEntity.class,
            bot.getBoundingBox().inflate(SIGHT), entity -> entity != bot && entity.isAlive() && !entity.isSpectator()
                && (bot.distanceTo(entity) < HEARING || bot.hasLineOfSight(entity)));
        near.sort(Comparator.comparingDouble(bot::distanceToSqr));
        if (near.isEmpty()) {
            return "none in sight";
        }
        List<String> lines = new ArrayList<>();
        for (LivingEntity entity : near.subList(0, Math.min(MAX_CREATURES, near.size()))) {
            String name = entity instanceof Player player ? "player " + player.getGameProfile().name()
                : shorten(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
            lines.add(String.format(Locale.ROOT, "%s #%d %s, %.0f/%.0f health%s", name, entity.getId(),
                where(bot, entity.position()), entity.getHealth(), entity.getMaxHealth(),
                entity instanceof Mob mob && mob.getTarget() == bot ? ", AFTER YOU" : ""));
        }
        if (near.size() > MAX_CREATURES) {
            lines.add("and " + (near.size() - MAX_CREATURES) + " more");
        }
        return String.join("; ", lines);
    }

    /** The dragon and its crystals, which are seen from anywhere on the island. */
    private static String dragon(AiPlayer bot) {
        if (bot.level().dimension() != Level.END) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        for (EnderDragon dragon : bot.level().getDragons()) {
            parts.add(String.format(Locale.ROOT, "ender_dragon #%d %s, %.0f/%.0f health, %s", dragon.getId(),
                where(bot, dragon.position()), dragon.getHealth(), dragon.getMaxHealth(),
                dragon.getPhaseManager().getCurrentPhase().isSitting() ? "PERCHED on the portal" : "flying"));
        }
        List<EndCrystal> crystals = bot.level().getEntitiesOfClass(EndCrystal.class,
            bot.getBoundingBox().inflate(128.0));
        crystals.sort(Comparator.comparingDouble(bot::distanceToSqr));
        parts.add(crystals.size() + " end crystals left" + (crystals.isEmpty() ? "" : ", nearest at "
            + crystals.getFirst().blockPosition().toShortString()));
        return String.join("; ", parts);
    }

    private static String items(AiPlayer bot) {
        Map<String, Integer> counts = new TreeMap<>();
        Entity nearest = null;
        for (ItemEntity item : bot.level().getEntitiesOfClass(ItemEntity.class,
                bot.getBoundingBox().inflate(16.0), Entity::isAlive)) {
            counts.merge(shorten(BuiltInRegistries.ITEM.getKey(item.getItem().getItem()).toString()),
                item.getItem().getCount(), Integer::sum);
            if (nearest == null || bot.distanceToSqr(item) < bot.distanceToSqr(nearest)) {
                nearest = item;
            }
        }
        if (nearest == null) {
            return "";
        }
        List<String> lines = new ArrayList<>();
        counts.forEach((name, count) -> lines.add(name + " x" + count));
        return String.join(", ", lines) + "; nearest " + where(bot, nearest.position());
    }

    /** The nearest of each kind of block worth knowing about, and how many there are. */
    private static String blocks(AiPlayer bot) {
        record Found(BlockPos nearest, int count) {
        }
        ServerLevel level = bot.level();
        BlockPos from = bot.blockPosition();
        Map<BlockState, String> names = new IdentityHashMap<>();
        Map<String, Found> found = new LinkedHashMap<>();
        for (BlockPos pos : BlockPos.betweenClosed(from.offset(-BLOCKS_AROUND, -BLOCKS_UP, -BLOCKS_AROUND),
                from.offset(BLOCKS_AROUND, BLOCKS_UP, BLOCKS_AROUND))) {
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            String name = names.computeIfAbsent(state, WorldUpdate::ofNote);
            if (name.isEmpty() || !BlockFilter.exposed(level, pos)) {
                continue;
            }
            found.merge(name, new Found(pos.immutable(), 1), (a, b) -> new Found(
                b.nearest.distSqr(from) < a.nearest.distSqr(from) ? b.nearest : a.nearest, a.count + 1));
        }
        List<String> lines = new ArrayList<>();
        found.forEach((name, seen) -> lines.add(name + (seen.count > 1 ? " x" + seen.count + ", nearest" : "")
            + " at " + seen.nearest.getX() + " " + seen.nearest.getY() + " " + seen.nearest.getZ()));
        return String.join("; ", lines);
    }

    /** What to call a block in the update, or nothing for one not worth a mention. */
    private static String ofNote(BlockState state) {
        String id = shorten(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
        boolean notable = id.endsWith("_ore") || state.hasBlockEntity() || state.is(BlockTags.LOGS)
            || state.is(BlockTags.BEDS) || state.is(Blocks.CRAFTING_TABLE) || state.is(Blocks.LAVA)
            || state.is(Blocks.OBSIDIAN) || state.is(Blocks.ANCIENT_DEBRIS) || state.is(Blocks.NETHER_PORTAL)
            || state.is(Blocks.END_PORTAL) || state.is(Blocks.END_PORTAL_FRAME) || state.is(Blocks.GILDED_BLACKSTONE)
            || state.is(Blocks.PUMPKIN) || state.is(Blocks.MELON) || state.is(Blocks.HAY_BLOCK);
        return !notable ? "" : BlockFilter.flowing(state) ? "flowing_" + id : id;

    }

    private static String structures(AiPlayer bot) {
        ServerLevel level = bot.level();
        Registry<Structure> registry = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
        int cx = SectionPos.blockToSectionCoord(bot.getBlockX());
        int cz = SectionPos.blockToSectionCoord(bot.getBlockZ());
        List<String> lines = new ArrayList<>();
        for (int x = cx - STRUCTURE_CHUNKS; x <= cx + STRUCTURE_CHUNKS; x++) {
            for (int z = cz - STRUCTURE_CHUNKS; z <= cz + STRUCTURE_CHUNKS; z++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) {
                    continue;
                }
                for (StructureStart start : chunk.getAllStarts().values()) {
                    if (!start.isValid()) {
                        continue;
                    }
                    Identifier id = registry.getKey(start.getStructure());
                    BoundingBox box = start.getBoundingBox();
                    BlockPos middle = box.getCenter();
                    lines.add((id == null ? "something" : shorten(id.toString()))
                        + (box.isInside(bot.blockPosition()) ? " (you are in it)" : "")
                        + " around " + middle.getX() + " " + middle.getY() + " " + middle.getZ());
                }
            }
        }
        return String.join("; ", lines);
    }

    /** "12 blocks NE, 3 up". */
    static String where(AiPlayer bot, Vec3 at) {
        Vec3 to = at.subtract(bot.position());
        String[] compass = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
        int point = Math.floorMod(Math.round(Math.toDegrees(Math.atan2(-to.x, to.z)) / 45.0), 8);
        String text = String.format(Locale.ROOT, "%.0f blocks %s", to.horizontalDistance(), compass[point]);
        if (Math.abs(to.y) >= 2.0) {
            text += String.format(Locale.ROOT, " and %.0f %s", Math.abs(to.y), to.y > 0 ? "up" : "down");
        }
        return text;
    }

    private static String shorten(String id) {
        return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
    }
}
