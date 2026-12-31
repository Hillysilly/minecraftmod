package com.hillysilly.hillysillymod.aiplayer;

import java.util.stream.Collectors;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import com.hillysilly.hillysillymod.aiplayer.task.TradeTask;
import com.hillysilly.hillysillymod.aiplayer.task.ItemFilter;
import com.hillysilly.hillysillymod.aiplayer.task.CraftTask;
import com.hillysilly.hillysillymod.aiplayer.task.Danger;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Item;
import com.hillysilly.hillysillymod.AiOnly;
import com.hillysilly.hillysillymod.aiplayer.task.BlockFilter;
import com.hillysilly.hillysillymod.jarvis.JarvisStatus;
import com.hillysilly.hillysillymod.ring.Rings;

import com.hillysilly.hillysillymod.aiplayer.path.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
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
    /** Creatures further off than {@link #SIGHT} are told by kind, up to here. */
    private static final double FAR_SIGHT = 64.0;
    private static final int FAR_KINDS = 6;
    /** Near enough to hear through a wall. */
    private static final double HEARING = 8.0;
    private static final int MAX_CREATURES = 12;
    private static final int BLOCKS_AROUND = 16;
    private static final int BLOCKS_UP = 8;
    private static final double STRUCTURE_RANGE = 192.0;
    /** As near as this, the update says what is worth having there. */
    private static final double ABOUT = 64.0;

    private WorldUpdate() {
    }

    /** What a player sees in the corner of the screen. Not told, it threw its second potion against fire while the first was working. */
    private static String effects(AiPlayer bot) {
        return bot.getActiveEffects().stream().map(effect -> {
            String name = effect.getEffect().getRegisteredName().replace("minecraft:", "");
            int seconds = effect.getDuration() / 20;
            return name + (effect.getAmplifier() > 0 ? " " + (effect.getAmplifier() + 1) : "")
                + (effect.isInfiniteDuration() ? "" : String.format(Locale.ROOT, " for %d:%02d more", seconds / 60, seconds % 60))
                + (effect.is(MobEffects.FIRE_RESISTANCE) ? " (until then neither fire, lava nor a blaze's fireballs hurt you)" : "");
        }).sorted().collect(Collectors.joining(", "));
    }

    static String of(AiPlayer bot) {
        StringBuilder out = new StringBuilder();
        out.append("You: ").append(JarvisStatus.of(bot)).append('\n');
        String effects = effects(bot);
        if (!effects.isEmpty()) {
            out.append("Working on you now: ").append(effects).append('\n');
        }
        if (bot.getFoodData().getFoodLevel() < 18 && Kit.foodSlot(bot) < 0) {
            out.append("NO FOOD: you carry nothing to eat").append(bot.getHealth() < bot.getMaxHealth() - 1.0F
                ? ", and your health does not come back until you have eaten" : "")
                .append(". Getting some comes before anything else that can wait\n");
        }
        int minutes = bot.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) / 1200;
        out.append("Played: ").append(minutes / 60).append(" h ").append(minutes % 60).append(" min, died ")
            .append(bot.getStats().getValue(Stats.CUSTOM.get(Stats.DEATHS))).append(" times\n");
        if (bot.getRespawnConfig() == null) {
            BlockPos spawn = bot.level().getServer().getRespawnData().pos();
            out.append("No bed: dying now puts you at the world's spawn, ").append(bot.level().dimension() == Level.OVERWORLD
                ? Math.round(Math.sqrt(spawn.distSqr(bot.blockPosition()))) + " blocks from here"
                : "in the Overworld, a long way from what you drop here").append('\n');
        }
        out.append("Fit for: ").append(Risk.describe(bot)).append('\n');
        String low = Risk.shortages(bot);
        if (!low.isEmpty()) {
            out.append("Running low: ").append(low).append('\n');
        }
        out.append("Place: ").append(place(bot)).append('\n');
        out.append("Around you: ").append(new View(bot).describe()).append('\n');
        String activity = bot.activity();
        out.append("Doing: ").append(bot.doing()).append(activity.isEmpty() ? "" : "; right now: " + activity)
            .append('\n');

        out.append("By the clock: ").append(bot.agent().clock().describe(bot)).append('\n');
        String stronghold = bot.level().dimension() == Level.OVERWORLD ? bot.bearings().describe(bot.position()) : "";
        if (!stronghold.isEmpty()) {
            out.append("Stronghold: ").append(stronghold).append('\n');
        }
        out.append("Creatures: ").append(creatures(bot)).append('\n');
        String distant = distant(bot);
        if (!distant.isEmpty()) {
            out.append("Creatures further off: ").append(distant).append('\n');
        }
        String shots = shots(bot);
        if (!shots.isEmpty()) {
            out.append("In the air: ").append(shots).append('\n');
        }
        String heard = bot.noises().describe(bot);
        if (!heard.isEmpty()) {
            out.append("Heard just now, out of sight: ").append(heard).append('\n');
        }
        String dragon = dragon(bot);
        if (!dragon.isEmpty()) {
            out.append("The End: ").append(dragon).append('\n');
        }
        String items = items(bot);
        if (!items.isEmpty()) {
            out.append("On the ground: ").append(items).append('\n');
        }
        String drops = bot.agent().drops().describe(bot);
        if (!drops.isEmpty()) {
            out.append("Worth fetching, seen lying: ").append(drops).append('\n');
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
        String places = bot.agent().places().describe(bot);
        if (!places.isEmpty()) {
            out.append("Yours, put down or used before: ").append(places).append('\n');
        }
        String frames = bot.agent().frames().describe(bot);
        if (!frames.isEmpty()) {
            out.append("END PORTAL ").append(frames).append("\n");
        }
        String left = bot.agent().leftBehind();
        if (!left.isEmpty()) {
            out.append("STILL THERE, left where you died: ").append(left).append('\n');
        }
        String makes = makes(bot);
        if (!makes.isEmpty()) {
            out.append("Could craft now, one of these at a time, from what you carry: ").append(makes).append('\n');
        }
        String searched = bot.agent().searched().describe(bot);
        if (!searched.isEmpty()) {
            out.append("Searched for a fortress: ").append(searched).append('\n');
        }
        String halls = bot.agent().halls().describe(bot);
        if (!halls.isEmpty()) {
            out.append("Fortress: ").append(halls).append('\n');
        }
        String structures = structures(bot);
        if (!structures.isEmpty()) {
            out.append("Structures: ").append(structures).append('\n');
        }
        return out.toString();
    }

    /** Worth having, and how many of each. */
    private static final Map<Item, Integer> KIT = new LinkedHashMap<>();

    static {
        KIT.put(Items.DIAMOND_PICKAXE, 1);
        KIT.put(Items.IRON_PICKAXE, 1);
        KIT.put(Items.SHIELD, 1);
        KIT.put(Items.IRON_SWORD, 1);
        KIT.put(Items.BUCKET, 2);
        KIT.put(Items.FLINT_AND_STEEL, 1);
        KIT.put(Items.IRON_CHESTPLATE, 1);
        KIT.put(Items.IRON_LEGGINGS, 1);
        KIT.put(Items.IRON_HELMET, 1);
        KIT.put(Items.IRON_BOOTS, 1);
        KIT.put(Items.BOW, 1);
        KIT.put(Items.ENDER_EYE, 14);
    }

    /** Claude is bad at noticing that it already has enough. */
    private static String makes(AiPlayer bot) {
        List<String> found = new ArrayList<>();
        KIT.forEach((item, wanted) -> {
            int has = 0;
            for (int slot = 0; slot < bot.getInventory().getContainerSize(); slot++) {
                ItemStack stack = bot.getInventory().getItem(slot);
                boolean counts = stack.is(item) || item == Items.BUCKET && (stack.is(Items.WATER_BUCKET)
                    || stack.is(Items.LAVA_BUCKET));
                has += counts ? stack.getCount() : 0;
            }
            if (has < wanted && CraftTask.possible(bot, item)) {
                found.add(ItemFilter.id(item) + (has > 0 ? " (you have " + has + ")" : ""));
            }
        });
        return String.join(", ", found);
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
            (bot.isInWater() ? ", in water" : "") + depth(level, pos, bot.isInWater()));
    }

    /** Whether there is a roof over it, and how far down it is if that is the ground. */
    private static String depth(ServerLevel level, BlockPos pos, boolean wet) {
        if (level.canSeeSky(pos)) {
            return "";
        }
        int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ());
        return level.dimension() == Level.OVERWORLD && surface - pos.getY() > 7
            ? ", UNDERGROUND (the surface here is at y=" + surface + ")" : wet ? "" : ", under cover";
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
            String name = entity instanceof Player player ? "player " + player.getGameProfile().name() : kind(entity);
            lines.add(String.format(Locale.ROOT, "%s #%d %s, %.0f/%.0f health%s", name, entity.getId(),
                where(bot, entity.position()), entity.getHealth(), entity.getMaxHealth(),
                bot.ignored().has(entity) ? entity instanceof Mob mob && Danger.ranged(mob)
                        ? ", you gave up getting at it or were told to ignore it, BUT IT CAN STILL SHOOT YOU: get out of its sight"
                        : ", can't get at you or told to ignore it: you pay it no heed"
                    : entity instanceof Mob mob && mob.getTarget() == bot ? ", AFTER YOU"
                    : entity instanceof Player player ? outfit(player)
                    : entity instanceof AbstractVillager villager ? trade(villager) : ""));
        }
        if (near.size() > MAX_CREATURES) {
            lines.add("and " + (near.size() - MAX_CREATURES) + " more");
        }
        return String.join("; ", lines);
    }

    /** Young ones say so: they give nothing, and young piglins don't trade. */
    private static String kind(LivingEntity entity) {
        return (entity.isBaby() ? "young " : "") + shorten(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
    }

    /** By kind, and where the nearest is: enough to go hunting, or to keep away. */
    private static String distant(AiPlayer bot) {
        List<LivingEntity> far = bot.level().getEntitiesOfClass(LivingEntity.class, bot.getBoundingBox().inflate(FAR_SIGHT),
            entity -> entity != bot && entity.isAlive() && !entity.isSpectator()
                && !bot.getBoundingBox().inflate(SIGHT).intersects(entity.getBoundingBox()) && bot.hasLineOfSight(entity));
        far.sort(Comparator.comparingDouble(bot::distanceToSqr));
        Map<String, List<LivingEntity>> kinds = new LinkedHashMap<>();
        for (LivingEntity entity : far) {
            kinds.computeIfAbsent(kind(entity), kind -> new ArrayList<>()).add(entity);
        }
        List<String> lines = new ArrayList<>();
        kinds.forEach((kind, those) -> {
            if (lines.size() < FAR_KINDS) {
                lines.add(kind + (those.size() > 1 ? " x" + those.size() + ", nearest" : "") + " #" + those.getFirst().getId()
                    + " " + where(bot, those.getFirst().position()));
            }
        });
        return String.join("; ", lines);
    }

    /** Arrows, fireballs and the like that others have let fly. */
    private static String shots(AiPlayer bot) {
        List<Projectile> shots = bot.level().getEntitiesOfClass(Projectile.class, bot.getBoundingBox().inflate(SIGHT),
            shot -> shot.isAlive() && shot.getOwner() != bot && shot.getDeltaMovement().lengthSqr() > 0.01
                && bot.hasLineOfSight(shot));
        shots.sort(Comparator.comparingDouble(bot::distanceToSqr));
        Map<String, List<Projectile>> kinds = new LinkedHashMap<>();
        for (Projectile shot : shots) {
            kinds.computeIfAbsent(shorten(BuiltInRegistries.ENTITY_TYPE.getKey(shot.getType()).toString()),
                kind -> new ArrayList<>()).add(shot);
        }
        List<String> lines = new ArrayList<>();
        kinds.forEach((kind, those) -> {
            Projectile nearest = those.getFirst();
            boolean atIt = nearest.getDeltaMovement().normalize().dot(bot.getEyePosition().subtract(nearest.position())
                .normalize()) > 0.9;
            lines.add(kind + (those.size() > 1 ? " x" + those.size() + ", nearest" : "") + " " + where(bot, nearest.position())
                + (atIt ? ", COMING AT YOU" : "") + (nearest.getOwner() == null ? ""
                    : ", from " + shorten(BuiltInRegistries.ENTITY_TYPE.getKey(nearest.getOwner().getType()).toString())
                        + " #" + nearest.getOwner().getId()));
        });
        return String.join("; ", lines);
    }

    private static String trade(AbstractVillager villager) {
        String does = TradeTask.profession(villager);
        return villager.isBaby() ? ", a child" : ", " + switch (does) {
            case "none" -> "without a trade: a job block makes it take one up";
            case "nitwit" -> "will never trade";
            default -> does + (villager instanceof Villager worker ? " level " + worker.getVillagerData().level() : ", trades");
        } + (villager.isSleeping() ? ", asleep" : "");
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
            + crystals.getFirst().blockPosition().toShortString()
            + "; any one of them heals the dragon 2 health a second whenever it is within about 32 blocks, perched on the portal too"));
        for (EnderDragon dragon : bot.level().getDragons()) {
            if (dragon.nearestCrystal != null) {
                parts.add("the crystal at " + dragon.nearestCrystal.blockPosition().toShortString() + " is HEALING it right now");
            }
        }
        return String.join("; ", parts);
    }

    private static String items(AiPlayer bot) {
        Map<String, Integer> counts = new TreeMap<>();
        Entity nearest = null;
        for (ItemEntity item : bot.level().getEntitiesOfClass(ItemEntity.class,
                bot.getBoundingBox().inflate(Drops.RANGE), item -> item.isAlive()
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
            if (name.endsWith("_ore") && Terrain.sunk(level, pos)) {
                name += " deep under water (leave it)";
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
                lines.add(place.name() + (place.around(bot.level()).isInside(bot.blockPosition()) ? " (you are in it)" : "")
                    + " around x=" + middle.getX() + " z=" + middle.getZ()
                    // Of what lies on or under the ground the game only says at which height it was planned.
                    + (place.settles() ? "" : ", y=" + place.box().minY() + " to " + place.box().maxY())
                    + (middle.closerThan(bot.blockPosition(), ABOUT) && !Loot.about(place.name()).isEmpty()
                        ? " (" + Loot.about(place.name()) + ")" : ""));
            }
        }
        return String.join("; ", lines);
    }

    /** "12 blocks NE, 3 up". */
    static String where(AiPlayer bot, Vec3 at) {
        Vec3 to = at.subtract(bot.position());
        String text = String.format(Locale.ROOT, "%.0f blocks %s", to.horizontalDistance(), compass(to));
        if (Math.abs(to.y) >= 2.0) {
            text += String.format(Locale.ROOT, " and %.0f %s", Math.abs(to.y), to.y > 0 ? "up" : "down");
        }
        return text;
    }

    static String compass(Vec3 to) {
        String[] compass = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
        return compass[Math.floorMod(Math.round(Math.toDegrees(Math.atan2(-to.x, to.z)) / 45.0), 8)];
    }

    private static String shorten(String id) {
        return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
    }
}
