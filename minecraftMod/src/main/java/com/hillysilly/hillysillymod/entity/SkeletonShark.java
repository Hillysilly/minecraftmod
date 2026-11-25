package com.hillysilly.hillysillymod.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.Level;

/**
 * The middle one. See {@link BoneSwimmer}.
 *
 * <p>Deliberately worse than the living {@link Shark} in every way except the
 * two that matter: it hits about twice as hard and it does not lose interest.
 * The living one hunts what is already bleeding and gives up when that stops
 * being true; this one simply arrives.
 */
public class SkeletonShark extends BoneSwimmer {
    public SkeletonShark(EntityType<? extends SkeletonShark> type, Level level) {
        super(type, level);
        this.xpReward = 12;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return skeletonAttributes(40.0, 14.0, 1.25, 28.0);
    }
}
