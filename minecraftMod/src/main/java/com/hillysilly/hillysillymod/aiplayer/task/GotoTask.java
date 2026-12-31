package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Trail;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** Goes somewhere. */
public final class GotoTask extends Task {
    private static final double PASSES = 2.0;

    private final Goal goal;
    private final PathOptions options;
    private final String where;
    private PathFollower path;
    /** Where it is going, until it has set out and looked whether it knows a way in. */
    private @Nullable BlockPos to;
    /** Places to go by first, and how many of them it is past. */
    private List<BlockPos> legs = List.of();
    private int leg;
    /** Where it is to get to, if that has a height, and whether it has gone back once for ending up far above or below it. */
    private @Nullable BlockPos aim;
    private boolean backed;
    /** Whether it gets off a pillar before it sets out, unless the place is up there too. */
    private boolean offPerch;
    private @Nullable CrystalTask down;
    private BlockPos column = BlockPos.ZERO;

    public GotoTask(AiPlayer bot, Goal goal, PathOptions options, String where) {
        super(bot);
        this.goal = goal;
        this.options = options;
        this.path = new PathFollower(bot, goal, options);
        this.where = where;
    }

    /** Has it go by its own way in, if this is under ground and it has been there: seen to when it sets out, not while it waits its turn. */
    GotoTask knowing(BlockPos to) {
        this.to = to;
        this.aim = to;
        return this;
    }

    /** Has it climb down first if it is up on a pillar: else it builds a bridge through the sky, till it has no blocks left. */
    GotoTask offPerch(int x, int z, @Nullable Integer y) {
        this.offPerch = true;
        this.column = new BlockPos(x, y == null ? Integer.MIN_VALUE : y, z);
        return this;
    }

    private boolean leavesPerch() {
        if (this.offPerch) {
            this.offPerch = false;
            int y = this.column.getY() != Integer.MIN_VALUE ? this.column.getY() : this.bot.level().isLoaded(this.column.atY(this.bot.getBlockY()))
                ? this.bot.level().getHeight(Heightmap.Types.MOTION_BLOCKING, this.column.getX(), this.column.getZ()) : Integer.MIN_VALUE;
            if (y < this.bot.getY() - 6.0 && CrystalTask.perched(this.bot)) {
                this.down = CrystalTask.getDown(this.bot);
            }
        }
        if (this.down != null && this.down.tick() != Status.RUNNING) {
            this.down.stop();
            this.down = null;
        }
        return this.down != null;
    }

    private void setOut() {
        if (this.to != null) {
            this.legs = this.bot.agent().trail().into(this.bot, this.to);
            this.to = null;
            if (!this.legs.isEmpty()) {
                this.path = new PathFollower(this.bot, Goal.near(this.legs.getFirst(), PASSES), this.options);
            }
        }
    }

    private Status next(boolean arrived) {
        this.leg = arrived || this.backed ? this.leg + 1 : this.legs.size(); // going back, the next mark may do where this one didn't
        this.path.halt();
        this.path = new PathFollower(this.bot,
            this.leg < this.legs.size() ? Goal.near(this.legs.get(this.leg), PASSES) : this.goal, this.options);
        return Status.RUNNING;
    }

    @Override
    public Status tick() {
        if (this.leavesPerch()) {
            return Status.RUNNING;
        }
        this.setOut();
        PathFollower.Status status = this.path.tick();
        if (status != PathFollower.Status.MOVING && this.leg < this.legs.size()) {
            return this.next(status == PathFollower.Status.ARRIVED);
        }
        return switch (status) {
            case MOVING -> Status.RUNNING;
            case ARRIVED -> this.done("arrived");
            case FAILED -> this.goesBack() ? Status.RUNNING : this.failed(this.path.problem() + "; stopped at "
                + this.bot.blockPosition().toShortString() + this.offLevel());
        };
    }

    private boolean goesBack() {
        if (this.backed || this.aim == null) {
            return false;
        }
        this.backed = true;
        this.legs = this.bot.agent().trail().back(this.bot, this.aim);
        this.leg = 0;
        if (this.legs.isEmpty()) {
            return false;
        }
        this.path.halt();
        this.path = new PathFollower(this.bot, Goal.near(this.legs.getFirst(), PASSES), this.options);
        return true;
    }

    private String offLevel() {
        int off = this.aim == null ? 0 : this.bot.getBlockY() - this.aim.getY();
        return Math.abs(off) <= Trail.OFF ? "" : ", " + Math.abs(off) + " blocks " + (off > 0 ? "above" : "below")
            + " it: go back to where you were nearer its height, and come in from there";
    }

    @Override
    public PathFollower travel() {
        return this.path;
    }

    @Override
    public void resume() {
        if (this.down != null) {
            this.down.resume();
        }
        this.path.restart();
    }

    @Override
    public void stop() {
        if (this.down != null) {
            this.down.stop();
        }
        super.stop();
    }

    @Override
    public String describe() {
        if (this.down != null) {
            return "going to " + this.where + " (getting down to the ground first)";
        }
        String progress = this.path.progress();
        return "going to " + this.where + (this.leg < this.legs.size() ? " by the way it came out before, now to "
            + this.legs.get(this.leg).toShortString() : "") + (progress.isEmpty() ? "" : " (" + progress + ")");
    }
}
