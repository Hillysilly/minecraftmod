package com.hillysilly.hillysillymod.assassin;

import com.hillysilly.hillysillymod.fakeplayer.FakePlayer;
import com.hillysilly.hillysillymod.fakeplayer.FightBrain;
import com.hillysilly.hillysillymod.ring.Rings;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Who has an assassin after them, and when one comes and goes. The rules, as
 * the user set them (2026-11-01):
 *
 * <ul>
 *   <li>Hunted: a real player in the Overworld at ring 3 or further (7500+
 *       blocks from 0,0), in survival or adventure, not on peaceful, not
 *       wearing an Assassin's Cloak.</li>
 *   <li>One assassin per hunted player. It appears 20 to 30 blocks away, out
 *       of sight if it can (behind terrain, or behind the player), at their
 *       height, and comes for them.</li>
 *   <li>Killed: the next one comes at once (the next check, within half a
 *       second) - which is why a spawn point out there is a bad idea.</li>
 *   <li>More than 100 blocks between them: the old one vanishes and a fresh
 *       one, at full health, appears near the player.</li>
 *   <li>The player leaves ring 3, puts on the cloak, switches to creative or
 *       spectator, the world goes peaceful, or they log out: it vanishes.</li>
 *   <li>The player dies: it stays and picks up what they dropped, and goes
 *       on hunting them if they come back within 100 blocks. Otherwise it
 *       vanishes, and what it carried is lost.</li>
 * </ul>
 */
public final class Assassins {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The first ring where they hunt. */
    public static final int RING = 3;
    /** How far a player can get from their assassin before it is replaced. */
    private static final double ESCAPE = 100.0;
    private static final double SPAWN_MIN = 20.0;
    private static final double SPAWN_MAX = 30.0;
    /** Ticks between checks. */
    private static final int EVERY = 10;
    /** How far a dead player's assassin looks for their things. */
    private static final double LOOT_RANGE = 12.0;

    /** Hunted player's id to their assassin. Server thread only. */
    private static final Map<UUID, Assassin> ACTIVE = new HashMap<>();

    private Assassins() {}

    static void register() {
        TickEvent.ServerTickEvent.Post.BUS.addListener(event -> tick(event.server()));
        ServerStoppingEvent.BUS.addListener(event -> {
            for (Assassin assassin : ACTIVE.values()) {
                assassin.despawn();
            }
            ACTIVE.clear();
        });
    }

    /** Whether this player is out where assassins hunt, with nothing keeping them off. */
    public static boolean hunted(ServerPlayer player) {
        return !(player instanceof FakePlayer)
            && player.level().dimension() == Level.OVERWORLD
            && Rings.of(player.getX(), player.getZ()) >= RING
            && player.gameMode.getGameModeForPlayer().isSurvival()
            && player.level().getDifficulty() != Difficulty.PEACEFUL
            && !AssassinContent.wearsCloak(player);
    }

