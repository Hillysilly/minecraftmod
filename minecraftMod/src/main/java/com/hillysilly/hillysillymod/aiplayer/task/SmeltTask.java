package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.FurnaceMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

/**
 * Smelts or cooks something in a furnace nearby or its own (made first, if it
 * has the stone), feeds it fuel, and waits for the lot.
 */
public final class SmeltTask extends Task {
    private static final int TICKS_EACH = 200;
    /** What it is willing to burn, the best first. */
    private static final List<Predicate<ItemStack>> FUELS = List.of(stack -> stack.is(Items.COAL),
        stack -> stack.is(Items.CHARCOAL), stack -> stack.is(Items.COAL_BLOCK), tag("planks"), tag("logs"),
        stack -> stack.is(Items.STICK), tag("saplings"), tag("wooden_slabs"), stack -> stack.is(Items.BAMBOO));

    private final ItemFilter wanted;
    private final int asked;
    private @Nullable Item input;
    private @Nullable Item output;
    private int count;
    private int left;
    private int smelted;
    private @Nullable CraftTask making;
    private @Nullable Station furnace;
    private @Nullable String ending;
    private boolean worked;
    private int ticks;

    public SmeltTask(AiPlayer bot, ItemFilter wanted, int count) {
        super(bot);
        this.wanted = wanted;
        this.asked = count;
    }

    private static Predicate<ItemStack> tag(String name) {
        TagKey<Item> tag = TagKey.create(Registries.ITEM, Identifier.withDefaultNamespace(name));
        return stack -> stack.is(tag);
    }

    @Override
    public Status tick() {
        if (this.ending != null) {
            if (this.furnace != null && !this.furnace.packed()) {
                return Status.RUNNING;
            }
            return this.worked ? this.done(this.ending) : this.failed(this.ending);
        }
        if (this.input == null) {
            String problem = this.choose();
            if (problem != null) {
                return this.failed(problem);
            }
        }
        if (this.making != null) {
            Status status = this.making.tick();
            if (status == Status.RUNNING) {
                return status;
            }
            this.making.stop();
            if (status == Status.FAILED) {
                return this.failed("it has no furnace, and could not make one: " + this.making.result());
            }
            this.making = null;
        }
        if (this.furnace == null) {
            this.furnace = new Station(this.bot, Blocks.FURNACE, FurnaceMenu.class);
        }
        return switch (this.furnace.tick()) {
            case GOING -> Status.RUNNING;
            case FAILED -> this.failed(this.furnace.problem());
            case OPEN -> this.smelt((AbstractFurnaceMenu) this.bot.containerMenu);
        };
    }

