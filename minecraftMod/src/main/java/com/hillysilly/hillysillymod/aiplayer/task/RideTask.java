package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.List;

/**
 * Rides a horse, donkey or mule to a place: gets on until it is tame, puts a
 * saddle on it, and off they go, twice as fast as running. The animal stays
 * where the ride ends.
 */
public final class RideTask extends Task {
    private enum Stage {
        FIND, TAME, SADDLE, RIDE
    }

    private static final double AROUND = 48.0;
    /** Ticks for getting on and thrown off again; most give in long before. */
    private static final int TAMING = 4000;
    private static final int STUCK = 120;
    private static final int LIMIT = 24000;
    private static final double THERE = 4.0;

    private final int x;
    private final int z;
    private Stage stage = Stage.FIND;
    private @Nullable AbstractHorse horse;
    private @Nullable Visit visit;
    private @Nullable CraftTask saddle;
    private List<BlockPos> way = List.of();
    private Vec3 last = Vec3.ZERO;
    private final double from;
    private int since;
    private int waited;
    private int ticks;

    public RideTask(AiPlayer bot, int x, int z) {
        super(bot);
        this.x = x;
        this.z = z;
        this.from = this.away();
    }

    private double away() {
        return Math.hypot(this.bot.getX() - this.x, this.bot.getZ() - this.z);
    }

    /** In the saddle it neither fights nor runs: riding on is the better way out. */
    public boolean aboard() {
        return this.stage == Stage.RIDE && this.horse != null && this.bot.getVehicle() == this.horse;
    }

    private Status go(Stage stage) {
        this.stage = stage;
        this.waited = 0;
        this.visit = null;
        return Status.RUNNING;
    }

    @Override
    public Status tick() {
        if (++this.ticks > LIMIT) {
            return this.failed("it took too long, " + (int) this.away() + " blocks away still");
        }
        if (this.horse != null && !this.horse.isAlive()) {
            return this.failed("its mount is dead, at " + this.horse.blockPosition().toShortString());
        }
        return switch (this.stage) {
            case FIND -> this.find();
            case TAME -> this.tame();
            case SADDLE -> this.saddle();
            case RIDE -> this.ride();
        };
    }

    private boolean saddled(AbstractHorse horse) {
        return horse.isTamed() && horse.isSaddled();
    }

    private Status find() {
        this.horse = this.bot.level().getEntitiesOfClass(AbstractHorse.class, this.bot.getBoundingBox().inflate(AROUND, 16.0, AROUND),
                horse -> horse.isAlive() && !horse.isBaby() && !(horse instanceof Llama) && horse.getPassengers().isEmpty()
                    && horse.canUseSlot(net.minecraft.world.entity.EquipmentSlot.SADDLE)).stream()
            .min(Comparator.<AbstractHorse>comparingInt(horse -> this.saddled(horse) ? 0 : horse.isTamed() ? 1 : 2)
                .thenComparingDouble(this.bot::distanceToSqr)).orElse(null);
        if (this.horse == null) {
            return this.failed("there is no grown horse, donkey or mule within " + (int) AROUND + " blocks; they live on plains and savanna");
        }
        if (!this.horse.isSaddled() && Kit.find(this.bot, stack -> stack.is(Items.SADDLE)) < 0) {
            if (this.saddle == null) {
                this.saddle = new CraftTask(this.bot, new ItemFilter("saddle"), 1);
            }
            return switch (this.saddle.tick()) {
                case RUNNING -> Status.RUNNING;
                case FAILED -> this.failed("it can't be steered without a saddle: " + this.saddle.result());
                case DONE -> this.go(this.horse.isTamed() ? Stage.SADDLE : Stage.TAME);
            };
        }
        return this.go(!this.horse.isTamed() ? Stage.TAME : this.horse.isSaddled() ? Stage.RIDE : Stage.SADDLE);
    }

    /** True once it stands beside it. */
    private Visit.Status reach() {
        if (this.visit == null) {
            this.visit = new Visit(this.bot, this.horse);
        }
        return this.visit.tick();
    }

    private Status tame() {
        if (this.horse.isTamed()) {
            this.bot.stopRiding();
            return this.go(this.horse.isSaddled() ? Stage.RIDE : Stage.SADDLE);
        }
        if (++this.waited > TAMING) {
            return this.failed("the animal won't be tamed");
        }
        if (this.bot.getVehicle() == this.horse) {
            this.bot.actions.stopAll();
            return Status.RUNNING; // until it gives in, or throws it off
        }
        Visit.Status status = this.reach();
        if (status == Visit.Status.THERE && this.waited % 10 == 0) {
            this.mount();
        }
        return status == Visit.Status.FAILED ? this.failed("it can't get to the animal: " + this.visit.problem()) : Status.RUNNING;
    }

