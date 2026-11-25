package com.hillysilly.hillysillymod.hub;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.serialization.Codec;
import net.minecraft.core.GlobalPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Every hub network on the server, saved with the world
 * ({@code data/hillysillymod/hub_networks.dat}). Server thread only.
 *
 * <p>No data fixer: Forge allows none, leaving the format to us. Each field is
 * named in {@link HubNetwork#CODEC}, so adding one later with a default reads
 * old saves fine.
 */
public final class HubNetworks extends SavedData {
    private static final Codec<HubNetworks> CODEC = HubNetwork.CODEC.listOf()
        .xmap(HubNetworks::new, networks -> List.copyOf(networks.networks.values()));

    private static final SavedDataType<HubNetworks> TYPE = new SavedDataType<>(
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "hub_networks"),
        HubNetworks::new, CODEC, null);

    private final Map<UUID, HubNetwork> networks = new LinkedHashMap<>();

    private HubNetworks() {}

    private HubNetworks(List<HubNetwork> loaded) {
        loaded.forEach(network -> this.networks.put(network.id, network));
    }

    public static HubNetworks of(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }

    public @Nullable HubNetwork get(@Nullable UUID id) {
        return id == null ? null : this.networks.get(id);
    }

    HubNetwork create(Player owner) {
        HubNetwork network = HubNetwork.create(owner);
        this.networks.put(network.id, network);
        setDirty();
        return network;
    }

    // Every change goes through here, so nothing forgets to mark the save dirty.

    void addHub(HubNetwork network, GlobalPos pos) {
        if (!network.hubs.contains(pos)) {
            network.hubs.add(pos);
            setDirty();
        }
    }

    void removeHub(HubNetwork network, GlobalPos pos) {
        if (network.hubs.remove(pos)) {
            setDirty();
        }
    }

    void setAlly(HubNetwork network, UUID player, String name, boolean ally) {
        if (ally) {
            network.allies.put(player, name);
        } else {
            network.allies.remove(player);
        }
        setDirty();
    }

    void rename(HubNetwork network, String name) {
        network.name = name;
        setDirty();
    }

    @Nullable DroneMode modeOf(HubNetwork network, UUID drone) {
        return network.drones.get(drone);
    }

    void setDrone(HubNetwork network, UUID drone, DroneMode mode) {
        network.drones.put(drone, mode);
        setDirty();
    }

    /**
     * Takes every drone off the network at once and returns them, for their
     * items to be handed out. Each is also marked recalled, so one that is not
     * loaded now vanishes when it is, instead of dropping a second item.
     */
    List<UUID> recallAll(HubNetwork network) {
        List<UUID> drones = List.copyOf(network.drones.keySet());
        network.recalled.addAll(drones);
        network.drones.clear();
        setDirty();
        return drones;
    }

    /** True once, for a drone that was recalled: it should vanish without a drop. */
    boolean consumeRecall(HubNetwork network, UUID drone) {
        if (network.recalled.remove(drone)) {
            setDirty();
            return true;
        }
        return false;
    }

    /**
     * A flying drone goes back into storage: off the list, one more stored,
     * and marked recalled so that if the entity is ever loaded again it
     * vanishes instead of becoming a second drone.
     */
    void stow(HubNetwork network, UUID drone) {
        if (network.drones.remove(drone) != null) {
            network.recalled.add(drone);
            network.stored++;
            setDirty();
        }
    }

    void deposit(HubNetwork network, int count) {
        network.stored += count;
        setDirty();
    }

    /** One drone out of storage, if there is one. */
    boolean takeStored(HubNetwork network) {
        if (network.stored <= 0) {
            return false;
        }
        network.stored--;
        setDirty();
        return true;
    }

    void setOrbital(HubNetwork network, GlobalPos pos, boolean present) {
        if (present ? network.orbital.add(pos) : network.orbital.remove(pos)) {
            setDirty();
        }
    }

    void forgetDrone(HubNetwork network, UUID drone) {
        if (network.drones.remove(drone) != null) {
            setDirty();
        }
    }
}
