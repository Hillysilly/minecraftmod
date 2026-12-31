package com.hillysilly.hillysillymod.aiplayer.claude;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

/**
 * One Claude Code conversation that stays open: {@code claude -p} reading
 * messages from its input as lines of JSON and writing what happens as lines
 * of JSON, until its input is closed. Keeping it open is what makes an answer
 * take a second or two; starting Claude Code afresh costs that much again
 * every time, before it has read a word.
 *
 * <p>Claude gets no built-in tools at all: no shell, no files, no web. Only
 * the mod's own, from {@link McpServer}, with a token made for this session.
 * It also loads none of the user's own Claude Code settings.
 *
 * <p>{@link #send} is called from the server thread and never waits. The
 * listener is called back on the executor given, one turn at a time.
 */
public final class ClaudeSession {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** The name of the mod's server in the config below, and so in every tool's full name. */
    private static final String SERVER = "aiplayer";

    /** How a turn went. Cost is what it would be at API prices; a subscription is not billed it. */
    public record Turn(String text, boolean error, double cost, long millis) {
    }

    public interface Listener {
        /** Claude has finished with the last message. */
        void turnOver(ClaudeSession session, Turn turn);

        /** A summary of what Claude has just thought, in the middle of a turn. */
        void thought(ClaudeSession session, String text);

        /** The process is gone without being asked to go. */
        void ended(ClaudeSession session, String why);
    }

    /**
     * @param model  an alias ({@code haiku}) or a full model id
     * @param effort how hard it thinks: low, medium, high...
     * @param showThinking whether {@link Listener#thought} is to be told what it thinks
     */
    public record Settings(String label, String model, String effort, String systemPrompt, String mcpUrl,
                           String token, String claudePath, boolean showThinking) {
    }

    private final Settings settings;
    private final Path folder;
    private final Listener listener;
    private final Executor owner;

    private @Nullable Process process;
    private volatile boolean closed;
    private boolean busy;
    private int turns;
    private long sentAt;
    private double costSoFar;

    /** {@code folder} holds this session's config and log, and is where Claude Code runs. */
    public ClaudeSession(Settings settings, Path folder, Listener listener, Executor owner) {
        this.settings = settings;
        this.folder = folder;
        this.listener = listener;
        this.owner = owner;
    }

    public void start() throws IOException {
        Files.createDirectories(this.folder);
        // In files, because quoting JSON and pages of text on a Windows command line goes wrong.
        Path prompt = this.folder.resolve("system-prompt.md");
        Files.writeString(prompt, this.settings.systemPrompt);
        Path config = this.folder.resolve("mcp.json");
        Files.writeString(config, this.mcpConfig());

        List<String> command = new ArrayList<>(List.of(executable(this.settings.claudePath), "-p",
            "--input-format", "stream-json", "--output-format", "stream-json", "--verbose",
            "--model", this.settings.model, "--effort", this.settings.effort,
            "--tools", "", "--strict-mcp-config", "--mcp-config", config.toString(),
            "--allowedTools", "mcp__" + SERVER,
            "--setting-sources", "", "--no-session-persistence",
            "--system-prompt-file", prompt.toString()));
        if (this.settings.showThinking) {
            command.addAll(List.of("--thinking-display", "summarized")); // else thinking comes out blank
        }
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(this.folder.toFile());
        builder.redirectError(this.folder.resolve("errors.log").toFile());
        // Set when the game itself was started from Claude Code, and not meant for this one.
        builder.environment().remove("CLAUDECODE");
        builder.environment().remove("CLAUDE_CODE_ENTRYPOINT");
        this.process = builder.start();
        Thread.ofPlatform().daemon().name("AI player " + this.settings.label).start(this::read);
        LOGGER.info("Started {} ({})", this.settings.label, this.settings.model);
    }

    private String mcpConfig() {
        JsonObject headers = new JsonObject();
        headers.addProperty("Authorization", "Bearer " + this.settings.token);
        JsonObject server = new JsonObject();
        server.addProperty("type", "http");
        server.addProperty("url", this.settings.mcpUrl);
        server.add("headers", headers);
        JsonObject servers = new JsonObject();
        servers.add(SERVER, server);
        JsonObject config = new JsonObject();
        config.add("mcpServers", servers);
        return config.toString();
    }

    /**
     * Where Claude Code is: the path from the config, else the PATH, else where
     * its installer puts it, since a game started from an IDE or a launcher
     * often has an older PATH than a terminal.
     */
    private static String executable(String configured) throws IOException {
        if (!configured.isBlank()) {
            return configured;
        }
        boolean windows = System.getProperty("os.name").startsWith("Windows");
        List<String> names = windows ? List.of("claude.exe", "claude.cmd") : List.of("claude");
        List<Path> folders = new ArrayList<>();
        String path = System.getenv("PATH");
        if (path != null) {
            for (String folder : path.split(File.pathSeparator)) {
                if (!folder.isBlank()) {
                    folders.add(Path.of(folder.replace("\"", "")));
                }
            }
        }
        folders.add(Path.of(System.getProperty("user.home"), ".local", "bin"));
        for (Path folder : folders) {
            for (String name : names) {
                Path candidate = folder.resolve(name);
                if (Files.isRegularFile(candidate)) {
                    return candidate.toString();
                }
            }
        }
        throw new IOException("Claude Code was not found; install it, or set aiClaudePath in "
            + "config/hillysillymod-common.toml");
    }

    // ---- talking to it -----------------------------------------------------

    /** Whether it is still working on the last message. */
    public boolean busy() {
        return this.busy;
    }

