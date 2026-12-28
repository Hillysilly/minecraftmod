package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.MerchantOffer;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Trades with villagers and wandering traders: asks round until one of them
 * has what it is after, then buys or sells as much as it can or was told.
 * With nothing to buy or sell it only brings home what the nearest one offers.
 */
public final class TradeTask extends Task {
    static final double AROUND = 48.0;
    private static final int TRIES = 20;
    /** Ticks it looks at the offers, and between two trades. */
    private static final int LOOK = 10;
    private static final int EACH = 4;
    /** How many of them it asks when nobody has it. */
    private static final int ASKED = 8;

    private final String who;
    private final @Nullable ItemFilter buy;
    private final @Nullable ItemFilter sell;
    private final int count;
    private final int dearest;
    private final List<String> heard = new ArrayList<>();
    private @Nullable Deque<AbstractVillager> toAsk;
    private @Nullable Visit visit;
    private int tries;
    private int open;
    private int got;
    private int paid;

    /**
     * @param who     #id, a profession, wandering_trader, or empty for anybody
     * @param count   how many to buy or sell; 0 for as many as it can
     * @param dearest most emeralds for one trade
     */
    public TradeTask(AiPlayer bot, String who, @Nullable ItemFilter buy, @Nullable ItemFilter sell, int count, int dearest) {
        super(bot);
        this.who = who.strip().toLowerCase(Locale.ROOT).replace(' ', '_');
        this.buy = buy;
        this.sell = sell;
        this.count = count;
        this.dearest = dearest;
    }

    /** What a villager does for a living; for a wandering trader, that. */
    public static String profession(AbstractVillager villager) {
        return villager instanceof Villager worker ? worker.getVillagerData().profession().unwrapKey()
            .map(key -> key.identifier().getPath()).orElse("none")
            : BuiltInRegistries.ENTITY_TYPE.getKey(villager.getType()).getPath();
    }

    /** Whether this one would trade at all. */
    private static boolean trades(AbstractVillager villager) {
        return !villager.isBaby() && !(villager instanceof Villager worker
            && (worker.getVillagerData().profession().is(VillagerProfession.NONE)
                || worker.getVillagerData().profession().is(VillagerProfession.NITWIT)));
    }

    private Deque<AbstractVillager> find() {
        List<AbstractVillager> near = this.bot.level().getEntitiesOfClass(AbstractVillager.class,
            this.bot.getBoundingBox().inflate(AROUND, 16.0, AROUND), villager -> villager.isAlive()
                && (this.who.isEmpty() || this.who.equals("villager") || this.who.equals("#" + villager.getId())
                    || this.who.equals(profession(villager)))
                && (this.who.startsWith("#") || trades(villager)));
        near.sort(Comparator.comparingDouble(this.bot::distanceToSqr));
        return new ArrayDeque<>(near.subList(0, Math.min(ASKED, near.size())));
    }

    @Override
    public Status tick() {
        if (this.toAsk == null) {
            this.toAsk = this.find();
            if (this.toAsk.isEmpty()) {
                return this.failed("there is no " + (this.who.isEmpty() ? "villager with a trade" : this.who) + " within "
                    + (int) AROUND + " blocks. Villages have them; one without a trade takes one up when a job block is put "
                    + "down by it (lectern: librarian, fletching_table: fletcher, blast_furnace: armorer, smithing_table: "
                    + "toolsmith, composter: farmer, brewing_stand: cleric, grindstone: weaponsmith)");
            }
        }
        if (this.bot.containerMenu instanceof MerchantMenu menu) {
            return ++this.open < LOOK || this.open % EACH != 0 ? Status.RUNNING : this.deal(menu);
        }
        if (this.visit == null) {
            AbstractVillager next = this.toAsk.poll();
            if (next == null) {
                return this.over();
            }
            this.visit = new Visit(this.bot, next);
            this.tries = 0;
            this.open = 0;
        }
        AbstractVillager villager = (AbstractVillager) this.visit.whom();
        switch (this.visit.tick()) {
            case GOING -> {
            }
            case FAILED -> this.next(name(villager) + ": " + this.visit.problem());
            case THERE -> {
                if (villager.isSleeping()) {
                    this.next(name(villager) + " is asleep: come back by day");
                } else if (++this.tries > TRIES) {
                    this.next(name(villager) + " won't trade" + (trades(villager) ? "" : ": it has no trade"));
                } else if (this.tries % 4 == 1) {
                    this.bot.actions.clickEntity(villager);
                }
            }
        }
        return Status.RUNNING;
    }

    private void next(String why) {
        this.heard.add(why);
        this.visit = null;
        if (this.bot.containerMenu instanceof MerchantMenu) {
            this.bot.closeContainer();
        }
    }

    private static String name(AbstractVillager villager) {
        return "the " + profession(villager) + " #" + villager.getId() + " at " + villager.blockPosition().toShortString();
    }

