package com.hillysilly.hillysillymod.nanotech;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A micro-missile from a shoulder of the suit: flies straight at whatever the
 * crosshair was on, speeding up as it goes, trailing flame and smoke, and
 * explodes on the first block or body it meets.
 *
 * <p>Built on vanilla's fireball base, which already is a straight-flying,
 * accelerating projectile that knows its owner and hits on contact - what it
 * does not do is set things on fire here, or draw a fireball. The explosion is
 * an end crystal's - power 6, block-breaking the way a crystal's is, whatever
 * the gamerules say about TNT or mobs - and is credited to the wearer, as a
 * ghast's fireball is to the ghast. That is strong enough to hurt the wearer
 * badly if it goes off close: fired point-blank at a wall, it will.
 */
public class NanotechMissile extends AbstractHurtingProjectile {
    /** An end crystal's blast, as the user asked: power 6, where TNT is 4. */
    public static final float POWER = 6.0F;
    /** It explodes anyway after this long, rather than flying on forever. */
    private static final int LIFETIME = 200;

    public NanotechMissile(EntityType<? extends NanotechMissile> type, Level level) {
        super(type, level);
        this.accelerationPower = 0.15;
    }

    /**
     * Launch one from a shoulder pod - the right or the left, a little above
     * and in front of the shoulder - at the point the crosshair is on, so it
     * lands where it was aimed from either side.
     */
    static void fire(ServerLevel level, Player owner, boolean right) {
        double yaw = Math.toRadians(owner.yBodyRot);
        float scale = owner.getScale();
        double side = (right ? 0.4 : -0.4) * scale;
        Vec3 look = owner.getViewVector(1.0F);
        Vec3 from = owner.getEyePosition()
            .add(-Math.cos(yaw) * side, -0.1 * scale, -Math.sin(yaw) * side)
            .add(look.scale(0.5 * scale));
        Vec3 direction = NanotechLaser.target(owner, 1.0F).subtract(from);
        direction = direction.lengthSqr() < 1.0E-4 ? look : direction.normalize();

        NanotechMissile missile = new NanotechMissile(NanotechSuit.MISSILE.get(), level);
        missile.setOwner(owner);
        missile.setPos(from);
        missile.setDeltaMovement(direction.scale(1.2));
        level.addFreshEntity(missile);
        level.playSound(null, from.x, from.y, from.z, SoundEvents.FIREWORK_ROCKET_LAUNCH,
            SoundSource.PLAYERS, 1.0F, 0.7F);
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide()) {
            // Exhaust, behind the missile along its line of flight.
            Vec3 back = this.position().subtract(this.getDeltaMovement().scale(0.3));
            this.level().addParticle(ParticleTypes.FLAME, back.x, back.y, back.z, 0.0, 0.0, 0.0);
            this.level().addParticle(ParticleTypes.SMOKE, back.x, back.y, back.z, 0.0, 0.01, 0.0);
        } else if (this.tickCount > LIFETIME) {
            this.detonate();
        }
    }

    @Override
    protected void onHit(HitResult hitResult) {
        super.onHit(hitResult);
        this.detonate();
    }

    private void detonate() {
        if (this.level() instanceof ServerLevel level && this.isAlive()) {
            level.explode(this, this.getX(), this.getY(), this.getZ(), POWER, false,
                Level.ExplosionInteraction.BLOCK);
            this.discard();
        }
    }

    /** Not a fireball: it does not set itself or anything else alight. */
    @Override
    protected boolean shouldBurn() {
        return false;
    }

    /** The trail is drawn in {@link #tick}, behind the missile; the base puts its own half a block up. */
    @Override
    protected @Nullable ParticleOptions getTrailParticle() {
        return null;
    }
}
