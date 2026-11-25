package com.hillysilly.hillysillymod.reef;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/**
 * Five arms and no hurry.
 *
 * <p>It crawls the floor rather than swimming: a starfish that drifted about
 * would read as a jellyfish. Slow enough that watching one for the two hundred
 * ticks it takes to settle is a choice rather than an accident.
 */
public class Starfish extends ReefCreature {
    public Starfish(EntityType<? extends Starfish> type, Level level) {
        super(type, level);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new RandomStrollGoal(this, 0.4D, 40));
        this.goalSelector.addGoal(2, new LookAtPlayerGoal(this, Player.class, 6.0F));
    }

    @Override
    protected ReefKind kind() {
        return ReefKind.STARFISH;
    }
}
