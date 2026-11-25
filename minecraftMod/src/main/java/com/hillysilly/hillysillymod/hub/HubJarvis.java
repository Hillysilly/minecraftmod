package com.hillysilly.hillysillymod.hub;

import com.hillysilly.hillysillymod.nanotech.NanotechSuitItem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * What a player's Jarvis can do with a network, once their suit has been
 * docked at one of its hubs ({@link SuitDockMenu}).
 *
 * <p>Jarvis reaches a network only through the suit its player is wearing,
 * and only while that player is still on the network. Both are checked here,
 * on the server, every time; the tool that calls this is handed no network
 * and no player but the one talking to Jarvis.
 */
public final class HubJarvis {
    /** Most drones one strike sends, so a full store does not empty at a word. */
    private static final int MAX_PER_STRIKE = 16;

    private HubJarvis() {}

    /**
     * The network the player's worn suit is linked to, if they are on it;
     * otherwise null, with {@code why} given the reason for Claude.
     */
    private static HubNetwork linked(ServerPlayer player, StringBuilder why) {
        ItemStack suit = player.getItemBySlot(EquipmentSlot.CHEST);
        if (!(suit.getItem() instanceof NanotechSuitItem)) {
            why.append("They are not wearing the nanotech suit.");
            return null;
        }
        HubNetwork network = HubNetworks.of(player.level().getServer()).get(suit.get(HubContent.NETWORK.get()));
        if (network == null) {
            why.append("Jarvis is not linked to a network. Dock the suit in a network hub's suit dock "
                + "and press Link.");
            return null;
        }
        if (!network.isMember(player.getUUID())) {
            why.append("They are no longer on ").append(network.name()).append(", so its drones will not answer.");
            return null;
        }
        return network;
    }

    /**
     * Drones out of the linked network's storage, in a ring around the
     * player, in the given mode. Server thread. Returns what happened, for
     * Claude to report.
     */
    public static String droneStrike(ServerPlayer player, int count, DroneMode mode) {
        StringBuilder why = new StringBuilder();
        HubNetwork network = linked(player, why);
        if (network == null) {
            return why.toString();
        }
        HubNetworks networks = HubNetworks.of(player.level().getServer());
        int available = network.stored();
        if (available == 0) {
            return network.name() + " has no drones in storage. Deposit some at a network hub first.";
        }
        int sending = Math.min(MAX_PER_STRIKE, count > 0 ? Math.min(count, available) : available);

        ServerLevel level = player.level();
        for (int i = 0; i < sending && networks.takeStored(network); i++) {
            double angle = Math.PI * 2.0 * i / sending;
            CombatDrone drone = new CombatDrone(HubContent.DRONE.get(), level);
            drone.snapTo(player.getX() + Math.cos(angle) * 2.5, player.getY() + player.getBbHeight() + 1.0,
                player.getZ() + Math.sin(angle) * 2.5, (float) Math.toDegrees(angle), 0.0F);
            drone.link(network);
            level.addFreshEntity(drone);
            networks.setDrone(network, drone.getUUID(), mode);
        }
        player.sendOverlayMessage(Component.literal("Drone strike: " + sending + " drone"
            + (sending == 1 ? "" : "s") + ", " + mode.label).withStyle(ChatFormatting.AQUA));
        return String.format(Locale.ROOT, "Deployed %d drone%s from %s around %s in \"%s\" mode; %d left in storage.",
            sending, sending == 1 ? "" : "s", network.name(), player.getGameProfile().name(), mode.label,
            network.stored());
    }

    /**
     * An orbital strike from the linked network's orbital laser module: a red
     * beam from the sky on the target (following it) or on the spot when there
     * is no target. Server thread. Returns what happened, for Claude.
     */
    public static String orbitalStrike(ServerPlayer player, @Nullable LivingEntity target, @Nullable Vec3 spot) {
        StringBuilder why = new StringBuilder();
        HubNetwork network = linked(player, why);
        if (network == null) {
            return why.toString();
        }
        if (!network.hasOrbitalLaser()) {
            return network.name() + " has no orbital laser module. Build a Network Orbital Laser touching "
                + "the network's controller (or a block that is).";
        }
        if (target != null && OrbitalBeam.isFriendly(target, network)) {
            return "Refused: " + target.getDisplayName().getString() + " is on " + network.name()
                + ". The orbital laser never fires on its own network.";
        }
        if (target == null && spot == null) {
            return "No target: nothing named, and nothing where they are looking.";
        }
        Vec3 at = target != null ? target.position() : spot;
        OrbitalBeam.fire(player.level(), network, player, target, at.x, at.y, at.z);
        String what = target != null ? target.getDisplayName().getString()
            : String.format(Locale.ROOT, "%.0f %.0f %.0f", at.x, at.y, at.z);
        player.sendOverlayMessage(Component.literal("Orbital strike: " + what).withStyle(ChatFormatting.RED));
        return String.format(Locale.ROOT, "Orbital strike fired on %s%s: a 7-block red beam from the sky for "
                + "%d seconds at 500 damage a second%s.", what,
            target != null ? String.format(Locale.ROOT, " (%.0f blocks away)", player.distanceTo(target)) : "",
            OrbitalBeam.LIFE_TICKS / 20, target != null ? ", following them" : "");
    }

    /**
     * Every flying drone on the linked network back into its storage, at
     * once, wherever it is: a loaded one vanishes now, an unloaded one is
     * counted in now and vanishes when its chunk next loads. Server thread.
     */
    public static String recallDrones(ServerPlayer player) {
        StringBuilder why = new StringBuilder();
        HubNetwork network = linked(player, why);
        if (network == null) {
            return why.toString();
        }
        HubNetworks networks = HubNetworks.of(player.level().getServer());
        List<UUID> flying = List.copyOf(network.drones.keySet());
        for (UUID id : flying) {
            networks.stow(network, id);
            for (ServerLevel level : player.level().getServer().getAllLevels()) {
                Entity drone = level.getEntity(id);
                if (drone != null) {
                    drone.discard();
                    networks.consumeRecall(network, id); // gone now, nothing to catch later
                    break;
                }
            }
        }
        if (flying.isEmpty()) {
            return network.name() + " has no drones out; " + network.stored() + " in storage.";
        }
        player.sendOverlayMessage(Component.literal("Drones returning: " + flying.size())
            .withStyle(ChatFormatting.AQUA));
        return String.format(Locale.ROOT, "Sent %d drone%s back into %s's storage; %d stored now.",
            flying.size(), flying.size() == 1 ? "" : "s", network.name(), network.stored());
    }
}
