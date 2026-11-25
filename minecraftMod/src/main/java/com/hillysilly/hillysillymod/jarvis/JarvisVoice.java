package com.hillysilly.hillysillymod.jarvis;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;
import org.slf4j.Logger;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Push to talk: what a player says while holding the key is recorded on their
 * own game ({@code client/JarvisVoiceClient}), sent here in pieces, and handed
 * to {@link Jarvis#hear}, which has the bridge turn it into text and then
 * treats it like a line typed to Jarvis.
 *
 * <p>The audio is raw 16-bit mono PCM at {@link #RATE} Hz, the format speech
 * recognisers want, in parts under the serverbound packet cap. A clip is
 * capped at {@link #MAX_SECONDS}, which is a size limit on one recording, not
 * a limit on Jarvis. Each player's pieces are kept apart, and only the sender's
 * own clip is assembled for them.
 */
public final class JarvisVoice {
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final int RATE = 16_000;
    public static final int MAX_SECONDS = 30;
    private static final int PART_BYTES = 28_000;
    private static final int MAX_BYTES = RATE * 2 * MAX_SECONDS;

    /** Client to server: one piece of a recording. */
    public record Clip(int id, int index, int total, byte[] data) {}

    private static final class Assembly {
        final int id;
        final byte[][] parts;

        Assembly(int id, int total) {
            this.id = id;
            this.parts = new byte[total][];
        }
    }

    /** One recording being put together per player; server thread only. */
    private static final Map<UUID, Assembly> ASSEMBLING = new ConcurrentHashMap<>();
    private static final AtomicInteger IDS = new AtomicInteger();

    private static final SimpleChannel CHANNEL = ChannelBuilder
        .named(Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "jarvis_voice"))
        .networkProtocolVersion(1)
        .simpleChannel()
        .messageBuilder(Clip.class, NetworkDirection.PLAY_TO_SERVER)
        .encoder((clip, buffer) -> {
            buffer.writeVarInt(clip.id());
            buffer.writeVarInt(clip.index());
            buffer.writeVarInt(clip.total());
            buffer.writeByteArray(clip.data());
        })
        .decoder(buffer -> new Clip(buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
            buffer.readByteArray(PART_BYTES)))
        .consumerMainThread(JarvisVoice::onClip)
        .add();

    private JarvisVoice() {}

    /** Touches the channel so it is built while the mod is constructed. */
    static void register() {
        LOGGER.debug("Jarvis voice channel {}", CHANNEL);
        PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(
            event -> ASSEMBLING.remove(event.getEntity().getUUID()));
    }

    /** Client side: send one finished recording. */
    public static void send(byte[] pcm) {
        int id = IDS.incrementAndGet();
        int total = Math.max(1, (pcm.length + PART_BYTES - 1) / PART_BYTES);
        for (int index = 0; index < total; index++) {
            int from = index * PART_BYTES;
            CHANNEL.send(new Clip(id, index, total,
                    Arrays.copyOfRange(pcm, from, Math.min(pcm.length, from + PART_BYTES))),
                PacketDistributor.SERVER.noArg());
        }
    }

    private static void onClip(Clip clip, CustomPayloadEvent.Context context) {
        ServerPlayer sender = context.getSender();
        if (sender == null || clip.total() < 1 || (long) clip.total() * PART_BYTES > MAX_BYTES + PART_BYTES
            || clip.index() < 0 || clip.index() >= clip.total()) {
            return;
        }
        UUID owner = sender.getUUID();
        Assembly assembly = ASSEMBLING.get(owner);
        if (assembly == null || assembly.id != clip.id() || assembly.parts.length != clip.total()) {
            // a new recording replaces any half-sent older one
            assembly = new Assembly(clip.id(), clip.total());
            ASSEMBLING.put(owner, assembly);
        }
        assembly.parts[clip.index()] = clip.data();
        for (byte[] part : assembly.parts) {
            if (part == null) {
                return;
            }
        }
        ASSEMBLING.remove(owner);
        ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        for (byte[] part : assembly.parts) {
            pcm.writeBytes(part);
        }
        Jarvis.hear(sender, pcm.toByteArray());
    }
}
