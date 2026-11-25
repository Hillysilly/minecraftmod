package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.dimension.DeepSea;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;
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
 * What is left of the things that used to live here.
 *
 * <p>The graveyard is the first biome in the dimension that is hostile on its
 * own account rather than because something wandered in, and these are what
 * make it so. There are three of them - a fish, a shark and a whale - and the
 * only difference between them is scale: the same animal, the same behaviour,
 * three orders of how badly it goes for you. That is the point of having three
 * rather than one. A player who has learned to fight the fish knows exactly
 * what the whale is and exactly how little that knowledge helps.
 *
 * <p>They have no evasion, no shoal counting, no threshold at which they run -
 * none of the machinery the living mobs upstairs have. A skeleton has nothing
 * to protect. It swims at you, it bites hard, and it keeps doing that until one
 * of you stops; everything interesting about the fight is the number on
 * {@link Attributes#ATTACK_DAMAGE} and how much room you have to back out of.
 */
public abstract class BoneSwimmer extends Monster {
    protected BoneSwimmer(EntityType<? extends BoneSwimmer> type, Level level) {
        super(type, level);
        this.setPathfindingMalus(PathType.WATER, 0.0F);
        this.moveControl = new SmoothSwimmingMoveControl<>(this, 85, 10, 0.08F, 0.2F, false);
        this.lookControl = new SmoothSwimmingLookControl(this, 10);
    }

    /**
     * The shared shape of all three. Health, damage, speed and reach are the
     * only things a subclass changes.
     */
    public static AttributeSupplier.Builder skeletonAttributes(
            double health, double damage, double speed, double follow) {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, health)
            .add(Attributes.ATTACK_DAMAGE, damage)
            .add(Attributes.MOVEMENT_SPEED, speed)
            .add(Attributes.FOLLOW_RANGE, follow)
            // Nothing to flinch with. It is the one attribute that says
            // "this is not an animal" without a line of behaviour behind it.
            .add(Attributes.KNOCKBACK_RESISTANCE, 0.5);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.1, true));
        this.goalSelector.addGoal(5, new RandomSwimmingGoal(this, 1.0, 30));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
        // No condition on it. These do not decide whether to fight.
        this.targetSelector.addGoal(2,
            new NearestAttackableTargetGoal<>(this, Player.class, true));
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

    /**
     * In the water, in the Deep Sea, and not on peaceful.
     *
     * <p>No light check, unlike a vanilla monster. The graveyard has a sky
     * over it like everywhere else in this dimension, and gating these on
     * darkness would empty the biome out at noon - which is the one thing the
     * plan is clear it should never be.
     */
    protected static boolean checkBoneSpawnRules(LevelAccessor level, BlockPos pos) {
        return level instanceof ServerLevelAccessor server
            && server.getLevel().dimension() == DeepSea.LEVEL
            && level.getDifficulty() != Difficulty.PEACEFUL
            && level.getFluidState(pos).is(FluidTags.WATER);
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

    public static boolean checkSpawnRules(EntityType<? extends BoneSwimmer> type,
                                          LevelAccessor level, EntitySpawnReason reason,
                                          BlockPos pos, RandomSource random) {
        return checkBoneSpawnRules(level, pos);
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.SKELETON_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.SKELETON_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.SKELETON_DEATH;
    }
}
