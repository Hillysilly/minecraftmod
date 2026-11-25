package com.hillysilly.hillysillymod.hub;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/**
 * What a combat drone goes after. Whatever the mode, it never targets its
 * network's owner or allies, nor drones of its own network.
 */
public enum DroneMode implements StringRepresentable {
    /** Hostile mobs, and any mob already attacking the owner or an ally. */
    ENTITIES("entities", "Target entities"),
    /** Players who are not on the network. */
    PLAYERS("players", "Target players"),
    /** Anything living that is not on the network. */
    ALL("all", "Target all");

    public static final Codec<DroneMode> CODEC = StringRepresentable.fromEnum(DroneMode::values);

    private final String id;
    public final String label;

    DroneMode(String id, String label) {
        this.id = id;
        this.label = label;
    }

    public DroneMode next() {
        return values()[(ordinal() + 1) % values().length];
    }

    public static DroneMode byOrdinal(int ordinal) {
        return ordinal >= 0 && ordinal < values().length ? values()[ordinal] : ENTITIES;
    }

    @Override
    public String getSerializedName() {
        return this.id;
    }
}
