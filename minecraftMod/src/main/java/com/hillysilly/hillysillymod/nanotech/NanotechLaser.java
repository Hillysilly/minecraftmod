package com.hillysilly.hillysillymod.nanotech;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The suit's unibeam: a beam from the arc reactor to whatever the wearer's
 * crosshair is on, held for as long as the key is.
 *
 * <p>It is an entity for one reason: there is nowhere else to draw it from. This
 * Forge has no hook for drawing into the world, the wearer's own body is not
 * drawn at all in first person, and an entity is drawn in both, by every
 * client in range, and is gone when it is discarded. It carries only its
 * owner's id. Where the beam runs is worked out from the owner each time -
 * on the server to burn things, and on each client every frame to draw it -
 * so it follows the wearer's aim smoothly rather than a tick behind it.
 *
 * <p>Everything the beam touches between the reactor and the first solid block
 * takes its {@link Emitter}'s damage, every tick. For the unibeam that is 100 a second only
 * because the hit's invulnerability frames are cleared first: vanilla ignores
 * any hit within half a second of the last unless it is bigger, which would
 * cut a steady beam to 10 a second. The damage type is in
 * {@code minecraft:no_knockback}, or twenty hits a second would push a
 * target out of the beam.
 *
 * <p>Everything that makes it the suit's beam rather than any beam - who may
 * keep it going, where it leaves the body, how hard it hits, how thick and
 * what colour it is drawn, its damage type - is a method, so another beam
 * can be this class with those overridden (the transformations' ki blast,
 * {@code transform/KiBeam}). {@code client/NanotechLaserRenderer} draws any
 * of them.
 */
