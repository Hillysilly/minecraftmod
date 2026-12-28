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
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

/**
 * Three blocks down where the ground is dry and solid all round, a lid
 * overhead, and there it stays until morning. By day, or where there is none,
 * until it has its health back. Walled in already, it only waits.
 */
public final class ShelterTask extends Task {
    private static final int DEPTH = 3;
    /** Monsters have burnt or gone by the start of the day proper, not by first light. */
    private static final long DUSK = 12300L;
    private static final int LONGEST_BY_DAY = 20 * 180;
    private static final int LID_LIMIT = 100;
    private static final int LOOK = 20;

    private enum Stage {
        LOOKING, DIGGING, CLOSING, WAITING
    }

    private Stage stage = Stage.LOOKING;
    private @Nullable PathFollower path;
    private BlockPos top = BlockPos.ZERO;
    private int ticks;
    private int waited;
    private int breaches;
    /** Where digging came to nothing, for whatever was in the way. */
    private final Set<BlockPos> useless = new HashSet<>();

    public ShelterTask(AiPlayer bot) {
        super(bot);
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
            return Status.RUNNING;
        }
        if (this.bot.getFoodData().getFoodLevel() < 18) {
            return this.done("it is day, and with so little food it does not heal");
        }
        return this.bot.getHealth() >= this.bot.getMaxHealth() - 2.0F || this.waited > LONGEST_BY_DAY
            ? this.done("it is safe to come out") : Status.RUNNING;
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
        this.enter(Stage.LOOKING);
    }

    @Override
    public void stop() {
        if (this.path != null) {
            this.path.halt();
        }
        super.stop();
    }

    @Override
    public String describe() {
        return switch (this.stage) {
            case LOOKING -> "looking for a place to dig in";
            case DIGGING, CLOSING -> "digging in";
            case WAITING -> this.night() ? "sheltering until morning" : "sheltering until it is well again";
        };
    }
}
