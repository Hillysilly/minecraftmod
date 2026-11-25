package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.dimension.DeepSea;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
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
 * A hazard rather than an enemy.
 *
 * <p>It has no target, no path and no opinion about you. It rises and sinks on
 * a slow clock, drifts where the water takes it, and stings whatever touches
 * it. You do not fight one, you route around it, and the cost of not noticing
 * is a face full of poison in a place where you cannot see far.
 *
 * <p>That makes it the cheapest thing in the mod by a wide margin. Pathfinding
 * is what makes mobs expensive and this one never asks for a path: it sets its
 * own drift from a sine wave each tick and is otherwise inert. A field of them
 * costs about what a field of armour stands would, which is the whole reason a
 * hazard is worth having as a category - see the sea floor notes in the log.
 */
public class Jellyfish extends PathfinderMob {
    /** How long the sting lasts, in ticks. */
    private static final int STING_TICKS = 100;
    private static final float STING_DAMAGE = 2.0F;

    /** How hard it drifts, and how fast the drift turns over. */
    private static final double DRIFT = 0.012;
    private static final float PULSE_RATE = 0.06F;

    /** Ticks between stings, so brushing past costs one hit and not thirty. */
    private static final int STING_COOLDOWN = 20;

    private int stingCooldown;

    public Jellyfish(EntityType<? extends Jellyfish> type, Level level) {
        super(type, level);
        this.setPathfindingMalus(PathType.WATER, 0.0F);
        // It hangs in the water rather than sinking through it. Set once here
        // rather than overridden, so the client is told the same thing.
        this.setNoGravity(true);
        this.xpReward = 2;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
            .add(Attributes.MAX_HEALTH, 8.0)
            .add(Attributes.MOVEMENT_SPEED, 0.2);
    }

    /**
     * No goals at all.
     * <p>
     * Not an oversight. An empty goal selector is the point of this animal and
     * the reason a great many of them are affordable: every other mob in the
     * mod spends most of its tick budget inside a path request.
     */
    @Override
    protected void registerGoals() {
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new WaterBoundPathNavigation(this, level);
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (this.level().isClientSide()) {
            return;
        }
        // Rise and sink on its own clock, with a lazy sideways wander laid over
        // the top. Nothing here reads the world, which is why it is cheap. The
        // entity id is folded into the phase so a cluster does not pulse as one.
        float clock = this.tickCount * PULSE_RATE;
        double lift = Mth.sin(clock) * DRIFT;
        double wanderX = Mth.cos(clock * 0.31F + this.getId()) * DRIFT * 0.6;
        double wanderZ = Mth.sin(clock * 0.27F + this.getId()) * DRIFT * 0.6;
        this.setDeltaMovement(this.getDeltaMovement()
            .add(wanderX, lift, wanderZ).scale(0.92));

        if (this.stingCooldown > 0) {
            this.stingCooldown--;
        }
    }

    /**
     * Sting whatever walked into it.
     * <p>
     * On contact rather than on attack, because it has no attack. A thing that
     * hurts you for touching it is a different category from one that comes to
     * hurt you, and the difference is the entire design: it never chases, so
     * the damage is always something you walked into.
     */
    @Override
    public void playerTouch(Player player) {
        if (this.stingCooldown > 0 || !(this.level() instanceof ServerLevel level)) {
            return;
        }
        this.stingCooldown = STING_COOLDOWN;
        player.hurtServer(level, this.damageSources().mobAttack(this), STING_DAMAGE);
        player.addEffect(new MobEffectInstance(
            MobEffects.POISON, STING_TICKS, 0, false, true, true), this);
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

    public static boolean checkSpawnRules(EntityType<Jellyfish> type, LevelAccessor level,
                                          EntitySpawnReason reason, BlockPos pos,
                                          RandomSource random) {
        return level instanceof ServerLevelAccessor server
            && server.getLevel().dimension() == DeepSea.LEVEL
            && level.getFluidState(pos).is(FluidTags.WATER);
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.SLIME_HURT_SMALL;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.SLIME_DEATH_SMALL;
    }
}