public class NanotechLaser extends Entity {
    public static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE,
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "nanotech_laser"));

    /** Blocks the beam reaches when it hits nothing. */
    public static final double RANGE = 48.0;

    /**
     * Where a beam comes from, and how hard it hits. Damage is per tick, 20
     * ticks a second: the unibeam does 100 a second (it was 1 a tick, for 20,
     * until the user asked for five times that), and each hand a quarter of
     * it. The radii are the drawn beam's, core and glow; {@code reach} is how
     * far from the centre line a body still counts as touching it.
     */
    public enum Emitter {
        CHEST(5.0F, 0.06F, 0.11F, 0.25),
        RIGHT_HAND(1.25F, 0.035F, 0.07F, 0.2),
        LEFT_HAND(1.25F, 0.035F, 0.07F, 0.2);

        public final float damagePerTick;
        public final float coreRadius;
        public final float glowRadius;
        final double reach;

        Emitter(float damagePerTick, float coreRadius, float glowRadius, double reach) {
            this.damagePerTick = damagePerTick;
            this.coreRadius = coreRadius;
            this.glowRadius = glowRadius;
            this.reach = reach;
        }

        public boolean hand() {
            return this != CHEST;
        }
    }

    private static final EntityDataAccessor<Integer> OWNER =
        SynchedEntityData.defineId(NanotechLaser.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> EMITTER =
        SynchedEntityData.defineId(NanotechLaser.class, EntityDataSerializers.INT);

    public NanotechLaser(EntityType<? extends NanotechLaser> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    static NanotechLaser fire(ServerLevel level, Player owner, Emitter emitter) {
        NanotechLaser beam = new NanotechLaser(NanotechSuit.LASER.get(), level);
        beam.entityData.set(OWNER, owner.getId());
        beam.entityData.set(EMITTER, emitter.ordinal());
        beam.setPos(origin(owner, 1.0F, emitter));
        level.addFreshEntity(beam);
        return beam;
    }

    public @Nullable Player owner() {
        return this.level().getEntity(this.ownerId()) instanceof Player player ? player : null;
    }

    public int ownerId() {
        return this.entityData.get(OWNER);
    }

    public Emitter emitter() {
        return Emitter.values()[Mth.clamp(this.entityData.get(EMITTER), 0, Emitter.values().length - 1)];
    }

    /** For a subclass: whose beam this is. Set before it is added to the level. */
    protected void setOwner(Player owner) {
        this.entityData.set(OWNER, owner.getId());
    }

    // --- what a subclass overrides ---------------------------------------

    /** Server side, every tick: whether the beam keeps going. */
    protected boolean stillFiring(Player owner) {
        return NanotechSuit.isFiring(owner, this);
    }

    /** Where the beam leaves the body this frame. */
    public Vec3 from(Player owner, float partialTick) {
        return origin(owner, partialTick, this.emitter());
    }

    protected float damagePerTick() {
        return this.emitter().damagePerTick;
    }

    /** How far from the centre line a body still counts as in the beam. */
    protected double reach() {
        return this.emitter().reach;
    }

    /** The drawn beam's core radius, in blocks. */
    public float coreRadius() {
        return this.emitter().coreRadius;
    }

    /** The drawn beam's glow radius, in blocks. */
    public float glowRadius() {
        return this.emitter().glowRadius;
    }

    /** ARGB. */
    public int color() {
        return 0xFFFFD21F;
    }

    protected ResourceKey<DamageType> damageType() {
        return DAMAGE;
    }

    /**
     * Where the beam leaves the suit. The unibeam: the arc reactor, a little
     * under the eyes and in front of the chest. A hand: the palm of an arm
     * raised straight at the crosshair, as the wearer's arm is posed while it
     * fires - the shoulder, which turns with the body, then an arm's length
     * along the line of sight.
     */
    public static Vec3 origin(Player player, float partialTick, Emitter emitter) {
        Vec3 look = player.getViewVector(partialTick);
        Vec3 eye = player.getEyePosition(partialTick);
        float scale = player.getScale();
        if (!emitter.hand()) {
            Vec3 ahead = new Vec3(look.x, 0.0, look.z);
            ahead = ahead.lengthSqr() < 1.0E-4 ? Vec3.ZERO : ahead.normalize().scale(0.3);
            return eye.add(0.0, -0.45 * scale, 0.0).add(ahead);
        }
        double yaw = Math.toRadians(Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot));
        // the shoulder pivot: 5 pixels to the side, 4 below the eyes
        double side = (emitter == Emitter.RIGHT_HAND ? 0.3125 : -0.3125) * scale;
        Vec3 shoulder = eye.add(-Math.cos(yaw) * side, -0.245 * scale, -Math.sin(yaw) * side);
        return shoulder.add(look.scale(0.7 * scale));
    }

    /**
     * Where the crosshair lands: the first block along the wearer's line of
     * sight, or {@link #RANGE} out. The beam starts at the chest but ends here,
     * so it hits what is aimed at.
     */
    public static Vec3 target(Player player, float partialTick) {
        Vec3 eye = player.getEyePosition(partialTick);
        Vec3 end = eye.add(player.getViewVector(partialTick).scale(RANGE));
        HitResult hit = player.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS ? end : hit.getLocation();
    }

    @Override
    public void tick() {
        super.tick();
        Player owner = this.owner();
        if (this.level() instanceof ServerLevel level) {
            if (owner == null || !owner.isAlive() || !this.stillFiring(owner)) {
                this.discard();
                return;
            }
            Vec3 from = this.from(owner, 1.0F);
            this.setPos(from);
            this.burn(level, owner, from, target(owner, 1.0F));
        } else if (owner != null) {
            Vec3 to = target(owner, 1.0F);
            for (int i = 0; i < 2; i++) {
                this.level().addParticle(ParticleTypes.ELECTRIC_SPARK, to.x, to.y, to.z,
                    (this.random.nextDouble() - 0.5) * 0.3, this.random.nextDouble() * 0.2,
                    (this.random.nextDouble() - 0.5) * 0.3);
            }
            if (this.random.nextInt(3) == 0) {
                this.level().addParticle(ParticleTypes.SMALL_FLAME, to.x, to.y, to.z, 0.0, 0.02, 0.0);
            }
        }
    }

    private void burn(ServerLevel level, Player owner, Vec3 from, Vec3 to) {
        DamageSource source = new DamageSource(
            level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(this.damageType()), owner);
        double reach = this.reach();
        float damage = this.damagePerTick();
        AABB around = new AABB(from, to).inflate(reach);
        for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, around,
            entity -> entity != owner && entity.isAlive() && !entity.isSpectator())) {
            AABB body = target.getBoundingBox().inflate(reach);
            if (body.contains(from) || body.clip(from, to).isPresent()) {
                target.invulnerableTime = 0;
                target.hurtServer(level, source, damage);
            }
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(OWNER, -1);
        builder.define(EMITTER, Emitter.CHEST.ordinal());
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {}

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {}
}
