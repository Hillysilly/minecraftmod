package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Goes by boat as near to a place as the water leads, and takes the boat along
 * again. Four times as fast as swimming, faster than running, and nothing
 * hungry about it.
 */
public final class SailTask extends Task {
    private enum Stage {
        BOAT, WATER, LAUNCH, ROW, LAND
    }

    private static final int AROUND = 32;
    /** It has to bring it nearer by this much to be worth it. */
    private static final int WORTH = 12;
    private static final int LAUNCHING = 200;
    /** Ticks without getting anywhere after which it has run aground. */
    private static final int AGROUND = 160;
    private static final int LIMIT = 24000;
    private static final double SPEED = 0.04;
    private static final float TURN = 5.0F;

    private final int x;
    private final int z;
    private Stage stage = Stage.BOAT;
    private @Nullable Task part;
    private @Nullable AbstractBoat boat;
    private @Nullable BlockPos launch;
    private List<BlockPos> way = List.of();
    private double from;
    private double nearest = Double.MAX_VALUE;
    private int since;
    private int waited;
    private int ticks;
    private String how = "";

    public SailTask(AiPlayer bot, int x, int z) {
        super(bot);
        this.x = x;
        this.z = z;
        this.from = this.away();
    }

    private double away() {
        return Math.hypot(this.bot.getX() - this.x, this.bot.getZ() - this.z);
    }

