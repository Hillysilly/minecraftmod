package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.dimension.DeepSea;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.pathfinder.PathType;

/**
 * The things the vent field builds out of itself.
 *
 * <p>An iron golem inverted: the same weight of hit and the same patience, on
 * something that wants you dead. The plan asks for iron-golem stats with a
 * hunch, and the hunch is not cosmetic - it is what tells a player at thirty
 * blocks that the boulder ahead of them is standing up.
 *
 * <p>Two of them, and the difference is size and what is showing through the
 * cracks. See {@link RockGolem} and {@link LavaGolem}.
 *
 * <p>They walk rather than swim. That is the point of putting them in the vent
 * fields: a player who has learned that everything in this dimension comes at
 * them through open water meets the first thing that only ever comes along the
 * floor, and swimming up is the counter - until it notices that swimming up is
 * also swimming into the chimneys.
 */
public abstract class StoneGolem extends Monster {
    /** How long a swing takes, in ticks. Vanilla's golem number. */
    private static final int SWING_TICKS = 10;

    /** The entity event a swing is announced with, as the iron golem does it. */
    private static final byte SWING_EVENT = 4;

    private int attackAnimationTick;

    protected StoneGolem(EntityType<? extends StoneGolem> type, Level level) {
        super(type, level);
        // Water costs it nothing to path through: the whole seafloor is
        // underwater, and the default malus would have it refuse to move.
        this.setPathfindingMalus(PathType.WATER, 0.0F);
    }

    public static AttributeSupplier.Builder golemAttributes(
            double health, double damage, double speed, double knockbackResistance) {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, health)
            .add(Attributes.ATTACK_DAMAGE, damage)
            .add(Attributes.MOVEMENT_SPEED, speed)
            .add(Attributes.KNOCKBACK_RESISTANCE, knockbackResistance)
            .add(Attributes.FOLLOW_RANGE, 24.0)
            // It walks up its own rubble without needing to jump.
            .add(Attributes.STEP_HEIGHT, 1.0);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.0, true));
        this.goalSelector.addGoal(5, new RandomStrollGoal(this, 0.7));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 10.0F));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this, StoneGolem.class));
        this.targetSelector.addGoal(2,
            new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        this.attackAnimationTick = SWING_TICKS;
        level.broadcastEntityEvent(this, SWING_EVENT);
        return super.doHurtTarget(level, target);
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == SWING_EVENT) {
            this.attackAnimationTick = SWING_TICKS;
        } else {
            super.handleEntityEvent(id);
        }
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (this.attackAnimationTick > 0) {
            this.attackAnimationTick--;
        }
    }

    /** Ticks left in the current swing, counting down. Zero means idle. */
    public int attackAnimationTick() {
        return this.attackAnimationTick;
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

    /** Rock does not burn, and half of what it stands on is on fire. */
    @Override
    public boolean fireImmune() {
        return true;
    }

    /**
     * On the seabed, under water. The default refuses any natural spawn whose
     * box touches liquid, and without this the spawner vetoed every one of
     * these - silently, since the spawn rule itself passed.
     */
    @Override
    public boolean checkSpawnObstruction(LevelReader level) {
        return level.isUnobstructed(this);
    }

    public static boolean checkSpawnRules(EntityType<? extends StoneGolem> type,
                                          LevelAccessor level, EntitySpawnReason reason,
                                          BlockPos pos, RandomSource random) {
        return level instanceof ServerLevelAccessor server
            && server.getLevel().dimension() == DeepSea.LEVEL
            && level.getDifficulty() != Difficulty.PEACEFUL
            && level.getFluidState(pos).is(FluidTags.WATER);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.IRON_GOLEM_STEP;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.IRON_GOLEM_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.IRON_GOLEM_DEATH;
    }
}
