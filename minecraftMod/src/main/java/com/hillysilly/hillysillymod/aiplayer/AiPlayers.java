package com.hillysilly.hillysillymod.aiplayer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.hillysilly.hillysillymod.aiplayer.claude.McpServer;
import com.hillysilly.hillysillymod.aiplayer.task.BadStep;
import com.hillysilly.hillysillymod.aiplayer.task.Steps;
import com.hillysilly.hillysillymod.aiplayer.task.Task;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.ServerChatEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * The AI players in the world, and the {@code /aiplayer} command that makes
 * and directs them. Operators only.
 *
 * <pre>
 * /aiplayer                       who there is
 * /aiplayer spawn NAME            a new one here (or an old one back, with its things and memories)
 * /aiplayer goal NAME TEXT        what it should do; this is what starts Claude
 * /aiplayer tell NAME TEXT        a word with it
 * /aiplayer status NAME           goals, plan, what it is doing, how much Claude it has used
 * /aiplayer think NAME true|false Claude on or off
 * /aiplayer pvp NAME provoked     which real players it may attack: any (true), only those who attack it
 *                                 (false), or those and whoever it fell out with in chat (provoked, at first)
 * /aiplayer lesson [NAME] TEXT    write down what you think of how it plays, with all that was going on
 * /aiplayer do NAME JSON          give it one order by hand, without Claude: {"do":"goto","x":10,"z":5}
 * /aiplayer stop NAME             drop what it is doing
 * /aiplayer remove NAME           log it out
 * </pre>
 */
public final class AiPlayers {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** By name in lower case. Server thread only. */
    private static final Map<String, AiAgent> AGENTS = new TreeMap<>();
    /** Running while there is any AI player. */
    private static @Nullable McpServer mcp;

    private AiPlayers() {
    }

    public static void register() {
        RegisterCommandsEvent.BUS.addListener(event -> registerCommand(event.getDispatcher()));
        TickEvent.ServerTickEvent.Post.BUS.addListener(event -> tick());
        EntityItemPickupEvent.BUS.addListener((Predicate<EntityItemPickupEvent>) event ->
            event.getEntity() instanceof AiPlayer bot && bot.threwOut(event.getItem())); // true leaves it lying
        BlockEvent.EntityPlaceEvent.BUS.addListener((Predicate<BlockEvent.EntityPlaceEvent>) event -> {
            if (event.getEntity() instanceof AiPlayer bot && bot.agent() != null) {
                bot.agent().places().add(bot, event.getPos(), event.getPlacedBlock());
            }
            return false;
        });
        LivingDeathEvent.BUS.addListener((Predicate<LivingDeathEvent>) event -> {
            if (event.getEntity() instanceof ServerPlayer dead && event.getSource().getEntity() instanceof AiPlayer bot
                && bot != dead) {
                bot.agent().hasKilled(dead);
            }
            return false;
        });
        ServerStoppingEvent.BUS.addListener(event -> {

            AGENTS.values().forEach(AiAgent::shutDown);
            AGENTS.clear();
            stopServing();
        });
        // What is said to Jarvis never gets here: he takes it out of chat.
        ServerChatEvent.BUS.addListener((Predicate<ServerChatEvent>) event -> {
            heard(event.getPlayer(), event.getRawText());
            return false; // it still goes to everyone
        });
    }

    /** Everybody hears everything, as in any game; each makes out by itself what is meant for it. */
    private static void heard(ServerPlayer who, String text) {
        for (AiAgent agent : AGENTS.values()) {
            agent.heard(who, text, AGENTS.values().stream().filter(other -> other != agent).map(AiAgent::name).toList());
        }
    }

    private static void tick() {
        if (AGENTS.isEmpty()) {
            return;
        }
        AGENTS.values().removeIf(agent -> !agent.tick());
        if (AGENTS.isEmpty()) {
            stopServing();
        }
    }

    private static void stopServing() {
        if (mcp != null) {
            mcp.stop();
            mcp = null;
        }
    }

    // ---- the command -----------------------------------------------------------