    /** Picks what goes in: the thing named, or whatever it carries that turns into it. */
    private @Nullable String choose() {
        for (RecipeHolder<?> holder : this.bot.level().getServer().getRecipeManager().getRecipes()) {
            if (!(holder.value() instanceof SmeltingRecipe recipe)) {
                continue;
            }
            for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
                ItemStack stack = this.bot.getInventory().getItem(slot);
                // Tools and armour melt down to nuggets; never by accident.
                if (stack.isEmpty() || stack.isDamageableItem() || !recipe.input().test(stack)) {
                    continue;
                }
                ItemStack result = recipe.assemble(new SingleRecipeInput(stack));
                if (this.wanted.test(stack) || this.wanted.test(result)) {
                    this.input = stack.getItem();
                    this.output = result.getItem();
                    int have = Kit.count(this.bot, any -> any.is(this.input));
                    this.count = this.asked > 0 ? Math.min(this.asked, have) : have;
                    this.left = this.count;
                    if (!Station.within(this.bot, Blocks.FURNACE)) {
                        this.making = new CraftTask(this.bot, new ItemFilter("furnace"), 1);
                    }
                    return null;
                }
            }
        }
        return "it carries nothing that smelts into " + this.wanted + ", and no " + this.wanted + " that smelts";
    }

    private Status smelt(AbstractFurnaceMenu menu) {
        this.ticks++;
        this.bot.actions.stopAll();
        Slot in = menu.getSlot(AbstractFurnaceMenu.INGREDIENT_SLOT);
        Slot fuel = menu.getSlot(AbstractFurnaceMenu.FUEL_SLOT);
        Slot out = menu.getSlot(AbstractFurnaceMenu.RESULT_SLOT);
        if (out.hasItem() && (this.ticks % 40 == 1 || !in.hasItem())) {
            int made = out.getItem().is(this.output) ? out.getItem().getCount() : 0;
            menu.clicked(out.index, 0, ContainerInput.QUICK_MOVE, this.bot);
            if (out.hasItem()) {
                return this.end(false, "its inventory is full");
            }
            this.smelted += made;
        }
        if (in.hasItem() && !in.getItem().is(this.input)) {
            menu.clicked(in.index, 0, ContainerInput.QUICK_MOVE, this.bot); // left in there from before
        }
        if (this.left > 0 && !in.hasItem()) {
            int moved = this.put(menu, in, stack -> stack.is(this.input), Math.min(this.left, 64));
            this.left = moved == 0 ? 0 : this.left - moved; // none left, whatever it had counted on

        }
        if (!in.hasItem()) {
            return this.end(this.smelted > 0, "made " + this.smelted + " " + ItemFilter.id(this.output));
        }
        if (!menu.isLit() && !fuel.hasItem() && !this.refuel(menu, fuel, in.getItem().getCount())) {
            menu.clicked(in.index, 0, ContainerInput.QUICK_MOVE, this.bot);
            return this.end(false, "it ran out of fuel; made " + this.smelted + " of " + this.count
                + ". Coal, charcoal, logs and planks burn");
        }
        return Status.RUNNING;
    }

    private boolean refuel(AbstractFurnaceMenu menu, Slot slot, int toSmelt) {
        for (Predicate<ItemStack> kind : FUELS) {
            int at = Kit.find(this.bot, kind);
            if (at < 0) {
                continue;
            }
            Item item = this.bot.getInventory().getItem(at).getItem();
            int burns = this.bot.level().fuelValues().burnDuration(new ItemStack(item));
            if (burns > 0 && this.put(menu, slot, stack -> stack.is(item),
                    Math.clamp((toSmelt * TICKS_EACH + burns - 1) / burns, 1, 64)) > 0) {
                return true;
            }
        }
        return false;
    }

    /** Moves up to so many of something out of its inventory into a slot, and says how many. */
    private int put(AbstractFurnaceMenu menu, Slot to, Predicate<ItemStack> what, int count) {
        int moved = 0;
        for (Slot slot : menu.slots) {
            if (moved >= count || !Recipes.carried(this.bot, slot) || !what.test(slot.getItem())) {
                continue;
            }
            int take = Math.min(count - moved, slot.getItem().getCount());
            menu.clicked(slot.index, 0, ContainerInput.PICKUP, this.bot);
            if (take == menu.getCarried().getCount()) {
                menu.clicked(to.index, 0, ContainerInput.PICKUP, this.bot);
            } else {
                for (int i = 0; i < take; i++) {
                    menu.clicked(to.index, 1, ContainerInput.PICKUP, this.bot);
                }
                menu.clicked(slot.index, 0, ContainerInput.PICKUP, this.bot);
            }
            moved += take;
        }
        return moved;
    }

    private Status end(boolean worked, String how) {
        this.worked = worked;
        this.ending = how;
        return Status.RUNNING;
    }

    @Override
    public void stop() {
        if (this.making != null) {
            this.making.stop();
        }
        if (this.bot.containerMenu instanceof FurnaceMenu menu) {
            // Nothing is left behind, however suddenly it ends.
            for (int slot : new int[] {AbstractFurnaceMenu.RESULT_SLOT, AbstractFurnaceMenu.INGREDIENT_SLOT,
                    AbstractFurnaceMenu.FUEL_SLOT}) {
                ItemStack out = menu.getSlot(slot).getItem();
                if (slot == AbstractFurnaceMenu.RESULT_SLOT && this.output != null && out.is(this.output)) {
                    this.smelted += out.getCount();
                }
                menu.clicked(slot, 0, ContainerInput.QUICK_MOVE, this.bot);
            }
            this.left = this.count - this.smelted;
            this.bot.closeContainer();
        }
        super.stop();
    }

    @Override
    public void resume() {
        if (this.making != null) {
            this.making.resume();
        }
        if (this.furnace != null) {
            this.furnace.resume();
        }
    }

    @Override
    public String describe() {
        if (this.input == null) {
            return "smelting " + this.wanted;
        }
        return "smelting " + ItemFilter.id(this.input) + ", " + this.smelted + " of " + this.count
            + " done, about " + (this.count - this.smelted) * TICKS_EACH / 20 + "s to go";
    }
}
