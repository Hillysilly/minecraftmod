package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Gets a villager to sell the enchanted book it wants. One without a trade
 * becomes a librarian when a lectern is put down by it, and forgets that again
 * when the lectern goes, as long as nobody has traded with it; each time it
 * thinks of new offers. So: lectern down, look, lectern away, until it is the
 * right book, which is then bought, so that the villager sticks to it.
 */
public final class LibrarianTask extends Task {
    private enum Stage {
        FIND, LECTERN, JOB, ASK, BUY, BREAK, COLLECT, FORGET
    }

    private static final double AROUND = 32.0;
    private static final int LOOK = 10;
    /** Some forty enchantments, and a librarian offers a book two times in three: one of them takes some 60 tries. */
    private static final int TRIES = 400;
    /** Ticks a villager gets to take the job, and to lose it. */
    private static final int TAKES = 1200;
    private static final int LIMIT = 48000;
    private static final int TOLD = 25;

    private final List<ItemFilter> books;
    private final int dearest;
    private final Set<String> seen = new TreeSet<>();
    private Stage stage = Stage.FIND;
    private @Nullable Villager villager;
    private @Nullable Visit visit;
    private @Nullable BlockPos lectern;
    private @Nullable Task part;
    private @Nullable ItemFilter found;
    private int waited;
    private int open;
    private int rolls;
    private int ticks;

    /** @param dearest most emeralds it would pay for one */
    public LibrarianTask(AiPlayer bot, List<ItemFilter> books, int dearest) {
        super(bot);
        this.books = books;
        this.dearest = dearest;
    }

    private static boolean jobless(Villager villager) {
        return villager.getVillagerData().profession().is(VillagerProfession.NONE);
    }

    /** A librarian nobody has traded with yet, who can still change. */
    private static boolean fresh(Villager villager) {
        return villager.getVillagerData().profession().is(VillagerProfession.LIBRARIAN) && villager.getVillagerXp() == 0
            && villager.getVillagerData().level() <= 1;
    }

    private static @Nullable BlockPos job(Villager villager) {
        return villager.getBrain().getMemory(MemoryModuleType.JOB_SITE).map(GlobalPos::pos).orElse(null);
    }

    private List<Villager> near(double range) {
        List<Villager> near = this.bot.level().getEntitiesOfClass(Villager.class,
            this.bot.getBoundingBox().inflate(range, 8.0, range), villager -> villager.isAlive() && !villager.isBaby());
        near.sort(Comparator.comparingDouble(this.bot::distanceToSqr));
        return near;
    }

    private Status go(Stage stage) {
        this.stage = stage;
        this.waited = 0;
        this.open = 0;
        this.visit = null;
        if (this.part != null) {
            this.part.stop();
            this.part = null;
        }
        return Status.RUNNING;
    }

    @Override
    public Status tick() {
        if (++this.ticks > LIMIT) {
            return this.failed("no luck in " + this.rolls + " tries" + this.saw());
        }
        if (this.villager != null && !this.villager.isAlive()) {
            return this.failed("the villager is dead");
        }
        return switch (this.stage) {
            case FIND -> this.find();
            case LECTERN -> this.lectern();
            case JOB -> this.job();
            case ASK -> this.ask();
            case BUY -> this.buy();
            case BREAK -> this.takeAway();
            case COLLECT -> this.collect();
            case FORGET -> this.forget();
        };
    }

    private Status find() {
        List<Villager> near = this.near(AROUND);
        for (Villager one : near) {
            BlockPos job = job(one);
            if (fresh(one) && (job == null || this.bot.level().getBlockState(job).is(Blocks.LECTERN))) {
                this.villager = one; // its offers may do already
                this.lectern = job;
                return this.go(Stage.ASK);
            }
        }
        for (Villager one : near) {
            if (jobless(one)) {
                this.villager = one;
                return this.go(Stage.LECTERN);
            }
        }
        return this.failed("there is no villager without a trade within " + (int) AROUND + " blocks" + (near.isEmpty() ? ""
            : "; those here have one already. Breaking the job block of one that nobody has traded with takes its trade away"));
    }

    private Status lectern() {
        if (Kit.find(this.bot, stack -> stack.is(Items.LECTERN)) < 0) {
            if (this.part == null) {
                this.part = new CraftTask(this.bot, new ItemFilter("lectern"), 1);
            }
            return this.part.tick() == Status.FAILED
                ? this.failed("it takes a lectern, and it has none: " + this.part.result()) : Status.RUNNING;
        }
        if (this.part != null) {
            this.part.stop();
            this.part = null;
        }
        if (this.visit == null) {
            this.visit = new Visit(this.bot, this.villager);
        }
        switch (this.visit.tick()) {
            case GOING -> {
            }
            case FAILED -> {
                return this.failed("it can't get to the villager: " + this.visit.problem());
            }
            case THERE -> {
                BlockPos spot = Station.spot(this.bot);
                if (spot != null) {
                    Kit.hold(this.bot, Kit.find(this.bot, stack -> stack.is(Items.LECTERN)));
                    if (this.bot.actions.placeAgainst(spot.below(), Direction.UP)
                        && this.bot.level().getBlockState(spot).is(Blocks.LECTERN)) {
                        this.lectern = spot;
                        return this.go(Stage.JOB);
                    }
                }
                if (++this.waited > 100) {
                    return this.failed("there is nowhere to put the lectern beside the villager");
                }
            }
        }
        return Status.RUNNING;
    }

