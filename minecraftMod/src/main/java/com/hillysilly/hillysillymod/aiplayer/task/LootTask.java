package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.Loot;
import com.hillysilly.hillysillymod.aiplayer.Risk;
import com.hillysilly.hillysillymod.aiplayer.Sight;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.aiplayer.path.Pathfinder;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.minecart.MinecartChest;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Goes through a structure for what is worth having: walks its rooms, opens
 * each chest it comes to see, chests on wheels included, and takes hay and
 * gold blocks along. Only inside a structure, never from a chest that somebody
 * may have put down for themselves.
 */
public final class LootTask extends Task {
    private static final double NEAR = 64.0;
    /** One look round for every so many blocks: under a roof there are walls between, in the open it sees far. */
    private static final double APART = 6.0;
    private static final double APART_OUTSIDE = 14.0;
    private static final int LOOKS = 40;
    private static final int SEARCH = 24_000;
    private static final int SEARCH_A_TICK = 600;
    private static final int MAX_MISSES = 6;
    private static final int LIMIT = 20 * 60 * 8;
    private static final int WHEAT_ENOUGH = 8;
    private static final BlockFilter HAY = new BlockFilter(List.of("hay_block"));
    private static final BlockFilter GOLD = new BlockFilter(List.of("gold_block"));

    private final Sight.@Nullable Place place;
    private final boolean anyway;
    private final Set<BlockPos> done = new HashSet<>();
    private final Set<Integer> cartsDone = new HashSet<>();
    private final List<BlockPos> looked = new ArrayList<>();
    private final List<String> got = new ArrayList<>();
    private @Nullable Task now;
    private @Nullable BlockPos chest;
    private @Nullable MinecartChest cart;
    private @Nullable PathFollower path;
    private @Nullable Pathfinder search;
    private boolean extras;
    private boolean noMoreRooms;
    private int looks;
    private int misses;
    private int opened;
    private int ticks;
    private String trouble = "";

    /** @param name which kind of structure, or empty for the nearest */
    public LootTask(AiPlayer bot, String name, boolean anyway) {
        super(bot);
        this.anyway = anyway;
        this.place = bot.agent().sight().places(bot).stream()
            .filter(place -> name.isBlank() || place.name().contains(name) || name.contains(place.name()))
            .filter(place -> away(bot, place) < NEAR)
            .min(Comparator.comparingDouble(place -> away(bot, place))).orElse(null);
    }

    private static double away(AiPlayer bot, Sight.Place place) {
        BoundingBox box = place.box();
        double dx = Math.max(0.0, Math.max(box.minX() - bot.getX(), bot.getX() - box.maxX()));
        double dz = Math.max(0.0, Math.max(box.minZ() - bot.getZ(), bot.getZ() - box.maxZ()));
        return Math.hypot(dx, dz);
    }

    @Override
    public Status tick() {
        if (this.place == null) {
            return this.failed("it has seen no structure within " + (int) NEAR + " blocks; go up to one first. A chest of your own "
                + "you open with open_container");
        }
        if (this.ticks == 0 && !this.anyway && this.place.name().startsWith("bastion")) {
            String unfit = Risk.against(this.bot, Risk.Place.END); // brutes hit as hard as anything there
            if (unfit != null) {
                return this.failed("a bastion takes as much as the End does, and it is " + unfit + ". About bastions: "
                    + Loot.about(this.place.name()) + ". anyway true goes in all the same");
            }
        }
        if (++this.ticks > LIMIT) {
            return this.finish("it has taken long enough");
        }
        if (this.bot.getInventory().getFreeSlot() < 0 && !Kit.tidy(this.bot, stack -> false)) {
            return this.finish(Kit.full(this.bot));
        }
        if (this.now != null) {
            Status status = this.now.tick();
            if (status == Status.RUNNING) {
                return status;
            }
            this.over(status);
            return Status.RUNNING;
        }
        if (this.cart != null) {
            return this.breakCart();
        }
        if (this.nextThing()) {
            return Status.RUNNING;
        }
        return this.lookOn();
    }

