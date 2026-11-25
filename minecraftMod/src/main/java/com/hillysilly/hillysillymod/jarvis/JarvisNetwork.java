package com.hillysilly.hillysillymod.jarvis;

import com.hillysilly.hillysillymod.nanotech.NanotechSuit;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Each player's Jarvis has a network: the things that one Jarvis may see and
 * touch. Today that is the owner's own nanotech suit and nothing else.
 *
 * <p>This class is where that boundary is enforced, and it is enforced here in
 * the mod rather than asked of Claude. Each question opens a <em>session</em>:
 * a random token bound to the asking player's UUID. The bridge hands the token
 * to that one Claude run as its MCP credential, and every tool call is
 * resolved through it ({@link #owner}). The tools take no player argument at
 * all, so whatever is typed in chat (and chat is the prompt) a Jarvis can only
 * reach its owner's network. The token is closed when the answer comes back,
 * so a finished run cannot act later either. It has no time limit of its
 * own: a run may take as long as it needs, and keeps its tools throughout.
 *
 * <p>Anything added to a network later (a linked block, a turret) must be
 * looked up from the owner returned here, and must check that it belongs to
 * them, never take an owner or target from the tool's arguments.
 *
 * <p>The one tool that reaches further is {@code run_command}, and only while
 * an operator has turned on {@code /gamerule creativejarvis}. It runs as the
 * owner with the owner's own permissions, so its boundary is a different one:
 * a Jarvis can never do more than its owner could type.
 */
public final class JarvisNetwork {
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Live tokens, each to the owner whose network it opens. */
    private static final Map<String, UUID> SESSIONS = new ConcurrentHashMap<>();

    private JarvisNetwork() {}

    /** Open a session on the player's network, for one question. */
    static String open(UUID owner) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        SESSIONS.put(token, owner);
        return token;
    }

    static void close(String token) {
        SESSIONS.remove(token);
    }

    /** The owner of the network a token opens, or null if it is not live. */
    static UUID owner(String token) {
        return token == null ? null : SESSIONS.get(token);
    }

    /** The owner in the world, if they are online. Server thread only. */
    static ServerPlayer ownerOnline(MinecraftServer server, UUID owner) {
        return server.getPlayerList().getPlayer(owner);
    }

    /**
     * Whether this player has a Jarvis to talk to at all: Jarvis lives in the
     * arc reactor, so it is there while the reactor is worn, suit out or not.
     */
    static boolean reachable(ServerPlayer player) {
        return NanotechSuit.wearing(player);
    }
}
