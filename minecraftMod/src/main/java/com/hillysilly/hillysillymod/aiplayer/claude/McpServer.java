package com.hillysilly.hillysillymod.aiplayer.claude;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;

/**
 * The AI players' tools, served to Claude Code as an MCP server on
 * {@code 127.0.0.1}. Jarvis has one like it ({@code jarvis/JarvisMcp}); this
 * one is separate, on its own ports, so neither can reach the other's tools.
 *
 * <p>Each session has a token, and the token decides which {@link ToolBox} it
 * gets: whose body it moves, and whether it may plan or act. Nothing in a
 * request can change that.
 */
public final class McpServer {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int FIRST_PORT = 8790;
    private static final int PORTS = 10;
    private static final String FALLBACK_PROTOCOL = "2025-06-18";
    private static final SecureRandom RANDOM = new SecureRandom();

    /** What one session may do. Called on the HTTP server's threads. */
    public interface ToolBox {
        /** The tools, as MCP lists them. */
        JsonArray list();

        Result call(String tool, JsonObject arguments);
    }

    public record Result(String text, boolean error) {
        public static Result ok(String text) {
            return new Result(text, false);
        }

        public static Result problem(String text) {
            return new Result(text, true);
        }
    }

    private final Map<String, ToolBox> sessions = new ConcurrentHashMap<>();
    private @Nullable HttpServer http;

    /** False when every port is taken. */
    public boolean start() {
        for (int port = FIRST_PORT; port < FIRST_PORT + PORTS && this.http == null; port++) {
            try {
                this.http = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 0);
            } catch (IOException e) {
                LOGGER.debug("Port {} is taken", port);
            }
        }
        if (this.http == null) {
            return false;
        }
        this.http.createContext("/mcp", this::handle);
        this.http.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        this.http.start();
        LOGGER.info("AI player tools listening on {}", this.url());
        return true;
    }

    public void stop() {
        this.sessions.clear();
        if (this.http != null) {
            this.http.stop(0);
            this.http = null;
        }
    }

    public String url() {
        return "http://127.0.0.1:" + (this.http == null ? FIRST_PORT : this.http.getAddress().getPort()) + "/mcp";
    }

    /** A new session with these tools. Returns its token. */
    public String open(ToolBox tools) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        this.sessions.put(token, tools);
        return token;
    }

    public void close(String token) {
        this.sessions.remove(token);
    }

    // ---- the protocol --------------------------------------------------------

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            // Only browsers send an Origin, and no web page has any business here.
            if (exchange.getRequestHeaders().containsKey("Origin")) {
                send(exchange, 403, null);
                return;
            }
            if (!"POST".equals(exchange.getRequestMethod())) {
                send(exchange, 405, null);
                return;
            }
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            ToolBox tools = auth != null && auth.startsWith("Bearer ")
                ? this.sessions.get(auth.substring("Bearer ".length()).trim()) : null;
            if (tools == null) {
                send(exchange, 403, null); // not 401, which sends MCP clients looking for a login
                return;
            }
            JsonObject request;
            try {
                request = JsonParser.parseString(new String(exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (RuntimeException e) {
                send(exchange, 400, null);
                return;
            }
            if (!request.has("id")) {
                send(exchange, 202, null); // a notification
                return;
            }
            send(exchange, 200, answer(tools, request));
        } catch (RuntimeException e) {
            LOGGER.warn("AI player tool request failed", e);
        }
    }

    private static JsonObject answer(ToolBox tools, JsonObject request) {
        JsonObject params = request.has("params") ? request.getAsJsonObject("params") : new JsonObject();
        String method = request.has("method") ? request.get("method").getAsString() : "";
        JsonObject result = new JsonObject();
        switch (method) {
            case "initialize" -> {
                result.addProperty("protocolVersion", params.has("protocolVersion")
                    ? params.get("protocolVersion").getAsString() : FALLBACK_PROTOCOL);
                JsonObject capabilities = new JsonObject();
                capabilities.add("tools", new JsonObject());
                result.add("capabilities", capabilities);
                JsonObject info = new JsonObject();
                info.addProperty("name", "hillysilly-aiplayer");
                info.addProperty("version", "1.0.0");
                result.add("serverInfo", info);
            }
            case "ping" -> {
            }
            case "tools/list" -> result.add("tools", tools.list());
            case "tools/call" -> {
                String name = params.has("name") ? params.get("name").getAsString() : "";
                JsonObject arguments = params.has("arguments") && params.get("arguments").isJsonObject()
                    ? params.getAsJsonObject("arguments") : new JsonObject();
                Result said = tools.call(name, arguments);
                JsonObject content = new JsonObject();
                content.addProperty("type", "text");
                content.addProperty("text", said.text());
                JsonArray list = new JsonArray();
                list.add(content);
                result.add("content", list);
                result.addProperty("isError", said.error());
            }
            default -> {
                JsonObject error = new JsonObject();
                error.addProperty("code", -32601);
                error.addProperty("message", "Method not found: " + method);
                return response(request.get("id"), "error", error);
            }
        }
        return response(request.get("id"), "result", result);
    }

    private static JsonObject response(JsonElement id, String key, JsonObject body) {
        JsonObject response = new JsonObject();
        response.addProperty("jsonrpc", "2.0");
        response.add("id", id);
        response.add(key, body);
        return response;
    }

    private static void send(HttpExchange exchange, int status, @Nullable JsonObject body) throws IOException {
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
