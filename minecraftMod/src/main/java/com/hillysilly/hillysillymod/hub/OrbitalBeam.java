package com.hillysilly.hillysillymod.hub;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

import java.util.UUID;

/**
 * An orbital strike: a red beam seven blocks wide from the sky to its target,
 * for five seconds ({@link #LIFE_TICKS}), burning everything in its column for
 * {@link #DAMAGE_PER_TICK} a tick, 500 a second.
 *
 * <p>An entity for the same reason the unibeam is one: it is the only thing
 * this Forge lets every client in range draw in the world. Its position is
 * the foot of the beam; with a target it moves to the target every tick, so
 * the beam follows it, and without one it holds where it was aimed. It is
 * never saved, so a beam cannot outlive the world closing.
 *
 * <p>Like a drone pulse, each hit clears the target's invulnerability frames
 * (or twenty hits a second would land as two) and does no knockback (its
 * damage type is in {@code minecraft:no_knockback}). The network's own are
 * never burned: its members, their pets, and its drones.
 */
public class OrbitalBeam extends Entity {
    public static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE,
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "orbital_laser"));

    public static final int LIFE_TICKS = 100;
    /** 500 a second. */
    private static final float DAMAGE_PER_TICK = 25.0F;
    /** Half of seven blocks. */
    public static final double RADIUS = 3.5;
    /** How far up the beam is drawn and burns. */
    public static final double HEIGHT = 256.0;

    private @Nullable UUID network;
    private @Nullable UUID caller;
    private @Nullable Entity target;

    public OrbitalBeam(EntityType<? extends OrbitalBeam> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    /** Fires one: at a target that it follows, or at a fixed spot when there is none. */
    static OrbitalBeam fire(ServerLevel level, HubNetwork network, ServerPlayer caller, @Nullable Entity target,
                            double x, double y, double z) {
        OrbitalBeam beam = new OrbitalBeam(HubContent.ORBITAL_BEAM.get(), level);
        beam.network = network.id;
        beam.caller = caller.getUUID();
        beam.target = target;
        beam.setPos(x, y, z);
        level.addFreshEntity(beam);
        level.playSound(null, x, y, z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 6.0F, 0.5F);
        return beam;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level() instanceof ServerLevel level) {
            if (this.tickCount > LIFE_TICKS) {
                level.playSound(null, getX(), getY(), getZ(), SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS,
                    6.0F, 0.5F);
                this.discard();
                return;
            }
            if (this.target != null && this.target.isAlive() && this.target.level() == level) {
                this.setPos(this.target.getX(), this.target.getY(), this.target.getZ());
            }
            this.burn(level);
            if (this.tickCount % 20 == 0) {
                level.playSound(null, getX(), getY(), getZ(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS,
                    3.0F, 0.6F);
            }
        } else {
            // where it meets the ground: fire and smoke thrown out of the column
            for (int i = 0; i < 6; i++) {
                double angle = this.random.nextDouble() * Math.PI * 2.0;
                double r = this.random.nextDouble() * RADIUS;
                this.level().addParticle(i % 2 == 0 ? ParticleTypes.FLAME : ParticleTypes.LARGE_SMOKE,
                    getX() + Math.cos(angle) * r, getY() + 0.1, getZ() + Math.sin(angle) * r,
                    0.0, 0.15 + this.random.nextDouble() * 0.2, 0.0);
            }
        }
    }

    private void burn(ServerLevel level) {
        HubNetwork net = HubNetworks.of(level.getServer()).get(this.network);
        Player caller = this.caller == null ? null : level.getServer().getPlayerList().getPlayer(this.caller);
        var type = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DAMAGE);
        DamageSource source = caller != null ? new DamageSource(type, this, caller) : new DamageSource(type, this);
        AABB column = new AABB(getX() - RADIUS, getY() - 2.0, getZ() - RADIUS,
            getX() + RADIUS, getY() + HEIGHT, getZ() + RADIUS);
        for (LivingEntity victim : level.getEntitiesOfClass(LivingEntity.class, column, this::burnable)) {
            double dx = victim.getX() - getX();
            double dz = victim.getZ() - getZ();
            if (dx * dx + dz * dz > (RADIUS + victim.getBbWidth() / 2.0) * (RADIUS + victim.getBbWidth() / 2.0)) {
                continue; // in the box's corners, outside the round beam
            }
            if (net != null && isFriendly(victim, net)) {
                continue;
            }
            victim.invulnerableTime = 0;
            victim.hurtServer(level, source, DAMAGE_PER_TICK);
        }
    }

    private boolean burnable(LivingEntity entity) {
        return entity.isAlive() && !entity.isSpectator() && !(entity instanceof ArmorStand)
            && !(entity instanceof Player player && player.isCreative());
    }

    /** The network's own: its members, their pets, and its drones. */
    static boolean isFriendly(Entity entity, HubNetwork net) {
        if (entity instanceof Player player) {
            return net.isMember(player.getUUID());
        }
        if (entity instanceof CombatDrone drone) {
            return drone.onNetwork(net);
        }
        return entity instanceof OwnableEntity pet && pet.getOwner() instanceof Player keeper
            && net.isMember(keeper.getUUID());
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {}

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {}

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {}
}
