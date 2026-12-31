package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

/** Goes to a chest or anything else that holds things, opens it, and takes or leaves some. */
public final class ContainerTask extends Task {
    private static final int TRIES = 20;
    /** Ticks it has the lid open before moving things. */
    private static final int LOOK = 10;
    /**
     * Seconds it stands by a furnace that is still at it. Refused, the operator took half a minute of trying again for
     * many minutes, held the furnace for broken and left its only food in there.
     */
    private static final int WAIT = 100;

    private final BlockPos pos;
    private final Predicate<ItemStack> take;
    private final Predicate<ItemStack> put;
    private PathFollower path;
    /** Whether it has given up on finding a way without breaking anything. */
    private boolean digs;
    private boolean waits;
    private int tries;
    private int open;
    private final boolean onlyLooks;

    /** With {@code take} empty and nothing to put in, it takes everything. */
    public ContainerTask(AiPlayer bot, BlockPos pos, List<ItemFilter> take, List<ItemFilter> put) {
        super(bot);
        this.onlyLooks = put.isEmpty();
        this.pos = pos;
        this.take = take.isEmpty() ? stack -> put.isEmpty() : stack -> take.stream().anyMatch(f -> f.test(stack));
        this.put = stack -> put.stream().anyMatch(filter -> filter.test(stack));
        this.path = new PathFollower(bot, Goal.sees(bot.level(), pos, Station.middle(bot.level(), pos), 4.0),
            PathOptions.WALK_ONLY);
    }

    /** Everything in it but rubbish. */
    ContainerTask(AiPlayer bot, BlockPos pos) {
        super(bot);
        this.onlyLooks = true;
        this.pos = pos;
        this.take = stack -> !Kit.isJunk(stack);
        this.put = stack -> false;
        this.digs = true;
        this.path = new PathFollower(bot, Goal.sees(bot.level(), pos, Station.middle(bot.level(), pos), 4.0),
            PathOptions.ANYTHING);
    }

    @Override
    public Status tick() {
        AbstractContainerMenu menu = this.menu();
        String cooking = this.onlyLooks && menu == null ? this.bot.agent().furnaces().cooking(this.bot, this.pos) : null;
        int left = cooking == null ? 0 : this.bot.agent().furnaces().secondsLeft(this.bot, this.pos);
        this.waits = left > 0 && left <= WAIT;
        if (cooking != null && !this.waits) {
            return this.failed("left it shut, taking things out now would only stop the cooking: " + cooking
                + ". Order what you want made of it with craft, which waits and fetches it, or do something else");
        }
        if (menu != null) {
            this.bot.agent().places().add(this.bot, this.pos, this.bot.level().getBlockState(this.pos));
            return ++this.open < LOOK ? Status.RUNNING : this.move(menu);
        }
        if (this.bot.level().isLoaded(this.pos) && !this.bot.level().getBlockState(this.pos).hasBlockEntity()) {
            return this.failed("there is no container at " + this.pos.toShortString()
                + this.bot.agent().furnaces().takenBefore(this.bot, this.pos));
        }
        return switch (this.path.tick()) {
            case MOVING -> Status.RUNNING;
            case FAILED -> {
                if (this.digs) {
                    yield this.failed(this.path.problem());
                }
                this.digs = true; // a furnace in a tunnel gets walled off by the digging that goes on round it
                this.path = new PathFollower(this.bot,
                    Goal.sees(this.bot.level(), this.pos, Station.middle(this.bot.level(), this.pos), 4.0), PathOptions.ANYTHING);
                yield Status.RUNNING;
            }
            case ARRIVED -> {
                if (this.waits) {
                    yield Status.RUNNING;
                }
                if (++this.tries > TRIES) {
                    yield this.failed("it won't open");
                }
                Station.click(this.bot, this.pos);
                yield Status.RUNNING;
            }
        };
    }

    private @Nullable AbstractContainerMenu menu() {
        return this.bot.containerMenu == this.bot.inventoryMenu ? null : this.bot.containerMenu;
    }

    private Status move(AbstractContainerMenu menu) {
        Map<String, Integer> took = new TreeMap<>();
        Map<String, Integer> gave = new TreeMap<>();
        Map<String, Integer> left = new TreeMap<>();
        boolean noRoom = false;
        for (Slot slot : List.copyOf(menu.slots)) {
            if (!slot.hasItem()) {
                continue;
            }
            if (slot.container != this.bot.getInventory() && this.take.test(slot.getItem())
                && this.bot.getInventory().getFreeSlot() < 0) {
                Kit.tidy(this.bot, this.put);
            }
            boolean mine = Recipes.carried(this.bot, slot);
            if (mine ? this.put.test(slot.getItem())
                : slot.container != this.bot.getInventory() && this.take.test(slot.getItem())) {
                Item item = slot.getItem().getItem();
                int before = slot.getItem().getCount();
                menu.clicked(slot.index, 0, ContainerInput.QUICK_MOVE, this.bot);
                int moved = before - (slot.getItem().is(item) ? slot.getItem().getCount() : 0);
                noRoom |= !mine && moved < before;
                if (moved > 0) {
                    (mine ? gave : took).merge(ItemFilter.id(item), moved, Integer::sum);
                }
            }
        }
        for (Slot slot : menu.slots) {
            if (slot.container != this.bot.getInventory() && slot.hasItem()) {
                left.merge(ItemFilter.id(slot.getItem().getItem()), slot.getItem().getCount(), Integer::sum);
            }
        }
        String before = took.isEmpty() && left.isEmpty() ? this.bot.agent().furnaces().takenBefore(this.bot, this.pos) : "";
        if (!took.isEmpty()) {
            this.bot.agent().furnaces().took(this.bot, this.pos, list(took));
        }
        return this.done("took " + list(took) + (gave.isEmpty() ? "" : "; put in " + list(gave))
            + "; in it now: " + list(left) + before
            + (noRoom ? "; " + Kit.full(this.bot) + ". Drop some of that and open it again" : ""));
    }

    private static String list(Map<String, Integer> things) {
        List<String> parts = new ArrayList<>();
        things.forEach((name, count) -> parts.add(name + (count > 1 ? " x" + count : "")));
        return parts.isEmpty() ? "nothing" : String.join(", ", parts);
    }

    @Override
    public void stop() {
        if (this.menu() != null) {
            this.bot.closeContainer();
        }
        super.stop();
    }

    @Override
    public void resume() {
        this.open = 0;
        this.path.replan();
    }

    @Override
    public String describe() {
        return this.waits ? "waiting at the furnace at " + this.pos.toShortString() + " until it is done, about "
            + this.bot.agent().furnaces().secondsLeft(this.bot, this.pos) + " s, to take it all out"
            : "opening the container at " + this.pos.toShortString();
    }
}
