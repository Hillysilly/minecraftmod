package com.hillysilly.hillysillymod.ring;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.attribute.BedRule;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeLayer;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.attribute.WeatherAttributes;
import net.minecraft.world.clock.ClockManager;
import net.minecraft.world.clock.ClockNetworkState;
import net.minecraft.world.clock.WorldClock;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.timeline.Timeline;
import net.minecraftforge.common.util.Result;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.SleepingTimeCheckEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.level.SleepFinishedTimeEvent;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Longer nights further out: every place shows the time {@link RingTime}
 * says it looks like in its ring.
 *
 * <p>Minecraft 26.2 has one clock per dimension, so the clock itself is never
 * changed. What changes is everything that reads it:
 *
 * <ul>
 * <li><b>The sky</b>, for each player: every tick, a player outside ring 0 is
 * sent their own copy of the clock, at their ring's time and running at their
 * ring's rate, so between packets the client moves it at the right speed.
 * The client then draws the sun, moon, stars, sky colour and daylight from it
 * as usual, and needs no code of its own. Vanilla only sends the clock on
 * login, a dimension change or a time change, so this copy is not overwritten
 * in between; when it is, the next tick puts it back.</li>
 * <li><b>The world, by position</b>, on the server: the environment
 * attributes that come from the day's timelines (sky light, monsters burning,
 * villager schedules, daylight detectors, the clock item) are sampled at the
 * ring's time for wherever they are asked about. See {@link #rebuild}.</li>
 * <li><b>Monster spawning</b>: the darkness test reads one dimension-wide
 * value, so for a monster spawn in an outer ring it is rerun with that ring's
 * darkness. See {@link #onSpawnCheck}.</li>
 * <li><b>Beds</b>: you can sleep when it looks dark where you are, and
 * sleeping through the night wakes everyone at the time that looks like
 * sunrise to the sleeper furthest out.</li>
 * </ul>
 *
 * <p>Only the Overworld clock is warped, so this reaches the Overworld and the
 * Deep Sea, which share it. The Nether and the End have no day.
 */
public final class RingNight {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** The ring each player's clock was last sent for. */
    private static final Map<UUID, Integer> SENT = new HashMap<>();
    /** Set while a spawn check is being rerun, so it does not recurse. */
    private static final ThreadLocal<Boolean> RECHECKING = ThreadLocal.withInitial(() -> false);

    private RingNight() {}

    public static void register() {
        LevelEvent.Load.BUS.addListener(RingNight::onLevelLoad);
        TickEvent.ServerTickEvent.Post.BUS.addListener(event -> syncClocks(event.server()));
        PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(event -> SENT.remove(event.getEntity().getUUID()));
        SleepingTimeCheckEvent.BUS.addListener(RingNight::onSleepCheck);
        SleepFinishedTimeEvent.BUS.addListener(RingNight::onSleepFinished);
        MobSpawnEvent.SpawnPlacementCheck.BUS.addListener(RingNight::onSpawnCheck);
    }

    /** Whether this level's day runs on the Overworld clock. */
    private static boolean warped(ServerLevel level) {
        return level.dimensionType().defaultClock().filter(RingNight::isOverworldClock).isPresent();
    }

    private static boolean isOverworldClock(Holder<WorldClock> clock) {
        return clock.is(WorldClocks.OVERWORLD);
    }

    // --- the sky, per player ----------------------------------------------

    private static void syncClocks(MinecraftServer server) {
        ClientboundSetTimePacket real = null;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ServerLevel level = player.level();
            int ring = warped(level) ? Rings.of(player.getX(), player.getZ()) : 0;
            Integer last = SENT.get(player.getUUID());
            if (ring == 0 && (last == null || last == 0)) {
                continue;
            }
            if (real == null) {
                real = server.clockManager().createFullSyncPacket();
            }
            Map<Holder<WorldClock>, ClockNetworkState> updates = new HashMap<>();
            for (Map.Entry<Holder<WorldClock>, ClockNetworkState> entry : real.clockUpdates().entrySet()) {
                if (isOverworldClock(entry.getKey())) {
                    updates.put(entry.getKey(), apparent(entry.getValue(), ring));
                }
            }
            player.connection.send(new ClientboundSetTimePacket(real.gameTime(), updates));
            SENT.put(player.getUUID(), ring);
        }
    }

    /** The clock as it looks in this ring, still moving at the right speed. */
    private static ClockNetworkState apparent(ClockNetworkState state, int ring) {
        double ticks = state.totalTicks() + state.partialTick();
        double shown = RingTime.apparent(ticks, ring);
        long whole = (long) Math.floor(shown);
        float rate = (float) (state.rate() * RingTime.rate(ticks, ring));
        return new ClockNetworkState(whole, (float) (shown - whole), rate);
    }

    // --- the world, by position -------------------------------------------

    private static void onLevelLoad(LevelEvent.Load event) {
        if (event.getLevel() instanceof ServerLevel level && warped(level)) {
            try {
                level.setEnvironmentAttributes(rebuild(level));
            } catch (RuntimeException e) {
                LOGGER.error("Could not give {} ring-based nights; it keeps vanilla's", level.dimension(), e);
            }
        }
    }

    /**
     * The level's environment attributes, built as vanilla builds them, with
     * one change for every attribute a day timeline drives.
     *
     * <p>Vanilla's layers run in order: dimension, biome, timelines, weather.
     * The timeline layers only know the clock, not where they are being asked
     * about. So each such attribute gets two positional layers around them:
     * the first notes the value going in, and the second, outside ring 0,
     * throws away what the timelines made of it and samples the same
     * timelines at the ring's time instead.
     *
     * <p>A dimension-wide read skips positional layers, so it still gets
     * vanilla's time. That keeps everything that has no position (the
     * dimension's sky darkness, the time commands) on the real clock.
     */
    private static EnvironmentAttributeSystem rebuild(ServerLevel level) {
        EnvironmentAttributeSystem.Builder builder = EnvironmentAttributeSystem.builder();
        builder.addConstantLayer(level.dimensionType().attributes());
        BiomeManager biomes = level.getBiomeManager();
        level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BIOME).listElements()
            .flatMap(biome -> biome.value().getAttributes().keySet().stream())
            .distinct()
            .forEach(attribute -> addBiomeLayer(builder, attribute, biomes));

        List<Holder<Timeline>> timelines = new ArrayList<>();
        level.dimensionType().timelines().forEach(timelines::add);
        Set<EnvironmentAttribute<?>> timed = new LinkedHashSet<>();
        for (Holder<Timeline> timeline : timelines) {
            if (isOverworldClock(timeline.value().clock())) {
                timed.addAll(timeline.value().attributes());
            }
        }

        Map<EnvironmentAttribute<?>, ThreadLocal<Object>> noted = new HashMap<>();
        for (EnvironmentAttribute<?> attribute : timed) {
            ThreadLocal<Object> note = new ThreadLocal<>();
            noted.put(attribute, note);
            addNoteLayer(builder, attribute, note);
        }
        ClockManager clocks = level.clockManager();
        for (Holder<Timeline> timeline : timelines) {
            builder.addTimelineLayer(timeline, clocks);
        }
        for (EnvironmentAttribute<?> attribute : timed) {
            addRingLayer(builder, attribute, noted.get(attribute), timelines, clocks);
        }

        if (level.canHaveWeather()) {
            WeatherAttributes.addBuiltinLayers(builder, WeatherAttributes.WeatherAccess.from(level));
        }
        return builder.build();
    }

    /** Vanilla's biome layer, which is private in EnvironmentAttributeSystem. */
    private static <V> void addBiomeLayer(EnvironmentAttributeSystem.Builder builder,
                                          EnvironmentAttribute<V> attribute, BiomeManager biomes) {
        builder.addPositionalLayer(attribute, (value, pos, weights) -> {
            if (weights != null && attribute.isSpatiallyInterpolated()) {
                return weights.applyAttributeLayer(attribute, value);
            }
            return biomes.getNoiseBiomeAtPosition(pos.x, pos.y, pos.z).value()
                .getAttributes().applyModifier(attribute, value);
        });
    }

    private static <V> void addNoteLayer(EnvironmentAttributeSystem.Builder builder,
                                         EnvironmentAttribute<V> attribute, ThreadLocal<Object> note) {
        builder.addPositionalLayer(attribute, (value, pos, weights) -> {
            note.set(value);
            return value;
        });
    }

    /**
     * Outside ring 0, the timelines again from the noted value, sampled at
     * the ring's time. One set of samplers per ring, each reading a clock
     * that shows that ring's time; a sampler caches by the id it is given,
     * and the real clock's tick is the id, since the ring's time is a
     * function of it.
     */
    @SuppressWarnings("unchecked")
    private static <V> void addRingLayer(EnvironmentAttributeSystem.Builder builder,
                                         EnvironmentAttribute<V> attribute, ThreadLocal<Object> note,
                                         List<Holder<Timeline>> timelines, ClockManager clocks) {
        List<List<EnvironmentAttributeLayer.TimeBased<V>>> byRing = new ArrayList<>();
        byRing.add(List.of());
        for (int ring = 1; ring <= Rings.LAST; ring++) {
            ClockManager ringClock = ringClock(clocks, ring);
            List<EnvironmentAttributeLayer.TimeBased<V>> samplers = new ArrayList<>();
            for (Holder<Timeline> timeline : timelines) {
                if (timeline.value().attributes().contains(attribute)) {
                    samplers.add(timeline.value().createTrackSampler(attribute, ringClock));
                }
            }
            byRing.add(samplers);
        }
        Holder<WorldClock>[] overworld = new Holder[1];
        for (Holder<Timeline> timeline : timelines) {
            if (isOverworldClock(timeline.value().clock())) {
                overworld[0] = timeline.value().clock();
            }
        }
        builder.addPositionalLayer(attribute, (value, pos, weights) -> {
            int ring = Rings.of(pos.x, pos.z);
            Object before = note.get();
            if (ring == 0 || before == null) {
                return value;
            }
            int id = (int) clocks.getTotalTicks(overworld[0]);
            V result = (V) before;
            for (EnvironmentAttributeLayer.TimeBased<V> sampler : byRing.get(ring)) {
                result = sampler.applyTimeBased(result, id);
            }
            return result;
        });
    }

    /** The real clocks, except that the Overworld clock shows this ring's time. */
    private static ClockManager ringClock(ClockManager clocks, int ring) {
        return clock -> isOverworldClock(clock)
            ? (long) Math.floor(RingTime.apparent(clocks.getTotalTicks(clock), ring))
            : clocks.getTotalTicks(clock);
    }

    /** The sky darkness at this position, as {@code Level.skyDarken} would be in its ring. */
    private static int skyDarken(ServerLevel level, BlockPos pos) {
        float light = level.environmentAttributes().getValue(EnvironmentAttributes.SKY_LIGHT_LEVEL, Vec3.atCenterOf(pos));
        return (int) (15.0F - light);
    }

    // --- monster spawning -------------------------------------------------

    /**
     * Reruns a monster's spawn rules with its ring's darkness.
     *
     * <p>Vanilla's darkness test ({@code Monster.isDarkEnoughToSpawn}) reads
     * {@code Level.skyDarken}, one number for the whole dimension. Every
     * monster's own rules run again with that field set to the ring's value
     * and put back after, so slimes, drowned and this mod's mobs all keep
     * their own logic. Only monsters, only in an outer ring, and only when the
     * ring's darkness differs from the dimension's.
     */
    private static void onSpawnCheck(MobSpawnEvent.SpawnPlacementCheck event) {
        if (RECHECKING.get()
            || event.getEntityType().getCategory() != MobCategory.MONSTER
            || !(event.getLevel() instanceof ServerLevel level)
            || !warped(level)) {
            return;
        }
        BlockPos pos = event.getPos();
        if (Rings.of(pos.getX(), pos.getZ()) == 0) {
            return;
        }
        int ringDarken = skyDarken(level, pos);
        int realDarken = level.skyDarken;
        if (ringDarken == realDarken) {
            return;
        }
        boolean allowed;
        RECHECKING.set(true);
        level.skyDarken = ringDarken;
        try {
            allowed = SpawnPlacements.checkSpawnRules(event.getEntityType(), level,
                event.getSpawnReason(), pos, event.getRandom());
        } finally {
            level.skyDarken = realDarken;
            RECHECKING.set(false);
        }
        event.setResult(allowed ? Result.ALLOW : Result.DENY);
    }

    // --- beds ---------------------------------------------------------------

    /** You may sleep when it looks dark where you are, in a dimension that sleeps when dark. */
    private static void onSleepCheck(SleepingTimeCheckEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level) || !warped(level)) {
            return;
        }
        BlockPos pos = event.getSleepingLocation().orElse(event.getEntity().blockPosition());
        if (Rings.of(pos.getX(), pos.getZ()) == 0) {
            return;
        }
        BedRule rule = level.environmentAttributes().getValue(EnvironmentAttributes.BED_RULE, Vec3.atCenterOf(pos));
        if (rule.canSleep() != BedRule.Rule.WHEN_DARK) {
            return;
        }
        event.setResult(skyDarken(level, pos) >= 4 ? Result.ALLOW : Result.DENY);
    }

    /** Wake everyone when it looks like sunrise to the sleeper furthest out. */
    private static void onSleepFinished(SleepFinishedTimeEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !warped(level)) {
            return;
        }
        int ring = 0;
        for (ServerPlayer player : level.players()) {
            if (player.isSleeping()) {
                ring = Math.max(ring, Rings.of(player.getX(), player.getZ()));
            }
        }
        if (ring == 0) {
            return;
        }
        Optional<Holder<WorldClock>> clock = level.dimensionType().defaultClock();
        long now = level.clockManager().getTotalTicks(clock.orElseThrow());
        event.setTimeAddition(RingTime.nextSunrise(now, ring));
    }
}
