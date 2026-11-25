package com.hillysilly.hillysillymod.hub;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.context.UseOnContext;

import java.util.List;
import java.util.UUID;

/**
 * A combat drone, folded. Right-click a network hub with it to link it to
 * that network (see {@link HubBlock}), then use it on a block to deploy it
 * there, in "target entities" mode until someone changes it.
 */
public class DroneItem extends Item {
    public DroneItem(Properties properties) {
        super(properties);
    }

    /** Ties a drone item to a network, and says so in its tooltip. */
    static void link(ItemStack stack, HubNetwork network) {
        stack.set(HubContent.NETWORK.get(), network.id);
        stack.set(DataComponents.LORE, new ItemLore(List.of(
            Component.literal("Linked to " + network.name()).withStyle(ChatFormatting.AQUA))));
    }

    /** A drone item for a drone being picked up or salvaged, still linked. */
    static ItemStack of(HubNetwork network) {
        ItemStack stack = new ItemStack(HubContent.DRONE_ITEM.get());
        if (network != null) {
            link(stack, network);
        }
        return stack;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (!(context.getLevel() instanceof ServerLevel level)) {
            return InteractionResult.SUCCESS;
        }
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();
        UUID id = stack.get(HubContent.NETWORK.get());
        HubNetwork network = HubNetworks.of(level.getServer()).get(id);
        if (network == null) {
            if (player != null) {
                player.sendOverlayMessage(Component.literal(
                    "Link this drone first: right-click a network hub with it").withStyle(ChatFormatting.RED));
            }
            return InteractionResult.FAIL;
        }
        if (player != null && !network.isMember(player.getUUID())) {
            player.sendOverlayMessage(Component.literal("You are not on " + network.name())
                .withStyle(ChatFormatting.RED));
            return InteractionResult.FAIL;
        }

        BlockPos at = context.getClickedPos().relative(context.getClickedFace());
        CombatDrone drone = new CombatDrone(HubContent.DRONE.get(), level);
        drone.snapTo(at.getX() + 0.5, at.getY() + 0.2, at.getZ() + 0.5, context.getRotation(), 0.0F);
        drone.link(network);
        level.addFreshEntity(drone);
        HubNetworks.of(level.getServer()).setDrone(network, drone.getUUID(), DroneMode.ENTITIES);
        if (player == null || !player.getAbilities().instabuild) {
            stack.shrink(1);
        }
        return InteractionResult.SUCCESS;
    }
}
