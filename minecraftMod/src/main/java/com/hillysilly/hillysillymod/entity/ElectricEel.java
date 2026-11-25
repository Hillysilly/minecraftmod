package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.dimension.DeepSea;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomSwimmingGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.pathfinder.PathType;

import java.util.List;

/**
 * A thin length of muscle with a grudge and a current.
 *
 * <p>Its whole idea is that water conducts. A bite is not just a bite: the
 * charge it lets go arcs on through the water to everything else nearby, at
 * about half strength, so a shoal of anything - or a player with their pets, or
 * two players - takes the hit together. Standing apart is the counter, which is
 * an odd thing to have to think about underwater and is the point.
 *
 * <p>Nothing conducts through air. An eel out of the water, or a target that
 * has got itself clear of it, arcs to nobody - the bite lands and stops there.
 */
public class ElectricEel extends Monster {
    /** How far the charge carries through water, in blocks. */
    private static final double ARC_RANGE = 4.5;

    /** What share of the bite each thing the arc reaches takes. */
    private static final float ARC_SHARE = 0.5F;

    public ElectricEel(EntityType<? extends ElectricEel> type, Level level) {
        super(type, level);
        this.setPathfindingMalus(PathType.WATER, 0.0F);
        this.moveControl = new SmoothSwimmingMoveControl<>(this, 90, 15, 0.08F, 0.2F, false);
        this.lookControl = new SmoothSwimmingLookControl(this, 15);
        this.xpReward = 8;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, 18.0)
            .add(Attributes.ATTACK_DAMAGE, 4.0)
            .add(Attributes.MOVEMENT_SPEED, 1.3)
            .add(Attributes.FOLLOW_RANGE, 20.0);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.4, true));
        this.goalSelector.addGoal(4, new RandomSwimmingGoal(this, 1.0, 14));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 10.0F));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this, ElectricEel.class));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new WaterBoundPathNavigation(this, level);
    }

    /**
     * Bite, then let the current find everything else in the water.
     * <p>
     * The arc is deliberately not a second attack roll on the same target: it
     * skips whatever was bitten and spends itself on its neighbours, so the
     * danger of an eel is never the one it has hold of.
     */
    @Override
    public boolean doHurtTarget(ServerLevel level, net.minecraft.world.entity.Entity target) {
        boolean hit = super.doHurtTarget(level, target);
        if (hit && this.isInWater()) {
            this.discharge(level, target);
        }
        return hit;
    }

    private void discharge(ServerLevel level, net.minecraft.world.entity.Entity bitten) {
        float arc = (float) this.getAttributeValue(Attributes.ATTACK_DAMAGE) * ARC_SHARE;

        List<LivingEntity> conducting = level.getEntitiesOfClass(LivingEntity.class,
            this.getBoundingBox().inflate(ARC_RANGE),
            other -> other != this && other != bitten
                && !(other instanceof ElectricEel)
                // the water is the wire: anything out of it is out of circuit
                && other.isInWater());

        for (LivingEntity other : conducting) {
            other.hurtServer(level, this.damageSources().indirectMagic(this, this), arc);
            spark(level, other);
        }

        spark(level, bitten);
        level.playSound(null, this, SoundEvents.COPPER_BULB_TURN_ON, SoundSource.HOSTILE,
            0.9F, 1.6F + this.random.nextFloat() * 0.3F);
    }

    private static void spark(ServerLevel level, net.minecraft.world.entity.Entity at) {
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
            at.getX(), at.getY(0.6), at.getZ(), 10, 0.3, 0.4, 0.3, 0.05);
    }

    // ------------------------------------------------------------------
    // living in water
    // ------------------------------------------------------------------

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

    /**
     * In water, like every vanilla water mob. The default refuses any natural
     * spawn whose box touches liquid, and without this the spawner vetoed
     * every one of these - silently, since the spawn rule itself passed.
     */
    @Override
    public boolean checkSpawnObstruction(LevelReader level) {
        return level.isUnobstructed(this);
    }

    public static boolean checkSpawnRules(EntityType<ElectricEel> type, LevelAccessor level,
                                          EntitySpawnReason reason, BlockPos pos,
                                          RandomSource random) {
        return level instanceof ServerLevelAccessor server
            && server.getLevel().dimension() == DeepSea.LEVEL
            && level.getDifficulty() != Difficulty.PEACEFUL
            && level.getFluidState(pos).is(FluidTags.WATER);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.COPPER_BULB_HIT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.GUARDIAN_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.GUARDIAN_DEATH;
    }

    /** Whether the client should be swimming it along - see the model. */
    public boolean isMoving() {
        return this.getDeltaMovement().horizontalDistanceSqr() > 1.0E-6;
    }
}
