package com.hillysilly.hillysillymod.fakeplayer;

import com.mojang.authlib.GameProfile;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;

import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.NameAndId;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

/**
 * A server-side player with no client: Carpet's /player bots, rebuilt for
 * this version.
 *
 * <p>To the server it is an ordinary {@link ServerPlayer} - it is on the
 * player list, saves to playerdata, loads chunks, can be hit, and acts only
 * through the same handlers a real client's packets reach - so anything it
 * does follows the real rules: reach, attack cooldown, crits, shields, sprint
 * knockback. Three things a client would normally do are done here instead:
 * <ul>
 * <li>it moves itself: vanilla trusts a player's client with movement, so
 * {@link #isClientAuthoritative()} is turned off and the server runs the
 * physics (which also gives it fall damage);</li>
 * <li>it confirms teleports at once, as a client does on receiving one;</li>
 * <li>it takes its own knockback: when another player hits it, vanilla sends
 * the push to the victim's client and puts the server's copy of its motion
 * back, so without this a fake player would never be knocked back by
 * players.</li>
 * </ul>
 * There is no respawn screen to click, so when it dies it leaves the game.
 */
public class FakePlayer extends ServerPlayer {
    /** All model layers shown, capes included. */
    private static final int ALL_MODEL_PARTS = 0x7F;

    public final ActionPack actions = new ActionPack(this);
    private @Nullable FightBrain brain;
    private @Nullable Vec3 pendingMotion;
    private boolean leaving;
    private String notice = "";

    /** A hidden fake player's advancements: it earns none, so none are announced. */
    private @Nullable PlayerAdvancements silentAdvancements;

    protected FakePlayer(MinecraftServer server, ServerLevel level, GameProfile profile, ClientInformation information) {
        super(server, level, profile, information);
    }

    /**
     * What it tells the server about its "client". A hidden one also asks not
     * to be listed in the server list's player sample.
     */
    protected static ClientInformation clientInformation(boolean listed) {
        return new ClientInformation("en_us", 2, ChatVisiblity.FULL, true,
            ALL_MODEL_PARTS, Player.DEFAULT_MAIN_HAND, false, listed, ParticleStatus.ALL);
    }

    /**
     * Logs a fake player in at the given place. Its saved data (inventory,
     * health, effects...) is loaded if it has played before, but it always
     * appears where it was asked to, not where it left.
     */
    public static FakePlayer spawn(MinecraftServer server, GameProfile profile, ServerLevel level, Vec3 pos,
                                   float yRot, float xRot, @Nullable GameType mode) {
        ClientInformation information = clientInformation(true);
        return join(server, new FakePlayer(server, level, profile, information), information, pos, yRot, xRot,
            mode, true);
    }

    /**
     * Puts a freshly made fake player (or subclass) into the world: through
     * vanilla's login, or, for a {@link #hidden()} one, quietly.
     */
    protected static <T extends FakePlayer> T join(MinecraftServer server, T player, ClientInformation information,
                                                   Vec3 pos, float yRot, float xRot, @Nullable GameType mode,
                                                   boolean loadSaved) {
        GameProfile profile = player.getGameProfile();
        FakeConnection connection = new FakeConnection();
        connection.attach(player);
        if (loadSaved) {
            try (ProblemReporter.ScopedCollector reporter =
                     new ProblemReporter.ScopedCollector(player.problemPath(), FakePlayers.LOGGER)) {
                Optional<ValueInput> saved = server.getPlayerList().loadPlayerData(new NameAndId(profile))
                    .map(tag -> TagValueInput.create(reporter, server.registryAccess(), tag));
                saved.ifPresent(player::load);
            }
        }
        player.snapTo(pos, yRot, xRot);
        player.setYHeadRot(yRot);
        CommonListenerCookie cookie = new CommonListenerCookie(profile, 0, information, false);
        if (player.hidden()) {
            placeQuietly(server, connection, player, cookie);
        } else {
            server.getPlayerList().placeNewPlayer(connection, player, cookie);
        }
        // As if the client had finished loading the world: until then a
        // player can't act and can't be hurt.
        player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        if (player.getHealth() <= 0.0F) {
            player.setHealth(player.getMaxHealth());
            player.setAirSupply(player.getMaxAirSupply());
        }
        if (mode != null) {
            player.setGameMode(mode);
        }
        return player;
    }