    private static void registerCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("aiplayer")
            .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
            .executes(AiPlayers::list)
            .then(Commands.literal("spawn").then(Commands.argument("name", StringArgumentType.word())
                .executes(AiPlayers::spawn)))
            .then(Commands.literal("goal").then(name().then(text("goal").executes(ctx -> {
                AiAgent agent = agent(ctx);
                agent.setMission(ctx.getSource().getPlayer(), StringArgumentType.getString(ctx, "goal"));
                return ok(ctx, agent.name() + " is thinking about it");
            }))))
            .then(Commands.literal("tell").then(name().then(text("message").executes(ctx -> {
                AiAgent agent = agent(ctx);
                agent.tell(ctx.getSource().getPlayer(), ctx.getSource().getTextName(), StringArgumentType.getString(ctx, "message"));
                return ok(ctx, agent.thinking() ? "Told " + agent.name()
                    : agent.name() + " will hear it once it is thinking (/aiplayer goal or think)");
            }))))
            .then(Commands.literal("status").then(name().executes(ctx -> ok(ctx, agent(ctx).status()))))
            .then(Commands.literal("record").then(name().executes(ctx -> ok(ctx, agent(ctx).record()))))
            .then(Commands.literal("think").then(name().then(Commands.argument("on", BoolArgumentType.bool())
                .executes(ctx -> {
                    AiAgent agent = agent(ctx);
                    agent.think(BoolArgumentType.getBool(ctx, "on"));
                    return ok(ctx, agent.name() + (agent.thinking() ? " is thinking" : " has stopped thinking"));
                }))))
            .then(Commands.literal("pvp").then(name()
                .then(quarrels("true", AiAgent.Quarrels.ANYONE, " may attack any player"))
                .then(quarrels("provoked", AiAgent.Quarrels.PROVOKED,
                    " may attack players who attack it, or whom it has fallen out with"))
                .then(quarrels("false", AiAgent.Quarrels.NEVER, " may only attack players who attack it"))))
            .then(Commands.literal("human").then(name().then(Commands.argument("on", BoolArgumentType.bool())
                .executes(ctx -> {
                    boolean on = BoolArgumentType.getBool(ctx, "on");
                    body(ctx).actions.setHuman(on);
                    return ok(ctx, StringArgumentType.getString(ctx, "name") + (on ? " moves like a person"
                        : " moves like a machine"));
                }))))
            .then(Commands.literal("chat").then(name().then(Commands.argument("on", BoolArgumentType.bool())
                .executes(ctx -> {
                    AiAgent agent = agent(ctx);
                    boolean on = BoolArgumentType.getBool(ctx, "on");
                    agent.talk().showInChat(on);
                    return ok(ctx, on ? "What " + agent.name() + "'s models tell each other and order is shown in chat"
                        : agent.name() + "'s models are quiet again");
                }))))
            .then(Commands.literal("lesson").then(text("text").executes(AiPlayers::lesson)))
            .then(Commands.literal("view").then(name().executes(ctx -> {
                try {
                    return ok(ctx, ViewCheck.save(body(ctx), ctx.getSource().getServer().getServerDirectory().resolve("aiplayer-views")));
                } catch (java.io.IOException e) {
                    return fail(ctx, "It could not be written down: " + e.getMessage());
                }
            })))
            .then(Commands.literal("do").then(name().then(text("order").executes(AiPlayers::order))))
            .then(Commands.literal("stop").then(name().executes(ctx -> {
                body(ctx).stopTasks();
                return ok(ctx, "Stopped");
            })))
            .then(Commands.literal("remove").then(name().executes(ctx -> {
                AiAgent agent = agent(ctx);
                AGENTS.remove(key(agent.name()));
                agent.remove();
                return ok(ctx, agent.name() + " is leaving; /aiplayer spawn " + agent.name() + " brings it back");
            }))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> name() {
        return Commands.argument("name", StringArgumentType.word()).suggests((ctx, builder) ->
            SharedSuggestionProvider.suggest(AGENTS.values().stream().map(AiAgent::name), builder));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> quarrels(String word, AiAgent.Quarrels quarrels,
                                                                       String means) {
        return Commands.literal(word).executes(ctx -> {
            AiAgent agent = agent(ctx);
            agent.setQuarrels(quarrels);
            return ok(ctx, agent.name() + means);
        });
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> text(String what) {
        return Commands.argument(what, StringArgumentType.greedyString());
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        List<String> names = AGENTS.values().stream()
            .map(agent -> agent.name() + (agent.thinking() ? "" : " (not thinking)")).toList();
        return ok(ctx, names.isEmpty() ? "No AI players; /aiplayer spawn NAME makes one"
            : "AI players: " + String.join(", ", names));
    }

    private static int spawn(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();
        String name = StringArgumentType.getString(ctx, "name");
        if (!name.matches("[A-Za-z0-9_]{1,16}")) {
            return fail(ctx, "A player name is 1 to 16 letters, digits or underscores.");
        }
        if (AGENTS.containsKey(key(name)) || server.getPlayerList().getPlayerByName(name) != null) {
            return fail(ctx, name + " is already here.");
        }
        if (mcp == null) {
            McpServer fresh = new McpServer();
            if (!fresh.start()) {
                return fail(ctx, "No free port for the AI players' tools.");
            }
            mcp = fresh;
        }
        AiAgent agent = new AiAgent(server, mcp, name, source.getLevel(), source.getPosition(),
            source.getRotation().y);
        AGENTS.put(key(name), agent);
        LOGGER.info("Spawned AI player {}", name);
        return ok(ctx, agent.memory().mission().isBlank()
            ? name + " is here. Tell it what to do with /aiplayer goal " + name + " ..., or just talk to it in chat."
            : name + " is back, and remembers: " + agent.memory().mission() + ". /aiplayer think " + name
                + " true to carry on.");
    }

    private static int order(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        AiPlayer body = body(ctx);
        try {
            JsonObject order = JsonParser.parseString(StringArgumentType.getString(ctx, "order")).getAsJsonObject();
            if (order.has("do") && order.get("do").getAsString().equals("set_tactics")) {
                return ok(ctx, AiTools.tactics(body, order).text());
            }
            Task task = Steps.parse(body, order);
            body.agent().box().note("order by hand", order.toString());
            if (order.has("queue") && order.get("queue").getAsBoolean()) {
                body.enqueue(task);
                return ok(ctx, "Queued " + task.describe());
            }
            body.perform(task);
            return ok(ctx, "Started " + task.describe());
        } catch (BadStep | JsonParseException | IllegalStateException | UnsupportedOperationException
                 | NumberFormatException e) {
            return fail(ctx, "That makes no sense: " + e.getMessage());
        }
    }

    /** About the one it names first, or else the nearest. */
    private static int lesson(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack source = ctx.getSource();
        String text = StringArgumentType.getString(ctx, "text").strip();
        AiAgent about = AGENTS.get(key(text.split("[\\s,:]", 2)[0]));
        if (about == null) {
            about = AGENTS.values().stream().min(Comparator.comparingDouble(agent -> agent.body() == null
                || agent.body().level() != source.getLevel() ? Double.MAX_VALUE
                : agent.body().position().distanceToSqr(source.getPosition()))).orElse(null);
        }
        if (about == null) {
            return fail(ctx, "There is no AI player to say that about.");
        }
        Path file = about.box().save(text, source.getPlayer(), source.getTextName());
        return file == null ? fail(ctx, "It could not be written down; the game's log says why.")
            : ok(ctx, "Written down about " + about.name() + ", with the last two minutes and the next ten seconds: "
                + file.getFileName());
    }

    // ---- small helpers -----------------------------------------------------------

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    private static AiAgent agent(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        String name = StringArgumentType.getString(ctx, "name");
        AiAgent agent = AGENTS.get(key(name));
        if (agent == null) {
            throw problem("There is no AI player called " + name);
        }
        return agent;
    }

    private static AiPlayer body(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        AiPlayer body = agent(ctx).body();
        if (body == null) {
            throw problem("It is dead; it will be back in a moment");
        }
        return body;
    }

    private static CommandSyntaxException problem(String message) {
        return new SimpleCommandExceptionType(Component.literal(message)).create();
    }

    private static int ok(CommandContext<CommandSourceStack> ctx, String message) {
        ctx.getSource().sendSuccess(() -> Component.literal(message), false);
        return 1;
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String message) {
        ctx.getSource().sendFailure(Component.literal(message));
        return 0;
    }
}
