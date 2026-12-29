package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Dives for one block under water: opens it if it holds something, mines it if
 * not, and comes up again. Swims the shortest way there is from the surface,
 * turns back while it has the air for it, and goes down again if it has to.
 */
public final class DiveTask extends Task {
    private enum Stage {
        SWIM, BREATHE, DOWN, WORK, UP, COLLECT
    }

    /** Ticks it reckons with for a block of the way; swimming flat out takes 4. */
    private static final int PACE = 6;
    private static final int SPARE = 60;
    /** The furthest it goes on one breath, in blocks, and with a potion for it. */
    private static final int FAR = 20;
    private static final int FAR_BREATHING = 64;
    private static final int DIVES = 12;
    private static final int LIMIT = 6000;

    private final BlockPos target;
    private Stage stage = Stage.SWIM;
    /** From the surface down to beside the target. */
    private List<BlockPos> way = List.of();
    private int at;
    private @Nullable Task part;
    private boolean finished;
    private boolean opened;
    private String how = "";
    private int dives;
    private int waited;
    private int ticks;

    public DiveTask(AiPlayer bot, BlockPos target) {
        super(bot);
        this.target = target;
    }

    private boolean gills() {
        return this.bot.hasEffect(MobEffects.WATER_BREATHING) || this.bot.hasEffect(MobEffects.CONDUIT_POWER);
    }

