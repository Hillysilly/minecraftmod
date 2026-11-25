package com.hillysilly.hillysillymod.hub;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The hub screen's traffic. The server sends a {@link Snapshot} of the network
 * when the screen opens and after every change; the screen sends an
 * {@link Edit} per button press. The server decides everything: only the
 * owner may change the player list or the name, any member may set a drone's
 * mode, and every edit is checked against the network it names.
 */
public final class HubSync {
    private static final Logger LOGGER = LogUtils.getLogger();

    public record Member(UUID id, String name) {}

    public record Drone(UUID id, DroneMode mode, String where) {}

    /** Which block's screen: the controller's (allies) or a drone hub's (drones). */
    public enum View { CONTROLLER, DRONES }

    /** Server to client: the network as this player may see it, for one view. */
    public record Snapshot(View view, UUID network, String name, String ownerName, boolean viewerIsOwner,
                           int hubs, int stored, List<Member> allies, List<Drone> drones) {}

    public enum Action { ADD_ALLY, REMOVE_ALLY, SET_MODE, FORGET_DRONE, RENAME, RECALL_ALL,
        DEPOSIT, DEPLOY, WITHDRAW }

    /** Client to server: one change. {@code target} and {@code text} as the action needs. */
    public record Edit(UUID network, Action action, UUID target, String text, DroneMode mode) {}

    private static final UUID NOBODY = new UUID(0L, 0L);

