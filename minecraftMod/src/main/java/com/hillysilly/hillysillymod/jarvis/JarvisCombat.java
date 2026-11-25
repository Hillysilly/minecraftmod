package com.hillysilly.hillysillymod.jarvis;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.logging.LogUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;
import org.slf4j.Logger;

import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * {@code fightassist}: Jarvis locks on to one enemy and, for as long as the
 * owner set in their suit interface (five seconds by default),
 * the owner's game aims for them and swings at the right moments
 * ({@code client/FightAssistClient}).
 *
 * <p>The server picks the target, since it sees every entity: within
 * {@link #RANGE} blocks and in line of sight, another player first (not one in
 * creative or spectator, and not a teammate), otherwise the nearest hostile mob
 * or anything already hunting the owner. Then it says "Locked on" and hands the
 * target to the owner's client, which does the aiming and attacking through
 * the ordinary attack path. So the server still checks every hit's reach as
 * for any other swing; the assist is a steady hand, not a longer arm.
 *
 * <p>When the owner names a target ("analyse Steve's fight pattern", "lock on
 * to that zombie"), that name wins over everything above: a player's name, a
 * mob's name tag, or a kind of mob, matched loosely ("cave spider",
 * "cave_spider" and "cave spiders" are the same). Naming someone can pick out
 * a teammate or a passive mob, since the owner asked. But a named target that
 * is not in sight locks on to nothing at all, rather than falling back to the
 * usual choice, which could be the friend standing beside them.
 *
 * <p>Network rule: it only ever turns its owner's aim, on its owner's game.
 */
public final class JarvisCombat {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** How far Jarvis looks for something to lock on to. */
    static final double RANGE = 24.0;

    /** Server to client: track this entity, and hit it when the hit is clean. */
    public record Assist(int targetId, int ticks) {}