    /** On the water it neither fights nor runs: rowing on is the better way out. */
    public boolean aboard() {
        return this.stage == Stage.ROW && this.boat != null && this.bot.getVehicle() == this.boat;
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
            return this.failed("it took too long, " + (int) this.away() + " blocks away still");
        }
        return switch (this.stage) {
            case BOAT -> this.boat();
            case WATER -> this.water();
            case LAUNCH -> this.launch();
            case ROW -> this.row();
            case LAND -> this.land();
        };
    }

    private Status boat() {
        if (Kit.find(this.bot, stack -> stack.is(ItemTags.BOATS)) >= 0) {
            return this.go(Stage.WATER);
        }
        if (this.part == null) {
            this.part = new CraftTask(this.bot, new ItemFilter("#boats"), 1);
        }
        return switch (this.part.tick()) {
            case RUNNING -> Status.RUNNING;
            case FAILED -> this.failed("it has no boat, and can't make one: that takes 5 planks of one wood");
            case DONE -> this.go(Stage.WATER);
        };
    }

    /** The nearest water that leads on. */
    private @Nullable BlockPos shore() {
        ServerLevel level = this.bot.level();
        BlockPos feet = this.bot.blockPosition();
        List<BlockPos> some = BlockPos.betweenClosedStream(feet.offset(-AROUND, -12, -AROUND), feet.offset(AROUND, 3, AROUND))
            .filter(pos -> Chart.floats(level, pos)).map(BlockPos::immutable)
            .sorted(Comparator.comparingDouble(pos -> pos.distSqr(feet))).toList();
        Set<BlockPos> known = new HashSet<>();
        int looked = 0;
        for (BlockPos pos : some) {
            if (known.contains(pos)) {
                continue;
            }
            if (++looked > 6) {
                break; // puddle after puddle
            }
            List<BlockPos> leads = Chart.way(pos, this.x, this.z, 12000, (from, dx, dz) -> {
                BlockPos to = Chart.boat(level).step(from, dx, dz);
                if (to != null) {
                    known.add(to);
                }
                return to;
            });
            BlockPos end = leads.getLast();
            if (Math.hypot(end.getX() - this.x, end.getZ() - this.z) < this.away() - WORTH) {
                return pos;
            }
        }
        return null;
    }

    private Status water() {
        if (this.part == null) {
            this.launch = this.shore();
            if (this.launch == null) {
                return this.failed("no water within " + AROUND + " blocks leads nearer to " + this.x + ", " + this.z
                    + "; walk along the shore first, or go on foot");
            }
            this.part = new GotoTask(this.bot, Goal.near(this.launch, 2.5), PathOptions.WALK_ONLY, "the water");
        }
        return switch (this.part.tick()) {
            case RUNNING -> Status.RUNNING;
            case FAILED -> this.failed("it can't get to the water: " + this.part.result());
            case DONE -> this.go(Stage.LAUNCH);
        };
    }

    private Status launch() {
        if (++this.waited > LAUNCHING) {
            return this.failed("it can't get the boat into the water at " + this.launch.toShortString());
        }
        this.bot.actions.stopAll();
        if (this.boat == null || this.boat.isRemoved()) {
            this.boat = this.bot.level().getEntitiesOfClass(AbstractBoat.class, new AABB(this.launch).inflate(3.0),
                boat -> boat.getPassengers().isEmpty()).stream().findFirst().orElse(null);
        }
        if (this.boat != null) {
            if (this.bot.startRiding(this.boat, true, true)) {
                this.since = this.ticks;
                return this.go(Stage.ROW);
            }
            return Status.RUNNING;
        }
        if (this.waited % 10 == 1 && Kit.hold(this.bot, Kit.find(this.bot, stack -> stack.is(ItemTags.BOATS)))) {
            this.bot.actions.lookAt(Vec3.atCenterOf(this.launch).add(0.0, 0.35, 0.0));
            this.bot.actions.useHeld();
        }
        return Status.RUNNING;
    }

    private Status row() {
        if (this.boat == null || this.boat.isRemoved() || this.bot.getVehicle() != this.boat) {
            this.how = "it was thrown out of the boat";
            return this.go(Stage.LAND);
        }
        BlockPos at = new BlockPos(this.boat.getBlockX(), this.launch.getY(), this.boat.getBlockZ());
        Chart.Steps steps = Chart.boat(this.bot.level());
        if (this.way.isEmpty() || this.waited++ % 60 == 0) {
            this.way = Chart.way(at, this.x, this.z, 12000, steps);
        }
        BlockPos end = this.way.getLast();
        double left = Math.hypot(this.boat.getX() - end.getX() - 0.5, this.boat.getZ() - end.getZ() - 0.5);
        double away = this.away();
        if (away < this.nearest - 1.0) {
            this.nearest = away;
            this.since = this.ticks;
        }
        // The way round a headland leads away from the goal for a while; standing still is another matter.
        if (this.boat.getDeltaMovement().horizontalDistance() > 0.1 && left > 3.0 && this.ticks - this.since < 1200) {
            this.how = "";
        } else if (left < 2.5 || this.ticks - this.since > AGROUND) {
            this.how = away < 8.0 ? "it is there" : "this is as near as the water leads, or as far as it could see";
            return this.go(Stage.LAND);
        }
        BlockPos aim = Chart.ahead(this.way, at, 12, steps);
        Vec3 to = Vec3.atCenterOf(aim).subtract(this.boat.position());
        float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
        float off = Mth.wrapDegrees(yaw - this.boat.getYRot());
        float turned = this.boat.getYRot() + Mth.clamp(off, -TURN, TURN);
        this.boat.setYRot(turned);
        this.bot.actions.look(turned, 5.0F);
        boolean ahead = Math.abs(off) < 40.0F;
        if (ahead) {
            this.boat.setDeltaMovement(this.boat.getDeltaMovement().add(-Mth.sin(turned * Mth.DEG_TO_RAD) * SPEED, 0.0,
                Mth.cos(turned * Mth.DEG_TO_RAD) * SPEED));
        }
        this.boat.setPaddleState(ahead || off > 0.0F, ahead || off < 0.0F);
        return Status.RUNNING;
    }

    /** Out, and the boat into the pack again. */
    private Status land() {
        if (this.bot.isPassenger()) {
            this.bot.stopRiding();
            return Status.RUNNING;
        }
        if (this.boat != null && !this.boat.isRemoved() && ++this.waited < LAUNCHING) {
            if (this.bot.isWithinEntityInteractionRange(this.boat, 0.0)) {
                Kit.holdWeapon(this.bot);
                if (this.bot.getAttackStrengthScale(0.5F) >= 1.0F) {
                    this.bot.actions.lookAt(this.boat.position().add(0.0, 0.3, 0.0));
                    this.bot.actions.hit(this.boat);
                }
            } else {
                Vec3 to = this.boat.position().subtract(this.bot.position());
                this.bot.actions.walk(to.x, to.z, false);
            }
            return Status.RUNNING;
        }
        if (this.part == null) {
            this.bot.actions.stopAll();
            this.part = new CollectTask(this.bot, 8.0, PathOptions.WALK_ONLY);
        }
        if (this.part.tick() == Status.RUNNING) {
            return Status.RUNNING;
        }
        int away = (int) this.away();
        String where = this.how + ": at " + this.bot.blockPosition().toShortString() + ", " + away + " blocks from " + this.x + ", "
            + this.z + (Kit.find(this.bot, stack -> stack.is(ItemTags.BOATS)) >= 0 ? "; it has the boat again" : "; the boat is lost");
        return away < this.from - 4.0 ? this.done(where) : this.failed(where);
    }

    @Override
    public void stop() {
        if (this.part != null) {
            this.part.stop();
        }
        if (this.boat != null) {
            this.boat.setPaddleState(false, false);
            if (this.bot.getVehicle() == this.boat) {
                this.bot.stopRiding();
            }
        }
        super.stop();
    }

    @Override
    public void resume() {
        if (this.part != null) {
            this.part.resume();
        }
        if (this.stage == Stage.ROW) { // back in, or on with another
            this.way = List.of();
            this.boat = null;
            this.go(Kit.find(this.bot, stack -> stack.is(ItemTags.BOATS)) >= 0 ? Stage.WATER : Stage.LAUNCH);
        }
    }

    @Override
    public String describe() {
        return "sailing to " + this.x + ", " + this.z + ", " + (int) this.away() + " blocks to go"
            + (this.stage == Stage.ROW ? "" : " (" + switch (this.stage) {
                case BOAT -> "getting a boat";
                case WATER -> "on the way to the water";
                case LAUNCH -> "launching the boat";
                default -> "taking the boat along";
            } + ")");
    }
}
