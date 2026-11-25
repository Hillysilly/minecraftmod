package com.hillysilly.hillysillymod.reef;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.level.Level;

/**
 * Mostly a shell, and worth opening.
 *
 * <p>It shuffles rather than strolls - a clam that walked briskly would be a
 * different animal - and what it is actually for is the pearl in its loot
 * table. It is the only thing in the reef that pays for being disturbed.
 */
public class Clam extends ReefCreature {
    public Clam(EntityType<? extends Clam> type, Level level) {
        super(type, level);
    }

    @Override
    protected void registerGoals() {
        // slower and rarer than the starfish's: a clam is barely mobile
        this.goalSelector.addGoal(1, new RandomStrollGoal(this, 0.25D, 120));
    }

    @Override
    protected ReefKind kind() {
        return ReefKind.CLAM;
    }
}
