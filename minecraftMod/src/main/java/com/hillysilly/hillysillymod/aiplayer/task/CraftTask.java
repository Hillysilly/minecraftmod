package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Furnaces;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import net.minecraft.world.inventory.AbstractCraftingMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Crafts something from what it carries, the in-between things too. Uses a
 * crafting table nearby, or its own, or makes one if the recipe needs one.
 */
public final class CraftTask extends Task {
    /** Ticks between one lot of crafts and the next, about as fast as a person clicks. */
    private static final int PACE = 6;
    private static final int LOT = 8;

    private final ItemFilter wanted;
    private final int count;
    private @Nullable Deque<Recipes.Batch> plan;
    private @Nullable Station table;
    /** Getting what is still in a furnace, for want of it. */
    private @Nullable FetchTask fetching;
    private @Nullable String ending;
    private boolean worked;
    private int wait;

    public CraftTask(AiPlayer bot, ItemFilter wanted, int count) {
        super(bot);
        this.wanted = wanted;
        this.count = count;
    }

    @Override
    public Status tick() {
        if (this.ending != null) {
            if (this.table != null && !this.table.packed()) {
                return Status.RUNNING;
            }
            return this.worked ? this.done(this.ending) : this.failed(this.ending);
        }
        if (this.fetching != null) {
            if (this.fetching.tick() == Status.RUNNING) {
                return Status.RUNNING;
            }
            this.fetching.stop();
            this.bot.agent().furnaces().forget(this.fetching.batch().pos()); // never the same one twice
            this.fetching = null;
        }
        if (this.plan == null) {
            Recipes.Plan made = Recipes.plan(this.bot, this.wanted.items(), this.count,
                Station.within(this.bot, Blocks.CRAFTING_TABLE));
            if (made.batches().isEmpty()) {
                return this.failed("there is no crafting recipe for " + this.wanted);
            }
            if (!made.possible()) {
                // Perhaps what is missing is still in a furnace.
                Furnaces.Batch cooking = this.bot.agent().furnaces().nearest(this.bot, 64.0,
                    batch -> made.missing().containsKey(batch.what()));
                if (cooking != null) {
                    this.fetching = new FetchTask(this.bot, cooking);
                    return Status.RUNNING;
                }
                return this.failed("to craft " + this.count + " " + this.wanted + " it still needs: " + made.lacking());
            }
            this.plan = new ArrayDeque<>(made.batches());
        }
        if (this.wait-- > 0) {
            return Status.RUNNING;
        }
        Recipes.Batch batch = this.plan.peek();
        if (batch == null) {
            Kit.wearBest(this.bot);
            return this.end(true, "made it");
        }
        AbstractCraftingMenu menu = this.bot.containerMenu instanceof CraftingMenu open ? open : null;
        if (menu == null && batch.needsTable()) {
            if (this.table == null) {
                this.table = new Station(this.bot, Blocks.CRAFTING_TABLE, CraftingMenu.class);
            }
            return this.table.tick() == Station.Status.FAILED ? this.failed(this.table.problem()) : Status.RUNNING;
        }
        if (menu == null) {
            if (this.bot.containerMenu != this.bot.inventoryMenu) {
                this.bot.closeContainer();
            }
            menu = this.bot.inventoryMenu;
        }
        this.bot.actions.stopAll();
        for (int i = 0; i < LOT && batch.left > 0; i++) {
            String problem = Recipes.craft(this.bot, menu, batch.recipe);
            if (problem != null) {
                return this.end(false, "making " + ItemFilter.id(batch.result) + ": " + problem);
            }
            batch.left--;
        }
        if (batch.left == 0) {
            this.plan.remove();
        }
        this.wait = PACE;
        return Status.RUNNING;
    }

    private Status end(boolean worked, String how) {
        this.worked = worked;
        this.ending = how;
        return Status.RUNNING;
    }

    @Override
    public void stop() {
        if (this.fetching != null) {
            this.fetching.stop();
        }
        if (this.bot.containerMenu instanceof CraftingMenu) {
            this.bot.closeContainer();
        }
        super.stop();
    }

    @Override
    public void resume() {
        if (this.fetching != null) {
            this.fetching.resume();
        }
        if (this.table != null) {
            this.table.resume();
        }
    }

    @Override
    public String describe() {
        return "crafting " + this.count + " " + this.wanted
            + (this.fetching != null ? ", " + this.fetching.describe() + " first" : "");
    }
}