    private void over(Status status) {
        Task over = this.now;
        this.now = null;
        over.stop();
        if (this.chest != null) {
            if (status == Status.DONE) {
                this.opened++;
                this.got.add("chest at " + this.chest.toShortString() + ": " + over.result());
                this.misses = 0;
            } else {
                this.miss("the chest at " + this.chest.toShortString() + ": " + over.result());
            }
            this.chest = null;
        } else if (status == Status.DONE) {
            this.got.add(over.result());
        } else {
            this.extras = true; // it is not getting any more of that
        }
    }

    private void miss(String what) {
        this.misses++;
        this.trouble = what;
    }

    /** The nearest thing worth having that it has seen in there; false if there is none left. */
    private boolean nextThing() {
        if (this.misses >= MAX_MISSES) {
            return false;
        }
        BlockPos next = this.bot.agent().sight().containers(this.bot, this.inside()).stream()
            .filter(pos -> !this.done.contains(pos) && !this.bot.agent().places().knows(this.bot, pos)).findFirst().orElse(null);
        MinecartChest wheels = this.bot.level().getEntitiesOfClass(MinecartChest.class, this.bot.getBoundingBox().inflate(24.0),
                cart -> cart.isAlive() && !this.cartsDone.contains(cart.getId()) && this.bot.hasLineOfSight(cart))
            .stream().min(Comparator.comparingDouble(this.bot::distanceToSqr)).orElse(null);
        if (wheels != null && (next == null || wheels.distanceToSqr(this.bot) < next.distToCenterSqr(this.bot.position()))) {
            this.dropSearch();
            this.cartsDone.add(wheels.getId());
            this.cart = wheels;
            this.path = new PathFollower(this.bot, Goal.near(wheels.blockPosition(), 2.0), PathOptions.WALK_ONLY);
            return true;
        }
        if (next != null) {
            this.dropSearch();
            this.done.add(next);
            this.chest = next;
            this.now = new ContainerTask(this.bot, next);
            return true;
        }
        if (!this.extras) {
            BlockFilter what = Risk.meals(this.bot) < WHEAT_ENOUGH && this.knows(HAY) ? HAY : this.knows(GOLD) ? GOLD : null;
            if (what != null) {
                this.dropSearch();
                this.now = MineTask.kind(this.bot, false, what, what == HAY ? 4 : 9, 24);
                return true;
            }
        }
        return false;
    }

    private boolean knows(BlockFilter what) {
        return this.bot.agent().sight().find(this.bot, what, 24, 12, 1).stream().anyMatch(this.inside()::isInside);
    }

    private BoundingBox inside() {
        return this.place.around(this.bot.level());
    }

    /** What is in it falls out, and lies there to be picked up. */
    private Status breakCart() {
        if (!this.cart.isAlive()) {
            this.opened++;
            this.cart = null;
            this.path = null;
            this.now = new CollectTask(this.bot, 6.0, PathOptions.WALK_ONLY).atMost(200);
            return Status.RUNNING;
        }
        if (this.bot.distanceTo(this.cart) < this.bot.entityInteractionRange() - 0.3 && this.bot.hasLineOfSight(this.cart)) {
            this.path.halt();
            this.bot.actions.lookAt(this.cart.getBoundingBox().getCenter());
            if (this.bot.getAttackStrengthScale(0.5F) >= 1.0F) {
                this.bot.actions.hit(this.cart);
            }
            return Status.RUNNING;
        }
        if (this.path.tick() != PathFollower.Status.MOVING) {
            this.miss("the chest on wheels at " + this.cart.blockPosition().toShortString() + ": "
                + (this.path.problem().isEmpty() ? "out of reach" : this.path.problem()));
            this.path.halt();
            this.path = null;
            this.cart = null;
        }
        return Status.RUNNING;
    }

