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
 * The Suit Assembly Station: a crafting table for the nanotech suit's chain
 * ({@link SuitAssemblyMenu}, {@link SuitAssemblyRecipes}). Holds nothing itself.
 */
public class SuitAssemblyStationBlock extends Block {
    public SuitAssemblyStationBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
                                               BlockHitResult hit) {
        if (!level.isClientSide()) {
            player.openMenu(new SimpleMenuProvider(
                (id, inventory, opener) -> new SuitAssemblyMenu(id, inventory, ContainerLevelAccess.create(level, pos)),
                Component.translatable("block.hillysillymod.suit_assembly_station")));
        }
        return InteractionResult.SUCCESS;
    }
}
