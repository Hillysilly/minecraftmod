package com.hillysilly.hillysillymod.hub;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * What every network device does before anything else when used: find the
 * network it is connected to, and check the player is on it, saying why not
 * when either fails.
 */
final class NetworkDevices {
    private NetworkDevices() {}

    static @Nullable HubNetwork reach(ServerLevel level, BlockPos pos, Player player) {
        HubNetwork network = HubNetworks.of(level.getServer()).get(NetworkPart.findNetwork(level, pos));
        if (network == null) {
            player.sendOverlayMessage(Component.literal(
                "Not connected: place it touching a Network Controller, or a block that is")
                .withStyle(ChatFormatting.RED));
            return null;
        }
        if (!network.isMember(player.getUUID())) {
            player.sendOverlayMessage(Component.literal("This belongs to " + network.ownerName() + "'s network")
                .withStyle(ChatFormatting.RED));
            return null;
        }
        return network;
    }
}
