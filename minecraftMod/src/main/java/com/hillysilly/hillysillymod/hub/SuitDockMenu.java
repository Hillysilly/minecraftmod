package com.hillysilly.hillysillymod.hub;

import com.hillysilly.hillysillymod.nanotech.NanotechSuitItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * The hub's suit dock: one slot that takes a nanotech suit, and a Link and an
 * Unlink button. Linking is what lets the suit's Jarvis use the hub's network
 * (see {@code HubJarvis}). It is optional, and it is never done just by
 * putting the suit in: only Link does it, so swapping items through the slot
 * cannot link a suit by accident.
 *
 * <p>The link lives on the suit, as the same {@code hub_network} component a
 * drone item carries, so it follows the suit to wherever it is worn. The slot
 * is not storage: the suit comes back to the player when the dock closes.
 */
public class SuitDockMenu extends AbstractContainerMenu {
    public static final int UNLINK_BUTTON = 0;
    public static final int LINK_BUTTON = 1;

    private final SimpleContainer dock = new SimpleContainer(1);
    private final Player player;
    /** Server side only: the network a docked suit is linked to. */
    private final @Nullable UUID network;

    /** The client's copy, opened by the server's. */
    public SuitDockMenu(int id, Inventory inventory) {
        this(id, inventory, null);
    }

    SuitDockMenu(int id, Inventory inventory, @Nullable UUID network) {
        super(HubContent.SUIT_DOCK.get(), id);
        this.player = inventory.player;
        this.network = network;
        addSlot(new Slot(this.dock, 0, 80, 35) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.getItem() instanceof NanotechSuitItem;
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
        addStandardInventorySlots(inventory, 8, 84);
    }

    /** Link: the docked suit's Jarvis to this network. Server side. */
    private boolean link() {
        ItemStack suit = this.dock.getItem(0);
        if (this.network == null || !(this.player instanceof ServerPlayer viewer)) {
            return false;
        }
        if (!(suit.getItem() instanceof NanotechSuitItem)) {
            viewer.sendOverlayMessage(Component.literal("Put your nanotech suit in the slot first")
                .withStyle(ChatFormatting.GRAY));
            return false;
        }
        HubNetwork net = HubNetworks.of(viewer.level().getServer()).get(this.network);
        if (net == null || !net.isMember(viewer.getUUID())) {
            return false;
        }
        suit.set(HubContent.NETWORK.get(), net.id);
        suit.set(DataComponents.LORE, new ItemLore(List.of(
            Component.literal("Jarvis linked to " + net.name()).withStyle(ChatFormatting.AQUA))));
        viewer.sendOverlayMessage(Component.literal("Jarvis linked to " + net.name())
            .withStyle(ChatFormatting.AQUA));
        return true;
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (button == LINK_BUTTON) {
            return link();
        }
        ItemStack suit = this.dock.getItem(0);
        if (button != UNLINK_BUTTON || !suit.has(HubContent.NETWORK.get())) {
            return false;
        }
        suit.remove(HubContent.NETWORK.get());
        suit.remove(DataComponents.LORE);
        player.sendOverlayMessage(Component.literal("Jarvis unlinked").withStyle(ChatFormatting.GRAY));
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        boolean moved = index == 0
            ? moveItemStackTo(stack, 1, this.slots.size(), true)
            : moveItemStackTo(stack, 0, 1, false);
        if (!moved) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return before;
    }

    @Override
    public boolean stillValid(Player player) {
        return true;
    }

    /** The dock holds nothing once it is closed: the suit goes back to its player. */
    @Override
    public void removed(Player player) {
        super.removed(player);
        if (!player.level().isClientSide()) {
            clearContainer(player, this.dock);
        }
    }
}
