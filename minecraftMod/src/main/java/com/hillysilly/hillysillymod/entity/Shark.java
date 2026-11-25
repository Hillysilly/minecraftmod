package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.dimension.DeepSea;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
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

/**
 * It can tell when you are hurt, and that is the whole animal.
 *
 * <p>A shark at full attention is not much worse than anything else down there.
 * A shark that has decided you are wounded is a different problem: below half
 * health it comes faster and bites harder, and it will cross a room to reach
 * someone bleeding rather than take the nearer, healthier target. The fight
 * therefore has a cliff in the middle of it - the moment you drop below half,
 * the thing you were handling comfortably changes gear.
 *
 * <p>Which makes it the opposite of the sea dragon as a threat. A dragon is a
 * flat wall of damage you either out-heal or do not; a shark is an animal that
 * is watching your health bar and waiting.
 */
public class Shark extends Monster {
    /** Below this share of its health, a target is prey rather than a problem. */
    private static final float BLOOD_THRESHOLD = 0.5F;

    /** What being prey is worth to a shark, on damage and on speed. */
    private static final float FRENZY_DAMAGE = 1.6F;
    private static final double FRENZY_SPEED = 1.35;

    public Shark(EntityType<? extends Shark> type, Level level) {
        super(type, level);
        this.setPathfindingMalus(PathType.WATER, 0.0F);
        this.moveControl = new SmoothSwimmingMoveControl<>(this, 85, 12, 0.08F, 0.25F, false);
        this.lookControl = new SmoothSwimmingLookControl(this, 12);
        this.xpReward = 12;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, 40.0)
            .add(Attributes.ATTACK_DAMAGE, 7.0)
            .add(Attributes.MOVEMENT_SPEED, 1.5)
            .add(Attributes.FOLLOW_RANGE, 32.0);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.2, true));
        this.goalSelector.addGoal(4, new RandomSwimmingGoal(this, 1.0, 16));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 16.0F));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        // Wounded first. The predicate is what makes a shark a shark: given the
        // choice it goes for whoever is already bleeding, not whoever is nearest.
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(
            this, Player.class, 10, true, false,
            (target, level) -> isBleeding(target)));
        this.targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(
            this, Player.class, true));
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new WaterBoundPathNavigation(this, level);
    }

    /**
     * Whether it is closing on something wounded, published to the client.
     * <p>
     * It has to be synched rather than derived. The frenzy depends on the
     * target, targets live only on the server, and a renderer that asks a
     * client entity for one is told there is none - so the faster tail stroke
     * this flag drives never once played.
     */
    private static final EntityDataAccessor<Boolean> DATA_FRENZIED =
        SynchedEntityData.defineId(Shark.class, EntityDataSerializers.BOOLEAN);

    /** Whether this thing has lost enough blood to be interesting. */
    private static boolean isBleeding(LivingEntity target) {
        return target.getHealth() < target.getMaxHealth() * BLOOD_THRESHOLD;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_FRENZIED, false);
    }

    /** True while it is closing on something wounded - see the model. */
    public boolean isFrenzied() {
        return this.entityData.get(DATA_FRENZIED);
    }

    /**
     * Faster after wounded prey.
     * <p>
     * Applied as a speed multiplier on the move control rather than an
     * attribute modifier: it flips on and off with the target's health many
     * times in a fight, and a transient modifier added and removed that often
     * is a lot of bookkeeping for a number that can simply be multiplied.
     */
    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);

        // Republish the frenzy every tick. It is the one thing about this mob
        // the client cannot work out for itself, and the tail stroke needs it.
        LivingEntity target = this.getTarget();
        this.entityData.set(DATA_FRENZIED,
            target != null && target.isAlive() && isBleeding(target));

        if (this.isFrenzied()) {
            this.setSpeed((float) (this.getSpeed() * FRENZY_SPEED));
        }
    }

    /** And it bites harder once it has tasted something. */
    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        boolean frenzied = target instanceof LivingEntity living && isBleeding(living);
        if (!frenzied) {
            return super.doHurtTarget(level, target);
        }
        var damage = this.getAttribute(Attributes.ATTACK_DAMAGE);
        if (damage == null) {
            return super.doHurtTarget(level, target);
        }
        double base = damage.getBaseValue();
        damage.setBaseValue(base * FRENZY_DAMAGE);
        try {
            return super.doHurtTarget(level, target);
        } finally {
            damage.setBaseValue(base);
        }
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

    public static boolean checkSpawnRules(EntityType<Shark> type, LevelAccessor level,
                                          EntitySpawnReason reason, BlockPos pos,
                                          RandomSource random) {
        return level instanceof ServerLevelAccessor server
            && server.getLevel().dimension() == DeepSea.LEVEL
            && level.getDifficulty() != Difficulty.PEACEFUL
            && level.getFluidState(pos).is(FluidTags.WATER);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        // Nothing. A dolphin chirps; a shark announces itself not at all, which
        // suits an animal whose whole design is closing on the wounded before
        // they have noticed. Silence is also the only honest option - vanilla
        // has no shark, and every borrowed voice sounded like another animal.
        return null;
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
