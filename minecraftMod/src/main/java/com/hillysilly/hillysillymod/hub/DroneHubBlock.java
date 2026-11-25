package com.hillysilly.hillysillymod.hub;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The network's drone hub: where drones are linked, stored, deployed and
 * commanded. Works for the network it is connected to (see
 * {@link NetworkPart}), for that network's members.
 *
 * <ul>
 *   <li>Right-click with a combat drone item: links it to the network.</li>
 *   <li>Right-click empty-handed: the drone screen (each drone's mode, forget,
 *       recall all, and storage: deposit, deploy, take).</li>
 * </ul>
 */
public class DroneHubBlock extends Block implements NetworkPart {
    public DroneHubBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                          Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(stack.getItem() instanceof DroneItem)) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (level instanceof ServerLevel server) {
            HubNetwork network = NetworkDevices.reach(server, pos, player);
            if (network != null) {
                DroneItem.link(stack, network);
                player.sendOverlayMessage(Component.literal("Drone linked to " + network.name())
                    .withStyle(ChatFormatting.AQUA));
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (level instanceof ServerLevel server && player instanceof ServerPlayer viewer) {
            HubNetwork network = NetworkDevices.reach(server, pos, viewer);
            if (network != null) {
                HubSync.show(viewer, network, HubSync.View.DRONES);
            }
        }
        return InteractionResult.SUCCESS;
    }
}