    private static final SimpleChannel CHANNEL = ChannelBuilder
        .named(Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "hub"))
        .networkProtocolVersion(1)
        .simpleChannel()
        .messageBuilder(Snapshot.class, NetworkDirection.PLAY_TO_CLIENT)
        .encoder(HubSync::writeSnapshot)
        .decoder(HubSync::readSnapshot)
        .consumerMainThread(HubSync::onSnapshot)
        .add()
        .messageBuilder(Edit.class, NetworkDirection.PLAY_TO_SERVER)
        .encoder((edit, buffer) -> {
            buffer.writeUUID(edit.network());
            buffer.writeEnum(edit.action());
            buffer.writeUUID(edit.target());
            buffer.writeUtf(edit.text(), 64);
            buffer.writeEnum(edit.mode());
        })
        .decoder(buffer -> new Edit(buffer.readUUID(), buffer.readEnum(Action.class), buffer.readUUID(),
            buffer.readUtf(64), buffer.readEnum(DroneMode.class)))
        .consumerMainThread(HubSync::onEdit)
        .add();

    /** The hub screen on the client; set by {@code client/HubScreen}. */
    private static volatile Consumer<Snapshot> clientHandler;

    private HubSync() {}

    static void register() {
        LOGGER.debug("Hub channel {}", CHANNEL);
    }

    public static void setClientHandler(Consumer<Snapshot> handler) {
        clientHandler = handler;
    }

    /** Client side: send one change. */
    public static void edit(UUID network, Action action, UUID target, String text, DroneMode mode) {
        CHANNEL.send(new Edit(network, action, target == null ? NOBODY : target, text == null ? "" : text,
            mode == null ? DroneMode.ENTITIES : mode), PacketDistributor.SERVER.noArg());
    }

    /**
     * Server side: open this player's view of a network, or refresh the one
     * open (a refresh keeps the screen's own view, whatever is sent here).
     */
    static void show(ServerPlayer viewer, HubNetwork network, View view) {
        MinecraftServer server = viewer.level().getServer();
        List<Member> allies = new ArrayList<>();
        network.allies.forEach((id, name) -> allies.add(new Member(id, name)));
        List<Drone> drones = new ArrayList<>();
        for (Map.Entry<UUID, DroneMode> drone : network.drones.entrySet()) {
            drones.add(new Drone(drone.getKey(), drone.getValue(), whereIs(server, drone.getKey())));
        }
        CHANNEL.send(new Snapshot(view, network.id, network.name(), network.ownerName(),
                network.isOwner(viewer.getUUID()), network.hubCount(), network.stored(), allies, drones),
            PacketDistributor.PLAYER.with(viewer));
    }

    private static String whereIs(MinecraftServer server, UUID id) {
        for (ServerLevel level : server.getAllLevels()) {
            Entity entity = level.getEntity(id);
            if (entity != null) {
                return String.format(Locale.ROOT, "%d %d %d", entity.getBlockX(), entity.getBlockY(),
                    entity.getBlockZ());
            }
        }
        return "not loaded";
    }

    private static void onEdit(Edit edit, CustomPayloadEvent.Context context) {
        ServerPlayer sender = context.getSender();
        if (sender == null) {
            return;
        }
        MinecraftServer server = sender.level().getServer();
        HubNetworks networks = HubNetworks.of(server);
        HubNetwork network = networks.get(edit.network());
        if (network == null || !network.isMember(sender.getUUID())) {
            return;
        }
        boolean owner = network.isOwner(sender.getUUID());
        switch (edit.action()) {
            case ADD_ALLY -> {
                ServerPlayer ally = server.getPlayerList().getPlayerByName(edit.text().strip());
                if (!owner) {
                    break;
                }
                if (ally == null) {
                    sender.sendSystemMessage(Component.literal("No player called \"" + edit.text().strip()
                        + "\" is online; allies are added while they are on").withStyle(ChatFormatting.RED));
                } else if (!network.isOwner(ally.getUUID())) {
                    networks.setAlly(network, ally.getUUID(), ally.getGameProfile().name(), true);
                    ally.sendSystemMessage(Component.literal(sender.getGameProfile().name()
                        + " added you to " + network.name()).withStyle(ChatFormatting.AQUA));
                }
            }
            case REMOVE_ALLY -> {
                if (owner) {
                    networks.setAlly(network, edit.target(), "", false);
                }
            }
            case RENAME -> {
                String name = edit.text().strip();
                if (owner && !name.isEmpty()) {
                    networks.rename(network, name.length() > 32 ? name.substring(0, 32) : name);
                }
            }
            case SET_MODE -> {
                if (networks.modeOf(network, edit.target()) != null) {
                    networks.setDrone(network, edit.target(), edit.mode());
                }
            }
            // The drone, wherever it is, packs itself up the next time it
            // ticks and finds itself missing from the list.
            case FORGET_DRONE -> networks.forgetDrone(network, edit.target());
            case RECALL_ALL -> recallAll(sender, networks, network);
            case DEPOSIT -> deposit(sender, networks, network);
            case DEPLOY -> {
                if (networks.takeStored(network)) {
                    CombatDrone drone = new CombatDrone(HubContent.DRONE.get(), sender.level());
                    drone.snapTo(sender.getX(), sender.getY() + sender.getBbHeight() + 0.5, sender.getZ(),
                        sender.getYRot(), 0.0F);
                    drone.link(network);
                    sender.level().addFreshEntity(drone);
                    networks.setDrone(network, drone.getUUID(), DroneMode.ENTITIES);
                }
            }
            case WITHDRAW -> {
                if (networks.takeStored(network)) {
                    ItemStack item = DroneItem.of(network);
                    if (!sender.getInventory().add(item)) {
                        sender.drop(item, false);
                    }
                }
            }
        }
        show(sender, network, View.CONTROLLER);
    }

    /**
     * Every drone on the network, back as items in the sender's inventory
     * (or at their feet when it is full), at once: loaded drones simply
     * vanish, and unloaded ones vanish when their chunk next loads.
     */
    private static void recallAll(ServerPlayer sender, HubNetworks networks, HubNetwork network) {
        MinecraftServer server = sender.level().getServer();
        List<UUID> drones = networks.recallAll(network);
        for (UUID id : drones) {
            for (ServerLevel level : server.getAllLevels()) {
                Entity drone = level.getEntity(id);
                if (drone != null) {
                    drone.discard();
                    networks.consumeRecall(network, id); // gone now, nothing left to catch
                    break;
                }
            }
            ItemStack item = DroneItem.of(network);
            if (!sender.getInventory().add(item)) {
                sender.drop(item, false);
            }
        }
        sender.sendSystemMessage(Component.literal(drones.isEmpty() ? "No drones to recall"
                : "Recalled " + drones.size() + " drone" + (drones.size() == 1 ? "" : "s"))
            .withStyle(ChatFormatting.AQUA));
    }

    /**
     * Every drone item in the sender's inventory into storage: unlinked ones,
     * and ones linked to this network. One linked elsewhere stays, since it
     * belongs to another network.
     */
    private static void deposit(ServerPlayer sender, HubNetworks networks, HubNetwork network) {
        int count = 0;
        var inventory = sender.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            UUID linked = stack.get(HubContent.NETWORK.get());
            if (stack.getItem() instanceof DroneItem && (linked == null || linked.equals(network.id))) {
                count += stack.getCount();
                inventory.setItem(slot, ItemStack.EMPTY);
            }
        }
        if (count > 0) {
            networks.deposit(network, count);
        }
        sender.sendSystemMessage(Component.literal(count == 0 ? "No drones in your inventory to store"
                : "Stored " + count + " drone" + (count == 1 ? "" : "s"))
            .withStyle(ChatFormatting.AQUA));
    }

    private static void writeSnapshot(Snapshot snapshot, FriendlyByteBuf buffer) {
        buffer.writeEnum(snapshot.view());
        buffer.writeUUID(snapshot.network());
        buffer.writeUtf(snapshot.name(), 64);
        buffer.writeUtf(snapshot.ownerName(), 32);
        buffer.writeBoolean(snapshot.viewerIsOwner());
        buffer.writeVarInt(snapshot.hubs());
        buffer.writeVarInt(snapshot.stored());
        buffer.writeCollection(snapshot.allies(), (out, member) -> {
            out.writeUUID(member.id());
            out.writeUtf(member.name(), 32);
        });
        buffer.writeCollection(snapshot.drones(), (out, drone) -> {
            out.writeUUID(drone.id());
            out.writeEnum(drone.mode());
            out.writeUtf(drone.where(), 64);
        });
    }

    private static Snapshot readSnapshot(FriendlyByteBuf buffer) {
        return new Snapshot(buffer.readEnum(View.class), buffer.readUUID(), buffer.readUtf(64), buffer.readUtf(32), buffer.readBoolean(),
            buffer.readVarInt(), buffer.readVarInt(),
            buffer.readList(in -> new Member(in.readUUID(), in.readUtf(32))),
            buffer.readList(in -> new Drone(in.readUUID(), in.readEnum(DroneMode.class), in.readUtf(64))));
    }

    private static void onSnapshot(Snapshot snapshot, CustomPayloadEvent.Context context) {
        Consumer<Snapshot> handler = clientHandler;
        if (FMLEnvironment.dist == Dist.CLIENT && handler != null) {
            handler.accept(snapshot);
        }
    }
}