    private static boolean water(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && level.getFluidState(pos).is(FluidTags.WATER)
            && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    /** From beside the target to the nearest place with air above, turned round. Empty if there is none. */
    private List<BlockPos> dive() {
        ServerLevel level = this.bot.level();
        Map<BlockPos, BlockPos> came = new HashMap<>();
        Deque<BlockPos> next = new ArrayDeque<>();
        List<BlockPos> starts = new ArrayList<>(List.of(this.target));
        for (Direction side : Direction.values()) {
            starts.add(this.target.relative(side));
            starts.add(this.target.relative(side, 2)); // for a chest under a ledge, or an upright kelp
        }
        for (BlockPos start : starts) {
            if (water(level, start) && !came.containsKey(start) && (start.distManhattan(this.target) < 2
                || level.getBlockState(BlockPos.containing(Vec3.atCenterOf(start).add(Vec3.atCenterOf(this.target)).scale(0.5)))
                    .getCollisionShape(level, start).isEmpty())) {
                came.put(start, start);
                next.add(start);
            }
        }
        while (!next.isEmpty() && came.size() < 20000) {
            BlockPos now = next.poll();
            if (level.getBlockState(now.above()).getCollisionShape(level, now.above()).isEmpty()
                && level.getFluidState(now.above()).isEmpty()) {
                List<BlockPos> way = new ArrayList<>();
                for (BlockPos pos = now; ; pos = came.get(pos)) {
                    way.add(pos);
                    if (came.get(pos).equals(pos)) {
                        return way;
                    }
                }
            }
            for (Direction side : Direction.values()) {
                BlockPos to = now.relative(side);
                if (!came.containsKey(to) && water(level, to)) {
                    came.put(to, now);
                    next.add(to);
                }
            }
        }
        return List.of();
    }

    /** Whether it can stand where the way down ends. */
    private boolean floor() {
        BlockPos below = this.way.getLast().below();
        return !below.equals(this.target)
            && this.bot.level().getBlockState(below).isFaceSturdy(this.bot.level(), below, Direction.UP);
    }

    private Status go(Stage stage) {
        this.stage = stage;
        this.waited = 0;
        if (this.part != null) {
            this.part.stop();
            this.part = null;
        }
        return Status.RUNNING;
    }

    @Override
    public Status tick() {
        if (++this.ticks > LIMIT) {
            return this.failed("it took too long" + this.said());
        }
        return switch (this.stage) {
            case SWIM -> this.swim();
            case BREATHE -> this.breathe();
            case DOWN -> this.follow(1);
            case WORK -> this.work();
            case UP -> this.follow(-1);
            case COLLECT -> this.collect();
        };
    }

    private String said() {
        return this.how.isEmpty() ? "" : ": " + this.how;
    }

    private Status swim() {
        if (this.part == null) {
            if (!this.bot.level().isLoaded(this.target)) {
                return this.failed(this.target.toShortString() + " is too far off to see; get nearer first");
            }
            this.way = this.dive();
            if (this.way.isEmpty()) {
                return this.failed("there is no water beside " + this.target.toShortString() + " with a way up to the air");
            }
            int most = this.gills() ? FAR_BREATHING : FAR;
            if (this.way.size() > most) {
                return this.failed("that is a dive of " + this.way.size() + " blocks, and one breath is good for " + most
                    + (most == FAR ? "; a potion of water_breathing makes it " + FAR_BREATHING : ""));
            }
            BlockState state = this.bot.level().getBlockState(this.target);
            if (!(this.bot.level().getBlockEntity(this.target) instanceof Container) && !this.gills()) {
                // Five times as slow with its head under water, and five times that again with nothing under its feet.
                double needs = Kit.breakTicks(this.bot, state, state.getDestroySpeed(this.bot.level(), this.target))
                    * (this.floor() ? 5.0 : 25.0);
                double has = this.bot.getMaxAirSupply() - 2.0 * this.way.size() * PACE - SPARE;
                if (needs > has) {
                    return this.failed(String.format(java.util.Locale.ROOT, "digging that under water takes %.0f s with what it carries, "
                        + "and a breath leaves %.0f s for it: trying again won't help, a better tool might. Get it on land instead",
                        needs / 20.0, Math.max(0.0, has / 20.0)));
                }
            }
            this.part = new GotoTask(this.bot, Goal.near(this.way.getFirst(), 1.5), PathOptions.WALK_ONLY, "the place to dive");
        }
        return switch (this.part.tick()) {
            case RUNNING -> Status.RUNNING;
            case FAILED -> this.failed("it can't get to the water above it: " + this.part.result());
            case DONE -> this.go(Stage.BREATHE);
        };
    }

    private Status breathe() {
        this.bot.actions.stopAll();
        this.keepUp();
        if (this.bot.getAirSupply() < this.bot.getMaxAirSupply() - 5 && ++this.waited < 200) {
            return Status.RUNNING;
        }
        if (++this.dives > DIVES) {
            return this.failed("it is not done after " + DIVES + " dives" + this.said());
        }
        this.at = 0;
        return this.go(Stage.DOWN);
    }

    private void keepUp() {
        if (this.bot.isInWater()) {
            Vec3 speed = this.bot.getDeltaMovement();
            if (this.bot.isEyeInFluid(FluidTags.WATER)) {
                this.bot.setDeltaMovement(speed.x, Math.max(speed.y, 0.1), speed.z);
            }
        }
    }

    /** Whether there is still time to go on, with what the way back takes. */
    private boolean air() {
        return this.gills() || this.bot.getAirSupply() > this.at * PACE + SPARE;
    }

    /** Along the way, down or back up, as a swimmer does: head first and flat out. */
    private Status follow(int step) {
        Vec3 to = Vec3.atCenterOf(this.way.get(this.at)).subtract(this.bot.position().add(0.0, 0.3, 0.0));
        if (to.lengthSqr() < 0.8) {
            int next = this.at + step;
            if (next < 0) {
                return this.go(this.finished ? Stage.COLLECT : Stage.BREATHE);
            }
            if (next >= this.way.size()) {
                return this.go(Stage.WORK);
            }
            this.at = next;
            this.waited = 0;
        } else if (++this.waited > 100) {
            this.how = "it got stuck under water on the way " + (step > 0 ? "down" : "up");
            if (step < 0) {
                return this.failed(this.how);
            }
            return this.go(Stage.UP);
        }
        if (step > 0 && !this.air()) {
            this.how = "it ran short of air on the way down";
            return this.go(Stage.UP);
        }
        float yaw = (float) Math.toDegrees(Math.atan2(to.z, to.x)) - 90.0F;
        float pitch = (float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance()));
        this.bot.actions.look(to.horizontalDistance() < 0.15 ? this.bot.getYRot() : yaw, pitch);
        this.bot.actions.setForward(to.horizontalDistance() < 0.15 && !this.bot.isSwimming() ? 0.0F : 1.0F);
        this.bot.actions.setSprinting(true);
        // Before it swims flat out, and straight up or down, the keys for that: jump and sneak.
        Vec3 speed = this.bot.getDeltaMovement();
        if (Math.abs(to.y) > 0.3) {
            this.bot.setDeltaMovement(speed.x, speed.y + (to.y > 0.0 ? 0.04 : -0.04), speed.z);
        }
        return Status.RUNNING;
    }

