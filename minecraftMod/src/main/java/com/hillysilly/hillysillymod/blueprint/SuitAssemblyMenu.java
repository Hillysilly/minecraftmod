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
import net.minecraft.world.item.ItemStack;

/**
 * The Suit Assembly Station's screen: a 3x3 grid and a result, laid out and
 * used like a crafting table's, for the station's own recipes
 * ({@link SuitAssemblyRecipes}). Taking the result uses one of everything in
 * the grid; shift-click crafts as many as there is room and material for.
 * The grid empties back into the player's inventory when the station closes.
 */
public class SuitAssemblyMenu extends AbstractContainerMenu {
    private static final int GRID = 9;
    private static final int RESULT = GRID;
    private static final int INVENTORY_START = RESULT + 1;

    private final ContainerLevelAccess access;
    private final SimpleContainer grid = new SimpleContainer(GRID) {
        @Override
        public void setChanged() {
            super.setChanged();
            SuitAssemblyMenu.this.slotsChanged(this);
        }
    };
    private final ResultContainer result = new ResultContainer();

    /** The client's copy, opened by the server's. */
    public SuitAssemblyMenu(int id, Inventory inventory) {
        this(id, inventory, ContainerLevelAccess.NULL);
    }

    SuitAssemblyMenu(int id, Inventory inventory, ContainerLevelAccess access) {
        super(BlueprintContent.ASSEMBLY_MENU.get(), id);
        this.access = access;
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                addSlot(new Slot(this.grid, column + row * 3, 30 + column * 18, 17 + row * 18));
            }
        }
        addSlot(new Slot(this.result, 0, 124, 35) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }

            @Override
            public void onTake(Player player, ItemStack taken) {
                SuitAssemblyMenu.this.consumeGrid();
                SuitAssemblyMenu.this.access.execute((level, pos) -> level.playSound(null, pos,
                    SoundEvents.SMITHING_TABLE_USE, SoundSource.BLOCKS, 0.8F, 1.3F));
                super.onTake(player, taken);
            }
        });
        addStandardInventorySlots(inventory, 8, 84);
    }

    /** One of everything in the grid, used up by a craft. */
    private void consumeGrid() {
        for (int slot = 0; slot < GRID; slot++) {
            if (!this.grid.getItem(slot).isEmpty()) {
                this.grid.removeItem(slot, 1);
            }
        }
    }

    @Override
    public void slotsChanged(Container container) {
        super.slotsChanged(container);
        SuitAssemblyRecipes.Recipe recipe = SuitAssemblyRecipes.match(this.grid);
        this.result.setItem(0, recipe == null ? ItemStack.EMPTY : recipe.result().get());
        broadcastChanges();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        if (index == RESULT) {
            // as many crafts as there is material for and room to put them
            ItemStack first = slot.getItem().copy();
            int crafts = 0;
            while (slot.hasItem() && crafts < 64) {
                ItemStack made = slot.getItem().copy();
                if (!moveItemStackTo(made, INVENTORY_START, this.slots.size(), true) || !made.isEmpty()) {
                    break;
                }
                slot.onTake(player, slot.getItem());
                crafts++;
            }
            return crafts == 0 ? ItemStack.EMPTY : first;
        }
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        boolean moved = index < RESULT
            ? moveItemStackTo(stack, INVENTORY_START, this.slots.size(), false)
            : moveItemStackTo(stack, 0, GRID, false);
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
        return stillValid(this.access, player, BlueprintContent.ASSEMBLY_STATION.get());
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        this.result.removeItemNoUpdate(0);
        this.access.execute((level, pos) -> clearContainer(player, this.grid));
    }
}
