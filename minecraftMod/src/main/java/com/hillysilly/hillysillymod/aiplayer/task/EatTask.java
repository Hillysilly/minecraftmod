package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import com.hillysilly.hillysillymod.fakeplayer.ActionPack;
import net.minecraft.world.item.Items;

/** Eats until it is full or out of food. */
public final class EatTask extends Task {
    private static final int LIMIT = 400;

    private int ticks;

    private boolean ordered;

    public EatTask(AiPlayer bot) {
        super(bot);
    }

    /** Told to eat, it eats rotten flesh too if there is nothing else, which it keeps for need when it is up to itself. */
    EatTask ordered() {
        this.ordered = true;
        return this;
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
        if (slot < 0 && this.ordered) {
            slot = Kit.find(this.bot, stack -> stack.is(Items.ROTTEN_FLESH));
        }
        if (slot < 0) {
            return this.ticks > 1 ? this.done("ate all its food") : this.failed(Kit.find(this.bot, stack -> stack.is(Items.CHICKEN)) >= 0
                ? "it has only raw chicken, which can poison it: smelt it first (a furnace takes 8 cobblestone), or use_item chicken if it is starving"
                : "it has no food");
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