    private static void tick(MinecraftServer server) {
        if (server.getTickCount() % EVERY != 0) {
            return;
        }
        // Forget the dead and the gone; recall any whose player logged out.
        for (Iterator<Map.Entry<UUID, Assassin>> it = ACTIVE.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, Assassin> entry = it.next();
            Assassin assassin = entry.getValue();
            if (!assassin.isAlive() || assassin.isRemoved()
                || server.getPlayerList().getPlayer(assassin.getUUID()) != assassin) {
                it.remove();
            } else if (server.getPlayerList().getPlayer(entry.getKey()) == null) {
                assassin.despawn();
                it.remove();
            }
        }

        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            if (player instanceof FakePlayer) {
                continue;
            }
            Assassin assassin = ACTIVE.get(player.getUUID());
            if (!player.isAlive()) {
                if (assassin != null) {
                    gatherLoot(assassin);
                }
                continue;
            }
            if (!hunted(player)) {
                if (assassin != null) {
                    assassin.despawn();
                    ACTIVE.remove(player.getUUID());
                }
                continue;
            }
            if (assassin != null && (assassin.level() != player.level() || assassin.distanceTo(player) > ESCAPE)) {
                assassin.despawn();
                ACTIVE.remove(player.getUUID());
                assassin = null;
            }
            if (assassin == null) {
                Assassin fresh = spawnFor(server, player);
                if (fresh != null) {
                    ACTIVE.put(player.getUUID(), fresh);
                }
                continue;
            }
            // Back on its player (they respawned close by, or it had been
            // gathering their things): the player object is new after a death.
            FightBrain brain = assassin.brain();
            if (brain == null || brain.target() != player) {
                assassin.fight(player, FightBrain.Difficulty.NORMAL);
            }
        }
    }

    /** Its player is dead: walk over what they dropped. */
    private static void gatherLoot(Assassin assassin) {
        if (assassin.brain() != null) {
            return; // still finishing the fight; the brain stops when it sees them dead
        }
        List<ItemEntity> items = assassin.level().getEntitiesOfClass(ItemEntity.class,
            assassin.getBoundingBox().inflate(LOOT_RANGE), item -> item.isAlive() && !item.getItem().isEmpty());
        ItemEntity nearest = items.stream().min(Comparator.comparingDouble(assassin::distanceToSqr)).orElse(null);
        if (nearest == null) {
            assassin.actions.setForward(0.0F);
            assassin.actions.setSprinting(false);
            return;
        }
        assassin.actions.lookAt(nearest.position().add(0.0, 0.2, 0.0));
        assassin.actions.setForward(1.0F);
        assassin.actions.setSprinting(true);
    }

    /** A new assassin near the player, or null if there is nowhere to put one this time. */
    private static @Nullable Assassin spawnFor(MinecraftServer server, ServerPlayer player) {
        ServerLevel level = player.level();
        RandomSource random = player.getRandom();
        BlockPos fallback = null;
        for (int attempt = 0; attempt < 24; attempt++) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            double distance = SPAWN_MIN + random.nextDouble() * (SPAWN_MAX - SPAWN_MIN);
            int x = Mth.floor(player.getX() + Math.cos(angle) * distance);
            int z = Mth.floor(player.getZ() + Math.sin(angle) * distance);
            BlockPos spot = standable(level, x, z, player.getBlockY());
            if (spot == null) {
                continue;
            }
            if (!seenBy(player, spot)) {
                return place(server, level, player, spot);
            }
            if (fallback == null) {
                fallback = spot;
            }
        }
        return fallback == null ? null : place(server, level, player, fallback);
    }

    private static Assassin place(MinecraftServer server, ServerLevel level, ServerPlayer player, BlockPos spot) {
        String name = "Assassin";
        for (int n = 2; server.getPlayerList().getPlayerByName(name) != null; n++) {
            name = "Assassin" + n;
        }
        Vec3 pos = Vec3.atBottomCenterOf(spot);
        Vec3 to = player.position().subtract(pos);
        float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
        Assassin assassin = Assassin.spawn(server, level, name, pos, yaw, player);
        LOGGER.info("{} sent after {} at {}", name, player.getGameProfile().name(), spot.toShortString());
        return assassin;
    }

    /**
     * Somewhere to stand in this column near height y: solid ground under it,
     * room for a player, no fluid. Closest to y first, within ten blocks.
     */
    private static @Nullable BlockPos standable(ServerLevel level, int x, int z, int y) {
        if (!level.hasChunkAt(new BlockPos(x, y, z)) || !level.getWorldBorder().isWithinBounds(x, z)) {
            return null;
        }
        for (int i = 0; i <= 20; i++) {
            int dy = (i % 2 == 0) ? i / 2 : -(i + 1) / 2;
            BlockPos feet = new BlockPos(x, y + dy, z);
            if (feet.getY() <= level.getMinY() || feet.getY() + 1 >= level.getMaxY()) {
                continue;
            }
            BlockPos below = feet.below();
            if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty()
                && level.getFluidState(below).isEmpty()
                && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()
                && level.getFluidState(feet).isEmpty() && level.getFluidState(feet.above()).isEmpty()) {
                return feet;
            }
        }
        return null;
    }

    /** Whether the player could see someone standing there: in front of them, with nothing in the way. */
    private static boolean seenBy(ServerPlayer player, BlockPos spot) {
        Vec3 eye = player.getEyePosition();
        Vec3 head = Vec3.atBottomCenterOf(spot).add(0.0, 1.6, 0.0);
        if (player.getLookAngle().dot(head.subtract(eye).normalize()) < 0.0) {
            return false; // behind them
        }
        return player.level().clip(new ClipContext(eye, head, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
            player)).getType() == HitResult.Type.MISS;
    }
}
