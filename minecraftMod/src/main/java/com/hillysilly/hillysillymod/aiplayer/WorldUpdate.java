package com.hillysilly.hillysillymod.aiplayer;

import com.hillysilly.hillysillymod.AiOnly;
import com.hillysilly.hillysillymod.aiplayer.task.BlockFilter;
import com.hillysilly.hillysillymod.jarvis.JarvisStatus;
import com.hillysilly.hillysillymod.ring.Rings;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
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
 * very close, and blocks and structures have to have been in sight: see {@link Sight}.
 */
final class WorldUpdate {
    private static final double SIGHT = 32.0;
    /** Near enough to hear through a wall. */
    private static final double HEARING = 8.0;
    private static final int MAX_CREATURES = 12;
    private static final int BLOCKS_AROUND = 16;
    private static final int BLOCKS_UP = 8;
    private static final double STRUCTURE_RANGE = 128.0;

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
        String far = bot.agent().sight().farOff(bot);
        if (!far.isEmpty()) {
            out.append("Further off, seen: ").append(far).append('\n');
        }
        String cooking = bot.agent().furnaces().describe(bot);
        if (!cooking.isEmpty()) {
            out.append("Cooking: ").append(cooking).append('\n');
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
                bot.ignored().has(entity) ? ", can't get at you or told to ignore it: you pay it no heed"
                    : entity instanceof Mob mob && mob.getTarget() == bot ? ", AFTER YOU"
                    : entity instanceof Player player ? outfit(player) : ""));
        }
        if (near.size() > MAX_CREATURES) {
            lines.add("and " + (near.size() - MAX_CREATURES) + " more");
        }
        return String.join("; ", lines);
    }

    /** What there is to see of how a player would do in a fight. */
    private static String outfit(Player player) {
        ItemStack held = player.getMainHandItem();
        return (held.isEmpty() ? ", empty-handed"
                : ", holding " + shorten(BuiltInRegistries.ITEM.getKey(held.getItem()).toString()))
            + ", " + player.getArmorValue() + " armour" + (player.isCreative() ? ", creative mode: can't be hurt" : "");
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
                bot.getBoundingBox().inflate(16.0), item -> item.isAlive()
                    && (bot.distanceTo(item) < HEARING || bot.hasLineOfSight(item)))) {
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

    /** Whether {@link #blocks} looks as far as this. */
    static boolean near(BlockPos from, BlockPos pos) {
        return Math.abs(pos.getX() - from.getX()) <= BLOCKS_AROUND && Math.abs(pos.getZ() - from.getZ()) <= BLOCKS_AROUND
            && Math.abs(pos.getY() - from.getY()) <= BLOCKS_UP;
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
            if (name.isEmpty() || !bot.agent().sight().knows(bot, pos)) {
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
        return !Sight.ofNote(state) ? "" : BlockFilter.flowing(state) ? "flowing_" + id : id;

    }

    /** Only those it has seen some of. */
    private static String structures(AiPlayer bot) {
        List<String> lines = new ArrayList<>();
        for (Sight.Place place : bot.agent().sight().places(bot)) {
            BlockPos middle = place.box().getCenter();
            if (middle.closerThan(bot.blockPosition(), STRUCTURE_RANGE)) {
                lines.add(place.name() + (place.box().isInside(bot.blockPosition()) ? " (you are in it)" : "")
                    + " around " + middle.getX() + " " + middle.getY() + " " + middle.getZ());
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
