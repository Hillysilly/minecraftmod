package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.dimension.DeepSea;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.List;

/**
 * A waterspout with an opinion.
 *
 * <p>It owes a blaze the idea of a hovering thing that shoots at you, and
 * nothing else. Where a blaze holds station, glows, and fires a burst of three
 * in a straight line, this one <b>circles</b> - it strafes around whatever it is
 * fighting at a fixed distance, firing single shots as it goes, so the thing is
 * never where you last swung. And where a blaze punishes you for getting close
 * by setting you on fire, this pushes you away outright: a constant gale off the
 * vortex that shoves anything within a few blocks back out again.
 *
 * <p>So the fight is the inverse of a blaze fight. A blaze is a stationary
 * problem you close on and burn for; this is a moving one that will not let you
 * close at all, and the water it throws is trying to move you rather than hurt
 * you - see {@link WaterBall}. Melee is not the answer. Something with reach is.
 */
public class TyphoonSpirit extends Monster {
    /** How far out it circles, in blocks. Outside a sword, inside a bow. */
    private static final double ORBIT_RADIUS = 7.0;

    /** How far the gale reaches, and how hard it shoves per tick. */
    private static final double GALE_RANGE = 4.5;
    private static final double GALE_FORCE = 0.06;

    public TyphoonSpirit(EntityType<? extends TyphoonSpirit> type, Level level) {
        super(type, level);
        this.moveControl = new FlyingMoveControl(this, 20, true);
        this.xpReward = 12;
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, 30.0)
            .add(Attributes.MOVEMENT_SPEED, 0.5)
            .add(Attributes.FLYING_SPEED, 0.7)
            .add(Attributes.FOLLOW_RANGE, 28.0);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new CircleAndShootGoal(this));
        this.goalSelector.addGoal(5, new LookAtPlayerGoal(this, Player.class, 12.0F));
        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        FlyingPathNavigation navigation = new FlyingPathNavigation(this, level);
        navigation.setCanOpenDoors(false);
        navigation.setCanFloat(true);
        return navigation;
    }

    @Override
    public boolean isFlapping() {
        return true;
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        this.blowEverythingAway(level);
        this.turnTheWater(level);
    }

    /**
     * The vortex itself: water dragged round the thing in a rising helix.
     * <p>
     * Sent from the server rather than spawned on the client, so everyone
     * watching sees the same column turning the same way - and so the effect
     * exists at all without a second renderer. Two arms half a turn apart, each
     * climbing as it goes round, which is what reads as a spiral rather than as
     * a ring.
     */
    private void turnTheWater(ServerLevel level) {
        float spin = this.tickCount * 0.35F;
        for (int arm = 0; arm < 2; arm++) {
            float angle = spin + arm * Mth.PI;
            for (int step = 0; step < 3; step++) {
                float a = angle + step * 0.6F;
                double radius = 0.7 + step * 0.25;
                double height = (this.tickCount * 0.08 + step * 0.5 + arm) % 2.4;
                level.sendParticles(ParticleTypes.BUBBLE,
                    this.getX() + Math.cos(a) * radius,
                    this.getY() + height,
                    this.getZ() + Math.sin(a) * radius,
                    1, 0.0, 0.02, 0.0, 0.0);
            }
        }
        // and the odd gout of it thrown clear, so the column looks like it is
        // shedding water rather than holding it
        if (this.random.nextInt(6) == 0) {
            level.sendParticles(ParticleTypes.SPLASH,
                this.getX(), this.getY() + 1.6, this.getZ(), 3, 0.5, 0.2, 0.5, 0.05);
        }
    }

    /**
     * The gale. Everything living nearby is pushed outwards, a little each tick.
     * <p>
     * This is what replaces a blaze's burning touch, and it is a better fit for
     * the idea: it does no damage at all, it simply will not let you stand next
     * to it. The force falls off with distance so the edge of the effect is
     * somewhere you can fight from, rather than a wall.
     */
    private void blowEverythingAway(ServerLevel level) {
        List<LivingEntity> nearby = level.getEntitiesOfClass(LivingEntity.class,
            this.getBoundingBox().inflate(GALE_RANGE),
            other -> other != this && !(other instanceof TyphoonSpirit));

        for (LivingEntity other : nearby) {
            Vec3 away = other.position().subtract(this.position());
            double distance = away.length();
            if (distance < 0.1) {
                continue;
            }
            double falloff = 1.0 - (distance / (GALE_RANGE + this.getBbWidth()));
            if (falloff <= 0.0) {
                continue;
            }
            Vec3 push = away.normalize().scale(GALE_FORCE * falloff);
            other.push(push.x, push.y * 0.4 + 0.01, push.z);
            other.hurtMarked = true;
        }
    }

    /** Throw one. Aimed a little ahead of where the target is standing. */
    void spit(LivingEntity target) {
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        WaterBall ball = new WaterBall(level, this);
        Vec3 lead = target.getDeltaMovement().scale(3.0);
        double dx = target.getX() + lead.x - this.getX();
        double dy = target.getY(0.5) - ball.getY();
        double dz = target.getZ() + lead.z - this.getZ();
        ball.shoot(dx, dy, dz, 1.1F, 2.0F);
        level.addFreshEntity(ball);
        level.playSound(null, this, SoundEvents.DOLPHIN_SPLASH, SoundSource.HOSTILE,
            0.8F, 1.4F + this.random.nextFloat() * 0.2F);
    }

    // ------------------------------------------------------------------
    // where it lives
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
    public boolean isAffectedByFluids() {
        return false;
    }

    @Override
    public int getMaxAirSupply() {
        return 4800;
    }

    /** Fire hurts it more than anything else does; water is what it is made of. */
    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (source.is(net.minecraft.tags.DamageTypeTags.IS_FIRE)) {
            amount *= 2.0F;
        }
        return super.hurtServer(level, source, amount);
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

    public static boolean checkSpawnRules(EntityType<TyphoonSpirit> type, LevelAccessor level,
                                          EntitySpawnReason reason, BlockPos pos,
                                          RandomSource random) {
        return level instanceof ServerLevelAccessor server
            && server.getLevel().dimension() == DeepSea.LEVEL
            && level.getDifficulty() != Difficulty.PEACEFUL;
    }

    @Override
    protected SoundEvent getAmbientSound() {
        return SoundEvents.AMBIENT_UNDERWATER_LOOP;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.GENERIC_SPLASH;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.GENERIC_EXTINGUISH_FIRE;
    }

    // ------------------------------------------------------------------
    // the goal that makes it a typhoon rather than a blaze
    // ------------------------------------------------------------------

    /**
     * Strafe around the target at a fixed distance, firing as you go.
     *
     * <p>A blaze picks a spot and holds it. This picks an angle and walks it
     * round, which means the spirit is somewhere else every time you look up,
     * and means it is always about the same distance away - close enough to be
     * a threat, far enough that a sword is the wrong tool.
     */
    private static class CircleAndShootGoal extends Goal {
        /** Ticks between shots. */
        private static final int COOLDOWN = 45;

        private final TyphoonSpirit spirit;
        private float angle;
        private int cooldown;
        /** Which way round it is going. It changes its mind occasionally. */
        private float direction = 1.0F;

        CircleAndShootGoal(TyphoonSpirit spirit) {
            this.spirit = spirit;
            this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity target = this.spirit.getTarget();
            return target != null && target.isAlive();
        }

        @Override
        public void start() {
            this.angle = this.spirit.getRandom().nextFloat() * Mth.TWO_PI;
            this.cooldown = COOLDOWN / 2;
        }

        @Override
        public void tick() {
            LivingEntity target = this.spirit.getTarget();
            if (target == null) {
                return;
            }

            if (this.spirit.getRandom().nextInt(120) == 0) {
                this.direction = -this.direction;      // reverse, to stay unreadable
            }
            this.angle += 0.045F * this.direction;

            Vec3 station = target.position().add(
                Math.cos(this.angle) * ORBIT_RADIUS,
                1.8 + Math.sin(this.angle * 1.7F) * 0.8,
                Math.sin(this.angle) * ORBIT_RADIUS);
            this.spirit.getMoveControl().setWantedPosition(
                station.x, station.y, station.z, 1.0);
            this.spirit.getLookControl().setLookAt(target, 30.0F, 30.0F);

            if (--this.cooldown <= 0 && this.spirit.hasLineOfSight(target)) {
                this.cooldown = COOLDOWN;
                this.spirit.spit(target);
            }
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }
    }

    /** Ticks since it spawned, for the model's spin. */
    public float spin(float partialTicks) {
        return this.tickCount + partialTicks;
    }

    /** Never walks, so the vanilla step sound would be wrong. */
    @Override
    protected void playStepSound(BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
    }

    @Override
    public boolean onClimbable() {
        return false;
    }

    /** It is a column of moving water; falling is not a thing that happens to it. */
    @Override
    public boolean causeFallDamage(double distance, float multiplier, DamageSource source) {
        return false;
    }
}