    /** On to a part of it where it hasn't been. */
    private Status lookOn() {
        if (this.path != null) {
            if (this.path.tick() == PathFollower.Status.MOVING) {
                return Status.RUNNING;
            }
            this.path.halt();
            this.path = null;
            this.looked.add(this.bot.blockPosition());
            return Status.RUNNING;
        }
        if (this.looked.isEmpty() && this.inside().isInside(this.bot.blockPosition())) {
            this.looked.add(this.bot.blockPosition());
        }
        if (this.looks >= LOOKS) {
            return this.finish("it has looked round in " + LOOKS + " places");
        }
        if (this.search == null) {
            if (!this.bot.onGround() && !this.bot.isInWater()) {
                return Status.RUNNING;
            }
            List<BlockPos> been = List.copyOf(this.looked);
            BoundingBox box = this.place.box();
            Goal near = Goal.near(box.getCenter(), 1.0);
            boolean in = this.inside().isInside(this.bot.blockPosition());
            boolean rooms = !this.noMoreRooms;
            double apart = rooms ? APART * APART : APART_OUTSIDE * APART_OUTSIDE;
            ServerLevel level = this.bot.level();
            this.search = new Pathfinder(new Terrain(this.bot), PathFollower.feet(this.bot), Goal.dry(this.bot.level(), new Goal() {
                @Override
                public boolean reached(int x, int y, int z) {
                    return LootTask.this.inside().isInside(new BlockPos(x, y, z))
                        && (!rooms || level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) > y + 2)
                        && been.stream().allMatch(place -> place.distToCenterSqr(x + 0.5, y + 0.5, z + 0.5) > apart);
                }

                @Override
                public double heuristic(int x, int y, int z) {
                    return in ? 0.0 : near.heuristic(x, y, z); // in there, whichever is nearest
                }
            }), PathOptions.WALK_ONLY, 0).atMost(SEARCH);
        }
        if (!this.search.run(SEARCH_A_TICK)) {
            return Status.RUNNING;
        }
        Pathfinder.Path way = this.search.path();
        this.search = null;
        if (way == null || !way.complete() || way.steps().isEmpty()) {
            if (!this.noMoreRooms) {
                this.noMoreRooms = true; // then what lies about in the open
                return Status.RUNNING;
            }
            return this.finish("there is nowhere else in it to walk to");
        }
        BlockPos to = way.steps().getLast().to();
        this.looked.add(to);
        this.looks++;
        this.path = new PathFollower(this.bot, Goal.near(to, 1.0), PathOptions.WALK_ONLY);
        return Status.RUNNING;
    }

    private void dropSearch() {
        this.search = null;
        if (this.path != null) {
            this.path.halt();
            this.path = null;
        }
    }

    private Status finish(String why) {
        String about = Loot.about(this.place.name());
        String report = (this.got.isEmpty() ? "found nothing to take" : String.join("; ", this.got)) + ". Stopped, since " + why
            + (this.trouble.isEmpty() ? "" : "; not got: " + this.trouble)
            + (this.opened > 0 || about.isEmpty() ? "" : ". What it may have missed: " + about);
        return this.got.isEmpty() ? this.failed(report) : this.done(report);
    }

    @Override
    public void resume() {
        this.dropSearch();
        if (this.now != null) {
            this.now.resume();
        } else if (this.cart != null) {
            this.path = new PathFollower(this.bot, Goal.near(this.cart.blockPosition(), 2.0), PathOptions.WALK_ONLY);
        }
    }

    @Override
    public void pause() {
        if (this.now != null) {
            this.now.pause();
        }
        if (this.path != null) {
            this.path.halt();
        }
    }

    @Override
    public void stop() {
        if (this.now != null) {
            this.now.stop();
        }
        this.dropSearch();
        super.stop();
    }

    @Override
    public String describe() {
        return "looting " + (this.place == null ? "a structure" : "the " + this.place.name()) + ", " + this.opened + " chests opened"
            + (this.now != null ? ", " + this.now.describe() : this.cart != null ? ", at a chest on wheels" : ", looking for more");
    }
}
