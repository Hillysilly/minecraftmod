package com.hillysilly.hillysillymod.sea;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.Identifier;

/**
 * A biome's claim on the colour of the water it is seen through.
 *
 * <p>A band decides how far you can see and, until this existed, what colour
 * the water was while you did - so a biome could paint its fog all it liked
 * and the band painted straight over it. That was tolerable while every biome
 * down there was some shade of blue. It is not tolerable in the deep ocean,
 * where the tint <em>is</em> the biome: a graveyard is olivine green and a
 * vent field is red, and neither reads at all through a band insisting on navy.
 *
 * <p>A tint claims the colour and nothing else. {@code fogStart} and
 * {@code fogEnd} still come from the band, because how far light carries is a
 * property of the depth rather than of what is lying on the floor.
 *
 * @param biome    the biome this applies in
 * @param fogColor packed 0xRRGGBB
 * @param strength how much of it to take, 0 to 1. Short of 1 the band still
 *                 shows through, which is what keeps the abyss dark in every
 *                 biome rather than merely tinted.
 * @param maxY     how high the tint reaches
 * @param fade     how many blocks below {@link #maxY} it takes to let go
 */
public record SeaTint(Identifier biome, int fogColor, float strength,
                      int maxY, float fade) {
    /**
     * How much of this tint applies to a camera at height {@code y}.
     *
     * <p>A biome is the same biome at every height above it - the climate
     * entries leave {@code depth} wide open - so a vent field would otherwise
     * paint the water red for the three hundred blocks between its floor and
     * the surface, long after there is anything red to see. The ceiling is the
     * floor of the zone above, and the fade stops it being a line you cross.
     */
    public float strengthAt(double y) {
        if (y >= this.maxY) {
            return 0.0F;
        }
        if (this.fade <= 0.0F || y <= this.maxY - this.fade) {
            return this.strength;
        }
        return this.strength * (float) ((this.maxY - y) / this.fade);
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

    public static SeaTint parse(String source, JsonObject root) {
        String id = string(source, root, "biome");
        Identifier biome = Identifier.tryParse(id);
        if (biome == null) {
            throw new SeaBand.MalformedException(
                source + ": \"biome\" is not an id: " + id);
        }
        return new SeaTint(biome, (int) number(source, root, "fog_color"),
            number(source, root, "strength"),
            (int) number(source, root, "max_y"),
            number(source, root, "fade"));
    }

    private static JsonElement require(String source, JsonObject owner, String key) {
        JsonElement value = owner.get(key);
        if (value == null) {
            throw new SeaBand.MalformedException(source + ": missing \"" + key + "\"");
        }
        return value;
    }

    private static String string(String source, JsonObject owner, String key) {
        JsonElement value = require(source, owner, key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new SeaBand.MalformedException(
                source + ": \"" + key + "\" must be a string");
        }
        return value.getAsString();
    }

    private static float number(String source, JsonObject owner, String key) {
        JsonElement value = require(source, owner, key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new SeaBand.MalformedException(
                source + ": \"" + key + "\" must be a number");
        }
        return value.getAsFloat();
    }
}
