package com.hillysilly.hillysillymod.entity;

import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraftforge.entity.PartEntity;
import org.jspecify.annotations.Nullable;

/**
 * One of the hitboxes strung along a skeleton whale - see
 * {@link SkeletonWhale} for where each one sits and why the animal needs them.
 *
 * <p>Vanilla's {@code EnderDragonPart}, for the same reason and in the same
 * shape: a box the game can pick and hit that has no life of its own. It is
 * never saved and never sent - the whale builds its parts when it is built, on
 * both sides, and moves them every tick - and a hit on any of them is a hit on
 * the whale.
 */
public class WhalePart extends PartEntity<SkeletonWhale> {
    private final EntityDimensions size;

    WhalePart(final SkeletonWhale whale, final float width, final float height) {
        super(whale);
        this.size = EntityDimensions.scalable(width, height);
        this.refreshDimensions();
    }

    @Override
    protected void defineSynchedData(final SynchedEntityData.Builder entityData) {
    }

    @Override
    protected void readAdditionalSaveData(final ValueInput input) {
    }

    @Override
    protected void addAdditionalSaveData(final ValueOutput output) {
    }

    @Override
    public boolean isPickable() {
        return true;
    }

    @Override
    public @Nullable ItemStack getPickResult() {
        return this.getParent().getPickResult();
    }

    /** Anything that lands on a part lands on the whale. */
    @Override
    public final boolean hurtServer(final ServerLevel level, final DamageSource source,
                                    final float damage) {
        return !this.isInvulnerableToBase(source)
            && this.getParent().hurtServer(level, source, damage);
    }

    /** So the whale's own parts never count as something other than the whale. */
    @Override
    public boolean is(final Entity other) {
        return this == other || this.getParent() == other;
    }

    @Override
    public EntityDimensions getDimensions(final Pose pose) {
        return this.size;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }
}
