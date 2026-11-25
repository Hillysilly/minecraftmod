package com.hillysilly.hillysillymod.sea;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * One depth band of the Deep Sea: a range of height, and how far you can see
 * inside it.
 *
 * <p>Not a biome, and the generator's {@code orekit/bands.py} explains at
 * length why not. The short version is that the flat generator takes one fixed
 * biome and cannot vary it by height, and fog distance is not a biome property
 * in any case - a biome picks the water's colour, not how far you can see
 * through it. So a band is chosen from the player's own y, every frame.
 *
 * @param minY        inclusive floor
 * @param maxY        exclusive ceiling, so bands tile without overlapping
 * @param fogStart    where the water starts to close in, in blocks
 * @param fogEnd      where it becomes opaque
 * @param fogColor    packed 0xRRGGBB
 * @param nightVision whether a potion may push {@link #fogEnd} further out.
 *                    Where this is false the band's number is final, which is
 *                    the whole point of the two deep bands: no brewing your way
 *                    out of the dark.
 * @param darkness    whether to apply the warden's own darkness on top, for the
 *                    band where being unable to see is the point
 * @param renderDistance how far the client may draw inside this band, in
 *                    chunks, or 0 to leave the player's own setting alone. A
 *                    ceiling and never a floor - see {@code SeaRenderDistance}
 *                    for why an ocean needs one at all.
 */
public record SeaBand(
    String name,
    String displayName,
    int minY,
    int maxY,
    float fogStart,
    float fogEnd,
    int fogColor,
    boolean nightVision,
    boolean darkness,
    int renderDistance
) {
    /** Thrown when a band in the index cannot be read. */
    public static final class MalformedException extends RuntimeException {
        public MalformedException(String message) {
            super(message);
        }
    }

    /** Whether a given height falls in this band. */
    public boolean contains(int y) {
        return y >= this.minY && y < this.maxY;
    }

    public float red() {
        return ((this.fogColor >> 16) & 0xFF) / 255.0F;
    }

    public float green() {
        return ((this.fogColor >> 8) & 0xFF) / 255.0F;
    }

    public float blue() {
        return (this.fogColor & 0xFF) / 255.0F;
    }

    public static SeaBand parse(String source, JsonObject root) {
        return new SeaBand(
            string(source, root, "name"),
            string(source, root, "display_name"),
            (int) number(source, root, "min_y"),
            (int) number(source, root, "max_y"),
            number(source, root, "fog_start"),
            number(source, root, "fog_end"),
            (int) number(source, root, "fog_color"),
            bool(source, root, "night_vision"),
            bool(source, root, "darkness"),
            (int) number(source, root, "render_distance"));
    }

    private static JsonElement require(String source, JsonObject owner, String key) {
        JsonElement value = owner.get(key);
        if (value == null) {
            throw new MalformedException(source + ": missing \"" + key + "\"");
        }
        return value;
    }

    private static String string(String source, JsonObject owner, String key) {
        JsonElement value = require(source, owner, key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new MalformedException(source + ": \"" + key + "\" must be a string");
        }
        return value.getAsString();
    }

    private static boolean bool(String source, JsonObject owner, String key) {
        JsonElement value = require(source, owner, key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
            throw new MalformedException(
                source + ": \"" + key + "\" must be true or false");
        }
        return value.getAsBoolean();
    }

    private static float number(String source, JsonObject owner, String key) {
        JsonElement value = require(source, owner, key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new MalformedException(source + ": \"" + key + "\" must be a number");
        }
        return value.getAsFloat();
    }
}
