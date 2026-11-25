package com.hillysilly.hillysillymod.jarvis;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.ServerChatEvent;
import org.slf4j.Logger;

import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Jarvis: chat that starts with "jarvis" is answered by Claude, for any player
 * wearing the nanotech suit's arc reactor, deployed or not.
 *
 * <p>Every player has their own Jarvis. The conversation is private: the line
 * addressed to Jarvis is taken out of public chat and echoed to its speaker
 * only, and the answer goes to them alone. Each player has their own
 * conversation in the bridge and one question in flight at a time, while
 * different players can ask at once. What a Jarvis can act on is that
 * player's network, enforced in {@link JarvisNetwork}.
 *
 * <p>The mod does not talk to Claude itself. It posts the line to a bridge on
 * this machine ({@code jarvis/jarvis_bridge.py}), which runs Claude Code
 * headless. So it only works where that script is running: with no bridge the
 * connection is refused at once and Jarvis says he is offline. The request is
 * sent asynchronously and the answer handed back to the server thread,
 * because a reply takes seconds and the tick loop cannot wait for it.
 */
public final class Jarvis {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Where the bridge listens. Loopback only, on both ends. */
    private static final URI BRIDGE = URI.create("http://127.0.0.1:8765/chat");
    /** The bridge's speech-to-text, for push to talk. */
    private static final URI TRANSCRIBE = URI.create("http://127.0.0.1:8765/transcribe");