    private static final SimpleChannel CHANNEL = ChannelBuilder
        .named(Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "jarvis_fight"))
        .networkProtocolVersion(1)
        .simpleChannel()
        .messageBuilder(Assist.class, NetworkDirection.PLAY_TO_CLIENT)
        .encoder((assist, buffer) -> {
            buffer.writeVarInt(assist.targetId());
            buffer.writeVarInt(assist.ticks());
        })
        .decoder(buffer -> new Assist(buffer.readVarInt(), buffer.readVarInt()))
        .consumerMainThread(JarvisCombat::onAssist)
        .add();

    /** Handed the assist on the client; set by {@code client/FightAssistClient}. */
    private static volatile Consumer<Assist> clientHandler;

    private JarvisCombat() {}

    /** Touches the channel so it is built while the mod is constructed. */
    static void register() {
        LOGGER.debug("Jarvis fight channel {}", CHANNEL);
    }

    public static void setClientHandler(Consumer<Assist> handler) {
        clientHandler = handler;
    }

    /**
     * Picks a target and starts the assist. Server thread. {@code wanted} is a
     * name the owner gave, or null to let Jarvis choose. Returns what
     * happened, for Claude.
     */
    static String lockOn(ServerPlayer owner, String wanted) {
        // Everything that could be hit: alive, in range and in sight, and not
        // a player who cannot be hurt.
        List<LivingEntity> near = owner.level().getEntitiesOfClass(LivingEntity.class,
            owner.getBoundingBox().inflate(RANGE), entity -> entity != owner && entity.isAlive()
                && owner.distanceTo(entity) <= RANGE && owner.hasLineOfSight(entity)
                && !(entity instanceof Player player && (player.isSpectator() || player.isCreative())));
        Comparator<LivingEntity> nearest = Comparator.comparingDouble(owner::distanceToSqr);

        LivingEntity target;
        if (wanted != null && !normalise(wanted).isEmpty()) {
            // the best kind of match first, then the nearest of those
            target = near.stream()
                .filter(entity -> match(entity, wanted) >= 0)
                .min(Comparator.<LivingEntity>comparingInt(entity -> match(entity, wanted))
                    .thenComparing(nearest))
                .orElse(null);
            if (target == null) {
                Jarvis.say(owner, "No " + wanted.strip() + " in sight, sir. Not locking on.");
                return "Nothing matching \"" + wanted.strip() + "\" is in sight within " + (int) RANGE
                    + " blocks, so fight assist did not lock on to anything. Call it again without a "
                    + "target to take the nearest enemy instead.";
            }
        } else {
            List<LivingEntity> hostile = near.stream().filter(entity -> !entity.isAlliedTo(owner)).toList();
            target = hostile.stream()
                .filter(entity -> entity instanceof Player)
                .min(nearest)
                .orElseGet(() -> hostile.stream()
                    .filter(entity -> entity instanceof Enemy
                        || entity instanceof Mob mob && mob.getTarget() == owner)
                    .min(nearest)
                    .orElse(null));
            if (target == null) {
                Jarvis.say(owner, "Nothing hostile in sight, sir.");
                return "No enemy in sight within " + (int) RANGE + " blocks; nothing to lock on to.";
            }
        }

        String name = target.getDisplayName().getString();
        Jarvis.say(owner, "Locked on: " + name + ".");
        // as long as the owner set in their suit interface, five seconds unless changed
        int seconds = JarvisSettings.of(owner).fightSeconds();
        CHANNEL.send(new Assist(target.getId(), seconds * 20), PacketDistributor.PLAYER.with(owner));
        return String.format(Locale.ROOT,
            "Locked on to %s (%s), %.0f blocks away. Fight assist is tracking them and taking every "
                + "clean hit in reach for the next %d seconds.",
            name, target instanceof Player ? "a player" : "a mob", owner.distanceTo(target),
            seconds);
    }

    /**
     * The best match for a name within {@code range} of the player, nearest
     * first among equals. Line of sight is not needed (an orbital strike comes
     * from above). Null when nothing answers to it.
     */
    public static @Nullable LivingEntity named(ServerPlayer player, String wanted, double range) {
        return player.level().getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(range),
                entity -> entity != player && entity.isAlive() && !entity.isSpectator()
                    && player.distanceTo(entity) <= range && match(entity, wanted) >= 0)
            .stream()
            .min(Comparator.<LivingEntity>comparingInt(entity -> match(entity, wanted))
                .thenComparingDouble(player::distanceToSqr))
            .orElse(null);
    }

    /** What the player's crosshair is on: a living thing, else the block, else nothing. */
    public record Aim(@Nullable LivingEntity entity, @Nullable Vec3 spot) {}

    public static Aim aim(ServerPlayer player, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0F);
        Vec3 end = eye.add(look.scale(range));
        HitResult block = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE, player));
        Vec3 limit = block.getType() == HitResult.Type.MISS ? end : block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, limit,
            player.getBoundingBox().expandTowards(look.scale(range)).inflate(1.0),
            entity -> entity instanceof LivingEntity living && living.isAlive() && !living.isSpectator(),
            eye.distanceToSqr(limit));
        if (hit != null && hit.getEntity() instanceof LivingEntity living) {
            return new Aim(living, living.position());
        }
        return new Aim(null, block.getType() == HitResult.Type.MISS ? null : block.getLocation());
    }

    /**
     * How well an entity answers to a name: 0 a player's exact name, 1 a name
     * tag, 2 the kind of mob, 3 part of a player's name or of the kind; -1 no
     * match. Spaces, underscores, case and a plural "s" are ignored.
     */
    private static int match(LivingEntity entity, String wanted) {
        String want = normalise(wanted);
        String kind = normalise(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath());
        String kindName = normalise(entity.getType().getDescription().getString());
        if (entity instanceof Player player && same(normalise(player.getGameProfile().name()), want)) {
            return 0;
        }
        if (entity.hasCustomName() && same(normalise(entity.getCustomName().getString()), want)) {
            return 1;
        }
        if (same(kind, want) || same(kindName, want)) {
            return 2;
        }
        if (want.length() >= 3) {
            for (String form : forms(want)) {
                if (kind.contains(form)) {
                    return 3;
                }
            }
            if (entity instanceof Player player && normalise(player.getGameProfile().name()).startsWith(want)) {
                return 3;
            }
        }
        return -1;
    }

    private static boolean same(String name, String want) {
        for (String form : forms(want)) {
            if (name.equals(form)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The name as given and the singulars it could be a plural of: "zombies"
     * gives zombies, zombie and zombi, "witches" gives witch among them. Only
     * the real one will match anything.
     */
    private static List<String> forms(String want) {
        List<String> forms = new java.util.ArrayList<>(List.of(want));
        if (want.endsWith("s") && want.length() > 3) {
            forms.add(want.substring(0, want.length() - 1));
        }
        if (want.endsWith("es") && want.length() > 4) {
            forms.add(want.substring(0, want.length() - 2));
        }
        return forms;
    }

    private static String normalise(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    private static void onAssist(Assist assist, CustomPayloadEvent.Context context) {
        Consumer<Assist> handler = clientHandler;
        if (FMLEnvironment.dist == Dist.CLIENT && handler != null) {
            handler.accept(assist);
        }
    }
}
