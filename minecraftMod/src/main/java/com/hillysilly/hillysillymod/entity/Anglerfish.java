package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.dimension.DeepSea;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;

import java.util.Objects;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The first thing in the mod that waits for you.
 *
 * <p>Everything else here hunts: it sees you, it paths to you, it arrives. An
 * anglerfish does the opposite, and it is a genuinely different problem to play
 * against. It sits still in the dark with a lit lure over its mouth and does
 * nothing at all until you are close enough, and then it covers the distance in
 * one burst rather than a swim. The danger is not its speed or its damage - it
 * is that the thing you were swimming towards was the bait.
 *
 * <p>Two numbers make that work and they are deliberately lopsided.
 * {@link #createAttributes} gives it a FOLLOW_RANGE of ten, so it never notices
 * anything far away, and {@link #LUNGE_SPEED} then makes the short trip
 * violent. Give it a long follow range and it stops being an ambusher and
 * becomes a slow shark.
 */
public class Anglerfish extends Monster {
    /**
     * The shallowest it will appear. A lure is for water too dark to see
     * without one, so it stays below the deep floor's level of y=100 however
     * far its biome runs.
     *
     * <p>In the spawn rule rather than the biome modifier because a spawner
     * entry carries no height range - biomes are three-dimensional but their
     * spawn lists are not, so the block position handed to the rule is the
     * only place a depth can be tested.
     */
    private static final int MAX_SPAWN_Y = 100;

    /** True while it is sitting in the dark with the lure out. */
    /**
     * How bright the lure burns. Ten is enough to pick the fish out of the
     * abyss from a distance without lighting the place up - the abyss band
     * cuts sight to six blocks, so the light arrives before the fish does,
     * which is the whole of the ambush.
     */
    private static final int LURE_LIGHT = 10;

    /**
     * Where this fish is currently holding a light block, or null for none.
     *
     * <p>Not saved and not synched. On reload the fish simply lights its lure
     * again on the first tick, and a light left behind by a crash is replaced
     * the moment anything touches it - losing this field costs nothing, which
     * is why it is not worth the NBT.
     */
    private @Nullable BlockPos lightPos;

    private static final EntityDataAccessor<Boolean> DATA_LURKING =
        SynchedEntityData.defineId(Anglerfish.class, EntityDataSerializers.BOOLEAN);

    /** How hard the opening rush is, as a push added to its own swimming. */
    private static final double LUNGE_SPEED = 0.42;

    /** How long that rush lasts. Short: it is a pounce, not a chase. */
    private static final int LUNGE_TICKS = 12;

    /** How often the lure gives itself away, in ticks. */
    private static final int LURE_INTERVAL = 6;

    private int lungeTicks;

    public Anglerfish(EntityType<? extends Anglerfish> type, Level level) {
        super(type, level);
        this.setPathfindingMalus(PathType.WATER, 0.0F);
        this.moveControl = new SmoothSwimmingMoveControl<>(this, 85, 10, 0.08F, 0.2F, false);
        this.lookControl = new SmoothSwimmingLookControl(this, 10);
        this.xpReward = 8;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, 22.0)
            .add(Attributes.ATTACK_DAMAGE, 7.0)
            .add(Attributes.MOVEMENT_SPEED, 1.1)
            // Short on purpose. This is the ambush, expressed as a number.
            .add(Attributes.FOLLOW_RANGE, 10.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_LURKING, true);
    }

    /**
     * No wandering goal, which is the unusual part.
     * <p>
     * Every other swimmer in the mod carries a {@code RandomSwimmingGoal} so it
     * has something to do when it is not fighting. This one has nothing to do
     * when it is not fighting, and that is correct: an ambush predator that
     * mills about is just a predator that has not found you yet.
     */
    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.5, true));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new WaterBoundPathNavigation(this, level);
    }

    /**
     * Picking up a target is the whole event: it is the moment the ambush fires.
     * <p>
     * Hooked here rather than in a goal so it happens exactly once per target,
     * however the target arrived - spotted, or from being hit first.
     */
    @Override
    public void setTarget(@Nullable LivingEntity target) {
        LivingEntity previous = this.getTarget();
        super.setTarget(target);
        if (target != null && previous == null) {
            this.lungeTicks = LUNGE_TICKS;
            if (this.level() instanceof ServerLevel level) {
                level.playSound(null, this, SoundEvents.GUARDIAN_ATTACK, SoundSource.HOSTILE,
                    1.0F, 0.6F);
            }
        }
        this.entityData.set(DATA_LURKING, target == null);
    }

    @Override
    public void aiStep() {
        super.aiStep();
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }

        this.updateLureLight(level);

        if (this.lungeTicks > 0) {
            this.lungeTicks--;
            LivingEntity target = this.getTarget();
            if (target != null) {
                // Added to whatever the swimming is already doing rather than
                // replacing it, so the fish still steers during the rush.
                Vec3 at = target.position().subtract(this.position()).normalize();
                this.setDeltaMovement(this.getDeltaMovement().add(at.scale(LUNGE_SPEED)));
            }
        } else if (this.isLurking()) {
            // Hold station. Left alone it would drift, and a drifting ambush
            // wanders out of the spot that made it worth ambushing from.
            this.setDeltaMovement(this.getDeltaMovement().scale(0.6));

            if (this.tickCount % LURE_INTERVAL == 0) {
                Vec3 lure = this.lurePosition();
                level.sendParticles(ParticleTypes.GLOW, lure.x, lure.y, lure.z,
                    1, 0.02, 0.02, 0.02, 0.0);
            }
        }
    }

    /**
     * Where the bulb on the end of the rod is, in world space.
     * <p>
     * Matched by eye to the rod in {@code AnglerfishModel}: up, and a little
     * forward of the head. It only decides where particles go, so approximate
     * is fine - reading it off the baked model would mean the server knowing
     * about the model, which it must not.
     */
    private Vec3 lurePosition() {
        Vec3 forward = Vec3.directionFromRotation(0.0F, this.getYRot());
        return this.position().add(forward.scale(0.8)).add(0.0, 1.25, 0.0);
    }

    /** True while it is waiting rather than hunting - the model holds still. */
    /**
     * Keep a light block at the lure, and only while the fish is lurking.
     *
     * <p>Minecraft has no dynamic lighting, so an entity that lights its
     * surroundings has to put a real block in the world and take it away
     * again. That is cheap when it happens rarely and expensive when it
     * happens every tick, because each change relights the chunk - which is
     * why this is tied to lurking rather than to being alive. A holding fish
     * moves between blocks seldom; a lunging one moves every tick, and would
     * drag a relight along behind it.
     *
     * <p>Going dark during the lunge is also the better mechanic. You see a
     * light in the dark, you swim towards it, and the light goes out.
     */
    private void updateLureLight(ServerLevel level) {
        BlockPos want = this.isLurking()
            ? BlockPos.containing(this.lurePosition()) : null;
        if (Objects.equals(want, this.lightPos)) {
            return;
        }
        this.clearLureLight(level);
        if (want == null) {
            return;
        }

        // Only ever light empty water or air. Anything else is someone's
        // block, and a fish is not entitled to replace it.
        BlockState there = level.getBlockState(want);
        boolean water = level.getFluidState(want).getType() == Fluids.WATER;
        if (!there.isAir() && !(water && there.getCollisionShape(level, want).isEmpty())) {
            return;
        }
        level.setBlockAndUpdate(want, Blocks.LIGHT.defaultBlockState()
            .setValue(LightBlock.LEVEL, LURE_LIGHT)
            .setValue(LightBlock.WATERLOGGED, water));
        this.lightPos = want;
    }

    /**
     * Take the light back, if the one we left is still the one that is there.
     *
     * <p>The check matters: between placing it and removing it a player may
     * have broken it, or built over it, and removing whatever happens to be at
     * a remembered position is how a mob ends up eating someone's chest.
     */
    private void clearLureLight(ServerLevel level) {
        BlockPos pos = this.lightPos;
        this.lightPos = null;
        if (pos == null) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (!state.is(Blocks.LIGHT)) {
            return;
        }
        level.setBlockAndUpdate(pos, state.getValue(LightBlock.WATERLOGGED)
            ? Fluids.WATER.defaultFluidState().createLegacyBlock()
            : Blocks.AIR.defaultBlockState());
    }

    /**
     * Put the light out on the way out, whatever the reason.
     *
     * <p>Death, despawn, the chunk unloading, a command - every one of them
     * comes through here, and a lit block left behind by any of them would
     * stay lit for the life of the world.
     */
    @Override
    public void remove(Entity.RemovalReason reason) {
        if (this.level() instanceof ServerLevel level) {
            this.clearLureLight(level);
        }
        super.remove(reason);
    }

    public boolean isLurking() {
        return this.entityData.get(DATA_LURKING);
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
     * In water, like every vanilla water mob. The default refuses any natural
     * spawn whose box touches liquid, and without this the spawner vetoed
     * every one of these - silently, since the spawn rule itself passed.
     */
    @Override
    public boolean checkSpawnObstruction(LevelReader level) {
        return level.isUnobstructed(this);
    }

    public static boolean checkSpawnRules(EntityType<Anglerfish> type, LevelAccessor level,
                                          EntitySpawnReason reason, BlockPos pos,
                                          RandomSource random) {
        return level instanceof ServerLevelAccessor server
            && server.getLevel().dimension() == DeepSea.LEVEL
            && pos.getY() < MAX_SPAWN_Y
            && level.getDifficulty() != Difficulty.PEACEFUL
            && level.getFluidState(pos).is(FluidTags.WATER);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.COD_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.COD_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.COD_DEATH;
    }
}
