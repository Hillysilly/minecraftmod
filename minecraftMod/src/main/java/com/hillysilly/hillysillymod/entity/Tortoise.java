package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.dimension.DeepSea;
import net.minecraft.core.BlockPos;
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
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Something enormous that walks the floor of the Deep Sea, wearing a roof.
 *
 * <p>Its shell turns everything. The only way to hurt one is to get underneath
 * it - which is possible because it is big enough to stand under, and is the
 * whole point of it being that big. Hitting the shell costs you nothing but the
 * swing, and tells you so with a clang.
 *
 * <p>The rule is an angle, measured off the middle of the plastron: the shell
 * covers the whole top hemisphere and the shallow part of the bottom one, and
 * only a blow arriving steeply from underneath gets through. It is taken off
 * the plastron rather than the middle of the animal because a body this tall
 * would otherwise put a player standing on the ground below the midline from
 * anywhere at all, and the shell would stop nothing.
 */
public class Tortoise extends Monster {
    /**
     * How far up the animal its belly sits, as a share of its height. Anything
     * that strikes from below this line is inside the shell's blind spot.
     */
    private static final double BELLY_FRACTION = 0.55;

    /**
     * How steeply from below a blow has to come, measured off the plastron.
     * <p>
     * The shell is everything above this line: the whole top hemisphere and the
     * shallow part of the bottom one. Only a strike steeper than this is in the
     * blind spot. At 35 degrees that is roughly two and a half blocks out from
     * the animal's centre - anywhere under the shadow of the shell, rather than
     * the tight patch in the middle that a box gave.
     * <p>
     * Raise it for a tighter blind spot, lower it for a more generous one. At
     * zero it would be a literal hemisphere, and a ground-level attacker would
     * land every blow from anywhere, which is no rule at all.
     */
    private static final double BLIND_SPOT_DEGREES = 35.0;

    /** Where the head is, for working out what the animal can actually reach. */
    private static final double HEAD_FORWARD = 1.5;
    private static final double HEAD_HEIGHT = 0.95;
    private static final double HEAD_SIZE = 0.9;

    public Tortoise(EntityType<? extends Tortoise> type, Level level) {
        super(type, level);
        this.xpReward = 30;
        // it walks the bottom rather than swimming, but water must not be a wall
        this.setPathfindingMalus(PathType.WATER, 0.0F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
            .add(Attributes.MAX_HEALTH, 200.0)
            .add(Attributes.ATTACK_DAMAGE, 12.0)
            .add(Attributes.ATTACK_KNOCKBACK, 2.0)
            .add(Attributes.MOVEMENT_SPEED, 0.14)
            .add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
            .add(Attributes.FOLLOW_RANGE, 24.0)
            .add(Attributes.STEP_HEIGHT, 1.5);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.0, true));
        this.goalSelector.addGoal(5, new RandomStrollGoal(this, 0.8, 200));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 12.0F));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));

        this.targetSelector.addGoal(1, new HurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    // ------------------------------------------------------------------
    // the shell
    // ------------------------------------------------------------------

    /**
     * Take damage only from underneath.
     * <p>
     * Damage that has nowhere it came from - the void, starvation, a command -
     * is let through untouched. A shell is a thing that stops blows, and those
     * are not blows; making it proof against them would make it unkillable in
     * ways nobody asked for.
     */
    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (!this.isBellyHit(source)) {
            this.deflect(level, source);
            return false;
        }
        return super.hurtServer(level, source, amount);
    }

    /** Whether this blow arrived steeply enough from under the plastron. */
    private boolean isBellyHit(DamageSource source) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
            || source.is(DamageTypeTags.BYPASSES_ARMOR)) {
            return true;            // the void, /kill, and their kind
        }
        Vec3 from = source.getSourcePosition();
        if (from == null) {
            return true;            // nowhere to have come from: not a blow
        }

        // Measured from the middle of the plastron rather than the middle of
        // the animal. The plastron is the part actually exposed, and measuring
        // from the centre of a body this tall would put a player standing on
        // the ground below the midline from anywhere at all.
        Vec3 belly = new Vec3(this.getX(),
            this.getY() + this.getBbHeight() * BELLY_FRACTION, this.getZ());
        Vec3 toBlow = from.subtract(belly);

        double horizontal = Math.sqrt(toBlow.x * toBlow.x + toBlow.z * toBlow.z);
        if (horizontal < 1.0E-4) {
            return toBlow.y < 0.0;      // straight below, or straight above
        }
        return Math.toDegrees(Math.atan2(-toBlow.y, horizontal)) >= BLIND_SPOT_DEGREES;
    }

    /**
     * Bite with the head, not with the whole animal.
     * <p>
     * A mob reaches as far as its own bounding box inflated by the attack
     * range, so something five blocks across can land a hit from over three
     * blocks away - in every direction, including from behind. Fine for a
     * zombie, absurd here. A head-sized box out in front instead means the
     * thing has to be facing you, and that standing beside a tortoise is
     * suddenly a sensible plan.
     */
    @Override
    protected AABB getAttackBoundingBox(double horizontalExpansion) {
        Vec3 forward = Vec3.directionFromRotation(0.0F, this.getYRot());
        Vec3 head = this.position()
            .add(forward.scale(HEAD_FORWARD))
            .add(0.0, HEAD_HEIGHT, 0.0);
        return AABB.ofSize(head, HEAD_SIZE, HEAD_SIZE, HEAD_SIZE)
            .inflate(horizontalExpansion, 0.0, horizontalExpansion);
    }

    /** Say, loudly, that the shell did its job. */
    private void deflect(ServerLevel level, DamageSource source) {
        level.playSound(null, this, SoundEvents.SHIELD_BLOCK.value(),
            SoundSource.HOSTILE, 0.9F, 0.6F);
        if (source.getEntity() instanceof Player player) {
            // knock the attacker back a step, so a deflection is felt and not
            // just heard - and so standing in front of one is a bad plan
            Vec3 away = player.position().subtract(this.position()).normalize();
            player.push(away.x * 0.4, 0.15, away.z * 0.4);
            player.hurtMarked = true;
        }
    }

    // ------------------------------------------------------------------
    // living down there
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

    /** The Deep Sea floor, like everything else down there. */
    /**
     * On the seabed, under water. The default refuses any natural spawn whose
     * box touches liquid, and without this the spawner vetoed every one of
     * these - silently, since the spawn rule itself passed.
     */
    @Override
    public boolean checkSpawnObstruction(LevelReader level) {
        return level.isUnobstructed(this);
    }

    public static boolean checkSpawnRules(EntityType<Tortoise> type, LevelAccessor level,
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

    /** Whether the client should be walking it along - see the model. */
    public boolean isMoving() {
        return this.getDeltaMovement().horizontalDistanceSqr() > 1.0E-6;
    }
}
