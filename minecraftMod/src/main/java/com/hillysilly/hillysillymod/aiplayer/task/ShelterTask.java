package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import com.hillysilly.hillysillymod.aiplayer.path.Terrain;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Three blocks down where the ground is dry and solid all round, a lid
 * overhead, and there it stays until morning. By day, or where there is none,
 * until it has its health back. Walled in already, it only waits.
 *
 * <p>With a pickaxe, and well enough, it doesn't sit the night out: it digs on
 * from its hole, a staircase down to where the iron is and a strip mine there.
 */
public final class ShelterTask extends Task {
    private static final int DEPTH = 3;
    /** Monsters have burnt or gone by the start of the day proper, not by first light. */
    private static final long DUSK = 12300L;
    private static final int LONGEST_BY_DAY = 20 * 180;
    private static final int LID_LIMIT = 100;
    private static final int LOOK = 20;
    /** Health it takes to go to work, and to stay at it. */
    private static final float FIT = 10.0F;
    private static final int MINE_AT = 16;
    private static final int GALLERY = 18;
    private static final int SHIFTS = 12;

    private enum Stage {
        LOOKING, DIGGING, CLOSING, WAITING, WORKING
    }

    private Stage stage = Stage.LOOKING;
    private @Nullable PathFollower path;
    private BlockPos top = BlockPos.ZERO;
    private int ticks;
    private int waited;
    private int breaches;
    private @Nullable MineTask work;
    private Direction ahead = Direction.NORTH;
    /** Digging came to an end, for want of a tool or of room to carry it. Then it does only wait. */
    private boolean workedOut;
    /** A new pickaxe. */
    private @Nullable CraftTask making;
    private final List<String> mined = new ArrayList<>();
    /** Where digging came to nothing, for whatever was in the way. */
    private final Set<BlockPos> useless = new HashSet<>();

    public ShelterTask(AiPlayer bot) {
        super(bot);
    }

    /** Never goes to work from there. */
    ShelterTask onlyRests() {
        this.workedOut = true;
        return this;
    }

    @Override
    public Status tick() {
        this.ticks++;
        BlockPos feet = PathFollower.feet(this.bot);
        return switch (this.stage) {
            case LOOKING -> this.look(feet);
            case DIGGING -> this.dig(feet);
            case CLOSING -> this.close();
            case WAITING -> this.waitThere(feet);
            case WORKING -> this.work(feet);
        };
    }

    private Status look(BlockPos feet) {
        if (this.path == null) {
            if (walledIn(new Terrain(this.bot), feet)) {
                return this.enter(Stage.WAITING);
            }
            Terrain terrain = new Terrain(this.bot);
            this.path = new PathFollower(this.bot, new Goal() {
                @Override
                public boolean reached(int x, int y, int z) {
                    return !ShelterTask.this.useless.contains(new BlockPos(x, y, z)) && suits(terrain, x, y, z);
                }

                @Override
                public double heuristic(int x, int y, int z) {
                    return 0.0;
                }
            }, PathOptions.ANYTHING);
        }
        return switch (this.path.tick()) {
            case MOVING -> Status.RUNNING;
            case FAILED -> this.failed("there is no dry, solid ground near enough to dig in: " + this.path.problem());
            case ARRIVED -> {
                this.top = feet;
                yield this.enter(Stage.DIGGING);
            }
        };
    }

    private Status dig(BlockPos feet) {
        if (feet.getX() != this.top.getX() || feet.getZ() != this.top.getZ()) {
            this.path = null; // pushed off the spot
            return this.enter(Stage.LOOKING);
        }
        if (feet.getY() <= this.top.getY() - DEPTH) {
            return this.enter(Stage.CLOSING);
        }
        if (this.bot.onGround() && !this.bot.dig(feet.below())) {
            this.useless.add(this.top);
            if (this.useless.size() > 3) {
                return this.failed("it can't dig here");
            }
            this.path = null;
            return this.enter(Stage.LOOKING);
        }
        return Status.RUNNING;
    }