    /** Until somebody takes up reading. */
    private Status job() {
        this.bot.actions.stopAll();
        for (Villager one : this.near(AROUND)) {
            if (fresh(one) && this.lectern != null && this.lectern.equals(job(one))) {
                this.villager = one; // whoever it is
                return this.go(Stage.ASK);
            }
        }
        if (++this.waited > TAKES) {
            return this.failed("nobody took up the lectern at " + this.lectern.toShortString() + " in " + TAKES / 20
                + " s: they do so by day, awake, when they can walk to it" + this.saw());
        }
        return Status.RUNNING;
    }

    private Status ask() {
        if (!(this.bot.containerMenu instanceof MerchantMenu menu)) {
            if (this.visit == null) {
                this.visit = new Visit(this.bot, this.villager);
            }
            Visit.Status status = this.visit.tick();
            if (status == Visit.Status.FAILED || ++this.waited > TAKES) {
                return this.failed("it can't get to talk to the librarian" + (this.villager.isSleeping() ? ", who is asleep"
                    : ": " + this.visit.problem()) + this.saw());
            }
            if (status == Visit.Status.THERE && this.waited % 10 == 0) {
                this.bot.actions.clickEntity(this.villager);
            }
            return Status.RUNNING;
        }
        if (++this.open < LOOK) {
            return Status.RUNNING;
        }
        this.rolls++;
        for (MerchantOffer offer : menu.getOffers()) {
            if (offer.getResult().is(Items.ENCHANTED_BOOK)) {
                int price = offer.getCostA().getCount();
                this.seen.add(ItemFilter.describe(offer.getResult()).replaceAll("enchanted_book |[()]", "") + " for " + price);
                if (this.books.stream().anyMatch(book -> book.test(offer.getResult())) && price <= this.dearest) {
                    this.bot.closeContainer();
                    this.found = new ItemFilter(ItemFilter.describe(offer.getResult()));
                    return this.found(offer, price);
                }
            }
        }
        this.bot.closeContainer();
        if (this.rolls >= TRIES) {
            return this.failed("no luck in " + this.rolls + " tries" + this.saw());
        }
        if (this.lectern == null) {
            this.lectern = job(this.villager);
        }
        return this.go(Stage.BREAK);
    }

    private Status found(MerchantOffer offer, int price) {
        int has = Kit.count(this.bot, stack -> stack.is(Items.EMERALD));
        if (has >= price && Kit.find(this.bot, stack -> stack.is(Items.BOOK)) >= 0) {
            return this.go(Stage.BUY);
        }
        return this.done("after " + this.rolls + " tries the librarian #" + this.villager.getId() + " sells "
            + TradeTask.describe(offer) + ". You have " + has + " emerald, and a book is part of the price. Leave the lectern "
            + (this.lectern == null ? "" : "at " + this.lectern.toShortString() + " ") + "alone, or it forgets that offer; come "
            + "back and buy one with trade, and it is there for good. Save a note of where");
    }

    private Status buy() {
        if (this.part == null) {
            this.part = new TradeTask(this.bot, "#" + this.villager.getId(), this.found, null, 1, this.dearest);
        }
        return switch (this.part.tick()) {
            case RUNNING -> Status.RUNNING;
            case DONE -> this.done("after " + this.rolls + " tries: " + this.part.result() + ". This librarian sells it for good "
                + "now; save a note of where it is, at " + this.villager.blockPosition().toShortString());
            case FAILED -> this.failed(this.part.result());
        };
    }

    private Status takeAway() {
        if (this.lectern == null || !this.bot.level().getBlockState(this.lectern).is(Blocks.LECTERN)) {
            this.bot.actions.stopAll();
            return this.go(Stage.COLLECT);
        }
        if (++this.waited > TAKES) {
            return this.failed("it could not take the lectern away at " + this.lectern.toShortString() + this.saw());
        }
        if (this.bot.inReach(this.lectern) && this.bot.dig(this.lectern)) {
            return Status.RUNNING;
        }
        if (this.part == null) {
            this.part = new GotoTask(this.bot, Goal.hits(this.bot.level(), this.lectern, 3.5), PathOptions.WALK_ONLY,
                "the lectern");
        }
        if (this.part.tick() == Status.FAILED) {
            return this.failed("it can't get at the lectern: " + this.part.result() + this.saw());
        }
        return Status.RUNNING;
    }

    private Status collect() {
        if (this.part == null) {
            this.part = new CollectTask(this.bot, 5.0, PathOptions.WALK_ONLY);
        }
        if (this.part.tick() != Status.RUNNING) {
            this.lectern = null;
            return this.go(Stage.FORGET);
        }
        return Status.RUNNING;
    }

    private Status forget() {
        if (jobless(this.villager)) {
            return this.go(Stage.LECTERN);
        }
        if (++this.waited > TAKES) {
            return this.failed("the librarian keeps its trade: it has another lectern to go to, or has been traded with"
                + this.saw());
        }
        return Status.RUNNING;
    }

    private String saw() {
        return this.seen.isEmpty() ? "" : ". Books it offered, with the price in emerald: " + this.seen.stream().limit(TOLD)
            .collect(Collectors.joining(", ")) + (this.seen.size() > TOLD ? " and more" : "");
    }

    @Override
    public void stop() {
        if (this.part != null) {
            this.part.stop();
        }
        if (this.bot.containerMenu instanceof MerchantMenu) {
            this.bot.closeContainer();
        }
        super.stop();
    }

    @Override
    public void resume() {
        this.open = 0;
        if (this.part != null) {
            this.part.resume();
        }
        if (this.visit != null) {
            this.visit.resume();
        }
    }

    @Override
    public String describe() {
        return "getting a librarian to sell " + this.books.stream().map(ItemFilter::toString).collect(Collectors.joining(" or ")) + ", " + this.rolls + " tries so far";
    }
}
