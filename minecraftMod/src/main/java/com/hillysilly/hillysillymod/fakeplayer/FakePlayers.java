package com.hillysilly.hillysillymod.fakeplayer;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.PropertyMap;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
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
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.GameModeArgument;
import net.minecraft.commands.arguments.coordinates.RotationArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.TickEvent;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * The /player command (Carpet's, for this version) and the bookkeeping
 * around it. Operators only.
 *
 * <pre>
 * /player                                  list fake players
 * /player NAME                             what it is doing
 * /player NAME spawn [at POS [facing ROT [in DIMENSION [in GAMEMODE]]]]
 * /player NAME spawn in GAMEMODE
 * /player NAME kill
 * /player NAME shadow                      a real player's place taken by a fake one
 * /player NAME attack|use|jump|drop|dropStack|swapHands [once|continuous|interval N]
 * /player NAME attack charged              hit whenever the cooldown is full and something is in reach
 * /player NAME stop                        let go of everything (and stop fighting)
 * /player NAME fight TARGET [easy|normal|hard]   fight one entity until it dies
 * /player NAME fight nearest [easy|normal|hard]  fight the nearest player, then the next
 * /player NAME fight stop
 * /player NAME move [forward|backward|left|right]
 * /player NAME sneak|unsneak|sprint|unsprint
 * /player NAME look north|south|east|west|up|down | look at POS | look ROT | look upon ENTITY
 * /player NAME turn left|right|back | turn ROT
 * /player NAME hotbar 1-9
 * /player NAME mount [anything] | dismount
 * </pre>
 */
public final class FakePlayers {
    static final Logger LOGGER = LogUtils.getLogger();

    /** Shadows waiting for the real player to be gone before stepping in. */
    private record Waiting(UUID leaving, int deadline, Runnable spawn) {
    }

    private static final List<Waiting> WAITING = new ArrayList<>();

    private FakePlayers() {
    }

    public static void register() {
        RegisterCommandsEvent.BUS.addListener(event -> registerCommand(event.getDispatcher()));
        TickEvent.ServerTickEvent.Post.BUS.addListener(event -> tickWaiting(event.server()));
        // Hidden fake players (FakePlayer#hidden) don't count for sleeping...
        LevelEvent.Load.BUS.addListener(event -> {
            if (event.getLevel() instanceof ServerLevel level) {
                level.sleepStatus = new HiddenAwareSleepStatus();
            }
        });
        // ...and stay out of the tab list of whoever joins after them: vanilla
        // sends a newcomer every player as listed, so take each hidden one back
        // out and put it back in unlisted.
        PlayerEvent.PlayerLoggedInEvent.BUS.addListener(event -> {
            if (!(event.getEntity() instanceof ServerPlayer joined) || joined instanceof FakePlayer) {
                return;
            }
            for (ServerPlayer other : joined.level().getServer().getPlayerList().getPlayers()) {
                if (other instanceof FakePlayer fake && fake.hidden()) {
                    joined.connection.send(new ClientboundPlayerInfoRemovePacket(List.of(fake.getUUID())));
                    joined.connection.send(FakePlayer.unlistedInfo(fake));
                }
            }
        });
    }

    private static void tickWaiting(MinecraftServer server) {
        for (Iterator<Waiting> it = WAITING.iterator(); it.hasNext(); ) {
            Waiting waiting = it.next();
            if (server.getPlayerList().getPlayer(waiting.leaving()) == null) {
                it.remove();
                waiting.spawn().run();
            } else if (server.getTickCount() > waiting.deadline()) {
                it.remove();
                LOGGER.warn("Gave up shadowing {}: they never finished leaving", waiting.leaving());
            }
        }
    }

    // ---- the command tree ------------------------------------------------

    private static void registerCommand(CommandDispatcher<CommandSourceStack> dispatcher) {
        RequiredArgumentBuilder<CommandSourceStack, String> name = Commands.argument("player", StringArgumentType.word())
            .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(Stream.concat(
                ctx.getSource().getServer().getPlayerList().getPlayers().stream().map(p -> p.getGameProfile().name()),
                Stream.of("Steve", "Alex")), builder))
            .executes(FakePlayers::status);

        name.then(Commands.literal("spawn").executes(FakePlayers::spawn)
            .then(Commands.literal("in").then(Commands.argument("gamemode", GameModeArgument.gameMode())
                .executes(FakePlayers::spawn)))
            .then(Commands.literal("at").then(Commands.argument("position", Vec3Argument.vec3()).executes(FakePlayers::spawn)
                .then(Commands.literal("facing").then(Commands.argument("direction", RotationArgument.rotation())
                    .executes(FakePlayers::spawn)
                    .then(Commands.literal("in").then(Commands.argument("dimension", DimensionArgument.dimension())
                        .executes(FakePlayers::spawn)
                        .then(Commands.literal("in").then(Commands.argument("gamemode", GameModeArgument.gameMode())
                            .executes(FakePlayers::spawn))))))))));
        name.then(Commands.literal("kill").executes(ctx -> {
            FakePlayer fake = fake(ctx);
            fake.leave(Component.literal("Removed with /player kill"), false);
            return ok(ctx, "Removed " + fake.getGameProfile().name());
        }));
        name.then(Commands.literal("shadow").executes(FakePlayers::shadow));

        name.then(action("attack", ActionPack.Type.ATTACK)
            .then(Commands.literal("charged").executes(ctx -> start(ctx, ActionPack.Type.ATTACK, ActionPack.Action.charged()))));
        name.then(action("use", ActionPack.Type.USE));
        name.then(action("jump", ActionPack.Type.JUMP));
        name.then(action("drop", ActionPack.Type.DROP_ITEM));
        name.then(action("dropStack", ActionPack.Type.DROP_STACK));
        name.then(action("swapHands", ActionPack.Type.SWAP_HANDS));
        name.then(Commands.literal("stop").executes(ctx -> {
            fake(ctx).stopFighting();
            return ok(ctx, "Stopped");
        }));

        LiteralArgumentBuilder<CommandSourceStack> fight = Commands.literal("fight");
        fight.then(Commands.literal("stop").executes(ctx -> {
            fake(ctx).stopFighting();
            return ok(ctx, "Stopped fighting");
        }));
        LiteralArgumentBuilder<CommandSourceStack> nearest = Commands.literal("nearest")
            .executes(ctx -> fight(ctx, false, FightBrain.Difficulty.NORMAL));
        RequiredArgumentBuilder<CommandSourceStack, ?> target = Commands.argument("target", EntityArgument.entity())
            .executes(ctx -> fight(ctx, true, FightBrain.Difficulty.NORMAL));
        for (FightBrain.Difficulty difficulty : FightBrain.Difficulty.values()) {
            nearest.then(Commands.literal(difficulty.id()).executes(ctx -> fight(ctx, false, difficulty)));
            target.then(Commands.literal(difficulty.id()).executes(ctx -> fight(ctx, true, difficulty)));
        }
        name.then(fight.then(nearest).then(target));

        name.then(Commands.literal("move").executes(ctx -> move(ctx, 0.0F, 0.0F))
            .then(Commands.literal("forward").executes(ctx -> move(ctx, 1.0F, 0.0F)))
            .then(Commands.literal("backward").executes(ctx -> move(ctx, -1.0F, 0.0F)))
            .then(Commands.literal("left").executes(ctx -> move(ctx, 0.0F, 1.0F)))
            .then(Commands.literal("right").executes(ctx -> move(ctx, 0.0F, -1.0F))));
        name.then(Commands.literal("sneak").executes(ctx -> held(ctx, pack -> pack.setSneaking(true), "Sneaking")));
        name.then(Commands.literal("unsneak").executes(ctx -> held(ctx, pack -> pack.setSneaking(false), "Not sneaking")));
        name.then(Commands.literal("sprint").executes(ctx -> held(ctx, pack -> pack.setSprinting(true), "Sprinting")));
        name.then(Commands.literal("unsprint").executes(ctx -> held(ctx, pack -> pack.setSprinting(false), "Not sprinting")));

        name.then(Commands.literal("look")
            .then(Commands.literal("north").executes(ctx -> look(ctx, 180.0F, 0.0F)))
            .then(Commands.literal("south").executes(ctx -> look(ctx, 0.0F, 0.0F)))
            .then(Commands.literal("east").executes(ctx -> look(ctx, -90.0F, 0.0F)))
            .then(Commands.literal("west").executes(ctx -> look(ctx, 90.0F, 0.0F)))
            .then(Commands.literal("up").executes(ctx -> lookPitch(ctx, -90.0F)))
            .then(Commands.literal("down").executes(ctx -> lookPitch(ctx, 90.0F)))
            .then(Commands.literal("at").then(Commands.argument("position", Vec3Argument.vec3()).executes(ctx -> {
                fake(ctx).actions.lookAt(Vec3Argument.getVec3(ctx, "position"));
                return 1;
            })))
            .then(Commands.literal("upon").then(Commands.argument("target", EntityArgument.entity()).executes(ctx -> {
                FakePlayer fake = fake(ctx);
                fake.actions.lookUpon(EntityArgument.getEntity(ctx, "target"));
                return ok(ctx, "Tracking " + EntityArgument.getEntity(ctx, "target").getDisplayName().getString());
            })))
            .then(Commands.argument("direction", RotationArgument.rotation()).executes(ctx -> {
                Vec2 rot = RotationArgument.getRotation(ctx, "direction").getRotation(ctx.getSource());
                return look(ctx, rot.y, rot.x);
            })));
        name.then(Commands.literal("turn")
            .then(Commands.literal("left").executes(ctx -> turn(ctx, -90.0F, 0.0F)))
            .then(Commands.literal("right").executes(ctx -> turn(ctx, 90.0F, 0.0F)))
            .then(Commands.literal("back").executes(ctx -> turn(ctx, 180.0F, 0.0F)))
            .then(Commands.argument("rotation", RotationArgument.rotation()).executes(ctx -> {
                Vec2 rot = RotationArgument.getRotation(ctx, "rotation").getRotation(ctx.getSource());
                return turn(ctx, rot.y, rot.x);
            })));
        name.then(Commands.literal("hotbar").then(Commands.argument("slot", IntegerArgumentType.integer(1, 9))
            .executes(ctx -> {
                fake(ctx).actions.hotbar(IntegerArgumentType.getInteger(ctx, "slot") - 1);
                return 1;
            })));
        name.then(Commands.literal("mount").executes(ctx -> mount(ctx, false))
            .then(Commands.literal("anything").executes(ctx -> mount(ctx, true))));
        name.then(Commands.literal("dismount").executes(ctx -> {
            fake(ctx).actions.dismount();
            return 1;
        }));

        dispatcher.register(Commands.literal("player")
            .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
            .executes(FakePlayers::list)
            .then(name));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> action(String word, ActionPack.Type type) {
        return Commands.literal(word).executes(ctx -> start(ctx, type, ActionPack.Action.once()))
            .then(Commands.literal("once").executes(ctx -> start(ctx, type, ActionPack.Action.once())))
            .then(Commands.literal("continuous").executes(ctx -> start(ctx, type, ActionPack.Action.continuous())))
            .then(Commands.literal("interval").then(Commands.argument("ticks", IntegerArgumentType.integer(1))
                .executes(ctx -> start(ctx, type, ActionPack.Action.interval(IntegerArgumentType.getInteger(ctx, "ticks"))))));
    }

    // ---- handlers ----------------------------------------------------------

    private static int list(CommandContext<CommandSourceStack> ctx) {
        List<String> names = ctx.getSource().getServer().getPlayerList().getPlayers().stream()
            .filter(p -> p instanceof FakePlayer).map(p -> p.getGameProfile().name()).toList();
        return ok(ctx, names.isEmpty() ? "No fake players" : "Fake players: " + String.join(", ", names));
    }

    private static int status(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        FakePlayer fake = fake(ctx);
        List<String> doing = new ArrayList<>(fake.actions.describe());
        if (fake.brain() != null) {
            doing.add(0, fake.brain().describe());
        }
        return ok(ctx, fake.getGameProfile().name() + ": " + (doing.isEmpty() ? "idle" : String.join(", ", doing)));
    }

    private static int spawn(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        MinecraftServer server = source.getServer();
        String name = StringArgumentType.getString(ctx, "player");
        if (!name.matches("[A-Za-z0-9_]{1,16}")) {
            return fail(ctx, "A player name is 1 to 16 letters, digits or underscores.");
        }
        if (server.getPlayerList().getPlayerByName(name) != null) {
            return fail(ctx, name + " is already online.");
        }
        Vec3 pos = optional(ctx, c -> Vec3Argument.getVec3(c, "position")).orElse(source.getPosition());
        Vec2 rot = optional(ctx, c -> RotationArgument.getRotation(c, "direction").getRotation(source))
            .orElse(source.getRotation());
        ServerLevel level = optional(ctx, c -> DimensionArgument.getDimension(c, "dimension")).orElse(source.getLevel());
        GameType mode = optional(ctx, c -> GameModeArgument.getGameMode(c, "gamemode")).orElse(null);

        // Looking the name up (for its skin) can take a moment online; the
        // player is placed back on the server thread when that is done.
        CompletableFuture.supplyAsync(() -> profile(server, name), Util.nonCriticalIoPool())
            .thenAcceptAsync(profile -> {
                if (server.getPlayerList().getPlayerByName(name) != null
                    || server.getPlayerList().getPlayer(profile.id()) != null) {
                    source.sendFailure(Component.literal(name + " is already online."));
                    return;
                }
                FakePlayer.spawn(server, profile, level, pos, rot.y, rot.x, mode);
            }, server)
            .exceptionally(error -> {
                LOGGER.error("Could not spawn fake player {}", name, error);
                source.sendFailure(Component.literal("Could not spawn " + name + ": " + error.getMessage()));
                return null;
            });
        return 1;
    }

    /**
     * The real profile when there is one (for the skin), else an offline one.
     * On an offline-mode server the id is always the offline id, as it would
     * be for a real player joining it.
     */
    private static GameProfile profile(MinecraftServer server, String name) {
        Optional<GameProfile> online = Optional.empty();
        try {
            online = server.services().profileResolver().fetchByName(name)
                .filter(p -> p.name().equalsIgnoreCase(name));
        } catch (RuntimeException e) {
            LOGGER.debug("No online profile for {}", name, e);
        }
        UUID id = server.usesAuthentication() && online.isPresent()
            ? online.get().id() : UUIDUtil.createOfflinePlayerUUID(name);
        return new GameProfile(id, online.map(GameProfile::name).orElse(name),
            online.map(GameProfile::properties).orElse(PropertyMap.EMPTY));
    }

    private static int shadow(CommandContext<CommandSourceStack> ctx) {
        MinecraftServer server = ctx.getSource().getServer();
        String name = StringArgumentType.getString(ctx, "player");
        ServerPlayer real = server.getPlayerList().getPlayerByName(name);
        if (real == null || real instanceof FakePlayer) {
            return fail(ctx, "Shadow takes a real player who is online.");
        }
        if (server.isSingleplayerOwner(new NameAndId(real.getGameProfile()))) {
            return fail(ctx, "The host of a single-player world can't be shadowed: the world closes when they leave.");
        }
        GameProfile profile = real.getGameProfile();
        ServerLevel level = real.level();
        Vec3 pos = real.position();
        float yRot = real.getYRot();
        float xRot = real.getXRot();
        real.connection.disconnect(Component.literal(
            "A fake player has taken your place. Log back in to take it back."));
        WAITING.add(new Waiting(real.getUUID(), server.getTickCount() + 200,
            () -> FakePlayer.spawn(server, profile, level, pos, yRot, xRot, null)));
        return ok(ctx, "Shadowing " + name);
    }

    private static int start(CommandContext<CommandSourceStack> ctx, ActionPack.Type type, ActionPack.Action action)
        throws CommandSyntaxException {
        fake(ctx).actions.start(type, action);
        return 1;
    }

    private static int fight(CommandContext<CommandSourceStack> ctx, boolean named, FightBrain.Difficulty difficulty)
        throws CommandSyntaxException {
        FakePlayer fake = fake(ctx);
        LivingEntity target = null;
        if (named) {
            Entity entity = EntityArgument.getEntity(ctx, "target");
            if (!(entity instanceof LivingEntity living) || entity == fake) {
                return fail(ctx, "A fake player can only fight something alive other than itself.");
            }
            target = living;
        }
        fake.fight(target, difficulty);
        return ok(ctx, fake.getGameProfile().name() + " is fighting "
            + (target != null ? target.getDisplayName().getString() : "the nearest player") + " on " + difficulty.id());
    }

    private static int move(CommandContext<CommandSourceStack> ctx, float forward, float strafing)
        throws CommandSyntaxException {
        ActionPack pack = fake(ctx).actions;
        pack.setForward(forward);
        pack.setStrafing(strafing);
        return 1;
    }

    private static int held(CommandContext<CommandSourceStack> ctx, Consumer<ActionPack> change,
                            String what) throws CommandSyntaxException {
        change.accept(fake(ctx).actions);
        return ok(ctx, what);
    }

    private static int look(CommandContext<CommandSourceStack> ctx, float yRot, float xRot) throws CommandSyntaxException {
        fake(ctx).actions.look(yRot, xRot);
        return 1;
    }

    private static int lookPitch(CommandContext<CommandSourceStack> ctx, float xRot) throws CommandSyntaxException {
        FakePlayer fake = fake(ctx);
        fake.actions.look(fake.getYRot(), xRot);
        return 1;
    }

    private static int turn(CommandContext<CommandSourceStack> ctx, float yRot, float xRot) throws CommandSyntaxException {
        fake(ctx).actions.turn(yRot, xRot);
        return 1;
    }

    private static int mount(CommandContext<CommandSourceStack> ctx, boolean anything) throws CommandSyntaxException {
        return fake(ctx).actions.mount(anything) ? 1 : fail(ctx, "Nothing to ride within 3 blocks.");
    }

    // ---- small helpers ---------------------------------------------------------

    private static FakePlayer fake(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        String name = StringArgumentType.getString(ctx, "player");
        ServerPlayer player = ctx.getSource().getServer().getPlayerList().getPlayerByName(name);
        if (player instanceof FakePlayer fake) {
            return fake;
        }
        throw new SimpleCommandExceptionType(Component.literal(player == null
            ? "No fake player called " + name + " is online."
            : name + " is a real player; /player only controls fake ones.")).create();
    }

    private interface ArgumentGetter<T> {
        T get(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException;
    }

    /** An argument that only some branches of the command have; a bad one is still an error. */
    private static <T> Optional<T> optional(CommandContext<CommandSourceStack> ctx, ArgumentGetter<T> getter)
        throws CommandSyntaxException {
        try {
            return Optional.ofNullable(getter.get(ctx));
        } catch (IllegalArgumentException e) {
            return Optional.empty(); // not in this branch
        }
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
