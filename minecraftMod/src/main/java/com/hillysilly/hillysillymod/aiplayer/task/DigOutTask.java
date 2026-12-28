package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import net.minecraft.core.BlockPos;

/** Out from under gravel or sand that came down on its head, before it suffocates. A reflex. */
public final class DigOutTask extends Task {
    private static final int LIMIT = 300;

    private int ticks;
    private int free;

    public DigOutTask(AiPlayer bot) {
        super(bot);
    }

    public static boolean needed(AiPlayer bot) {
        return bot.isInWall();
    }

    @Override
    public Status tick() {
        if (++this.ticks > LIMIT) {
            return this.failed("it could not dig itself out");
        }
        if (!this.bot.isInWall()) {
            // What lay on top of that takes a moment to come down.
            return ++this.free > 10 ? this.done("dug itself out") : Status.RUNNING;
        }
        this.free = 0;
        this.bot.dig(BlockPos.containing(this.bot.getEyePosition()));
        return Status.RUNNING;
    }

    @Override
    public String describe() {
        return "digging its head free";
    }
}
