package com.hillysilly.hillysillymod.hub;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The network's suit station: right-click it to dock a nanotech suit and Link
 * (or Unlink) its Jarvis to the network it is connected to (see
 * {@link SuitDockMenu} and {@link NetworkPart}). Members only.
 */
public class SuitStationBlock extends Block implements NetworkPart {
    public SuitStationBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (level instanceof ServerLevel server) {
            HubNetwork network = NetworkDevices.reach(server, pos, player);
            if (network != null) {
                player.openMenu(new SimpleMenuProvider(
                    (id, inventory, opener) -> new SuitDockMenu(id, inventory, network.id),
                    Component.literal("Suit station: " + network.name())));
            }
        }
        return InteractionResult.SUCCESS;
    }
}
