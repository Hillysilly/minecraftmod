package com.hillysilly.hillysillymod.jarvis;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hillysilly.hillysillymod.nanotech.NanotechSuit;
import com.mojang.logging.LogUtils;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.function.Function;

/**
 * The tools Jarvis can use, served to Claude Code as an MCP server over HTTP
 * on {@code 127.0.0.1:8766/mcp}. The bridge points each Claude run at it and
 * allows these tools and nothing else.
 *
 * <p>Every request must carry a live session token from
 * {@link JarvisNetwork} as {@code Authorization: Bearer ...}; the bridge puts
 * it in that one Claude run's MCP config. The token decides whose network the
 * tools act on, and nothing in the request can change that: no tool takes a
 * player. With no token or a dead one the request is refused outright.
 *
 * <p>Only the slice of MCP that Claude Code uses is here: JSON-RPC requests
 * POSTed one at a time and answered as plain JSON, with no event stream. The
 * work itself is handed to the server thread and waited on, since the
 * request arrives on the HTTP server's own thread.
 */
public final class JarvisMcp {
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * The first port tried, and how many after it. Two worlds on one machine
     * (a test server beside a client's own world, say) each need one; the
     * bridge is told which per question, so it does not care which it gets.
     */
    private static final int FIRST_PORT = 8766;
    private static final int PORTS = 10;

    private static final String FALLBACK_PROTOCOL = "2025-06-18";

    /** How far an orbital strike can be aimed, named or looked at. */
    private static final double ORBITAL_RANGE = 96.0;

    /** Longest command Jarvis may send; chat's own limit is far below this. */
    private static final int MAX_COMMAND = 1000;
    /** Most command output handed back to Claude in one result. */
    private static final int MAX_OUTPUT = 2000;

    private static HttpServer http;

    private JarvisMcp() {}

    /**
     * Where this world's tools are, for the bridge. With none bound it still
     * names the first port: the bridge's check fails there (no server, or
     * another world's, which does not know this world's tokens) and Jarvis
     * answers without tools.
     */
    static String url() {
        HttpServer bound = http;
        int port = bound == null ? FIRST_PORT : bound.getAddress().getPort();
        return "http://127.0.0.1:" + port + "/mcp";
    }

    static void register() {
        ServerStartedEvent.BUS.addListener(event -> start(event.getServer()));
        ServerStoppingEvent.BUS.addListener(event -> stop());
    }

    private static void start(MinecraftServer server) {
        HttpServer created = null;
        for (int port = FIRST_PORT; port < FIRST_PORT + PORTS && created == null; port++) {
            try {
                // Spelled out: the game's JVM prefers IPv6, so getLoopbackAddress()
                // would bind ::1, where the bridge's 127.0.0.1 URL never arrives.
                created = HttpServer.create(
                    new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 0);
            } catch (IOException e) {
                // another world on this machine has it; try the next
            }
        }
        if (created == null) {
            LOGGER.warn("Jarvis tools unavailable: ports {}-{} are all taken",
                FIRST_PORT, FIRST_PORT + PORTS - 1);
            return;
        }
        http = created;
        http.createContext("/mcp", exchange -> handle(server, exchange));
        // A few threads, so one player's Jarvis never queues behind another's.
        http.setExecutor(Executors.newFixedThreadPool(4, runnable -> {
            Thread thread = new Thread(runnable, "Jarvis MCP");
            thread.setDaemon(true);
            return thread;
        }));
        http.start();
        LOGGER.info("Jarvis tools listening on {}", url());
    }

    private static void stop() {
        if (http != null) {
            http.stop(0);
            http = null;
        }
    }

    private static void handle(MinecraftServer server, HttpExchange exchange) throws IOException {
        try (exchange) {
            // A browser page could otherwise reach a loopback port by DNS
            // rebinding. Claude Code sends no Origin; a browser always does.
            if (exchange.getRequestHeaders().containsKey("Origin")) {
                send(exchange, 403, null);
                return;
            }
            if (!"POST".equals(exchange.getRequestMethod())) {
                send(exchange, 405, null); // no server-to-client stream
                return;
            }
            // Whose network this is, from the token and nothing else. 403
            // rather than 401: a 401 sends MCP clients off to look for OAuth.
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            UUID owner = auth != null && auth.startsWith("Bearer ")
                ? JarvisNetwork.owner(auth.substring("Bearer ".length()).trim()) : null;
            if (owner == null) {
                send(exchange, 403, null);
                return;
            }
            JsonObject request;
            try {
                request = JsonParser.parseString(new String(
                    exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (RuntimeException e) {
                send(exchange, 400, error(null, -32700, "Parse error"));
                return;
            }
            if (!request.has("id")) {
                send(exchange, 202, null); // a notification: nothing to answer
                return;
            }
            send(exchange, 200, answer(server, owner, request));
        } catch (RuntimeException e) {
            LOGGER.warn("Jarvis MCP request failed", e);
        }
    }

    private static JsonObject answer(MinecraftServer server, UUID owner, JsonObject request) {
        JsonElement id = request.get("id");
        JsonObject params = request.has("params") ? request.getAsJsonObject("params") : new JsonObject();
        String method = request.has("method") ? request.get("method").getAsString() : "";
        return switch (method) {
            case "initialize" -> {
                JsonObject result = new JsonObject();
                result.addProperty("protocolVersion", params.has("protocolVersion")
                    ? params.get("protocolVersion").getAsString() : FALLBACK_PROTOCOL);
                JsonObject capabilities = new JsonObject();
                capabilities.add("tools", new JsonObject());
                result.add("capabilities", capabilities);
                JsonObject info = new JsonObject();
                info.addProperty("name", "hillysilly-jarvis");
                info.addProperty("version", "1.0.0");
                result.add("serverInfo", info);
                yield ok(id, result);
            }
            case "ping" -> ok(id, new JsonObject());
            case "tools/list" -> {
                JsonObject result = new JsonObject();
                result.add("tools", tools(server));
                yield ok(id, result);
            }
            case "tools/call" -> ok(id, call(server, owner, params));
            default -> error(id, -32601, "Method not found: " + method);
        };
    }

    private static JsonArray tools(MinecraftServer server) {
        JsonArray tools = new JsonArray();
        tools.add(tool("get_suit",
            "Check the nanotech suit of the player talking to you: whether they are "
                + "wearing the arc reactor, and whether the suit is deployed or stowed.",
            new JsonObject(), new JsonArray()));

        JsonObject properties = new JsonObject();
        JsonObject deployed = new JsonObject();
        deployed.addProperty("type", "boolean");
        deployed.addProperty("description",
            "true to deploy the suit over the player, false to stow it back into the reactor");
        properties.add("deployed", deployed);
        JsonArray required = new JsonArray();
        required.add("deployed");
        tools.add(tool("set_suit",
            "Deploy or stow the nanotech suit of the player talking to you. "
                + "Only works while they wear the arc reactor.",
            properties, required));

        tools.add(tool("fightassist",
            "Fight assist for the player talking to you. Locks on to the nearest enemy in sight "
                + "within " + (int) JarvisCombat.RANGE + " blocks, players first, then hostile mobs; "
                + "announces \"Locked on\"; then, for as long as they set in their suit (5 "
                + "seconds unless changed), their aim tracks the target and they strike every time a full-strength "
                + "hit is in reach. Use it the moment they ask you to analyse an opponent's fight "
                + "pattern, lock on, target someone, or help in a fight. If they name who or what "
                + "(a player's name, a mob's name tag, or a kind of mob such as \"zombie\" or "
                + "\"cave spider\"), pass it as target and that one is chosen above all others; "
                + "\"his\" or \"that guy\" with no name means leave target out.",
            fightProperties(), new JsonArray()));

        tools.add(tool("drone_strike",
            "Send combat drones to fight around the player talking to you: drones come out of the "
                + "storage of the network their suit is linked to and take off in a ring around them. "
                + "Use it when they ask for a drone strike, to send in or deploy the drones, or for "
                + "backup. Only works if their suit has been docked at a network hub and the network "
                + "has drones stored; the result says if not.",
            droneStrikeProperties(), new JsonArray()));

        tools.add(tool("orbital_strike",
            "Fire the orbital laser of the network the player's suit is linked to: a red beam seven "
                + "blocks wide from the sky, for five seconds, at 500 damage a second, following its "
                + "target. If they name who or what (\"orbital strike that zombie\", \"... Notch\"), "
                + "pass it as target; for \"this\"/\"that\" with no name, leave target out and it hits "
                + "whatever they are looking at. Call it straight away when asked. Needs a Network "
                + "Orbital Laser module on the network; never fires on the network's own members.",
            orbitalProperties(), new JsonArray()));

        tools.add(tool("recall_drones",
            "Send every flying drone on the network the player's suit is linked to back into the "
                + "network's storage, at once, ready for the next drone strike. Use it when they ask "
                + "to call off, recall, send back or put away the drones. Takes no arguments.",
            new JsonObject(), new JsonArray()));

        // Only offered while the rule is on, so Claude never reaches for a tool
        // it cannot use. Checked again when called: the rule can change
        // between the list and the call.
        if (creative(server)) {
            JsonObject commandProperties = new JsonObject();
            JsonObject command = new JsonObject();
            command.addProperty("type", "string");
            command.addProperty("description",
                "One Minecraft command, with or without the leading slash, e.g. "
                    + "\"give @s minecraft:diamond 3\" or \"time set day\"");
            commandProperties.add("command", command);
            JsonArray commandRequired = new JsonArray();
            commandRequired.add("command");
            tools.add(tool("run_command",
                "Run one Minecraft command as the player talking to you: @s and ~ ~ ~ are "
                    + "them, and it has exactly their permissions, so it can do only what they "
                    + "could type themselves. Returns the command's output. They see every "
                    + "command you run.",
                commandProperties, commandRequired));
            // build and undo_build, under the same rule as run_command
            JarvisBuild.addTools(tools);
        }
        // where_am_i always; the screenshot and block map under jarvismax
        JarvisSenses.addTools(tools, server);
        return tools;
    }

    /** orbital_strike's one optional argument. */
    private static JsonObject orbitalProperties() {
        JsonObject target = new JsonObject();
        target.addProperty("type", "string");
        target.addProperty("description",
            "Who or what to strike, only when the player named one: a player's name, a mob's name tag, "
                + "or a kind of mob. Leave out for \"this\"/\"that\": whatever they are looking at.");
        JsonObject properties = new JsonObject();
        properties.add("target", target);
        return properties;
    }

    /** drone_strike's two optional arguments. */
    private static JsonObject droneStrikeProperties() {
        JsonObject count = new JsonObject();
        count.addProperty("type", "integer");
        count.addProperty("description",
            "How many drones; leave out to send every stored drone (at most 16 a strike).");
        JsonObject mode = new JsonObject();
        mode.addProperty("type", "string");
        JsonArray modes = new JsonArray();
        modes.add("entities");
        modes.add("players");
        modes.add("all");
        mode.add("enum", modes);
        mode.addProperty("description",
            "What they attack: \"entities\" (hostile mobs, the default and right for mobs like "
                + "zombies), \"players\" (players not on the network), or \"all\" (anything not on "
                + "the network). Only change it when the player asks for players or everything.");
        JsonObject properties = new JsonObject();
        properties.add("count", count);
        properties.add("mode", mode);
        return properties;
    }

    /** fightassist's one, optional, argument. */
    private static JsonObject fightProperties() {
        JsonObject target = new JsonObject();
        target.addProperty("type", "string");
        target.addProperty("description",
            "Who or what to lock on to, only when the player named one: a player's name, a mob's "
                + "name tag, or a kind of mob. Leave out to take the nearest enemy, players first.");
        JsonObject properties = new JsonObject();
        properties.add("target", target);
        return properties;
    }

    /** Whether {@code /gamerule creativejarvis} is on. */
    private static boolean creative(MinecraftServer server) {
        return server.getGameRules().get(JarvisRules.CREATIVE_JARVIS.get());
    }

    static JsonObject tool(String name, String description, JsonObject properties,
                                   JsonArray required) {
        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        schema.add("properties", properties);
        schema.add("required", required);
        JsonObject tool = new JsonObject();
        tool.addProperty("name", name);
        tool.addProperty("description", description);
        tool.add("inputSchema", schema);
        return tool;
    }

    private static JsonObject call(MinecraftServer server, UUID owner, JsonObject params) {
        String name = params.has("name") ? params.get("name").getAsString() : "";
        JsonObject arguments = params.has("arguments") ? params.getAsJsonObject("arguments") : new JsonObject();
        // Each tool runs on the server thread and answers now or later: a
        // screenshot waits on the owner's game to send the picture back.
        Function<ServerPlayer, CompletableFuture<JsonObject>> action = switch (name) {
            case "get_suit" -> player -> done(toolResult(describe(player), false));
            case "set_suit" -> {
                if (!arguments.has("deployed")) {
                    yield null;
                }
                boolean wanted = arguments.get("deployed").getAsBoolean();
                yield player -> done(toolResult(setSuit(player, wanted), false));
            }
            case "orbital_strike" -> {
                String wanted = arguments.has("target") ? arguments.get("target").getAsString().strip() : "";
                yield player -> {
                    LivingEntity target;
                    Vec3 spot = null;
                    if (!wanted.isEmpty()) {
                        target = JarvisCombat.named(player, wanted, ORBITAL_RANGE);
                        if (target == null) {
                            return done(toolResult("Nothing matching \"" + wanted + "\" within "
                                + (int) ORBITAL_RANGE + " blocks; the orbital laser did not fire.", false));
                        }
                    } else {
                        JarvisCombat.Aim aim = JarvisCombat.aim(player, ORBITAL_RANGE);
                        target = aim.entity();
                        spot = aim.spot();
                    }
                    return done(toolResult(
                        com.hillysilly.hillysillymod.hub.HubJarvis.orbitalStrike(player, target, spot), false));
                };
            }
            case "recall_drones" -> player -> done(toolResult(
                com.hillysilly.hillysillymod.hub.HubJarvis.recallDrones(player), false));
            case "drone_strike" -> {
                int count = arguments.has("count") ? arguments.get("count").getAsInt() : 0;
                String named = arguments.has("mode") ? arguments.get("mode").getAsString() : "entities";
                com.hillysilly.hillysillymod.hub.DroneMode mode = java.util.Arrays.stream(
                        com.hillysilly.hillysillymod.hub.DroneMode.values())
                    .filter(candidate -> candidate.getSerializedName().equalsIgnoreCase(named))
                    .findFirst().orElse(com.hillysilly.hillysillymod.hub.DroneMode.ENTITIES);
                yield player -> done(toolResult(
                    com.hillysilly.hillysillymod.hub.HubJarvis.droneStrike(player, count, mode), false));
            }
            case "fightassist" -> {
                String wanted = arguments.has("target") ? arguments.get("target").getAsString() : null;
                yield player -> done(toolResult(JarvisCombat.lockOn(player, wanted), false));
            }
            case "run_command" -> {
                if (!arguments.has("command")) {
                    yield null;
                }
                String command = arguments.get("command").getAsString();
                yield player -> done(runCommand(server, player, command));
            }
            default -> {
                Function<ServerPlayer, CompletableFuture<JsonObject>> sense =
                    JarvisSenses.action(name, arguments, server);
                yield sense != null ? sense : JarvisBuild.action(name, arguments, server);
            }
        };
        if (action == null) {
            return toolResult("Unknown tool or missing arguments: " + name, true);
        }
        try {
            // On the server thread, like everything else that touches the world.
            JsonObject result = CompletableFuture.supplyAsync(() -> {
                ServerPlayer player = JarvisNetwork.ownerOnline(server, owner);
                return player == null ? done(null) : action.apply(player);
            }, server).thenCompose(Function.identity()).get(); // no time limit; see JarvisVision on logout
            return result == null ? toolResult("Your owner is no longer online.", true) : result;
        } catch (Exception e) {
            LOGGER.warn("Jarvis tool {} failed", name, e);
            return toolResult("The tool failed: " + e, true);
        }
    }

    private static CompletableFuture<JsonObject> done(JsonObject result) {
        return CompletableFuture.completedFuture(result);
    }

    private static String describe(ServerPlayer player) {
        if (!NanotechSuit.wearing(player)) {
            return player.getGameProfile().name() + " is not wearing the arc reactor.";
        }
        return player.getGameProfile().name() + " is wearing the arc reactor; the suit is "
            + (NanotechSuit.deployed(player) ? "deployed." : "stowed.");
    }

    private static String setSuit(ServerPlayer player, boolean wanted) {
        if (!NanotechSuit.wearing(player)) {
            return player.getGameProfile().name()
                + " is not wearing the arc reactor, so there is no suit to "
                + (wanted ? "deploy." : "stow.");
        }
        if (NanotechSuit.deployed(player) == wanted) {
            return "The suit is already " + (wanted ? "deployed." : "stowed.");
        }
        NanotechSuit.toggle(player);
        return "The suit is now " + (wanted ? "deploying." : "stowing.");
    }

    /**
     * The command runs as the owner, through their own command source: their
     * position, their dimension, and their permission level. That is the
     * boundary for this tool. A command can name other players or the whole
     * world, so it reaches past the suit, but never past what the owner could
     * have typed into chat themselves. Turning the rule on takes an operator,
     * and the owner sees every command run in their name.
     */
    private static JsonObject runCommand(MinecraftServer server, ServerPlayer player, String command) {
        if (!creative(server)) {
            return toolResult("Creative Jarvis is off in this world. An operator can turn it on "
                + "with /gamerule creativejarvis true.", true);
        }
        String line = command.strip();
        if (line.startsWith("/")) {
            line = line.substring(1);
        }
        if (line.isEmpty() || line.length() > MAX_COMMAND || line.contains("\n") || line.contains("\r")) {
            return toolResult("One command per call, on one line, under " + MAX_COMMAND
                + " characters.", true);
        }

        List<String> output = new ArrayList<>();
        CommandSource collector = new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                output.add(message.getString());
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                // operators see "[Player: ...]" as for any command the player runs
                return true;
            }
        };
        boolean[] ran = new boolean[1];
        boolean[] succeeded = new boolean[1];
        CommandSourceStack source = player.createCommandSourceStack()
            .withSource(collector)
            .withCallback((success, value) -> {
                ran[0] = true;
                succeeded[0] |= success;
            });

        LOGGER.info("Jarvis ran '/{}' for {}", line, player.getGameProfile().name());
        player.sendSystemMessage(Component.literal("Jarvis ran: /" + line)
            .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        server.getCommands().performPrefixedCommand(source, line);

        String text = output.isEmpty() ? "(no output)" : String.join("\n", output);
        if (text.length() > MAX_OUTPUT) {
            text = text.substring(0, MAX_OUTPUT) + "... (cut)";
        }
        boolean ok = ran[0] && succeeded[0];
        return toolResult((ok ? "Command succeeded. " : "Command failed. ") + text, !ok);
    }

    static JsonObject toolResult(String text, boolean isError) {
        JsonObject content = new JsonObject();
        content.addProperty("type", "text");
        content.addProperty("text", text);
        JsonArray list = new JsonArray();
        list.add(content);
        JsonObject result = new JsonObject();
        result.add("content", list);
        result.addProperty("isError", isError);
        return result;
    }

    private static JsonObject ok(JsonElement id, JsonObject result) {
        JsonObject response = new JsonObject();
        response.addProperty("jsonrpc", "2.0");
        response.add("id", id);
        response.add("result", result);
        return response;
    }

    private static JsonObject error(JsonElement id, int code, String message) {
        JsonObject err = new JsonObject();
        err.addProperty("code", code);
        err.addProperty("message", message);
        JsonObject response = new JsonObject();
        response.addProperty("jsonrpc", "2.0");
        response.add("id", id);
        response.add("error", err);
        return response;
    }

    private static void send(HttpExchange exchange, int status, JsonObject body) throws IOException {
        if (body == null) {
            exchange.sendResponseHeaders(status, -1);
            return;
        }
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
