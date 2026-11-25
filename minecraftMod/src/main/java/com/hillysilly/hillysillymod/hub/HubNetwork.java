package com.hillysilly.hillysillymod.hub;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One network: who owns it, who is on it, and what is linked to it.
 *
 * <p>The network is its own record, saved with the world ({@link HubNetworks}),
 * and not part of any block. A hub is only the network's first controller,
 * and things join a network by its id. That is what lets this grow: a
 * multiblock controller, cables, or new devices only change how a device
 * finds the id, never where the network lives.
 *
 * <ul>
 *   <li>{@link #allies}: the player list. Allies are never targeted by the
 *       network's drones, and may open its hubs and command its drones. Only
 *       the owner edits the list.</li>
 *   <li>{@link #drones}: each linked drone's mode, by entity UUID. Kept here
 *       rather than on the drone so the hub can show and change a drone that
 *       is not loaded. A drone missing from this map has been forgotten.</li>
 *   <li>{@link #hubs}: where this network's hubs stand, the places it is
 *       managed from. The network itself is always active, hub or no hub,
 *       loaded or not (the user's call): nothing about it lives in a block.</li>
 *   <li>{@link #stored}: drones kept in the network rather than flying. They
 *       go in from the hub screen, and a flying drone whose chunk unloads
 *       goes back in by itself (see {@code CombatDrone#onRemoval}).</li>
 * </ul>
 */
public final class HubNetwork {
    public static final Codec<HubNetwork> CODEC = RecordCodecBuilder.create(instance -> instance.group(
        UUIDUtil.CODEC.fieldOf("id").forGetter(network -> network.id),
        UUIDUtil.CODEC.fieldOf("owner").forGetter(network -> network.owner),
        Codec.STRING.fieldOf("owner_name").forGetter(network -> network.ownerName),
        Codec.STRING.fieldOf("name").forGetter(network -> network.name),
        Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.STRING).fieldOf("allies")
            .forGetter(network -> network.allies),
        Codec.unboundedMap(UUIDUtil.STRING_CODEC, DroneMode.CODEC).fieldOf("drones")
            .forGetter(network -> network.drones),
        GlobalPos.CODEC.listOf().fieldOf("hubs").forGetter(network -> network.hubs),
        // optional: networks saved before recall existed have none
        UUIDUtil.CODEC_SET.optionalFieldOf("recalled", Set.of()).forGetter(network -> network.recalled),
        Codec.INT.optionalFieldOf("stored_drones", 0).forGetter(network -> network.stored),
        GlobalPos.CODEC.listOf().optionalFieldOf("orbital_lasers", List.of())
            .forGetter(network -> List.copyOf(network.orbital))
    ).apply(instance, HubNetwork::new));

    public final UUID id;
    public final UUID owner;
    String ownerName;
    String name;
    final Map<UUID, String> allies;
    final Map<UUID, DroneMode> drones;
    final List<GlobalPos> hubs;
    /**
     * Drones recalled while their chunk was not loaded. Their items have
     * already been handed out, so when one loads it vanishes rather than
     * packing itself into a second item.
     */
    final Set<UUID> recalled;
    int stored;
    /**
     * Where this network's orbital laser modules stand. Kept here, not found by
     * walking the blocks, so Jarvis knows the network has one wherever the
     * module is, loaded or not; each module keeps its own entry true (see
     * {@code OrbitalLaserBlockEntity}).
     */
    final Set<GlobalPos> orbital;

    private HubNetwork(UUID id, UUID owner, String ownerName, String name, Map<UUID, String> allies,
                       Map<UUID, DroneMode> drones, List<GlobalPos> hubs, Set<UUID> recalled,
                       int stored, List<GlobalPos> orbital) {
        this.id = id;
        this.owner = owner;
        this.ownerName = ownerName;
        this.name = name;
        // mutable copies: codecs hand back immutable collections
        this.allies = new LinkedHashMap<>(allies);
        this.drones = new LinkedHashMap<>(drones);
        this.hubs = new ArrayList<>(hubs);
        this.recalled = new HashSet<>(recalled);
        this.stored = Math.max(0, stored);
        this.orbital = new HashSet<>(orbital);
    }

    static HubNetwork create(Player owner) {
        String ownerName = owner.getGameProfile().name();
        return new HubNetwork(UUID.randomUUID(), owner.getUUID(), ownerName, ownerName + "'s network",
            Map.of(), Map.of(), List.of(), Set.of(), 0, List.of());
    }

    public String name() {
        return this.name;
    }

    public String ownerName() {
        return this.ownerName;
    }

    /** The owner or an ally: never a drone's target, and allowed to use the network. */
    public boolean isMember(UUID player) {
        return this.owner.equals(player) || this.allies.containsKey(player);
    }

    public boolean isOwner(UUID player) {
        return this.owner.equals(player);
    }

    public int hubCount() {
        return this.hubs.size();
    }

    /** Whether an orbital laser module is on this network. */
    public boolean hasOrbitalLaser() {
        return !this.orbital.isEmpty();
    }

    /** Drones kept in the network, not flying. */
    public int stored() {
        return this.stored;
    }
}
