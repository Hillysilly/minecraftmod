package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Trades gold ingots with the piglins about. Each looks at its ingot for six seconds before it throws something back, and takes no
 * other meanwhile, so this goes round all of them, and picks up what they threw in between. Where the ground allows it puts them in
 * a {@link PiglinPit} first.
 */
public final class BarterTask extends Task {
    private static final double AROUND = 24.0;
    /** Ticks without a piglin to trade with before it gives up, and for one that won't take any. */
    private static final int PATIENCE = 200;
    private static final int CLICKS = 5;
    /** Ticks it takes at most to pick up what lies about. */
    private static final int GATHERING = 160;

    private int count;
    private final @Nullable ItemFilter until;
    private final int wanted;
    private final PiglinPit pit;
    private final boolean digs;
    private @Nullable PathFollower edge;
    private int edgeFor;
    /** Making ingots of nuggets, or climbing out of the hole. */
    private @Nullable Task aside;
    /** Ticks it waits for the next one to go into the hole. */
    private static final int BAITING = 500;
    private static final int AIMING = 8;
    /** This near to one it starts looking for ground to dig in. */
    private static final double CLOSE = 8.0;
    /** Ticks of the 119 that a piglin stands still. */
    private static final int STEPPING_BACK = 40;
    private boolean fetched;
    private boolean crafted;
    /** Those that have been in the hole. */
    private final Set<Integer> caught = new HashSet<>();
    /** Ticks it still waits for them to come for the gold in there. */
    private int baiting;
    private boolean sited;
    private int aiming;
    private int had;
    /** The one just given gold, to dig the ground out from under while it looks at that. */
    private @Nullable Piglin busy;
    private int busyFor;
    private @Nullable PathFollower back;
    private String noPit = "";
    private final Set<Integer> given = new HashSet<>();
    private @Nullable Map<String, Integer> before;
    private @Nullable Visit visit;
    private @Nullable CollectTask collecting;
    private int traded;
    private int clicks;
    private int idle;
    private int sinceClick;
    private String trouble = "";

    /**
     * @param until  what it stops at once it carries {@code wanted} of them; null for nothing
     * @param digs   whether it puts them in a hole
     */
    public BarterTask(AiPlayer bot, int count, @Nullable ItemFilter until, int wanted, boolean digs) {
        super(bot);
        this.count = count;
        this.until = until;
        this.wanted = wanted;
        this.digs = digs;
        this.pit = new PiglinPit(bot);
    }

    private int gold() {
        return Kit.count(this.bot, stack -> stack.is(Items.GOLD_INGOT));
    }

    private List<Piglin> piglins() {
        return this.bot.level().getEntitiesOfClass(Piglin.class, this.bot.getBoundingBox().inflate(AROUND, 10.0, AROUND),
            piglin -> piglin.isAlive() && piglin.isAdult());
    }

    private static boolean holds(Piglin piglin) {
        return !piglin.getOffhandItem().isEmpty();
    }

    private boolean takes(Piglin piglin) {
        return !holds(piglin) && piglin.getTarget() == null && !this.given.contains(piglin.getId())
            && !piglin.getBrain().hasMemoryValue(MemoryModuleType.ADMIRING_DISABLED);
    }

