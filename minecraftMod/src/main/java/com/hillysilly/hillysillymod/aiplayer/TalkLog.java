package com.hillysilly.hillysillymod.aiplayer;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.hillysilly.hillysillymod.Config;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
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
import java.util.Set;

/**
 * What an AI player's two models think, tell each other and order, for its
 * owner to read along while it plays: one file a day for each AI player, in
 * {@code aiplayer-logs/}. What they tell each other to do can be shown in chat
 * as well.
 *
 * <p>Nothing here is told to the models. Server thread only.
 */
final class TalkLog {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    /** Not instructions: looking things up, taking notes, and what is in chat already. */
    private static final Set<String> QUIET =
        Set.of("look", "find_blocks", "view_blocks", "script_help", "save_note", "say", "write_scratchpad");
    /** Longest text in chat. The rest is in the tooltip. */
    private static final int MAX_SHOWN = 300;

    private final AiAgent agent;
    private boolean failed;
    private boolean inChat;

    TalkLog(AiAgent agent) {
        this.agent = agent;
    }

    /** Today's file, whether or not there is anything in it yet. */
    Path file() {
        return this.agent.server().getServerDirectory().resolve("aiplayer-logs")
            .resolve(this.agent.name() + "_" + LocalDate.now() + ".md").toAbsolutePath().normalize();
    }

    /** Whether the plans, questions and orders are shown to everyone in chat as they are given. */
    void showInChat(boolean on) {
        this.inChat = on;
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
            case "write_scratchpad" -> who + "'s scratchpad";
            case "set_goals" -> who + " to " + model(AiTools.Role.OPERATOR) + ", the goals";
            case "ask_strategist" -> who + " asks " + model(AiTools.Role.STRATEGIST);
            default -> who + " uses " + tool;
        };
        String text = arguments(arguments);
        this.write(what, text + (error ? "\n(refused: " + answer.strip() + ")" : ""));
        if (this.inChat && !QUIET.contains(tool)) {
            // A script is long, and its name says enough.
            this.show(role, what, tool.equals("save_script") && arguments.has("name")
                ? value(arguments.get("name")) : text, error ? answer.strip() : "");
        }
    }

    private void show(AiTools.Role role, String who, String text, String refused) {
        String line = text.strip().replaceAll("\\s+", " ");
        MutableComponent shown = Component.literal(
            line.length() > MAX_SHOWN ? line.substring(0, MAX_SHOWN) + "..." : line).withStyle(ChatFormatting.GRAY);
        if (line.length() > MAX_SHOWN) {
            shown.withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(Component.literal(line))));
        }
        MutableComponent message = Component.literal("[" + this.agent.name() + "] ").withStyle(ChatFormatting.DARK_GRAY)
            .append(Component.literal(who + (line.isEmpty() ? "" : ": "))
                .withStyle(role == AiTools.Role.STRATEGIST ? ChatFormatting.GOLD : ChatFormatting.AQUA))
            .append(shown);
        if (!refused.isEmpty()) {
            message.append(Component.literal(" (refused)").withStyle(style -> style.withColor(ChatFormatting.RED)
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(refused)))));
        }
        this.agent.server().getPlayerList().broadcastSystemMessage(message, false);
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
