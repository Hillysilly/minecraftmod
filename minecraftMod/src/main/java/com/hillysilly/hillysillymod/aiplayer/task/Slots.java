package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.function.Predicate;

/** Moving things about in an open menu, click by click, as a player would. */
final class Slots {
    private Slots() {
    }

    /** Moves up to so many of something out of its inventory into a slot, and says how many. */
    static int put(AiPlayer bot, AbstractContainerMenu menu, Slot to, Predicate<ItemStack> what, int count) {
        int moved = 0;
        for (Slot slot : menu.slots) {
            if (moved >= count || !Recipes.carried(bot, slot) || !what.test(slot.getItem())) {
                continue;
            }
            int before = to.getItem().getCount();
            int take = Math.min(count - moved, slot.getItem().getCount());
            menu.clicked(slot.index, 0, ContainerInput.PICKUP, bot);
            if (take == menu.getCarried().getCount()) {
                menu.clicked(to.index, 0, ContainerInput.PICKUP, bot);
            } else {
                for (int i = 0; i < take; i++) {
                    menu.clicked(to.index, 1, ContainerInput.PICKUP, bot);
                }
            }
            if (!menu.getCarried().isEmpty()) {
                menu.clicked(slot.index, 0, ContainerInput.PICKUP, bot); // what did not go in
            }
            moved += to.getItem().getCount() - before;
        }
        return moved;
    }

    /** Puts what it holds on the cursor into its inventory. False if there is no room for all of it. */
    static boolean stow(AiPlayer bot, AbstractContainerMenu menu) {
        for (boolean empty : new boolean[] {false, true}) {
            for (Slot slot : menu.slots) {
                ItemStack held = menu.getCarried();
                if (held.isEmpty()) {
                    return true;
                }
                if (slot.container == bot.getInventory() && slot.mayPlace(held) && (empty ? !slot.hasItem()
                    : ItemStack.isSameItemSameComponents(slot.getItem(), held)
                        && slot.getItem().getCount() < slot.getItem().getMaxStackSize())) {
                    menu.clicked(slot.index, 0, ContainerInput.PICKUP, bot);
                }
            }
        }
        return menu.getCarried().isEmpty();
    }
}
