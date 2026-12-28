package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Furnaces;
import com.hillysilly.hillysillymod.aiplayer.path.Goal;
import com.hillysilly.hillysillymod.aiplayer.path.PathFollower;
import com.hillysilly.hillysillymod.aiplayer.path.PathOptions;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** Gets what it left cooking, waiting by the furnace for the rest if need be, and takes its own furnace along. */
public final class FetchTask extends Task {
    private static final int TICKS_EACH = 200;

    private final Furnaces.Batch batch;
    private final PathFollower path;
    private final boolean pack;
    private boolean there;
    private @Nullable ContainerTask taking;
    private @Nullable CollectTask collecting;
    private boolean taken;
    private String got = "";
    private int waited;

    public FetchTask(AiPlayer bot, Furnaces.Batch batch) {
        this(bot, batch, true);
    }

    /** @param pack whether to take the furnace along, should it be its own */
    FetchTask(AiPlayer bot, Furnaces.Batch batch, boolean pack) {
        super(bot);
        this.pack = pack;
        this.batch = batch;
        this.path = new PathFollower(bot, Goal.near(batch.pos(), 3.0), PathOptions.ANYTHING);
    }

    @Override
    public Status tick() {
        if (this.collecting != null) {
            return this.collecting.tick() == Status.RUNNING ? Status.RUNNING : this.done(this.got);
        }
        if (this.taken) {
            BlockState state = this.bot.level().getBlockState(this.batch.pos());
            if (this.pack && this.batch.own() && state.getBlock() instanceof AbstractFurnaceBlock && this.bot.inReach(this.batch.pos())
                && this.bot.dig(this.batch.pos())) {
                return Status.RUNNING;
            }
            this.bot.actions.stopAll();
            this.bot.agent().furnaces().forget(this.batch.pos());
            this.collecting = new CollectTask(this.bot, 5.0, PathOptions.WALK_ONLY).atMost(100);
            return Status.RUNNING;
        }
        if (this.taking != null) {
            Status status = this.taking.tick();
            if (status == Status.RUNNING) {
                return Status.RUNNING;
            }
            this.taking.stop();
            if (status == Status.FAILED) {
                return this.giveUp(this.taking.result());
            }
            this.got = this.taking.result();
            this.taken = true;
            return Status.RUNNING;
        }
        if (!this.there) {
            switch (this.path.tick()) {
                case MOVING -> {
                }
                case ARRIVED -> this.there = true;
                case FAILED -> {
                    return this.giveUp("it can't get back to the furnace at " + this.batch.pos().toShortString() + ": "
                        + this.path.problem());
                }
            }
            return Status.RUNNING;
        }
        if (this.batch.gone(this.bot)) {
            return this.giveUp("the furnace is gone");
        }
        if (this.batch.ready(this.bot) || ++this.waited > TICKS_EACH * (this.batch.count() + 1)) {
            this.taking = new ContainerTask(this.bot, this.batch.pos(), List.of(), List.of());
        }
        return Status.RUNNING;
    }

    /** It isn't tried again by itself, but the report says where the things are. */
    private Status giveUp(String why) {
        this.bot.agent().furnaces().forget(this.batch.pos());
        return this.failed(why);
    }

    Furnaces.Batch batch() {
        return this.batch;
    }

    @Override
    public void stop() {
        this.path.halt();
        if (this.taking != null) {
            this.taking.stop();
        }
        super.stop();
    }

    @Override
    public void resume() {
        this.path.restart();
        this.there = false;
        this.taking = null;
        if (this.collecting != null) {
            this.collecting.resume();
        }
    }

    @Override
    public String describe() {
        return "fetching the " + this.batch.what() + " from the furnace at " + this.batch.pos().toShortString();
    }
}
