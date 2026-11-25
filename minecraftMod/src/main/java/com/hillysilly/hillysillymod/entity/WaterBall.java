package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What a typhoon spirit throws. Not a fireball with the colours changed.
 *
 * <p>A blaze's fireball sets you alight and leaves you to burn; this does the
 * opposite in every sense. It puts fires out - yours, and the ground's - and it
 * <em>moves</em> you: most of what it does is a shove, hard enough to take you
 * off a ledge or out of a doorway. The damage is almost incidental. Fighting one
 * of these is about keeping your footing, not about your health bar.
 *
 * <p>It is a {@link ThrowableItemProjectile} so that it renders as an item, the
 * way a snowball does, which spares the mod a second bespoke renderer: the
 * sprite is generated like everything else and the vanilla thrown-item renderer
 * draws it.
 */
public class WaterBall extends ThrowableItemProjectile {
    /**
     * How hard the blast shoves what it hits.
     * <p>
     * Enough to move you off your footing and no more. It was about twice this
     * and it launched people, which turned every hit into a long fall rather
     * than a fight - and made the spirit better at removing you from the
     * argument than at winning it.
     */
    private static final double PUSH = 0.55;

    /** And how much of that is upward, so a hit slides rather than only shunts. */
    private static final double LIFT = 0.18;

    private static final float DAMAGE = 3.0F;

    /** Set when it is thrown; see {@link #tick}. */
    private double launchSpeed = 1.1;

    public WaterBall(EntityType<? extends WaterBall> type, Level level) {
        super(type, level);
    }

    public WaterBall(Level level, LivingEntity thrower) {
        super(EntityContent.WATER_BALL.get(), thrower, level,
            EntityContent.WATER_BALL_ITEM.get().getDefaultInstance());
    }

    @Override
    protected Item getDefaultItem() {
        return EntityContent.WATER_BALL_ITEM.get();
    }

    @Override
    protected double getDefaultGravity() {
        // Barely any: a typhoon throws water at you, it does not lob it.
        return 0.01;
    }

    /**
     * Keep flying at the speed it was thrown, water or no water.
     * <p>
     * A thrown projectile loses a fifth of its speed every tick it spends
     * submerged - which is right for a snowball and absurd for this, since
     * everything the spirit lives in and fights in is underwater. It would
     * stall out three blocks from the thrower. The drag is applied by a private
     * method with the figure written into it, so it cannot be overridden; what
     * can be done is to put the speed back afterwards, which is what this does.
     * Out of water it is left alone and behaves like anything else thrown.
     */
    @Override
    public void tick() {
        super.tick();
        if (this.isAlive() && this.isInWater()) {
            Vec3 movement = this.getDeltaMovement();
            double speed = movement.length();
            if (speed > 1.0E-4) {
                this.setDeltaMovement(movement.scale(this.launchSpeed / speed));
            }
        }
    }

    /** The speed it left the thrower at, which is the speed it keeps. */
    @Override
    public void shoot(double x, double y, double z, float velocity, float inaccuracy) {
        super.shoot(x, y, z, velocity, inaccuracy);
        this.launchSpeed = this.getDeltaMovement().length();
    }

    @Override
    protected void onHitEntity(EntityHitResult hitResult) {
        super.onHitEntity(hitResult);
        Entity target = hitResult.getEntity();

        if (this.level() instanceof ServerLevel level) {
            target.hurtServer(level, this.damageSources()
                .thrown(this, this.getOwner()), DAMAGE);
        }
        target.clearFire();

        // The shove is the point. It follows the ball's own heading rather than
        // the line between the two, so a glancing hit pushes you sideways -
        // which is what makes these things hard to stand still against.
        Vec3 heading = this.getDeltaMovement().normalize();
        target.push(heading.x * PUSH, LIFT, heading.z * PUSH);
        if (target instanceof LivingEntity living) {
            living.hurtMarked = true;
        }
    }

    @Override
    protected void onHit(HitResult hitResult) {
        super.onHit(hitResult);
        if (this.level() instanceof ServerLevel level) {
            // put out whatever it landed on, and say so
            level.playSound(null, this.getX(), this.getY(), this.getZ(),
                SoundEvents.GENERIC_EXTINGUISH_FIRE, SoundSource.HOSTILE,
                0.8F, 1.3F);
            level.sendParticles(ParticleTypes.SPLASH, this.getX(), this.getY(),
                this.getZ(), 12, 0.3, 0.3, 0.3, 0.1);
            this.discard();
        }
    }

    /** The id the entity type is registered under; see {@link EntityContent}. */
    public static String id() {
        return HillysillyMod.MODID + ":water_ball";
    }
}