    /** Gets on with a free hand, or with something in it that means nothing to a horse. */
    private void mount() {
        int slot = Kit.find(this.bot, stack -> !this.horse.isFood(stack) && !stack.is(Items.SADDLE) && !stack.is(Items.CHEST)
            && !stack.is(Items.LEAD) && !stack.is(Items.NAME_TAG));
        if (slot >= 0) {
            Kit.hold(this.bot, slot);
        }
        this.bot.actions.setSneaking(false);
        this.bot.actions.clickEntity(this.horse);
    }

    private Status saddle() {
        if (this.horse.isSaddled()) {
            return this.go(Stage.RIDE);
        }
        Visit.Status status = this.reach();
        if (status == Visit.Status.FAILED || ++this.waited > TAMING) {
            return this.failed("it can't get the saddle on: " + this.visit.problem());
        }
        if (status == Visit.Status.THERE && this.waited % 10 == 0
            && Kit.hold(this.bot, Kit.find(this.bot, stack -> stack.is(Items.SADDLE)))) {
            this.bot.actions.clickEntity(this.horse);
        }
        return Status.RUNNING;
    }

    private Status ride() {
        if (this.bot.getVehicle() != this.horse) {
            Visit.Status status = this.reach();
            if (status == Visit.Status.THERE && ++this.waited % 10 == 1) {
                this.mount();
                this.since = this.ticks;
                this.way = List.of();
            }
            return status == Visit.Status.FAILED || this.waited > TAMING
                ? this.failed("it can't get on: " + this.visit.problem()) : Status.RUNNING;
        }
        if (this.away() < THERE) {
            return this.over("it is there");
        }
        BlockPos at = this.horse.blockPosition();
        Chart.Steps steps = Chart.horse(this.bot.level());
        if (this.way.isEmpty() || this.ticks % 60 == 0) {
            this.way = Chart.way(at, this.x, this.z, 8000, steps);
        }
        BlockPos end = this.way.getLast();
        if (Math.hypot(this.horse.getX() - end.getX() - 0.5, this.horse.getZ() - end.getZ() - 0.5) < 2.0) {
            return this.over("this is as near as a horse gets from here (water, trees or a cliff in the way)");
        }
        if (this.horse.position().distanceToSqr(this.last) > 4.0) {
            this.last = this.horse.position();
            this.since = this.ticks;
        } else if (this.ticks - this.since > STUCK) {
            return this.over("the horse is stuck");
        }
        BlockPos aim = Chart.ahead(this.way, at, 8, steps);
        Vec3 to = Vec3.atBottomCenterOf(aim).subtract(this.horse.position());
        float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
        float off = Mth.wrapDegrees(yaw - this.bot.getYRot());
        this.bot.actions.look(this.bot.getYRot() + Mth.clamp(off, -20.0F, 20.0F), 10.0F);
        this.bot.actions.setForward(Math.abs(off) > 60.0F ? 0.2F : 1.0F);
        return Status.RUNNING;
    }

    private Status over(String how) {
        this.bot.actions.stopAll();
        this.bot.stopRiding();
        int away = (int) this.away();
        String where = how + ": at " + this.bot.blockPosition().toShortString() + ", " + away + " blocks from " + this.x + ", " + this.z
            + "; the " + net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(this.horse.getType()).getPath() + " #"
            + this.horse.getId() + " waits there, tame and saddled";
        return away <= THERE || away < this.from - 4.0 ? this.done(where) : this.failed(where);
    }

    @Override
    public void stop() {
        if (this.saddle != null) {
            this.saddle.stop();
        }
        if (this.horse != null && this.bot.getVehicle() == this.horse) {
            this.bot.actions.stopAll();
            this.bot.stopRiding();
        }
        super.stop();
    }

    @Override
    public void resume() {
        this.way = List.of();
        this.since = this.ticks;
        if (this.saddle != null) {
            this.saddle.resume();
        }
        if (this.visit != null) {
            this.visit.resume();
        }
    }

    @Override
    public String describe() {
        return "riding to " + this.x + ", " + this.z + ", " + (int) this.away() + " blocks to go" + switch (this.stage) {
            case FIND -> " (looking for a horse)";
            case TAME -> " (taming a horse)";
            case SADDLE -> " (saddling up)";
            case RIDE -> "";
        };
    }
}
