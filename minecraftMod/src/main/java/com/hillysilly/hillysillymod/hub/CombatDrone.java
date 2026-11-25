package com.hillysilly.hillysillymod.hub;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.ChatFormatting;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.Comparator;
import java.util.UUID;

/**
 * A combat drone: a small flying gun on its owner's {@link HubNetwork}.
 *
 * <p>With nothing to shoot it orbits the network's owner. Every half second it
 * looks for a target by its mode ({@link DroneMode}, kept on the network so
 * the hub can change it), never anyone on the network, their pets, or a drone
 * of the same network. It holds off six blocks from the target and fires a
 * laser pulse once a second when it has a clear line.
 *
 * <p>The pulse is a hit-scan: the damage lands as it fires, and the beam is
 * only drawn. The renderer draws it for a few ticks after each shot, counted
 * by a synced shot number, so no beam entity has to exist.
 *
 * <p>A drone the network no longer lists (forgotten at the hub, or its network gone) packs
 * itself back into an item where it is. Allies right-click it to change its
 * mode and shift-right-click it to pick it up. It can be hurt and killed by
 * anyone, its owner included, like any other mob.
 */
public class CombatDrone extends PathfinderMob {
    public static final ResourceKey<DamageType> DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE,
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "combat_drone"));

    /** How far it sees, and so shoots. */
    private static final double SIGHT = 20.0;
    /** How far it holds off from what it is shooting. */
    private static final double STANDOFF = 6.0;
    private static final int FIRE_TICKS = 20;
    private static final float DAMAGE_PER_SHOT = 5.0F;
    private static final int RETARGET_TICKS = 10;
    /** How long each shot's beam stays drawn. */
    public static final int BEAM_TICKS = 6;
    /** Beyond this its owner is out of reach and it holds where it is. */
    private static final double LEASH = 48.0;

    private static final EntityDataAccessor<Integer> BEAM_TARGET =
        SynchedEntityData.defineId(CombatDrone.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> SHOTS =
        SynchedEntityData.defineId(CombatDrone.class, EntityDataSerializers.INT);
    /** The mode's ordinal, for the label over its head. */
    private static final EntityDataAccessor<Integer> SHOWN_MODE =
        SynchedEntityData.defineId(CombatDrone.class, EntityDataSerializers.INT);

    private @Nullable UUID network;
    private @Nullable LivingEntity target;
    private int retarget;
    private int cooldown;
    /** Client side: ticks left to draw the last shot's beam. */
    public int beamTicks;

    public CombatDrone(EntityType<? extends CombatDrone> type, Level level) {
        super(type, level);
        this.moveControl = new FlyingMoveControl(this, 10, true);
        this.setNoGravity(true);
        this.setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
            .add(Attributes.MAX_HEALTH, 30.0)
            .add(Attributes.ARMOR, 6.0)
            .add(Attributes.FLYING_SPEED, 0.6)
            .add(Attributes.MOVEMENT_SPEED, 0.35)
            .add(Attributes.FOLLOW_RANGE, 32.0);
    }

    void link(HubNetwork network) {
        this.network = network.id;
    }

    /** Whether this drone belongs to that network. */
    boolean onNetwork(HubNetwork network) {
        return network.id.equals(this.network);
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        FlyingPathNavigation navigation = new FlyingPathNavigation(this, level);
        navigation.setCanOpenDoors(false);
        navigation.setCanFloat(true);
        return navigation;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(BEAM_TARGET, -1);
        builder.define(SHOTS, 0);
        builder.define(SHOWN_MODE, DroneMode.ENTITIES.ordinal());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (SHOTS.equals(key) && this.level().isClientSide()) {
            this.beamTicks = BEAM_TICKS;
        }
    }

    /** The mode to show over its head. */
    public DroneMode shownMode() {
        return DroneMode.byOrdinal(this.entityData.get(SHOWN_MODE));
    }

    /** Sets the label; synced only when it actually changes. */
    private void show(DroneMode mode) {
        this.entityData.set(SHOWN_MODE, mode.ordinal());
    }

    /** What the last shot hit, for the renderer. */
    public @Nullable Entity beamTarget() {
        return this.level().getEntity(this.entityData.get(BEAM_TARGET));
    }

    @Override
    public void tick() {
        super.tick();
        if (this.level().isClientSide() && this.beamTicks > 0) {
            this.beamTicks--;
        }
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        HubNetworks networks = HubNetworks.of(level.getServer());
        HubNetwork net = networks.get(this.network);
        if (net != null && networks.consumeRecall(net, this.getUUID())) {
            // recalled at the hub while not loaded: its item is already out
            this.discard();
            return;
        }
        DroneMode mode = net == null ? null : networks.modeOf(net, this.getUUID());
        if (mode == null) {
            // forgotten at the hub, or its network is gone: back into an item
            this.spawnAtLocation(level, DroneItem.of(net));
            this.discard();
            return;
        }
        this.show(mode);
        Player owner = level.getServer().getPlayerList().getPlayer(net.owner);
        if (owner != null && owner.level() != level) {
            owner = null;
        }

        if (--this.retarget <= 0 || !this.stillWanted(net, mode)) {
            this.retarget = RETARGET_TICKS;
            this.target = this.pick(level, net, mode);
        }
        if (this.cooldown > 0) {
            this.cooldown--;
        }
        if (this.target != null) {
            this.fight(level, owner);
        } else {
            this.follow(owner);
        }
    }

    private boolean stillWanted(HubNetwork net, DroneMode mode) {
        return this.target != null && this.target.level() == this.level()
            && this.distanceTo(this.target) <= SIGHT + 4.0 && this.wanted(this.target, net, mode);
    }

    private @Nullable LivingEntity pick(ServerLevel level, HubNetwork net, DroneMode mode) {
        return level.getEntitiesOfClass(LivingEntity.class, this.getBoundingBox().inflate(SIGHT),
                entity -> this.wanted(entity, net, mode) && this.distanceTo(entity) <= SIGHT
                    && this.hasLineOfSight(entity))
            .stream()
            .min(Comparator.comparingDouble(this::distanceToSqr))
            .orElse(null);
    }

    /** Whether this drone, in this mode, should be shooting that. */
    private boolean wanted(LivingEntity entity, HubNetwork net, DroneMode mode) {
        if (entity == this || !entity.isAlive() || entity.isSpectator() || entity instanceof ArmorStand) {
            return false;
        }
        if (entity instanceof Player player) {
            // the network is never a target, and creative players cannot be hurt
            return mode != DroneMode.ENTITIES && !player.isCreative() && !net.isMember(player.getUUID());
        }
        if (entity instanceof CombatDrone drone && net.id.equals(drone.network)) {
            return false;
        }
        if (entity instanceof OwnableEntity pet && pet.getOwner() instanceof Player keeper
            && net.isMember(keeper.getUUID())) {
            return false;
        }
        return switch (mode) {
            case ENTITIES -> entity instanceof Enemy
                || entity instanceof Mob mob && mob.getTarget() instanceof Player victim
                    && net.isMember(victim.getUUID());
            case PLAYERS -> false;
            case ALL -> true;
        };
    }

    private void fight(ServerLevel level, @Nullable Player owner) {
        LivingEntity aim = this.target;
        Vec3 away = this.position().subtract(aim.position()).multiply(1.0, 0.0, 1.0);
        away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
        Vec3 spot = aim.position().add(away.scale(STANDOFF)).add(0.0, aim.getBbHeight() + 2.0, 0.0);
        this.moveControl.setWantedPosition(spot.x, spot.y, spot.z, 1.0);
        this.getLookControl().setLookAt(aim, 30.0F, 30.0F);

        if (this.cooldown <= 0 && this.distanceTo(aim) <= SIGHT && this.hasLineOfSight(aim)) {
            var type = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DAMAGE);
            // the owner gets the credit, and the kill message names them
            DamageSource source = owner != null ? new DamageSource(type, this, owner)
                : new DamageSource(type, this);
            // Every shot lands. Vanilla ignores a hit for half a second after
            // the last unless it is bigger, so with many drones on one target
            // all but about two shots a second were thrown away (the user saw
            // 60 drones barely scratch things). The unibeam does the same.
            // The damage type is in minecraft:no_knockback, or that many hits
            // would knock the target out of range.
            aim.invulnerableTime = 0;
            aim.hurtServer(level, source, DAMAGE_PER_SHOT);
            this.entityData.set(BEAM_TARGET, aim.getId());
            this.entityData.set(SHOTS, this.entityData.get(SHOTS) + 1);
            this.playSound(SoundEvents.BLAZE_SHOOT, 0.5F, 1.8F);
            this.cooldown = FIRE_TICKS;
        }
    }

    /** Circles a little above its owner's head; each drone at its own place on the circle. */
    private void follow(@Nullable Player owner) {
        if (owner == null || this.distanceTo(owner) > LEASH) {
            this.hold();
            return;
        }
        double angle = this.tickCount * 0.03 + (this.getId() % 8) * (Math.PI / 4.0);
        Vec3 spot = owner.position().add(Math.cos(angle) * 2.5, owner.getBbHeight() + 1.2,
            Math.sin(angle) * 2.5);
        if (this.distanceToSqr(spot) > 1.0) {
            this.moveControl.setWantedPosition(spot.x, spot.y, spot.z, 1.0);
        }
        this.getLookControl().setLookAt(owner, 10.0F, 10.0F);
    }

    private void hold() {
        this.moveControl.setWantedPosition(this.getX(), this.getY(), this.getZ(), 0.5);
    }

    // Takes damage from anything, its own network included, like any mob: the
    // user found the old friendly-fire immunity made drones feel invincible.
    // Its own shots still never aim at the network, so it is only ever hurt
    // by someone hitting it.

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.IRON_GOLEM_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.IRON_GOLEM_DEATH;
    }

    /** A small machine: the golem's metal, pitched up. */
    @Override
    public float getVoicePitch() {
        return super.getVoicePitch() * 1.6F;
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!(this.level() instanceof ServerLevel level)) {
            return InteractionResult.SUCCESS;
        }
        HubNetworks networks = HubNetworks.of(level.getServer());
        HubNetwork net = networks.get(this.network);
        if (net == null || !net.isMember(player.getUUID())) {
            return InteractionResult.PASS;
        }
        if (player.isShiftKeyDown()) {
            ItemStack item = DroneItem.of(net);
            networks.forgetDrone(net, this.getUUID());
            if (!player.getInventory().add(item)) {
                this.spawnAtLocation(level, item);
            }
            this.discard();
            player.sendOverlayMessage(Component.literal("Drone packed up").withStyle(ChatFormatting.AQUA));
            return InteractionResult.SUCCESS;
        }
        DroneMode current = networks.modeOf(net, this.getUUID());
        DroneMode next = (current == null ? DroneMode.ENTITIES : current).next();
        networks.setDrone(net, this.getUUID(), next);
        this.show(next);
        this.target = null;
        player.sendOverlayMessage(Component.literal("Drone: " + next.label).withStyle(ChatFormatting.AQUA));
        return InteractionResult.SUCCESS;
    }

    /** Shot down: salvaged as a drone item, still linked, and off the network's list. */
    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (this.level() instanceof ServerLevel level) {
            HubNetworks networks = HubNetworks.of(level.getServer());
            HubNetwork net = networks.get(this.network);
            if (net != null) {
                networks.forgetDrone(net, this.getUUID());
            }
            this.spawnAtLocation(level, DroneItem.of(net));
        }
    }

    /**
     * Unloaded with its chunk (left behind, its owner gone off, logged out or
     * changed dimension): back into its network's storage rather than left
     * standing in a chunk nobody is in.
     */
    @Override
    public void onRemoval(RemovalReason reason) {
        super.onRemoval(reason);
        if ((reason == RemovalReason.UNLOADED_TO_CHUNK || reason == RemovalReason.UNLOADED_WITH_PLAYER)
            && this.level() instanceof ServerLevel level) {
            HubNetworks networks = HubNetworks.of(level.getServer());
            HubNetwork net = networks.get(this.network);
            if (net != null) {
                networks.stow(net, this.getUUID());
            }
        }
    }

    /**
     * Before the server saves for the last time, every drone goes into
     * storage: a world closing unloads everything, and doing it here, while
     * the network can still be saved, is what makes that stick.
     */
    static void stowAll(MinecraftServer server) {
        HubNetworks networks = HubNetworks.of(server);
        for (ServerLevel level : server.getAllLevels()) {
            for (CombatDrone drone : level.getEntities(HubContent.DRONE.get(), drone -> true)) {
                HubNetwork net = networks.get(drone.network);
                if (net != null) {
                    networks.stow(net, drone.getUUID());
                    networks.consumeRecall(net, drone.getUUID()); // discarded now; nothing to catch later
                }
                drone.discard();
            }
        }
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean requiresCustomPersistence() {
        return true;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        output.storeNullable("network", UUIDUtil.CODEC, this.network);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        this.network = input.read("network", UUIDUtil.CODEC).orElse(null);
    }
}