    private Status close() {
        BlockPos lid = this.top.below();
        if (!this.bot.level().getBlockState(lid).canBeReplaced()) {
            return this.enter(Stage.WAITING);
        }
        if (this.ticks > LID_LIMIT) {
            return this.failed("it has no dirt or stone to close the hole with");
        }
        if (this.ticks % 5 == 0 && Kit.holdThrowaway(this.bot)) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos beside = lid.relative(side);
                if (this.bot.level().getBlockState(beside).isFaceSturdy(this.bot.level(), beside, side.getOpposite())
                    && this.bot.actions.placeAgainst(beside, side.getOpposite())) {
                    break;
                }
            }
        }
        return Status.RUNNING;
    }

    private Status waitThere(BlockPos feet) {
        this.waited++;
        if (this.waited % LOOK == 0 && !walledIn(new Terrain(this.bot), feet)) {
            if (++this.breaches > 3) {
                return this.failed("its shelter keeps being opened");
            }
            this.path = null;
            return this.enter(Stage.LOOKING);
        }
        if (this.night()) {
            if (this.waited % LOOK == 0 && !this.workedOut && this.bot.getHealth() >= FIT && this.bot.threat() == null
                && this.bot.getFoodData().getFoodLevel() > 6 && this.bot.getInventory().getFreeSlot() >= 0
                && Kit.canHarvest(this.bot, Blocks.STONE.defaultBlockState())) {
                this.ahead = this.bot.getDirection();
                return this.enter(Stage.WORKING);
            }
            return Status.RUNNING;
        }
        if (!this.mined.isEmpty()) {
            return this.done(this.gains());
        }
        if (this.bot.getFoodData().getFoodLevel() < 18) {
            return this.done("it is day, and with so little food it does not heal");
        }
        return this.bot.getHealth() >= this.bot.getMaxHealth() - 2.0F || this.waited > LONGEST_BY_DAY
            ? this.done("it is safe to come out") : Status.RUNNING;
    }

    /** Down to where the iron is, and then one gallery after another till morning. */
    private Status work(BlockPos feet) {
        if (!this.night()) {
            this.endShift();
            return this.done(this.gains());
        }
        if (this.bot.getHealth() < FIT) {
            this.endShift();
            this.path = null;
            return this.enter(Stage.LOOKING); // digs in afresh, and heals
        }
        if (this.making != null) {
            Status made = this.making.tick();
            if (made == Status.RUNNING) {
                return Status.RUNNING;
            }
            this.making.stop();
            this.making = null;
            if (made == Status.FAILED) {
                this.workedOut = true;
                this.path = null;
                return this.enter(Stage.LOOKING);
            }
        }
        if (this.work == null) {
            this.work = MineTask.pattern(this.bot, feet.getY() > MINE_AT + 1 ? Pattern.stairs(feet, this.ahead, MINE_AT)
                : Pattern.strip(feet, this.ahead, GALLERY, 6, 3));
        }
        Status status = this.work.tick();
        if (status == Status.RUNNING) {
            return Status.RUNNING;
        }
        this.endShift();
        if (status == Status.FAILED && this.mined.size() < SHIFTS
            && !Kit.canHarvest(this.bot, Blocks.STONE.defaultBlockState())) {
            // Worn out. There is stone all round, and wood for a few more in its pack, with luck.
            this.making = new CraftTask(this.bot, new ItemFilter("stone_pickaxe"), 1);
            return Status.RUNNING;
        }
        if (status == Status.FAILED || this.mined.size() >= SHIFTS || this.bot.getInventory().getFreeSlot() < 0) {
            this.workedOut = true;
            this.path = null;
            return this.enter(Stage.LOOKING);
        }
        return Status.RUNNING;
    }

    private void endShift() {
        if (this.work != null) {
            this.mined.add(this.work.result().isEmpty() ? this.work.describe() : this.work.result());
            this.work.stop();
            this.work = null;
        }
    }

    private String gains() {
        return "it is morning, and it used the night to dig, down to y=" + this.bot.getBlockY() + ": "
            + String.join("; ", this.mined);
    }

    private Status enter(Stage stage) {
        if (this.path != null) {
            this.path.halt();
        }
        this.bot.actions.stopAll();
        this.stage = stage;
        this.ticks = 0;
        return Status.RUNNING;
    }

    private boolean night() {
        return this.bot.level().dimension() == Level.OVERWORLD
            && Math.floorMod(this.bot.level().getDefaultClockTime(), 24000L) > DUSK;
    }

    /** Whether a hole dug from here would be dry, closed on every side and have a floor. */
    private static boolean suits(Terrain terrain, int x, int y, int z) {
        for (int down = 1; down <= DEPTH; down++) {
            Terrain.Cell cell = terrain.at(x, y - down, z);
            if (cell.kind() != Terrain.Kind.SOLID || cell.falls() || !(cell.breakCost() < Double.POSITIVE_INFINITY)
                || !solidRound(terrain, x, y - down, z)) {
                return false;
            }
        }
        Terrain.Cell above = terrain.at(x, y, z);
        return terrain.at(x, y - DEPTH - 1, z).floor()
            && (above.kind() == Terrain.Kind.OPEN || above.kind() == Terrain.Kind.LOW);
    }

    private static boolean walledIn(Terrain terrain, BlockPos feet) {
        int x = feet.getX();
        int y = feet.getY();
        int z = feet.getZ();
        return terrain.at(x, y, z).kind() != Terrain.Kind.WATER && terrain.at(x, y - 1, z).kind() == Terrain.Kind.SOLID
            && terrain.at(x, y + 2, z).kind() == Terrain.Kind.SOLID && solidRound(terrain, x, y, z)
            && solidRound(terrain, x, y + 1, z);
    }

    private static boolean solidRound(Terrain terrain, int x, int y, int z) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (terrain.at(x + side.getStepX(), y, z + side.getStepZ()).kind() != Terrain.Kind.SOLID) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void resume() {
        this.path = null;
        if (this.making != null) {
            this.making.resume();
            return;
        }
        if (this.work != null) {
            this.work.resume();
            return;
        }
        this.enter(Stage.LOOKING);
    }

    @Override
    public void stop() {
        if (this.path != null) {
            this.path.halt();
        }
        if (this.work != null) {
            this.work.stop();
        }
        if (this.making != null) {
            this.making.stop();
        }
        super.stop();
    }

    @Override
    public String describe() {
        return switch (this.stage) {
            case LOOKING -> "looking for a place to dig in";
            case DIGGING, CLOSING -> "digging in";
            case WORKING -> "using the night to dig" + (this.work == null ? "" : ": " + this.work.describe());
            case WAITING -> this.night() ? "sheltering until morning" : "sheltering until it is well again";
        };
    }
}