    private Map<String, Integer> carried() {
        Map<String, Integer> carried = new HashMap<>();
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = this.bot.getInventory().getItem(slot);
            if (!stack.isEmpty() && !stack.is(Items.GOLD_INGOT)) {
                carried.merge(ItemFilter.describe(stack), stack.getCount(), Integer::sum);
            }
        }
        return carried;
    }

    @Override
    public Status tick() {
        if (this.aside != null) {
            if (this.aside.tick() == Status.RUNNING) {
                return Status.RUNNING;
            }
            this.aside.stop();
            this.aside = null;
        }
        if (this.before == null) {
            int nuggets = Kit.count(this.bot, stack -> stack.is(Items.GOLD_NUGGET)) / 9;
            if (nuggets > 0 && !this.crafted) {
                this.crafted = true;
                this.aside = new CraftTask(this.bot, new ItemFilter("gold_ingot"), nuggets);
                return Status.RUNNING;
            }
            this.before = this.carried();
            this.had = this.gold();
            this.count = Math.min(this.count, this.had);
            if (this.gold() == 0) {
                return this.failed("it has no gold_ingot (9 nuggets make one, and nether_gold_ore gives 2 to 6 nuggets)");
            }
        }
        if (this.pit.isDigging()) {
            this.pit.dig();
            return Status.RUNNING;
        }
        if (this.busy != null && this.digUnder(this.busy)) {
            return Status.RUNNING;
        }
        if (this.collecting != null) {
            if (this.collecting.tick() == Status.RUNNING) {
                return Status.RUNNING;
            }
            this.collecting.stop();
            this.collecting = null;
        }
        if (this.pit.traps()) {
            this.aside = new GotoTask(this.bot, this.pit.edge(this.bot.blockPosition()), PathOptions.ANYTHING, "the edge of the hole");
            return Status.RUNNING;
        }
        boolean enough = this.traded >= this.count || this.gold() == 0 || this.until != null
            && Kit.count(this.bot, this.until) + this.inPit(item -> this.until.test(item.getItem())).size() >= this.wanted;
        List<Piglin> all = this.piglins();
        if (this.pit.isDug() && all.stream().filter(this.pit::holds).anyMatch(piglin -> this.caught.add(piglin.getId()))) {
            this.baiting = BAITING;
        }
        if (!enough && this.baiting > 0) {
            this.baiting--;
            Piglin inside = all.stream().filter(piglin -> this.pit.holds(piglin) && this.takes(piglin)).findFirst().orElse(null);
            if (inside != null) {
                this.sinceClick++;
                this.idle = 0;
                return this.feed(inside);
            }
            if (all.stream().anyMatch(piglin -> !this.pit.holds(piglin) && this.takes(piglin))) {
                return this.bait();
            }
            return this.wait(false, all);
        }
        Piglin next = enough ? null : this.visit != null && this.visit.whom() instanceof Piglin going && going.isAlive() && this.takes(going)
            ? going : all.stream().filter(this::takes).min(Comparator.comparingDouble(this.bot::distanceToSqr)).orElse(null);
        if (next == null) {
            return this.wait(enough, all);
        }
        this.idle = 0;
        this.sinceClick++;
        if (this.pit.holds(next)) {
            this.visit = null;
            return this.feed(next);
        }
        this.edge = null;
        if (this.visit == null || this.visit.whom() != next) {
            this.visit = new Visit(this.bot, next);
            this.clicks = 0;
        }
        Visit.Status status = this.visit.tick();
        if (this.digs && !this.sited && status != Visit.Status.FAILED && this.bot.onGround()
            && (status == Visit.Status.THERE || this.bot.distanceTo(next) < CLOSE && this.bot.tickCount % 10 == 0)) {
            this.sited = this.pit.beside();
            if (this.sited) {
                this.visit = null;
                this.bot.actions.stopAll();
                this.baiting = BAITING;
                return Status.RUNNING;
            }
            this.sited = status == Visit.Status.THERE; // no ground for it here either
        }
        switch (status) {
            case GOING -> {
            }
            case FAILED -> {
                this.trouble = this.visit.problem();
                this.given.add(next.getId());
                this.visit = null;
            }
            case THERE -> {
                if (this.give(next)) {
                    this.visit = null;
                    this.busy = this.digs ? next : null;
                    this.busyFor = 0;
                }
            }
        }
        return Status.RUNNING;
    }

    /** Digs a hole under it, stepping back first if need be. False once that is under way, or won't work. */
    private boolean digUnder(Piglin piglin) {
        boolean dug = piglin.isAlive() && this.pit.under(piglin);
        if (!dug && piglin.isAlive() && this.pit.crowded() && ++this.busyFor <= STEPPING_BACK) {
            if (this.back == null) {
                this.back = new PathFollower(this.bot, Goal.away(List.of(piglin.position()), 2.6), PathOptions.WALK_ONLY);
            }
            if (this.back.tick() == PathFollower.Status.MOVING) {
                return true;
            }
        }
        if (!dug) {
            this.noPit = this.pit.problem();
        }
        if (this.back != null) {
            this.back.halt();
            this.back = null;
        }
        this.busy = null;
        return false;
    }

    /** True once it has taken one. */
    private boolean give(Piglin piglin) {
        if (this.sinceClick <= 4 || !Kit.hold(this.bot, Kit.find(this.bot, stack -> stack.is(Items.GOLD_INGOT)))) {
            return false;
        }
        this.sinceClick = 0;
        int had = this.gold();
        this.bot.actions.clickEntity(piglin);
        if (this.gold() < had) {
            this.traded++;
            this.clicks = 0;
            return true;
        }
        if (++this.clicks >= CLICKS) {
            this.trouble = "one would not take any";
            this.given.add(piglin.getId());
            this.clicks = 0;
        }
        return false;
    }

    /** Keeps an ingot lying in the hole for those outside it. */
    private Status bait() {
        this.visit = null;
        if (this.gold() == 0 || !this.inPit(item -> item.getItem().is(Items.GOLD_INGOT)).isEmpty()) {
            this.bot.actions.stopAll();
            this.aiming = 0;
            return Status.RUNNING;
        }
        Vec3 middle = this.pit.middle();
        if (this.bot.position().distanceTo(middle) > 2.0) {
            if (this.edge == null || this.edgeFor != -1) {
                this.edgeFor = -1;
                this.edge = new PathFollower(this.bot, this.pit.edge(BlockPos.containing(middle)), PathOptions.WALK_ONLY);
            }
            if (this.edge.tick() == PathFollower.Status.MOVING) {
                return Status.RUNNING;
            }
        }
        if (this.edge != null) {
            this.edge.halt();
            this.edge = null;
        }
        this.bot.actions.stopAll();
        this.bot.actions.lookAt(middle);
        if (++this.aiming < AIMING || !Kit.hold(this.bot, Kit.find(this.bot, stack -> stack.is(Items.GOLD_INGOT)))) {
            return Status.RUNNING;
        }
        this.aiming = -AIMING; // it has to come down first
        this.bot.drop(this.bot.getMainHandItem().split(1), false, true);
        this.traded++;
        return Status.RUNNING;
    }

    /** From the edge, down to one in the hole. */
    private Status feed(Piglin piglin) {
        if (this.bot.onGround() && this.bot.isWithinEntityInteractionRange(piglin, 0.0) && this.bot.hasLineOfSight(piglin)) {
            if (this.edge != null) {
                this.edge.halt();
                this.edge = null;
            }
            this.bot.actions.stopAll();
            this.give(piglin);
            return Status.RUNNING;
        }
        if (this.edge == null || this.edgeFor != piglin.getId()) {
            this.edgeFor = piglin.getId();
            this.edge = new PathFollower(this.bot, this.pit.edge(piglin.blockPosition()), PathOptions.WALK_ONLY);
        }
        PathFollower.Status status = this.edge.tick();
        if (status == PathFollower.Status.FAILED || status == PathFollower.Status.ARRIVED && ++this.clicks > 40) {
            this.trouble = "it can't reach one in the hole";
            this.given.add(piglin.getId());
            this.clicks = 0;
            this.edge = null;
        }
        return Status.RUNNING;
    }

    /** What lies at the bottom of the hole. */
    private List<ItemEntity> inPit(Predicate<ItemEntity> which) {
        return !this.pit.isDug() ? List.of() : this.bot.level().getEntitiesOfClass(ItemEntity.class, this.bot.getBoundingBox().inflate(10.0),
            item -> item.isAlive() && this.pit.holds(item) && which.test(item));
    }

    /** All of them are looking at their gold, or there are none left. */
    private Status wait(boolean enough, List<Piglin> all) {
        this.visit = null;
        boolean lies = !this.bot.level().getEntitiesOfClass(ItemEntity.class, this.bot.getBoundingBox().inflate(10.0),
            item -> item.isAlive() && item.tickCount > 10 && item.tickCount < 1200 && !this.bot.threwOut(item)
                && !Kit.isSurplus(this.bot, item.getItem()) && !this.pit.holds(item) && !this.given.contains(item.getId())).isEmpty();
        if (lies) {
            // Not what lies in the hole: that waits till the end.
            this.collecting = new CollectTask(this.bot, 10.0, PathOptions.WALK_ONLY).atMost(GATHERING);
            if (this.pit.isDug()) {
                this.collecting.atHand(this.inPit(item -> true).stream().map(Entity::getId).collect(Collectors.toCollection(HashSet::new)));
            }
            // What it can't get at now is no reason to try over and over.
            this.bot.level().getEntitiesOfClass(ItemEntity.class, this.bot.getBoundingBox().inflate(10.0)).stream()
                .map(Entity::getId).forEach(this.given::add);
            return Status.RUNNING;
        }
        this.bot.actions.stopAll();
        if (all.stream().anyMatch(BarterTask::holds)) {
            this.idle = 0;
            return Status.RUNNING;
        }
        // What the last one threw is still on its way.
        if (++this.idle < (enough ? 20 : PATIENCE)) {
            return Status.RUNNING;
        }
        if (!this.fetched && !this.inPit(item -> !Kit.isJunk(item.getItem()) && !Kit.isLoose(item.getItem())
            && !Kit.isFiller(ItemFilter.id(item.getItem().getItem())) && !item.getItem().is(Items.SOUL_SAND)).isEmpty()) {
            this.fetched = true; // down there itself, and out again
            this.idle = 0;
            this.collecting = new CollectTask(this.bot, 8.0, PathOptions.ANYTHING).atMost(2 * GATHERING);
            return Status.RUNNING;
        }
        String report = this.report();
        if (enough) {
            return this.done(report);
        }
        boolean young = all.isEmpty() && !this.bot.level().getEntitiesOfClass(Piglin.class, this.bot.getBoundingBox().inflate(AROUND, 10.0, AROUND),
            piglin -> piglin.isAlive() && piglin.isBaby()).isEmpty();
        String why = young ? "there are only young piglins within " + (int) AROUND + " blocks, and those never trade: find a grown one"
            : "no piglin within " + (int) AROUND + " blocks takes any" + (this.trouble.isEmpty() ? "" : " (" + this.trouble + ")");
        return this.traded > 0 ? this.done(report + "; " + why) : this.failed(why);
    }

    private String report() {
        Map<String, Integer> got = new TreeMap<>(this.carried());
        this.before.forEach((what, had) -> got.merge(what, -had, Integer::sum));
        String list = got.entrySet().stream().filter(entry -> entry.getValue() > 0)
            .map(entry -> entry.getValue() + " " + entry.getKey()).collect(Collectors.joining(", "));
        return "gave " + (this.had - this.gold()) + " gold_ingot, " + this.gold() + " left; got " + (list.isEmpty() ? "nothing it kept" : list)
            + (this.caught.isEmpty() ? "" : "; " + this.caught.size() + " piglin(s) went into the hole it dug")
            + (!this.pit.isDug() && !this.noPit.isEmpty() ? "; it could dig no hole for them: " + this.noPit : "");
    }

    @Override
    public void stop() {
        if (this.aside != null) {
            this.aside.stop();
        }
        if (this.collecting != null) {
            this.collecting.stop();
        }
        super.stop();
    }

    @Override
    public void resume() {
        this.visit = null;
        this.edge = null;
        if (this.aside != null) {
            this.aside.resume();
        }
        if (this.collecting != null) {
            this.collecting.resume();
        }
    }

    @Override
    public String describe() {
        return "bartering with piglins, " + this.traded + " of " + this.count + " gold_ingot given (each takes 6 seconds to answer)"
            + (this.pit.isDigging() ? ", digging a hole for them now" : this.baiting > 0 && this.pit.isDug()
                ? ", waiting up to " + this.baiting / 20 + " s for one to go into the hole after the gold in there; that is normal" : "");
    }
}
