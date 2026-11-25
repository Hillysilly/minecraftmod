package com.hillysilly.hillysillymod.jarvis;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;
import org.slf4j.Logger;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A player's own Jarvis settings, set in the suit interface
 * ({@code client/JarvisSuitScreen}).
 *
 * <p>They belong to the player, so they live on the player's machine, in
 * {@code config/hillysillymod-jarvis.json}, and follow them from world to
 * world. The two the server needs, the model and the fight-assist time, are
 * sent to it on joining and on every change; the server keeps them in memory
 * for as long as the player is online and checks every value it is sent.
 * Push to talk and the HUD light never leave the client.
 */
public record JarvisSettings(String model, int fightSeconds, boolean pushToTalk, boolean hudLight) {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** "default" leaves the choice to Claude Code; the rest are its model aliases. */
    public static final List<String> MODELS = List.of("default", "opus", "sonnet", "haiku");
    public static final int MIN_FIGHT_SECONDS = 1;
    public static final int MAX_FIGHT_SECONDS = 30;

    public static final JarvisSettings DEFAULTS = new JarvisSettings("default", 5, true, true);

    /** Every value inside its range, whoever sent it. */
    public JarvisSettings {
        model = model != null && MODELS.contains(model) ? model : "default";
        fightSeconds = Math.max(MIN_FIGHT_SECONDS, Math.min(MAX_FIGHT_SECONDS, fightSeconds));
    }

    public JarvisSettings withModel(String model) {
        return new JarvisSettings(model, fightSeconds, pushToTalk, hudLight);
    }

    public JarvisSettings withFightSeconds(int seconds) {
        return new JarvisSettings(model, seconds, pushToTalk, hudLight);
    }

    public JarvisSettings withPushToTalk(boolean on) {
        return new JarvisSettings(model, fightSeconds, on, hudLight);
    }

    public JarvisSettings withHudLight(boolean on) {
        return new JarvisSettings(model, fightSeconds, pushToTalk, on);
    }

    // --- server side -----------------------------------------------------

    private static final Map<UUID, JarvisSettings> PLAYERS = new ConcurrentHashMap<>();

    /** This player's settings, or the defaults until their game has sent some. */
    static JarvisSettings of(ServerPlayer player) {
        return PLAYERS.getOrDefault(player.getUUID(), DEFAULTS);
    }

    private static final SimpleChannel CHANNEL = ChannelBuilder
        .named(Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "jarvis_settings"))
        .networkProtocolVersion(1)
        .simpleChannel()
        .messageBuilder(JarvisSettings.class, NetworkDirection.PLAY_TO_SERVER)
        .encoder((settings, buffer) -> {
            buffer.writeUtf(settings.model(), 16);
            buffer.writeVarInt(settings.fightSeconds());
            buffer.writeBoolean(settings.pushToTalk());
            buffer.writeBoolean(settings.hudLight());
        })
        .decoder(buffer -> new JarvisSettings(buffer.readUtf(16), buffer.readVarInt(),
            buffer.readBoolean(), buffer.readBoolean()))
        .consumerMainThread(JarvisSettings::onSync)
        .add();

    /** Touches the channel so it is built while the mod is constructed. */
    static void register() {
        LOGGER.debug("Jarvis settings channel {}", CHANNEL);
        PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(
            event -> PLAYERS.remove(event.getEntity().getUUID()));
    }

    private static void onSync(JarvisSettings settings, CustomPayloadEvent.Context context) {
        ServerPlayer sender = context.getSender();
        if (sender != null) {
            // the constructor has already pulled every value into range
            PLAYERS.put(sender.getUUID(), settings);
        }
    }

    // --- client side -----------------------------------------------------

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static volatile JarvisSettings local;

    private static Path file() {
        return FMLPaths.CONFIGDIR.get().resolve("hillysillymod-jarvis.json");
    }

    /** This machine's settings, read from disk the first time. */
    public static JarvisSettings local() {
        JarvisSettings settings = local;
        if (settings == null) {
            settings = DEFAULTS;
            try {
                if (Files.exists(file())) {
                    JarvisSettings read = GSON.fromJson(Files.readString(file(), StandardCharsets.UTF_8),
                        JarvisSettings.class);
                    if (read != null) {
                        settings = new JarvisSettings(read.model(), read.fightSeconds(),
                            read.pushToTalk(), read.hudLight());
                    }
                }
            } catch (Exception e) {
                LOGGER.warn("Could not read {}; using Jarvis's defaults", file(), e);
            }
            local = settings;
        }
        return settings;
    }

    /** Change this machine's settings: saved, and sent to the server if in a world. */
    public static void update(JarvisSettings settings, boolean inWorld) {
        local = settings;
        try {
            Files.writeString(file(), GSON.toJson(settings), StandardCharsets.UTF_8);
        } catch (Exception e) {
            LOGGER.warn("Could not save {}", file(), e);
        }
        if (inWorld) {
            sendToServer();
        }
    }

    /** Tell the server this player's settings; on joining, and after a change. */
    public static void sendToServer() {
        CHANNEL.send(local(), PacketDistributor.SERVER.noArg());
    }
}
