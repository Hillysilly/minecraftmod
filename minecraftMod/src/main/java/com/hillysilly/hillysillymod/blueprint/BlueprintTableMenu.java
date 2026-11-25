package com.hillysilly.hillysillymod.blueprint;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * The blueprint table's screen: the item to draw, a sheet of paper, and the
 * print. Taking the print uses one paper and leaves the item where it is.
 * Both inputs go back to the player when the table is closed.
 */
public class BlueprintTableMenu extends AbstractContainerMenu {
    static final int SUBJECT = 0;
    static final int PAPER = 1;
    static final int RESULT = 2;

    private final ContainerLevelAccess access;
    private final SimpleContainer inputs = new SimpleContainer(2) {
        @Override
        public void setChanged() {
            super.setChanged();
            BlueprintTableMenu.this.slotsChanged(this);
        }
    };
    private final ResultContainer result = new ResultContainer();

    /** The client's copy, opened by the server's. */
    public BlueprintTableMenu(int id, Inventory inventory) {
        this(id, inventory, ContainerLevelAccess.NULL);
    }

    BlueprintTableMenu(int id, Inventory inventory, ContainerLevelAccess access) {
        super(BlueprintContent.TABLE_MENU.get(), id);
        this.access = access;
        addSlot(new Slot(this.inputs, SUBJECT, 35, 24) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return BlueprintContent.printFor(stack) != null;
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }
        });
        addSlot(new Slot(this.inputs, PAPER, 35, 48) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return stack.is(Items.PAPER);
            }
        });
        addSlot(new Slot(this.result, 0, 125, 36) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }

            @Override
            public void onTake(Player player, ItemStack taken) {
                // the paper is drawn on; the item it was drawn from stays
                BlueprintTableMenu.this.inputs.removeItem(PAPER, 1);
                BlueprintTableMenu.this.access.execute((level, pos) -> level.playSound(null, pos,
                    SoundEvents.UI_CARTOGRAPHY_TABLE_TAKE_RESULT, SoundSource.BLOCKS, 1.0F, 1.0F));
                super.onTake(player, taken);
            }
        });
        addStandardInventorySlots(inventory, 8, 84);
    }

    @Override
    public void slotsChanged(Container container) {
        super.slotsChanged(container);
        Item print = BlueprintContent.printFor(this.inputs.getItem(SUBJECT));
        boolean paper = this.inputs.getItem(PAPER).is(Items.PAPER);
        this.result.setItem(0, print != null && paper ? new ItemStack(print) : ItemStack.EMPTY);
        broadcastChanges();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        int inventoryStart = RESULT + 1;
        boolean moved;
        if (index == RESULT) {
            moved = moveItemStackTo(stack, inventoryStart, this.slots.size(), true);
            if (moved) {
                slot.onTake(player, stack);
            }
        } else if (index < inventoryStart) {
            moved = moveItemStackTo(stack, inventoryStart, this.slots.size(), false);
        } else if (stack.is(Items.PAPER)) {
            moved = moveItemStackTo(stack, PAPER, PAPER + 1, false);
        } else if (BlueprintContent.printFor(stack) != null) {
            moved = moveItemStackTo(stack, SUBJECT, SUBJECT + 1, false);
        } else {
            moved = false;
        }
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
        return stillValid(this.access, player, BlueprintContent.TABLE.get());
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        this.result.removeItemNoUpdate(0);
        this.access.execute((level, pos) -> clearContainer(player, this.inputs));
    }
}
