package com.hillysilly.hillysillymod.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.Level;

/**
 * The smaller of the two. See {@link StoneGolem}.
 *
 * <p>Two hundred health - twice an iron golem's - a hit in the iron golem's
 * range, and the same refusal to be pushed around. What is different is that it does
 * not defend anything - it hunts - and that it is hunched, which is the only
 * cue a player gets before the first swing.
 */
public class RockGolem extends StoneGolem {
    public RockGolem(EntityType<? extends RockGolem> type, Level level) {
        super(type, level);
        this.xpReward = 15;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return golemAttributes(200.0, 13.0, 0.24, 1.0);
    }
}
