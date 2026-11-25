package com.hillysilly.hillysillymod.transform;

import com.hillysilly.hillysillymod.transform.Transformation.Form;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Ultra Instinct's power: the body dodges on its own.
 *
 * <p>In the form, a player or a mob, any hit that comes from something - a mob, a player, a
 * projectile, an explosion someone set off - is not taken. The player
 * sidesteps it instead, leaving a white afterimage. Damage with nothing behind
 * it (falling, fire, drowning, the void, starving) still lands, and so does
 * anything that ignores invulnerability, like {@code /kill}.
 *
 * <p>After a dodge the body needs {@link #COOLDOWN} ticks before it can dodge
 * again; a hit inside that window lands as usual. That is the only limit, so
 * one attacker can rarely touch you, while a crowd or rapid fire can.
 */
public final class UltraInstinct {
    /** Ticks between dodges: half a second. */
    private static final int COOLDOWN = 10;
    /** How hard the sidestep pushes, sideways and away from the hit. */
    private static final double SIDESTEP = 0.9, BACKSTEP = 0.25, LIFT = 0.12;

    /** When each player can next dodge, in game time. */
    private static final Map<UUID, Long> READY = new ConcurrentHashMap<>();

    private UltraInstinct() {}

    static void register() {
        LivingAttackEvent.BUS.addListener((Predicate<LivingAttackEvent>) UltraInstinct::onAttacked);
        PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(
            event -> READY.remove(event.getEntity().getUUID()));
    }

    /** True cancels the attack: the hit was dodged. */
    private static boolean onAttacked(LivingAttackEvent event) {
        LivingEntity player = event.getEntity();
        if (!(player.level() instanceof ServerLevel level)
            || Transformation.of(player) != Form.ULTRA_INSTINCT
            || !dodgeable(player, event.getSource())) {
            return false;
        }
        long now = level.getGameTime();
        if (now < READY.getOrDefault(player.getUUID(), 0L)) {
            return false;
        }
        READY.put(player.getUUID(), now + COOLDOWN);
        sidestep(level, player, event.getSource());
        return true;
    }

    private static boolean dodgeable(LivingEntity player, DamageSource source) {
        Entity cause = source.getEntity() != null ? source.getEntity() : source.getDirectEntity();
        return cause != null && cause != player && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
    }

    /**
     * Step aside, across the line the hit came along, to whichever side has
     * room (picked at random when both do), and a little back from it.
     */
    private static void sidestep(ServerLevel level, LivingEntity player, DamageSource source) {
        Vec3 from = source.getSourcePosition();
        Vec3 away = from == null ? player.getLookAngle().reverse()
            : player.position().subtract(from);
        away = new Vec3(away.x, 0.0, away.z);
        away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
        Vec3 side = new Vec3(-away.z, 0.0, away.x);
        if (player.getRandom().nextBoolean()) {
            side = side.reverse();
        }
        if (!roomFor(player, side)) {
            side = side.reverse();
            if (!roomFor(player, side)) {
                side = Vec3.ZERO;
            }
        }
        // an afterimage where they stood
        level.sendParticles(ParticleTypes.END_ROD, player.getX(), player.getY() + 1.0, player.getZ(),
            14, 0.25, 0.5, 0.25, 0.01);
        level.sendParticles(ParticleTypes.CLOUD, player.getX(), player.getY() + 0.9, player.getZ(),
            6, 0.2, 0.4, 0.2, 0.02);
        level.playSound(null, player.getX(), player.getY(), player.getZ(),
            SoundEvents.PLAYER_ATTACK_NODAMAGE, player.getSoundSource(), 1.0F, 1.6F);
        player.setDeltaMovement(side.scale(SIDESTEP).add(away.scale(BACKSTEP)).add(0.0, LIFT, 0.0));
        // without this the server keeps the new velocity to itself
        player.hurtMarked = true;
    }

    /** Whether the player's box fits a block and a half that way. */
    private static boolean roomFor(LivingEntity player, Vec3 side) {
        return player.level().noCollision(player, player.getBoundingBox().move(side.scale(1.5)));
    }
}
