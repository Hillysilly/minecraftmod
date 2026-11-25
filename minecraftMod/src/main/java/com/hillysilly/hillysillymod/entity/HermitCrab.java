package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.dimension.DeepSea;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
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
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * A fight against a timer rather than against a health bar.
 *
 * <p>It carries a shell it can disappear into, and while it is in there nothing
 * you do lands - swings, arrows, tridents, all of it turns aside. The moment it
 * takes a hit it withdraws, and it stays withdrawn for {@link #SHELTER_TICKS}
 * before it has to come out and try again. So the damage you can put into one
 * is fixed by the clock: one hit, wait, one hit, wait. Hitting harder shortens
 * the fight and hitting faster does not, which is the opposite of every other
 * mob here and the entire reason it exists.
 *
 * <p>The exception is drowning and the void - things that do not care what you
 * are hiding inside. {@link #isInvulnerableTo} lets those through, because a
 * mob that cannot be killed by falling out of the world is a mob that
 * eventually has to be killed by hand.
 *
 * <p>This is also the closest thing in the mod to the block-that-becomes-a-mob
 * idea in the progress log: a shell sitting on the sea floor that turns out to
 * be occupied. It is not that yet - the shell is modelled rather than placed -
 * but the behaviour is the half of that idea that is actually interesting.
 */
public class HermitCrab extends Monster {
    /** True while it is inside the shell and untouchable. */
    private static final EntityDataAccessor<Boolean> DATA_WITHDRAWN =
        SynchedEntityData.defineId(HermitCrab.class, EntityDataSerializers.BOOLEAN);

    /** How long it hides after taking a hit. */
    private static final int SHELTER_TICKS = 70;

    /** How long it must stay out before it may hide again, so it cannot chain. */
    private static final int EXPOSED_TICKS = 40;

    private int shelterTicks;
    private int exposedTicks;

    public HermitCrab(EntityType<? extends HermitCrab> type, Level level) {
        super(type, level);
        this.setPathfindingMalus(PathType.WATER, 0.0F);
        this.xpReward = 6;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
            // Low, because the shell is what keeps it alive, not the number.
            .add(Attributes.MAX_HEALTH, 16.0)
            .add(Attributes.ATTACK_DAMAGE, 5.0)
            .add(Attributes.MOVEMENT_SPEED, 0.75)
            .add(Attributes.KNOCKBACK_RESISTANCE, 0.8)
            .add(Attributes.FOLLOW_RANGE, 16.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_WITHDRAWN, false);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, true));
        this.goalSelector.addGoal(5, new RandomStrollGoal(this, 0.7));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    // ------------------------------------------------------------------
    // the shell
    // ------------------------------------------------------------------

    /** True while it is hiding. */
    public boolean isWithdrawn() {
        return this.entityData.get(DATA_WITHDRAWN);
    }

    private void withdraw(ServerLevel level) {
        this.entityData.set(DATA_WITHDRAWN, true);
        this.shelterTicks = SHELTER_TICKS;
        this.getNavigation().stop();
        level.playSound(null, this, SoundEvents.TURTLE_SHAMBLE, SoundSource.HOSTILE, 1.0F, 0.6F);
    }

    private void emerge() {
        this.entityData.set(DATA_WITHDRAWN, false);
        this.shelterTicks = 0;
        this.exposedTicks = EXPOSED_TICKS;
    }

    /**
     * Turn aside everything except the things a shell cannot help with.
     *
     * <p>Done here rather than in {@code hurtServer} on purpose. Overriding
     * invulnerability is what stops the hit ever being processed - no damage,
     * no knockback, no anger, and no red flash - whereas cancelling later still
     * leaves the mob reacting to a hit it supposedly did not feel.
     */
    @Override
    public boolean isInvulnerableTo(ServerLevel level, DamageSource source) {
        if (this.isWithdrawn()
                && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                && !source.is(DamageTypeTags.IS_DROWNING)) {
            return true;
        }
        return super.isInvulnerableTo(level, source);
    }

    /** A landed hit is what sends it back into the shell. */
    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        boolean hurt = super.hurtServer(level, source, amount);
        if (hurt && !this.isWithdrawn() && this.exposedTicks <= 0 && this.isAlive()) {
            this.withdraw(level);
        }
        return hurt;
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);

        if (this.exposedTicks > 0) {
            this.exposedTicks--;
        }

        if (this.isWithdrawn()) {
            // Anchored while hiding. A shell that walks is a shell that is not
            // really a shell, and the whole read depends on it going still.
            this.setDeltaMovement(this.getDeltaMovement().multiply(0.0, 1.0, 0.0));
            this.getNavigation().stop();
            if (--this.shelterTicks <= 0) {
                this.emerge();
                level.playSound(null, this, SoundEvents.TURTLE_SHAMBLE_BABY,
                    SoundSource.HOSTILE, 1.0F, 0.8F);
            }
        }
    }

    /** A crab that is inside its shell is not biting anything. */
    @Override
    public boolean doHurtTarget(ServerLevel level, net.minecraft.world.entity.Entity target) {
        return !this.isWithdrawn() && super.doHurtTarget(level, target);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.putBoolean("Withdrawn", this.isWithdrawn());
        output.putInt("ShelterTicks", this.shelterTicks);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        this.entityData.set(DATA_WITHDRAWN, input.getBooleanOr("Withdrawn", false));
        this.shelterTicks = input.getIntOr("ShelterTicks", 0);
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
     * On the seabed, under water. The default refuses any natural spawn whose
     * box touches liquid, and without this the spawner vetoed every one of
     * these - silently, since the spawn rule itself passed.
     */
    @Override
    public boolean checkSpawnObstruction(LevelReader level) {
        return level.isUnobstructed(this);
    }

    public static boolean checkSpawnRules(EntityType<HermitCrab> type, LevelAccessor level,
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
}
