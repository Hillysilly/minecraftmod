package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.dimension.DeepSea;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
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
import org.jspecify.annotations.Nullable;

/**
 * A serpent that lives in the Deep Sea and objects to visitors.
 *
 * <p>Built the way vanilla builds a guardian - a {@link Monster} that swims
 * rather than walks - so it inherits the hostile targeting and difficulty rules
 * for free and only has to replace how it moves. The smooth swimming controls
 * are the dolphin's, which is what gives it a long lazy arc instead of the
 * step-turn-step of a land mob; it is the movement, more than the model, that
 * makes it read as a sea creature.
 *
 * <p>It is not registered to any overworld biome: {@link #checkSpawnRules}
 * refuses anywhere but the dimension the Deep Sea Key opens, which until now had
 * nothing in it at all.
 */
public class SeaDragon extends Monster {
    /** How far it will come looking for you. */
    private static final double FOLLOW_RANGE = 32.0;

    public SeaDragon(EntityType<? extends SeaDragon> type, Level level) {
        super(type, level);
        this.xpReward = 20;
        // water is not an obstacle to path through, it is the floor
        this.setPathfindingMalus(PathType.WATER, 0.0F);
        this.moveControl = new SmoothSwimmingMoveControl<>(this, 100, 14, 0.09F, 0.28F, false);
        this.lookControl = new SmoothSwimmingLookControl(this, 12);
    }

    /**
     * Whether it has something in front of it, published so the jaw can open.
     * <p>
     * The renderer used to work this out from getTarget(), which is server-only
     * - so the jaw was shut in every frame anyone ever saw.
     */
    private static final EntityDataAccessor<Boolean> DATA_HUNTING =
        SynchedEntityData.defineId(SeaDragon.class, EntityDataSerializers.BOOLEAN);

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_HUNTING, false);
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        this.entityData.set(DATA_HUNTING, this.getTarget() != null);
    }

    /** True while it is bearing down on something - the jaw opens. */
    public boolean isHunting() {
        return this.entityData.get(DATA_HUNTING);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, BASE_HEALTH)
            .add(Attributes.ATTACK_DAMAGE, 9.0)
            .add(Attributes.ATTACK_KNOCKBACK, 1.5)
            .add(Attributes.MOVEMENT_SPEED, 1.8)
            .add(Attributes.KNOCKBACK_RESISTANCE, 0.6)
            .add(Attributes.FOLLOW_RANGE, FOLLOW_RANGE);
    }

    @Override
    protected void registerGoals() {
        // it runs a target down rather than following it about
        this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.45, true));
        this.goalSelector.addGoal(4, new RandomSwimmingGoal(this, 1.1, 12));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 16.0F));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this, SeaDragon.class));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new WaterBoundPathNavigation(this, level);
    }

    // ------------------------------------------------------------------
    // size
    // ------------------------------------------------------------------

    /** The largest a dragon gets, as a multiple of the smallest. */
    public static final float MAX_SIZE = 3.0F;

    /** The health a dragon of size 1 has; bigger ones get proportionally more. */
    private static final double BASE_HEALTH = 70.0;

    /**
     * Roll a size, and the health that comes with it.
     * <p>
     * Vanilla's {@code minecraft:scale} attribute does all the work: it is
     * syncable, so the client draws the animal at that size without being told
     * anything else, and {@code LivingEntity} feeds it through
     * {@code getDefaultDimensions(pose).scale(getScale())}, so the hitbox grows
     * with the model rather than leaving a four-block serpent you can only hit
     * in the middle. It also saves with the entity's other attributes, so a
     * dragon is the same size next time you meet it.
     * <p>
     * The roll is squared, which makes small dragons the common case and a
     * full-sized one something you remember. Health follows size linearly -
     * three times the dragon is three times the health, not twenty-seven times
     * it, which is what scaling by volume would have given.
     */
    @Override
    public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level,
                                                  DifficultyInstance difficulty,
                                                  EntitySpawnReason reason,
                                                  @Nullable SpawnGroupData group) {
        float roll = this.random.nextFloat();
        this.setSize(1.0F + (MAX_SIZE - 1.0F) * roll * roll);
        return super.finalizeSpawn(level, difficulty, reason, group);
    }

    /**
     * Set this dragon's size and give it the health to match, filled up.
     * <p>
     * Public so a spawn egg, a command or a test can make one of a chosen size
     * rather than waiting for the dice to produce one.
     */
    public void setSize(float size) {
        float clamped = Mth.clamp(size, 1.0F, MAX_SIZE);
        AttributeInstance scale = this.getAttribute(Attributes.SCALE);
        AttributeInstance health = this.getAttribute(Attributes.MAX_HEALTH);
        if (scale == null || health == null) {
            return;
        }
        scale.setBaseValue(clamped);
        health.setBaseValue(BASE_HEALTH * clamped);
        this.setHealth(this.getMaxHealth());
    }

    /** How many times the smallest size this one is, 1 to {@link #MAX_SIZE}. */
    public float size() {
        return this.getScale();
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
        return false;       // it swims the current, it is not carried by it
    }

    @Override
    public boolean checkSpawnObstruction(LevelReader level) {
        return level.isUnobstructed(this);
    }

    /**
     * Only in the Deep Sea, and only in water.
     * <p>
     * The biome modifier that offers this mob to the game names a vanilla ocean
     * biome, because that is the biome the Deep Sea is made of - and the same
     * biome exists in the overworld. The dimension check is what keeps the
     * dragon on its own side of the key.
     */
    public static boolean checkSpawnRules(EntityType<SeaDragon> type, LevelAccessor level,
                                          EntitySpawnReason reason, BlockPos pos,
                                          RandomSource random) {
        return level instanceof ServerLevelAccessor server
            && server.getLevel().dimension() == DeepSea.LEVEL
            && level.getDifficulty() != Difficulty.PEACEFUL
            && level.getFluidState(pos).is(FluidTags.WATER);
    }

    // ------------------------------------------------------------------
    // noises
    // ------------------------------------------------------------------
    //
    // No sounds of its own: a mod that ships none can still borrow, and the
    // guardian's are already the sound of something large and unfriendly
    // moving through water.

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.GUARDIAN_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(net.minecraft.world.damagesource.DamageSource source) {
        return SoundEvents.GUARDIAN_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.GUARDIAN_DEATH;
    }

    @Override
    public int getMaxAirSupply() {
        return 4800;
    }

    /** Whether the client should be swimming it along - see the model. */
    public boolean isMoving() {
        return this.getDeltaMovement().horizontalDistanceSqr() > 1.0E-6
            || this.getTarget() != null;
    }
}