    /** One trade, or what comes after the last. */
    private Status deal(MerchantMenu menu) {
        List<MerchantOffer> offers = menu.getOffers();
        String offered = name((AbstractVillager) this.visit.whom()) + " offers: "
            + offers.stream().map(TradeTask::describe).collect(Collectors.joining("; "));
        if (this.buy == null && this.sell == null) {
            return this.done(offered + ". It carries " + this.emeralds() + " emerald");
        }
        if (this.count > 0 && this.got >= this.count) {
            return this.done(this.sum() + "; " + offered);
        }
        String why = "";
        for (int i = 0; i < offers.size(); i++) {
            MerchantOffer offer = offers.get(i);
            boolean wanted = this.buy != null ? this.buy.test(offer.getResult())
                : offer.getResult().is(Items.EMERALD) && this.sell.test(offer.getCostA());
            if (!wanted) {
                continue;
            }
            why = this.unable(offer);
            if (!why.isEmpty()) {
                continue;
            }
            menu.setSelectionHint(i);
            menu.tryMoveItems(i);
            if (!menu.getSlot(2).hasItem()) {
                why = "the trade did not come about";
                continue;
            }
            int cost = offer.getCostA().getCount();
            int made = offer.getResult().getCount();
            menu.clicked(2, 0, ContainerInput.PICKUP, this.bot);
            if (!Slots.stow(this.bot, menu)) {
                Kit.tidy(this.bot, stack -> false);
                Slots.stow(this.bot, menu);
            }
            menu.clicked(0, 0, ContainerInput.QUICK_MOVE, this.bot); // the change
            menu.clicked(1, 0, ContainerInput.QUICK_MOVE, this.bot);
            this.got += this.buy != null ? made : cost;
            this.paid += this.buy != null ? offer.getCostA().is(Items.EMERALD) ? cost : 0 : made;
            return Status.RUNNING;
        }
        if (this.got > 0) {
            return this.done(this.sum() + (why.isEmpty() ? "" : "; no more: " + why) + "; " + offered);
        }
        this.next(offered + (why.isEmpty() ? "" : " (" + why + ")"));
        return Status.RUNNING;
    }

    /** Why it can't take this offer; empty if it can. */
    private String unable(MerchantOffer offer) {
        if (offer.isOutOfStock()) {
            return "it has sold out of that for now, and restocks at its job block twice a day";
        }
        ItemStack first = offer.getCostA();
        if (this.buy != null && first.is(Items.EMERALD) && first.getCount() > this.dearest) {
            return "it asks " + first.getCount() + " emerald, more than the " + this.dearest + " you would pay";
        }
        for (ItemStack cost : List.of(first, offer.getCostB())) {
            int has = Kit.count(this.bot, stack -> ItemStack.isSameItem(stack, cost));
            if (!cost.isEmpty() && has < cost.getCount()) {
                return "it takes " + cost.getCount() + " " + ItemFilter.id(cost.getItem()) + " and you have " + has;
            }
        }
        return "";
    }

    private int emeralds() {
        return Kit.count(this.bot, stack -> stack.is(Items.EMERALD));
    }

    private String sum() {
        return (this.buy != null ? "bought " + this.got + " " + this.buy + " for " + this.paid + " emerald"
            : "sold " + this.got + " " + this.sell + " for " + this.paid + " emerald") + ", " + this.emeralds() + " emerald left";
    }

    private Status over() {
        String told = String.join(" | ", this.heard);
        return this.got > 0 ? this.done(this.sum()) : this.failed((this.buy == null && this.sell == null ? "nobody would trade"
            : "nobody here " + (this.buy != null ? "sells " + this.buy : "buys " + this.sell) + " on terms you can meet")
            + ". " + told);
    }

    /** An offer in words: "24 emerald + 1 book -> enchanted_book (mending 1)". */
    static String describe(MerchantOffer offer) {
        ItemStack second = offer.getCostB();
        ItemStack result = offer.getResult();
        return offer.getCostA().getCount() + " " + ItemFilter.id(offer.getCostA().getItem())
            + (second.isEmpty() ? "" : " + " + second.getCount() + " " + ItemFilter.id(second.getItem())) + " -> "
            + result.getCount() + " " + ItemFilter.describe(result) + (offer.isOutOfStock() ? " (sold out)" : "");
    }

    @Override
    public void stop() {
        if (this.bot.containerMenu instanceof MerchantMenu) {
            this.bot.closeContainer();
        }
        super.stop();
    }

    @Override
    public void resume() {
        this.open = 0;
        if (this.visit != null) {
            this.visit.resume();
        }
    }

    @Override
    public String describe() {
        return this.buy != null ? "buying " + this.buy + (this.count > 0 ? ", " + this.got + " of " + this.count : "")
            : this.sell != null ? "selling " + this.sell : "asking what a villager offers";
    }
}
