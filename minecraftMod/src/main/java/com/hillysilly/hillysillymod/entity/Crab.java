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
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.RandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Small, sideways, and in numbers.
 *
 * <p>Three things make it a crab rather than a small hostile mob. It **walks
 * sideways** - the model is turned a quarter circle against the direction of
 * travel, which is the single clearest read of "crab" there is and costs one
 * line of animation. It **pinches**: a hit slows you rather than hurting you
 * much, so a group of them locks you in place while something larger arrives.
 * And it **knows when it is losing** - past a quarter health it stops fighting
 * and scuttles, which is what a real one does and what makes a swarm of them
 * feel like animals instead of a wave.
 *
 * <p>They spawn in groups. One crab is a nuisance; four crabs and a shark is a
 * problem, and the Deep Sea now has both.
 */
public class Crab extends Monster {
    /** How long the pinch holds you, in ticks. */
    private static final int PINCH_TICKS = 60;

    /**
     * Whether it currently has something it wants to pinch.
     * <p>
     * Synched for the model: the raised claws are the only warning the player
     * gets that a crab has decided on them, and reading getTarget() on the
     * client - which is what this used to do - always answers no.
     */
    private static final EntityDataAccessor<Boolean> DATA_ANGRY =
        SynchedEntityData.defineId(Crab.class, EntityDataSerializers.BOOLEAN);

    /** Below this share of its health it gives up and runs. */
    private static final float FLEE_THRESHOLD = 0.25F;

    public Crab(EntityType<? extends Crab> type, Level level) {
        super(type, level);
        this.setPathfindingMalus(PathType.WATER, 0.0F);
        this.xpReward = 4;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, 14.0)
            .add(Attributes.ATTACK_DAMAGE, 3.0)
            .add(Attributes.MOVEMENT_SPEED, 0.9)
            .add(Attributes.KNOCKBACK_RESISTANCE, 0.4)
            .add(Attributes.FOLLOW_RANGE, 16.0);
    }

    @Override
    protected void registerGoals() {
        // Running away outranks fighting, so a hurt crab drops what it is doing.
        this.goalSelector.addGoal(0, new ScuttleAwayGoal(this));
        this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, true));
        this.goalSelector.addGoal(5, new RandomStrollGoal(this, 0.8));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this, Crab.class).setAlertOthers());
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    /** A pinch holds more than it hurts. */
    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        boolean hit = super.doHurtTarget(level, target);
        if (hit && target instanceof LivingEntity living) {
            living.addEffect(new MobEffectInstance(
                MobEffects.SLOWNESS, PINCH_TICKS, 1, false, true, true), this);
        }
        return hit;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_ANGRY, false);
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        this.entityData.set(DATA_ANGRY, this.getTarget() != null);
    }

    /** True while it has picked someone out. Drives the claws. */
    public boolean isAngry() {
        return this.entityData.get(DATA_ANGRY);
    }

    /**
     * True while it is running rather than fighting.
     * <p>
     * Health is replicated and the anger flag now is too, so this answers the
     * same on both sides - which it has to, because the goal below reads it on
     * the server and the model reads it on the client.
     */
    public boolean isFleeing() {
        return this.getHealth() < this.getMaxHealth() * FLEE_THRESHOLD
            && this.isAngry();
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

    /**
     * On the seabed, under water. The default refuses any natural spawn whose
     * box touches liquid, and without this the spawner vetoed every one of
     * these - silently, since the spawn rule itself passed.
     */
    @Override
    public boolean checkSpawnObstruction(LevelReader level) {
        return level.isUnobstructed(this);
    }

    public static boolean checkSpawnRules(EntityType<Crab> type, LevelAccessor level,
                                          EntitySpawnReason reason, BlockPos pos,
                                          RandomSource random) {
        return level instanceof ServerLevelAccessor server
            && server.getLevel().dimension() == DeepSea.LEVEL
            && level.getDifficulty() != Difficulty.PEACEFUL
            && level.getFluidState(pos).is(FluidTags.WATER);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.TURTLE_AMBIENT_LAND;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.TURTLE_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.TURTLE_DEATH;
    }

    /**
     * Past a quarter health, stop fighting and get away from whatever did it.
     *
     * <p>Written rather than reused: {@code AvoidEntityGoal} avoids a *type* of
     * entity on sight, which would have the crab fleeing every player it ever
     * saw. What is wanted is much narrower - flee the thing currently beating
     * you, and only once it is going badly.
     */
    private static class ScuttleAwayGoal extends Goal {
        private static final double SPEED = 1.5;
        private static final int DISTANCE = 12;

        private final Crab crab;
        private Vec3 refuge;

        ScuttleAwayGoal(Crab crab) {
            this.crab = crab;
            this.setFlags(EnumSet.of(Goal.Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (!this.crab.isFleeing()) {
                return false;
            }
            LivingEntity threat = this.crab.getTarget();
            if (threat == null) {
                return false;
            }
            this.refuge = DefaultRandomPos.getPosAway(this.crab, DISTANCE, 7,
                threat.position());
            return this.refuge != null;
        }

        @Override
        public boolean canContinueToUse() {
            return this.crab.isFleeing() && !this.crab.getNavigation().isDone();
        }

        @Override
        public void start() {
            this.crab.getNavigation().moveTo(this.refuge.x, this.refuge.y, this.refuge.z, SPEED);
        }

        @Override
        public void stop() {
            this.refuge = null;
        }
    }
}