    private Status work() {
        ServerLevel level = this.bot.level();
        this.bot.actions.setForward(0.0F);
        this.bot.actions.setSprinting(false);
        if (this.part == null) {
            // It floats where it is, rather than up and away; or stands there, if there is a floor.
            Vec3 to = Vec3.atCenterOf(this.way.getLast()).subtract(this.bot.position().add(0.0, this.floor() ? 0.6 : 0.5, 0.0));
            this.bot.setDeltaMovement(to.scale(0.15));
        }
        if (!this.air()) {
            if (this.bot.containerMenu != this.bot.inventoryMenu) {
                this.bot.closeContainer();
            }
            return this.go(Stage.UP);
        }
        if (level.getBlockEntity(this.target) instanceof Container && !this.opened) {
            if (this.bot.containerMenu == this.bot.inventoryMenu) {
                if (++this.waited > 200) {
                    this.how = "it won't open";
                    this.finished = true;
                    return this.go(Stage.UP);
                }
                if (this.waited % 10 == 1) {
                    Station.click(this.bot, this.target);
                }
                return Status.RUNNING;
            }
            if (this.part == null) {
                this.part = new ContainerTask(this.bot, this.target, List.of(), List.of()); // open already: it only takes
            }
            Status status = this.part.tick();
            if (status != Status.RUNNING) {
                this.how = this.part.result();
                this.opened = true;
                this.finished = true;
                return this.go(Stage.UP);
            }
            return Status.RUNNING;
        }
        if (!level.getBlockState(this.target).getFluidState().isEmpty() && level.getBlockState(this.target)
            .getCollisionShape(level, this.target).isEmpty() && level.getBlockState(this.target).getDestroySpeed(level, this.target) != 0.0F
            || level.getBlockState(this.target).isAir()) {
            this.finished = true;
            this.how = this.waited > 0 ? "mined it" : "there is only water at " + this.target.toShortString();
            return this.go(Stage.UP);
        }
        this.waited++;
        if (!this.bot.dig(this.target) && this.waited > 600) {
            this.finished = true;
            this.how = "it could not get at it from down there";
            return this.go(Stage.UP);
        }
        return Status.RUNNING;
    }

    private Status collect() {
        if (this.part == null) {
            this.bot.actions.stopAll();
            this.part = new CollectTask(this.bot, 10.0, PathOptions.WALK_ONLY);
        }
        if (this.part.tick() == Status.RUNNING) {
            return Status.RUNNING;
        }
        return this.done(this.how + "; " + this.dives + " dive(s), and it is back at the surface; " + this.part.result());
    }

    @Override
    public void stop() {
        if (this.part != null) {
            this.part.stop();
        }
        this.bot.actions.setSprinting(false);
        super.stop();
    }

    @Override
    public void resume() {
        if (this.stage != Stage.COLLECT) {
            this.go(this.finished ? Stage.COLLECT : Stage.SWIM);
        } else if (this.part != null) {
            this.part.resume();
        }
    }

    @Override
    public String describe() {
        return "diving to " + this.target.toShortString() + switch (this.stage) {
            case SWIM -> ", on the way to the water above";
            case BREATHE -> ", catching its breath";
            case DOWN -> ", going down";
            case WORK -> ", at it";
            case UP -> ", coming up";
            case COLLECT -> ", picking up";
        };
    }
}