    /** How long it has been at the last message. */
    public long busyMillis() {
        return this.busy ? System.currentTimeMillis() - this.sentAt : 0L;
    }

    /** Messages sent so far. Each one makes the conversation, and every later turn, longer. */
    public int turns() {
        return this.turns;
    }

    /** Sends one message, with a picture (PNG) and what it shows before it if there is one. Only when not {@link #busy}. */
    public void send(String text, String caption, byte @Nullable [] picture) {
        if (this.process == null || this.busy) {
            throw new IllegalStateException("Not ready for a message");
        }
        this.busy = true;
        this.turns++;
        this.sentAt = System.currentTimeMillis();
        JsonObject message = new JsonObject();
        message.addProperty("role", "user");
        if (picture == null) {
            message.addProperty("content", text);
        } else {
            JsonObject source = new JsonObject();
            source.addProperty("type", "base64");
            source.addProperty("media_type", "image/png");
            source.addProperty("data", Base64.getEncoder().encodeToString(picture));
            JsonObject image = new JsonObject();
            image.addProperty("type", "image");
            image.add("source", source);
            JsonArray content = new JsonArray();
            content.add(words(caption));
            content.add(image);
            content.add(words(text));
            message.add("content", content);
        }
        JsonObject line = new JsonObject();
        line.addProperty("type", "user");
        line.add("message", message);
        byte[] bytes = (line + "\n").getBytes(StandardCharsets.UTF_8);
        OutputStream out = this.process.getOutputStream();
        Thread.ofVirtual().start(() -> {
            try {
                out.write(bytes);
                out.flush();
            } catch (IOException e) {
                LOGGER.debug("{} is not listening", this.settings.label, e); // read() sees the end of it
            }
        });
    }

    private static JsonObject words(String text) {
        JsonObject words = new JsonObject();
        words.addProperty("type", "text");
        words.addProperty("text", text);
        return words;
    }

    /** Ends it, in the middle of a turn if need be. The listener hears nothing more. */
    public void close() {
        this.closed = true;
        Process running = this.process;
        if (running != null) {
            running.descendants().forEach(ProcessHandle::destroy);
            running.destroy();
        }
        try {
            Files.deleteIfExists(this.folder.resolve("mcp.json")); // it has the token in it
        } catch (IOException e) {
            LOGGER.debug("Could not delete the config of {}", this.settings.label, e);
        }
    }

    // ---- listening to it -----------------------------------------------------

    private void read() {
        String last = "";
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(this.process.getInputStream(), StandardCharsets.UTF_8))) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                last = line;
                try {
                    this.handle(JsonParser.parseString(line).getAsJsonObject());
                } catch (RuntimeException e) {
                    LOGGER.debug("{} wrote something unexpected: {}", this.settings.label, line);
                }
            }
            this.process.waitFor(5, TimeUnit.SECONDS);
        } catch (IOException e) {
            LOGGER.debug("Lost {}", this.settings.label, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (!this.closed) {
            String why = this.lastWords(last);
            this.owner.execute(() -> {
                if (!this.closed) {
                    this.closed = true;
                    this.listener.ended(this, why);
                }
            });
        }
    }

    private void handle(JsonObject event) {
        String type = event.has("type") ? event.get("type").getAsString() : "";
        if (type.equals("system") && event.has("mcp_servers")) {
            JsonArray servers = event.getAsJsonArray("mcp_servers");
            for (JsonElement server : servers) {
                JsonObject status = server.getAsJsonObject();
                if (!"connected".equals(status.get("status").getAsString())) {
                    LOGGER.debug("{}: tools are {}", this.settings.label, status.get("status").getAsString());
                }
            }
        } else if (type.equals("assistant")) {
            LOGGER.debug("{}: {}", this.settings.label, event.getAsJsonObject("message").get("content"));
            this.thoughts(event.getAsJsonObject("message").get("content"));
        } else if (type.equals("result")) {
            String text = event.has("result") ? event.get("result").getAsString()
                : event.has("subtype") ? event.get("subtype").getAsString() : "";
            boolean error = event.has("is_error") && event.get("is_error").getAsBoolean();
            // It counts up over the whole session.
            double total = event.has("total_cost_usd") ? event.get("total_cost_usd").getAsDouble() : this.costSoFar;
            this.owner.execute(() -> {
                if (this.closed) {
                    return;
                }
                Turn turn = new Turn(text, error, Math.max(0.0, total - this.costSoFar),
                    System.currentTimeMillis() - this.sentAt);
                this.costSoFar = total;
                this.busy = false;
                this.listener.turnOver(this, turn);
            });
        }
    }

    private void thoughts(@Nullable JsonElement content) {
        if (content == null || !content.isJsonArray()) {
            return;
        }
        for (JsonElement block : content.getAsJsonArray()) {
            JsonObject part = block.getAsJsonObject();
            if (part.has("thinking") && !part.get("thinking").getAsString().isBlank()) {
                String text = part.get("thinking").getAsString();
                this.owner.execute(() -> {
                    if (!this.closed) {
                        this.listener.thought(this, text);
                    }
                });
            }
        }
    }

    /** Why it stopped, as near as can be told: its errors, else the last thing it wrote. */
    private String lastWords(String last) {
        try {
            String errors = Files.readString(this.folder.resolve("errors.log")).strip();
            if (!errors.isEmpty()) {
                return errors.length() > 300 ? errors.substring(errors.length() - 300) : errors;
            }
        } catch (IOException e) {
            LOGGER.debug("No error log for {}", this.settings.label, e);
        }
        return last.length() > 300 ? last.substring(0, 300) : last.isEmpty() ? "it stopped without a word" : last;
    }
}