    /**
     * The part of vanilla's placeNewPlayer a player in the world needs, minus
     * what would announce it: no "joined the game" in chat, no login event
     * for other mods, and other clients are told only enough to draw it, not
     * to list it in the tab list.
     */
    private static void placeQuietly(MinecraftServer server, FakeConnection connection, FakePlayer player,
                                     CommonListenerCookie cookie) {
        PlayerList list = server.getPlayerList();
        ServerGamePacketListenerImpl listener = new ServerGamePacketListenerImpl(server, connection, player, cookie);
        connection.setupInboundProtocol(
            GameProtocols.SERVERBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(server.registryAccess()), listener),
            listener);
        listener.teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
        // Opened by the mod's access transformer.
        list.players.add(player);
        list.playersByUUID.put(player.getUUID(), player);
        list.broadcastAll(unlistedInfo(player));
        player.level().addNewPlayer(player);
        player.initInventoryMenu();
        FakePlayers.LOGGER.info("{} (hidden fake player) joined at ({}, {}, {})", player.getPlainTextName(),
            player.getX(), player.getY(), player.getZ());
    }

    /**
     * What clients are told about a hidden fake player: everything needed to
     * draw it (profile, skin, game mode), but not the "listed" flag, so it
     * never shows in the tab list.
     */
    public static ClientboundPlayerInfoUpdatePacket unlistedInfo(ServerPlayer player) {
        return new ClientboundPlayerInfoUpdatePacket(EnumSet.of(
            ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER,
            ClientboundPlayerInfoUpdatePacket.Action.UPDATE_GAME_MODE,
            ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LATENCY,
            ClientboundPlayerInfoUpdatePacket.Action.UPDATE_DISPLAY_NAME,
            ClientboundPlayerInfoUpdatePacket.Action.UPDATE_HAT,
            ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LIST_ORDER), List.of(player));
    }

    /**
     * Whether it keeps out of sight as a player: no join or leave messages,
     * not in the tab list or the server list's sample, not counted for
     * sleeping through the night, no advancements. False for /player bots,
     * which behave like Carpet's.
     */
    public boolean hidden() {
        return false;
    }

    @Override
    public PlayerAdvancements getAdvancements() {
        if (!this.hidden()) {
            return super.getAdvancements();
        }
        if (this.silentAdvancements == null) {
            MinecraftServer server = this.level().getServer();
            this.silentAdvancements = new PlayerAdvancements(server.getFixerUpper(), server.getPlayerList(),
                server.getAdvancements(),
                server.getWorldPath(LevelResource.PLAYER_ADVANCEMENTS_DIR).resolve(this.getUUID() + "-hidden.json"),
                this) {
                @Override
                public boolean award(AdvancementHolder holder, String criterion) {
                    return false;
                }
            };
        }
        return this.silentAdvancements;
    }

    /** What a client would have been sent. Only the few it has to answer matter. */
    void receive(Packet<?> packet) {
        if (this.connection == null) {
            return;
        }
        if (packet instanceof ClientboundBundlePacket bundle) {
            for (Packet<?> inner : bundle.subPackets()) {
                this.receive(inner);
            }
        } else if (packet instanceof ClientboundPlayerPositionPacket teleport) {
            this.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(teleport.id()));
        } else if (packet instanceof ClientboundSetEntityMotionPacket motion && motion.id() == this.getId()) {
            // Applied at the start of the next tick, like a client would:
            // Player.attack resets the server's motion right after sending it.
            this.pendingMotion = motion.movement();
        } else if (packet instanceof ClientboundSystemChatPacket message && message.overlay()) {
            this.notice = message.content().getString();
        } else if (packet instanceof ClientboundSoundPacket sound) {
            this.hear(sound.getSound().value().location().getPath(), sound.getSource(),
                new Vec3(sound.getX(), sound.getY(), sound.getZ()));
        } else if (packet instanceof ClientboundSoundEntityPacket sound) {
            Entity maker = this.level().getEntity(sound.getId());
            if (maker != null) {
                this.hear(sound.getSound().value().location().getPath(), sound.getSource(), maker.position());
            }
        }
    }

    /** A sound the game would have played to a player standing here. */
    protected void hear(String sound, SoundSource source, Vec3 at) {
    }

    /** What the game last wrote above its hotbar ("You can only sleep at night"), once; empty if nothing. */
    public String takeNotice() {
        String notice = this.notice;
        this.notice = "";
        return notice;
    }

    @Override
    public void tick() {
        if (this.pendingMotion != null) {
            this.setDeltaMovement(this.pendingMotion);
            this.pendingMotion = null;
        }
        if (!this.leaving) {
            // The brain decides first, then the pack plays what it decided.
            if (this.brain != null && !this.brain.tick()) {
                this.brain = null;
            }
            this.beforeMoving();
            this.actions.tick();
        }
        super.tick();
        // A real player's movement is ticked by its connection; this one has
        // none that ticks, so it does its own, then tells the chunk map.
        this.doTick();
        this.level().getChunkSource().move(this);
    }

    /** Everything has had its say about this tick's keys, and they are about to be pressed: the last chance to object. */
    protected void beforeMoving() {
    }

    /** Fights this target (or, with null, the nearest player, again and again) until told to stop. */
    public void fight(@Nullable LivingEntity target, FightBrain.Difficulty difficulty) {
        this.fight(target, FightTactics.of(difficulty));
    }

    /** The same, with a say in how it fights. */
    public void fight(@Nullable LivingEntity target, FightTactics tactics) {
        this.actions.stopAll();
        this.brain = new FightBrain(this, target, tactics);
    }

    public void stopFighting() {
        this.brain = null;
        this.actions.stopAll();
    }

    public @Nullable FightBrain brain() {
        return this.brain;
    }

    @Override
    public boolean isClientAuthoritative() {
        return false;
    }

    @Override
    public String getIpAddress() {
        return "127.0.0.1";
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        this.leave(this.getCombatTracker().getDeathMessage(), true);
    }

    /**
     * Logs it out (on the next tick, never in the middle of its own). Saved
     * like any player leaving; after a death it is saved healed and fed, so
     * the next spawn under this name isn't dead on arrival.
     */
    public void leave(Component reason, boolean died) {
        if (this.leaving) {
            return;
        }
        this.leaving = true;
        this.brain = null;
        this.actions.stopAll();
        MinecraftServer server = this.level().getServer();
        server.schedule(new TickTask(server.getTickCount(), () -> {
            if (server.getPlayerList().getPlayer(this.getUUID()) != this) {
                return; // already gone another way, e.g. /kick
            }
            if (died) {
                this.setHealth(this.getMaxHealth());
                this.setAirSupply(this.getMaxAirSupply());

                this.getFoodData().setFoodLevel(20);
                this.getFoodData().setSaturation(5.0F);
                this.removeAllEffects();
                this.clearFire();
            }
            if (this.hidden()) {
                this.removeQuietly();
            } else {
                this.connection.onDisconnect(new DisconnectionDetails(reason));
            }
        }));
    }

    /**
     * Off the player list without vanilla's "left the game": what the
     * connection's own disconnect does, minus the message. Clients drop it
     * from their player info as usual.
     */
    private void removeQuietly() {
        MinecraftServer server = this.level().getServer();
        if (server.getPlayerList().getPlayer(this.getUUID()) != this) {
            return;
        }
        this.disconnect();
        server.getPlayerList().remove(this);
        server.invalidateStatus();
    }
}
