package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.function.Predicate;

/** Puts enchanted books onto something on an anvil, one after another, or mends it with its material or its like. */
public final class AnvilTask extends Task {
    private static final int LOOK = 8;
    /** What it costs from here on, the game calls too expensive. */
    private static final int TOO_DEAR = 40;

    private final ItemFilter item;
    private final Deque<ItemFilter> with;
    private final List<String> did = new ArrayList<>();
    private final Station anvil;
    private int open;
    private @Nullable String ending;
    private boolean worked;

    public AnvilTask(AiPlayer bot, ItemFilter item, List<ItemFilter> with) {
        super(bot);
        this.item = item;
        this.with = new ArrayDeque<>(with);
        Block block = List.of(Blocks.ANVIL, Blocks.CHIPPED_ANVIL, Blocks.DAMAGED_ANVIL).stream()
            .filter(worn -> Station.within(bot, worn)).findFirst().orElse(Blocks.ANVIL);
        this.anvil = new Station(bot, block, AnvilMenu.class);
    }

    @Override
    public Status tick() {
        if (this.ending != null) {
            if (!this.anvil.packed()) {
                return Status.RUNNING;
            }
            Kit.wearBest(this.bot);
            return this.worked ? this.done(this.ending) : this.failed(this.ending);
        }
        return switch (this.anvil.tick()) {
            case GOING -> Status.RUNNING;
            case FAILED -> this.failed(this.anvil.problem() + ". An anvil takes 31 iron_ingot; craft anvil");
            case OPEN -> this.work((AnvilMenu) this.bot.containerMenu);
        };
    }

    private Status work(AnvilMenu menu) {
        this.bot.actions.stopAll();
        Slot first = menu.getSlot(0);
        Slot second = menu.getSlot(1);
        Slot result = menu.getSlot(2);
        ItemFilter now = this.with.peek();
        if (now == null) {
            return this.end(true, String.join("; ", this.did) + "; you have level " + this.bot.experienceLevel + " left");
        }
        if (this.open++ == 0) {
            return this.load(menu, first, second, now);
        }
        if (this.open < LOOK) {
            return Status.RUNNING;
        }
        int cost = menu.getCost();
        if (!result.hasItem()) {
            return this.back(menu, ItemFilter.describe(second.getItem()) + " does nothing for "
                + ItemFilter.describe(first.getItem()) + (cost >= TOO_DEAR ? ": it has been on the anvil too often and would cost "
                + cost + " levels" : ": it can't have that, or not together with what it has"));
        }
        if (this.bot.experienceLevel < cost) {
            return this.back(menu, "that takes level " + cost + " and you have " + this.bot.experienceLevel);
        }
        String made = ItemFilter.describe(result.getItem());
        menu.clicked(2, 0, ContainerInput.QUICK_MOVE, this.bot);
        this.empty(menu);
        this.did.add("with " + now + " it is now " + made + ", for " + cost + " levels");
        this.with.poll();
        this.open = 0;
        return Status.RUNNING;
    }

    /** Puts both things in. Of two alike, the one that is enchanted already gets the rest as well. */
    private Status load(AnvilMenu menu, Slot first, Slot second, ItemFilter now) {
        Predicate<ItemStack> enchanted = stack -> this.item.test(stack) && stack.isEnchanted();
        Predicate<ItemStack> what = Kit.find(this.bot, enchanted) >= 0 || Kit.takeOff(this.bot, enchanted) ? enchanted : this.item;
        if (Kit.find(this.bot, what) < 0 && !Kit.takeOff(this.bot, what)) {
            return this.end(false, "it has no " + this.item);
        }
        Slots.put(this.bot, menu, first, what, 1);
        if (Slots.put(this.bot, menu, second, now, now.test(first.getItem()) ? 1 : 4) == 0) {
            return this.back(menu, "it has no " + now);
        }
        return Status.RUNNING;
    }

    private void empty(AnvilMenu menu) {
        menu.clicked(0, 0, ContainerInput.QUICK_MOVE, this.bot);
        menu.clicked(1, 0, ContainerInput.QUICK_MOVE, this.bot);
    }

    private Status back(AnvilMenu menu, String why) {
        this.empty(menu);
        return this.end(false, why + (this.did.isEmpty() ? "" : ". Before that: " + String.join("; ", this.did)));
    }

    private Status end(boolean worked, String how) {
        this.worked = worked;
        this.ending = how;
        return Status.RUNNING;
    }

    @Override
    public void stop() {
        if (this.bot.containerMenu instanceof AnvilMenu) {
            this.bot.closeContainer(); // which gives back what is in it
        }
        super.stop();
    }

    @Override
    public void resume() {
        this.open = 0;
        this.anvil.resume();
    }

    @Override
    public String describe() {
        return "working on " + this.item + " at an anvil";
    }
}
