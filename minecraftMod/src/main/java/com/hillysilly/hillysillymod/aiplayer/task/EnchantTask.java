package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EnchantingTableBlock;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.function.Predicate;

/** Enchants something on an enchanting table: the best of the three offers it has the levels and the lapis for. */
public final class EnchantTask extends Task {
    /** Ticks between putting something in and reading the offers. */
    private static final int LOOK = 10;
    private static final int SHELVES = 15;

    private final ItemFilter item;
    private final int most;
    private final Station table;
    private int open;
    private @Nullable String ending;
    private boolean worked;

    /** @param most the highest of the three offers it may take, 1 to 3 */
    public EnchantTask(AiPlayer bot, ItemFilter item, int most) {
        super(bot);
        this.item = item;
        this.most = most;
        this.table = new Station(bot, Blocks.ENCHANTING_TABLE, EnchantmentMenu.class);
    }

    @Override
    public Status tick() {
        if (this.ending != null) {
            if (!this.table.packed()) {
                return Status.RUNNING;
            }
            Kit.wearBest(this.bot);
            return this.worked ? this.done(this.ending) : this.failed(this.ending);
        }
        Predicate<ItemStack> fit = stack -> this.item.test(stack) && stack.isEnchantable();
        if (this.open == 0 && Kit.find(this.bot, fit) < 0 && !this.wears(fit)) {
            return this.failed("it carries no " + this.item + " that can be enchanted" + (Kit.find(this.bot, this.item) >= 0
                || this.wears(this.item) ? "; what is enchanted already takes more only from books, on an anvil" : ""));
        }
        return switch (this.table.tick()) {
            case GOING -> Status.RUNNING;
            case FAILED -> this.failed(this.table.problem()
                + ". A table takes 4 obsidian, 2 diamond and a book; craft enchanting_table");
            case OPEN -> this.enchant((EnchantmentMenu) this.bot.containerMenu, fit);
        };
    }

    private boolean wears(Predicate<ItemStack> what) {
        return Arrays.stream(EquipmentSlot.values()).anyMatch(slot -> what.test(this.bot.getItemBySlot(slot)));
    }

    private Status enchant(EnchantmentMenu menu, Predicate<ItemStack> fit) {
        this.bot.actions.stopAll();
        Slot in = menu.getSlot(0);
        Slot lapis = menu.getSlot(1);
        if (this.open++ == 0) {
            if (Kit.find(this.bot, fit) < 0 && !Kit.takeOff(this.bot, fit)) {
                return this.end(false, Kit.full(this.bot) + ", so it can't take off what it wears");
            }
            Slots.put(this.bot, menu, in, fit, 1);
            Slots.put(this.bot, menu, lapis, stack -> stack.is(Items.LAPIS_LAZULI), 3);
            return Status.RUNNING;
        }
        if (this.open < LOOK) {
            return Status.RUNNING;
        }
        if (!in.hasItem()) {
            return this.end(false, "it could not put the " + this.item + " in");
        }
        int blue = lapis.getItem().getCount();
        int level = this.bot.experienceLevel;
        int shelves = this.shelves();
        String offers = "the offers take level " + menu.costs[0] + ", " + menu.costs[1] + " and " + menu.costs[2]
            + " (0: none), with " + shelves + " bookshelves round the table" + (shelves < SHELVES ? " (" + SHELVES
            + " give the best: two blocks away from it, on its level or one up, with air between)" : "");
        for (int i = this.most - 1; i >= 0; i--) {
            if (menu.costs[i] > 0 && level >= menu.costs[i] && blue > i) {
                String what = ItemFilter.id(in.getItem().getItem());
                if (!menu.clickMenuButton(this.bot, i)) {
                    continue;
                }
                String made = ItemFilter.describe(in.getItem());
                this.empty(menu);
                return this.end(true, "the " + what + " is now " + made + "; it took " + (i + 1) + " levels and as much lapis, "
                    + "you have level " + this.bot.experienceLevel + " left; " + offers);
            }
        }
        this.empty(menu);
        return this.end(false, "you have level " + level + " and " + blue + " lapis_lazuli in the table; " + offers
            + ". Each takes as much lapis as its number, 1 to 3. Levels come from fighting, mining ore and smelting");
    }

    private int shelves() {
        BlockPos at = this.table.pos();
        return at == null ? 0 : (int) EnchantingTableBlock.BOOKSHELF_OFFSETS.stream()
            .filter(offset -> EnchantingTableBlock.isValidBookShelf(this.bot.level(), at, offset)).count();
    }

    private void empty(EnchantmentMenu menu) {
        menu.clicked(0, 0, ContainerInput.QUICK_MOVE, this.bot);
        menu.clicked(1, 0, ContainerInput.QUICK_MOVE, this.bot);
    }

    private Status end(boolean worked, String how) {
        this.worked = worked;
        this.ending = how;
        return Status.RUNNING;
    }

    @Override
    public void stop() {
        if (this.bot.containerMenu instanceof EnchantmentMenu) {
            this.bot.closeContainer(); // which gives back what is in it
        }
        super.stop();
    }

    @Override
    public void resume() {
        this.open = 0;
        this.table.resume();
    }

    @Override
    public String describe() {
        return "enchanting " + this.item;
    }
}
