package com.hillysilly.hillysillymod.blueprint;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * The blueprint table: a workstation, like the cartography table, that holds
 * nothing itself. Right-click to draw a blueprint ({@link BlueprintTableMenu}).
 */
public class BlueprintTableBlock extends Block {
    public BlueprintTableBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (!level.isClientSide()) {
            player.openMenu(new SimpleMenuProvider(
                (id, inventory, opener) -> new BlueprintTableMenu(id, inventory,
                    ContainerLevelAccess.create(level, pos)),
                Component.translatable("block.hillysillymod.blueprint_table")));
        }
        return InteractionResult.SUCCESS;
    }
}
