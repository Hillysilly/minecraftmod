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
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.SmoothSwimmingLookControl;
import net.minecraft.world.entity.ai.control.SmoothSwimmingMoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomSwimmingGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.navigation.WaterBoundPathNavigation;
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
 * Trivial alone. The problem is that it is never alone.
 *
 * <p>A single barracuda will not start anything: it checks for company first,
 * and with fewer than {@link #SHOAL_MIN} of them inside {@link #SHOAL_RANGE} it
 * simply swims and lets you pass. Get three together and the same fish becomes
 * aggressive, fast and willing. Kill enough of them and the survivors go back
 * to ignoring you - and if one is caught alone mid-fight it breaks off and
 * runs.
 *
 * <p>This makes it the only mob here whose threat is a property of the
 * <em>group</em> rather than of the individual, which is a useful thing for a
 * dungeon to have: the counter is not better armour, it is thinning them out.
 * It is also why they spawn in packs - one barracuda, on its own, would be a
 * mob that never does anything at all.
 */
public class Barracuda extends Monster {
    /** True while it has the company to be brave. Drives the fins on the model. */
    private static final EntityDataAccessor<Boolean> DATA_BOLD =
        SynchedEntityData.defineId(Barracuda.class, EntityDataSerializers.BOOLEAN);

    /** How many of them it takes, counting itself. */
    private static final int SHOAL_MIN = 3;

    /** How far apart they can be and still count as together, in blocks. */
    private static final double SHOAL_RANGE = 8.0;

    /** Counting neighbours is a box query, so it is not done every tick. */
    private static final int SHOAL_INTERVAL = 20;

    private boolean bold;

    public Barracuda(EntityType<? extends Barracuda> type, Level level) {
        super(type, level);
        this.setPathfindingMalus(PathType.WATER, 0.0F);
        this.moveControl = new SmoothSwimmingMoveControl<>(this, 85, 10, 0.1F, 0.25F, false);
        this.lookControl = new SmoothSwimmingLookControl(this, 10);
        this.xpReward = 4;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, 12.0)
            // Low. Three of them bite for more than a shark does, and that is
            // the intended shape of the fight.
            .add(Attributes.ATTACK_DAMAGE, 3.0)
            .add(Attributes.MOVEMENT_SPEED, 1.45)
            .add(Attributes.FOLLOW_RANGE, 18.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_BOLD, false);
    }

    @Override
    protected void registerGoals() {
        // Breaking off outranks everything, so a fish that finds itself alone
        // stops mid-attack rather than finishing the swing.
        this.goalSelector.addGoal(0, new BreakOffGoal(this));
        this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.25, true));
        this.goalSelector.addGoal(5, new RandomSwimmingGoal(this, 1.0, 20));

        // Being attacked overrides the count. A fish that has been speared is
        // not going to stop and check whether its friends are watching.
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this, Barracuda.class).setAlertOthers());
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(
            this, Player.class, 10, true, false, (target, level) -> this.bold));
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        return new WaterBoundPathNavigation(this, level);
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        // Staggered by entity id so a pack of six does not all run the box
        // query on the same tick.
        if ((this.tickCount + this.getId()) % SHOAL_INTERVAL == 0) {
            this.bold = this.countShoal() >= SHOAL_MIN;
            this.entityData.set(DATA_BOLD, this.bold);
            if (!this.bold && this.getTarget() != null && !this.isAggressive()) {
                this.setTarget(null);
            }
        }
    }

    /** How many barracuda are near enough to count, this one included. */
    private int countShoal() {
        return 1 + this.level().getEntitiesOfClass(Barracuda.class,
            this.getBoundingBox().inflate(SHOAL_RANGE),
            other -> other != this && other.isAlive()).size();
    }

    /** True while it has the numbers. The model flares its fins when it does. */
    public boolean isBold() {
        return this.entityData.get(DATA_BOLD);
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
        return 6;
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

    public static boolean checkSpawnRules(EntityType<Barracuda> type, LevelAccessor level,
                                          EntitySpawnReason reason, BlockPos pos,
                                          RandomSource random) {
        return level instanceof ServerLevelAccessor server
            && server.getLevel().dimension() == DeepSea.LEVEL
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

    /**
     * Caught alone in a fight it started as a group: leave.
     *
     * <p>Close to the crab scuttle, and written separately for the same reason
     * that one was: {@code AvoidEntityGoal} avoids a type of entity on sight,
     * and what is wanted is much narrower - flee the specific thing you are
     * fighting, and only once the numbers have gone.
     */
    private static class BreakOffGoal extends Goal {
        private static final double SPEED = 1.6;
        private static final int DISTANCE = 14;

        private final Barracuda fish;
        private Vec3 away;

        BreakOffGoal(Barracuda fish) {
            this.fish = fish;
            this.setFlags(EnumSet.of(Goal.Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            if (this.fish.bold || this.fish.getTarget() == null) {
                return false;
            }
            this.away = DefaultRandomPos.getPosAway(this.fish, DISTANCE, 7,
                this.fish.getTarget().position());
            return this.away != null;
        }

        @Override
        public boolean canContinueToUse() {
            return !this.fish.bold && !this.fish.getNavigation().isDone();
        }

        @Override
        public void start() {
            this.fish.getNavigation().moveTo(this.away.x, this.away.y, this.away.z, SPEED);
        }

        @Override
        public void stop() {
            this.away = null;
        }
    }
}
