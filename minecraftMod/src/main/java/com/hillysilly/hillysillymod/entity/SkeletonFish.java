package com.hillysilly.hillysillymod.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.Level;

/**
 * The small one. See {@link BoneSwimmer}.
 *
 * <p>Fast, fragile and in numbers, which makes it the one of the three that a
 * player can actually learn on: four hearts a bite is survivable once, and the
 * lesson it teaches - that nothing in this biome breaks off - is the lesson
 * the whale collects on.
 */
public class SkeletonFish extends BoneSwimmer {
    public SkeletonFish(EntityType<? extends SkeletonFish> type, Level level) {
        super(type, level);
        this.xpReward = 5;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return skeletonAttributes(10.0, 8.0, 1.5, 20.0);
    }

    @Override
    public int getMaxSpawnClusterSize() {
        return 5;
    }
}
