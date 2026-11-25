package com.hillysilly.hillysillymod.jarvis;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;
import org.slf4j.Logger;

import java.io.ByteArrayOutputStream;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Jarvis's eyes. A screenshot cannot be taken on the server, which never
 * renders anything, so the owner's own game takes it: the server sends a
 * {@link Shot} naming where to look from, the client renders a few frames
 * from there ({@code client/JarvisCamera}) and sends the PNG back in
 * {@link Part}s. Pieces, because a packet from client to server is capped
 * near 32 KB.
 *
 * <p>Network rule: a part is only accepted from the player the shot was asked
 * of. Another client cannot answer, or spoil, someone else's shot.
 */
public final class JarvisVision {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Bytes of PNG per packet, under the serverbound payload cap with room to spare. */
    public static final int PART_BYTES = 28_000;
    /** A shot bigger than this is refused rather than assembled. */
    private static final int MAX_BYTES = 6_000_000;

    /** Server to client: render from here, looking this way, and send it back. */
    public record Shot(int id, double x, double y, double z, float yaw, float pitch) {}

    /** Client to server: one piece of a shot, or why it could not be taken. */
    public record Part(int id, int index, int total, byte[] data, String error) {}

    /** One shot in flight. Only touched on the server thread, where parts arrive. */
    private static final class Pending {
        final UUID owner;
        final CompletableFuture<byte[]> result = new CompletableFuture<>();
        byte[][] parts;

        Pending(UUID owner) {
            this.owner = owner;
        }
    }

    private static final Map<Integer, Pending> PENDING = new ConcurrentHashMap<>();
    private static final AtomicInteger IDS = new AtomicInteger();

    private static final SimpleChannel CHANNEL = ChannelBuilder
        .named(Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "jarvis"))
        .networkProtocolVersion(1)
        .simpleChannel()
        .messageBuilder(Shot.class, NetworkDirection.PLAY_TO_CLIENT)
        .encoder((shot, buffer) -> {
            buffer.writeVarInt(shot.id());
            buffer.writeDouble(shot.x());
            buffer.writeDouble(shot.y());
            buffer.writeDouble(shot.z());
            buffer.writeFloat(shot.yaw());
            buffer.writeFloat(shot.pitch());
        })
        .decoder(buffer -> new Shot(buffer.readVarInt(), buffer.readDouble(), buffer.readDouble(),
            buffer.readDouble(), buffer.readFloat(), buffer.readFloat()))
        .consumerMainThread(JarvisVision::onShot)
        .add()
        .messageBuilder(Part.class, NetworkDirection.PLAY_TO_SERVER)
        .encoder((part, buffer) -> {
            buffer.writeVarInt(part.id());
            buffer.writeVarInt(part.index());
            buffer.writeVarInt(part.total());
            buffer.writeByteArray(part.data());
            buffer.writeUtf(part.error(), 200);
        })
        .decoder(buffer -> new Part(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
            buffer.readByteArray(PART_BYTES), buffer.readUtf(200)))
        .consumerMainThread(JarvisVision::onPart)
        .add();

    /** Handed the shot on the client; set by {@code client/JarvisCamera}. */
    private static volatile java.util.function.Consumer<Shot> clientHandler;

    private JarvisVision() {}

    /** Touches the channel so it is built while the mod is constructed. */
    static void register() {
        LOGGER.debug("Jarvis vision channel {}", CHANNEL);
        // Nothing waiting on a shot has a time limit, so a shot whose player
        // has gone must be failed here or it would be waited on for ever.
        PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(event -> {
            UUID gone = event.getEntity().getUUID();
            PENDING.values().stream().filter(pending -> pending.owner.equals(gone)).toList()
                .forEach(pending -> pending.result.completeExceptionally(
                    new IllegalStateException("the player left before the picture arrived")));
        });
    }

    /** Client side: who takes the shots. Set once, by the client's own setup. */
    public static void setClientHandler(java.util.function.Consumer<Shot> handler) {
        clientHandler = handler;
    }

    /** Server side: ask the owner's game for a picture. Server thread. */
    static CompletableFuture<byte[]> request(ServerPlayer owner, double x, double y, double z,
                                             float yaw, float pitch) {
        int id = IDS.incrementAndGet();
        Pending pending = new Pending(owner.getUUID());
        PENDING.put(id, pending);
        // however it ends, it stops being pending
        pending.result.whenComplete((bytes, error) -> PENDING.remove(id));
        CHANNEL.send(new Shot(id, x, y, z, yaw, pitch), PacketDistributor.PLAYER.with(owner));
        return pending.result;
    }

    /** Client side: send a finished PNG, or the reason there is none. */
    public static void reply(int id, byte[] png, String error) {
        if (png == null) {
            CHANNEL.send(new Part(id, 0, 1, new byte[0], error), PacketDistributor.SERVER.noArg());
            return;
        }
        int total = Math.max(1, (png.length + PART_BYTES - 1) / PART_BYTES);
        for (int index = 0; index < total; index++) {
            int from = index * PART_BYTES;
            byte[] data = java.util.Arrays.copyOfRange(png, from, Math.min(png.length, from + PART_BYTES));
            CHANNEL.send(new Part(id, index, total, data, ""), PacketDistributor.SERVER.noArg());
        }
    }

    private static void onShot(Shot shot, CustomPayloadEvent.Context context) {
        // Reached only on a client; the handler lives in the client package.
        java.util.function.Consumer<Shot> handler = clientHandler;
        if (FMLEnvironment.dist == Dist.CLIENT && handler != null) {
            handler.accept(shot);
        }
    }

    private static void onPart(Part part, CustomPayloadEvent.Context context) {
        ServerPlayer sender = context.getSender();
        Pending pending = PENDING.get(part.id());
        if (sender == null || pending == null || !pending.owner.equals(sender.getUUID())) {
            return; // not asked of this player, or already over
        }
        if (!part.error().isEmpty()) {
            pending.result.completeExceptionally(new IllegalStateException(part.error()));
            return;
        }
        if (pending.parts == null && part.total() >= 1 && (long) part.total() * PART_BYTES <= MAX_BYTES) {
            pending.parts = new byte[part.total()][];
        }
        if (pending.parts == null || pending.parts.length != part.total()
            || part.index() < 0 || part.index() >= part.total()) {
            pending.result.completeExceptionally(new IllegalStateException("bad screenshot parts"));
            return;
        }
        pending.parts[part.index()] = part.data();
        for (byte[] piece : pending.parts) {
            if (piece == null) {
                return;
            }
        }
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        for (byte[] piece : pending.parts) {
            png.writeBytes(piece);
        }
        pending.result.complete(png.toByteArray());
    }
}
