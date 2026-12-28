package com.hillysilly.hillysillymod.aiplayer;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.hillysilly.hillysillymod.Config;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What an AI player's two models think, tell each other and order, for its
 * owner to read along while it plays: one file a day for each AI player, in
 * {@code aiplayer-logs/}.
 *
 * <p>Nothing here is told to the models. Server thread only.
 */
final class TalkLog {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final AiAgent agent;
    private boolean failed;

    TalkLog(AiAgent agent) {
        this.agent = agent;
    }

    /** Today's file, whether or not there is anything in it yet. */
    Path file() {
        return this.agent.server().getServerDirectory().resolve("aiplayer-logs")
            .resolve(this.agent.name() + "_" + LocalDate.now() + ".md").toAbsolutePath().normalize();
    }

    /** Something that happened to it, or that somebody told it. */
    void game(String text) {
        this.write("Game", text);
    }

    void thought(AiTools.Role role, String text) {
        this.write(model(role) + " thinks", text);
    }

    /** What it wrote at the end of a turn; mostly just "ok", which is not worth a line. */
    void said(AiTools.Role role, String text) {
        if (!text.strip().toLowerCase(Locale.ROOT).matches("ok\\.?")) {
            this.write(model(role) + " says", text);
        }
    }

    void tool(AiTools.Role role, String tool, JsonObject arguments, boolean error, String answer) {
        String who = model(role);
        String what = switch (tool) {
            case "set_plan" -> who + " to " + model(AiTools.Role.OPERATOR) + ", the plan";
            case "set_goals" -> who + " to " + model(AiTools.Role.OPERATOR) + ", the goals";
            case "ask_strategist" -> who + " asks " + model(AiTools.Role.STRATEGIST);
            default -> who + " uses " + tool;
        };
        this.write(what, arguments(arguments) + (error ? "\n(refused: " + answer.strip() + ")" : ""));
    }

    /** By the name in the config, which is "sonnet" and "haiku" unless its owner changed it. */
    private static String model(AiTools.Role role) {
        String name = role == AiTools.Role.STRATEGIST ? Config.aiStrategistModel : Config.aiOperatorModel;
        return name.isEmpty() ? role.name() : name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
    }

    /** One argument by itself needs no name; a list of texts reads best as a list. */
    private static String arguments(JsonObject arguments) {
        List<String> parts = new ArrayList<>();
        arguments.asMap().forEach((key, value) ->
            parts.add((arguments.size() == 1 ? "" : key + ": ") + value(value)));
        return String.join("; ", parts);
    }

    private static String value(JsonElement value) {
        if (value.isJsonPrimitive()) {
            return value.getAsString();
        }
        if (value.isJsonArray() && value.getAsJsonArray().asList().stream().allMatch(JsonElement::isJsonPrimitive)) {
            return String.join(", ", value.getAsJsonArray().asList().stream().map(JsonElement::getAsString).toList());
        }
        return value.toString();
    }

    private void write(String who, String text) {
        if (text.isBlank() && !who.contains(" uses ")) {
            return;
        }
        Path file = this.file();
        try {
            Files.createDirectories(file.getParent());
            String title = Files.exists(file) ? "" : "# " + this.agent.name() + ", " + LocalDate.now() + "\n\n";
            Files.writeString(file, title + "- **" + LocalTime.now().format(TIME) + " " + who + ":** "
                + text.strip().replaceAll("\\s*\\R\\s*", "\n  ") + "\n", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            this.failed = false;
        } catch (IOException e) {
            if (!this.failed) { // once is enough
                LOGGER.warn("Could not write {}", file, e);
            }
            this.failed = true;
        }
    }
}
