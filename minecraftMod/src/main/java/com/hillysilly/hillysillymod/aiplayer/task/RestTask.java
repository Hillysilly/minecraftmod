package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;

/**
 * Stands still until it has healed. Going on at a few health, on a full
 * stomach that would have it well again in seconds, is how won fights still
 * end in a death.
 */
public final class RestTask extends Task {
    /** Below this it rests, */
    private static final float HURT = 10.0F;
    /** until it is up to this. */
    private static final float WELL = 17.0F;
    /** Only a stomach this full heals. */
    private static final int FED = 18;
    /** Ticks without getting any better before it gives up on it. */
    private static final int LIMIT = 160;

    private float best;
    private int since;

    public RestTask(AiPlayer bot) {
        super(bot);
    }

    public static boolean needed(AiPlayer bot) {
        return bot.getHealth() < HURT && bot.getFoodData().getFoodLevel() >= FED && bot.onGround() && !bot.isInWater();
    }

    @Override
    public Status tick() {
        if (this.since == 0 && this.best == 0.0F) {
            this.bot.actions.stopAll();
        }
        if (this.bot.getHealth() >= WELL) {
            return this.done("well again");
        }
        if (this.bot.getFoodData().getFoodLevel() < FED) {
            return this.done("too hungry to heal any further");
        }
        if (this.bot.getHealth() > this.best) {
            this.best = this.bot.getHealth();
            this.since = 0;
        }
        return ++this.since > LIMIT ? this.failed("it is not getting any better") : Status.RUNNING;
    }

    @Override
    public String describe() {
        return "resting until it has healed";
    }
}
