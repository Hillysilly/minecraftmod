package com.hillysilly.hillysillymod.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.Level;

/**
 * The larger of the two, with the vent still burning inside it. See
 * {@link StoneGolem}.
 *
 * <p>Bigger, slower and considerably harder to stop. Nothing about it is on
 * fire in the mechanical sense, and that is not an omission: an entity in
 * water has its fire ticks cleared on the tick it gets them, so setting a
 * swimming player alight would be a move that visibly does nothing. What the
 * magma is for is the read - it is how a player tells this from a
 * {@link RockGolem} across a vent field, in time to decide.
 */
public class LavaGolem extends StoneGolem {
    public LavaGolem(EntityType<? extends LavaGolem> type, Level level) {
        super(type, level);
        this.xpReward = 30;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return golemAttributes(300.0, 18.0, 0.21, 1.0);
    }
}
