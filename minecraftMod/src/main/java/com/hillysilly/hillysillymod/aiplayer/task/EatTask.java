package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;

/** Eats until it is full or out of food. */
public final class EatTask extends Task {
    private static final int LIMIT = 400;

    private int ticks;

    public EatTask(AiPlayer bot) {
        super(bot);
    }

    @Override
    public Status tick() {
        if (!this.bot.getFoodData().needsFood()) {
            return this.done("full");
        }
        if (++this.ticks > LIMIT) {
            return this.failed("it could not finish eating");
        }
        if (this.bot.isUsingItem()) {
            return Status.RUNNING;
        }
        int slot = Kit.foodSlot(this.bot);
        if (slot < 0) {
            return this.ticks > 1 ? this.done("ate all its food") : this.failed("it has no food");
        }
        Kit.hold(this.bot, slot);
        // Up at the sky, or it might use whatever is in front of it instead.
        this.bot.actions.turnTo(this.bot.getYRot(), -60.0F, ActionPack.Turn.EASY);
        if (this.bot.actions.facing(20.0F) && !this.bot.actions.isRunning(ActionPack.Type.USE)) {
            this.bot.actions.start(ActionPack.Type.USE, ActionPack.Action.continuous());
        }
        return Status.RUNNING;
    }

    @Override
    public String describe() {
        return "eating";
    }
}