    /** "jarvis", "Jarvis,", "JARVIS: ..." - the name, then the question. */
    private static final Pattern ADDRESSED =
        Pattern.compile("^\\s*jarvis\\b[\\s,:!?.]*(.*)$", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);

    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(2))
        .build();

    /** Players with a question in flight; one each, since each resumes one conversation. */
    private static final Set<UUID> BUSY = ConcurrentHashMap.newKeySet();

    private Jarvis() {}

    public static void register() {
        ServerChatEvent.BUS.addListener((Predicate<ServerChatEvent>) Jarvis::onChat);
        JarvisMcp.register();
        JarvisVision.register();
        JarvisCombat.register();
        JarvisVoice.register();
        JarvisSettings.register();
    }

    /** Returns true to take the line out of public chat. */
    private static boolean onChat(ServerChatEvent event) {
        Matcher matcher = ADDRESSED.matcher(event.getRawText());
        if (!matcher.matches()) {
            return false;
        }
        ServerPlayer player = event.getPlayer();
        // Jarvis lives in the reactor. Without it, "jarvis" is just a word in
        // chat, and nobody is listening for it.
        if (!JarvisNetwork.reachable(player)) {
            return false;
        }
        // Said into the helmet: the speaker sees their own line, nobody else does.
        player.sendSystemMessage(Component.literal("You → Jarvis: " + event.getRawText().strip())
            .withStyle(ChatFormatting.GRAY));
        ask(player, matcher.group(1).trim(), false);
        return true;
    }

    /**
     * A push-to-talk recording ({@link JarvisVoice}): the bridge turns it into
     * text, and the text is asked as if typed. Server thread.
     */
    static void hear(ServerPlayer player, byte[] pcm) {
        if (!JarvisNetwork.reachable(player)) {
            return; // took the reactor off while talking
        }
        MinecraftServer server = player.level().getServer();
        UUID owner = player.getUUID();
        player.sendSystemMessage(status("Jarvis is listening back..."));

        JsonObject body = new JsonObject();
        body.addProperty("rate", JarvisVoice.RATE);
        body.addProperty("pcm", java.util.Base64.getEncoder().encodeToString(pcm));
        HttpRequest request = HttpRequest.newBuilder(TRANSCRIBE)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
            .build();
        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
            .handle((response, error) -> {
                String text = error == null ? field(response, "text") : null;
                server.execute(() -> {
                    ServerPlayer speaker = server.getPlayerList().getPlayer(owner);
                    if (speaker == null) {
                        return;
                    }
                    if (text == null) {
                        speaker.sendSystemMessage(failure(error, response));
                    } else if (text.isBlank()) {
                        speaker.sendSystemMessage(status("Jarvis didn't catch that."));
                    } else {
                        speaker.sendSystemMessage(Component.literal("You → Jarvis (voice): " + text.strip())
                            .withStyle(ChatFormatting.GRAY));
                        ask(speaker, text.strip(), true);
                    }
                });
                return null;
            });
    }

    /** One question to the player's Jarvis, typed or spoken. Server thread. */
    private static void ask(ServerPlayer player, String question, boolean voice) {
        MinecraftServer server = player.level().getServer();
        UUID owner = player.getUUID();
        if (!BUSY.add(owner)) {
            player.sendSystemMessage(status("Jarvis is still answering your last question."));
            return;
        }
        player.sendSystemMessage(status("Jarvis is thinking..."));

        String token = JarvisNetwork.open(owner);
        JsonObject body = new JsonObject();
        body.addProperty("player", player.getGameProfile().name());
        body.addProperty("voice", voice);
        // the model this player picked in their suit interface
        body.addProperty("model", JarvisSettings.of(player).model());
        // how they are right now: health, food, armour and everything they carry
        body.addProperty("status", JarvisStatus.of(player));
        body.addProperty("uuid", owner.toString());
        body.addProperty("token", token);
        body.addProperty("mcp", JarvisMcp.url());
        body.addProperty("message", question.isEmpty() ? "(just said your name)" : question);

        // No time limit on the answer: Jarvis may take as long as the question
        // needs. Only connecting has one, to say quickly that he is offline.
        HttpRequest request = HttpRequest.newBuilder(BRIDGE)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8))
            .build();

        HTTP.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
            .handle((response, error) -> {
                // The run is over either way, so its access to the network ends here.
                JarvisNetwork.close(token);
                String reply = error == null ? replyFrom(response) : null;
                server.execute(() -> {
                    BUSY.remove(owner);
                    // looked up again: they may have logged out while Jarvis thought
                    ServerPlayer asker = server.getPlayerList().getPlayer(owner);
                    if (asker == null) {
                        return;
                    }
                    if (reply != null) {
                        say(asker, reply);
                    } else {
                        asker.sendSystemMessage(failure(error, response));
                    }
                });
                return null;
            });
    }

    /** The bridge's answer, or null if it sent something other than one. */
    private static String replyFrom(HttpResponse<String> response) {
        return field(response, "reply");
    }

    /** One string field of a 200 answer from the bridge, or null. */
    private static String field(HttpResponse<String> response, String name) {
        try {
            JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
            if (response.statusCode() == 200 && json.has(name)) {
                return json.get(name).getAsString();
            }
            LOGGER.warn("Jarvis bridge answered {}: {}", response.statusCode(), response.body());
        } catch (RuntimeException e) {
            LOGGER.warn("Jarvis bridge sent something unreadable: {}", response.body(), e);
        }
        return null;
    }

    /** One chat line per line of the reply, each under Jarvis's name. */
    static void say(ServerPlayer player, String reply) {
        for (String line : reply.strip().split("\\R+")) {
            if (line.isBlank()) {
                continue;
            }
            player.sendSystemMessage(Component.literal("<")
                .append(Component.literal("Jarvis").withStyle(ChatFormatting.AQUA))
                .append(Component.literal("> " + line.strip())));
        }
    }

    private static Component failure(Throwable error, HttpResponse<String> response) {
        Throwable cause = error instanceof CompletionException && error.getCause() != null
            ? error.getCause() : error;
        if (cause instanceof ConnectException) {
            return status("Jarvis is offline. Start jarvis/jarvis_bridge.py on the server's machine.");
        }
        if (cause != null) {
            LOGGER.warn("Jarvis request failed", cause);
            return status("Jarvis lost the thread: " + cause.getClass().getSimpleName());
        }
        return status("Jarvis could not answer (bridge returned " + response.statusCode()
            + "; see the bridge window).");
    }

    private static Component status(String text) {
        return Component.literal(text).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
    }
}
