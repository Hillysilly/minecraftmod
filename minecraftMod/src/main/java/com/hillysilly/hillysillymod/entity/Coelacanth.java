package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.dimension.DeepSea;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomSwimmingGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;

/**
 * Something in the Deep Sea that is not trying to kill you.
 *
 * <p>Until now everything down there was a threat, and a place where every
 * silhouette is hostile stops being frightening surprisingly quickly - if every
 * shape in the dark is a monster, no shape in the dark is a question. This is
 * the answer to that: a large, slow, entirely harmless fish that keeps its
 * distance and has nothing to offer but the half second you spend working out
 * what it is.
 *
 * <p>It is also the one mob here with no combat code at all. No attack
 * attribute, no target goals, no damage handling - the whole class is a swim
 * loop and a flinch. That is deliberate: it belongs to the same family as the
 * jellyfish, cheap enough to place in numbers, and between them they are what
 * would make a populated sea floor affordable.
 */
public class Coelacanth extends PathfinderMob {
    public Coelacanth(EntityType<? extends Coelacanth> type, Level level) {
        super(type, level);
        this.setPathfindingMalus(PathType.WATER, 0.0F);
        this.moveControl = new SmoothSwimmingMoveControl<>(this, 85, 10, 0.02F, 0.1F, false);
        this.lookControl = new SmoothSwimmingLookControl(this, 10);
        this.xpReward = 1;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
            .add(Attributes.MAX_HEALTH, 10.0)
            // Slow even for a passive fish. It is a living fossil; it has had a
            // very long time to decide that hurrying is not for it.
            .add(Attributes.MOVEMENT_SPEED, 0.6)
            .add(Attributes.FOLLOW_RANGE, 12.0);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new PanicGoal(this, 1.4));
        // Keeps its distance without ever becoming hostile about it: it backs
        // off at eight blocks and forgets you the moment you stop closing.
        this.goalSelector.addGoal(2, new AvoidEntityGoal<>(
            this, Player.class, 8.0F, 1.2, 1.4, EntitySelector.NO_SPECTATORS));
        this.goalSelector.addGoal(4, new RandomSwimmingGoal(this, 1.0, 30));
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new WaterBoundPathNavigation(this, level);
    }

    @Override
    public boolean canBreatheUnderwater() {
        return true;
    }

    @Override
    public boolean isPushedByFluid() {
        return false;
    }

    @Override
    public int getMaxAirSupply() {
        return 4800;
    }

    @Override
    public int getMaxSpawnClusterSize() {
        return 4;
    }

    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
    }

    /**
     * In water, like every vanilla water mob. The default refuses any natural
     * spawn whose box touches liquid, and without this the spawner vetoed
     * every one of these - silently, since the spawn rule itself passed.
     */
    @Override
    public boolean checkSpawnObstruction(LevelReader level) {
        return level.isUnobstructed(this);
    }

    public static boolean checkSpawnRules(EntityType<Coelacanth> type, LevelAccessor level,
                                          EntitySpawnReason reason, BlockPos pos,
                                          RandomSource random) {
        // No difficulty check, unlike everything else down there: peaceful mode
        // removes the monsters, and this is exactly what should be left behind.
        return level instanceof ServerLevelAccessor server
            && server.getLevel().dimension() == DeepSea.LEVEL
            && level.getFluidState(pos).is(FluidTags.WATER);
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.SALMON_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.SALMON_DEATH;
    }

    /** Whether the client should be swimming it along - see the model. */
    public boolean isMoving() {
        return this.getDeltaMovement().horizontalDistanceSqr() > 1.0E-6;
    }
}
