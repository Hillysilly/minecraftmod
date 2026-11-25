package com.hillysilly.hillysillymod.ability;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

/**
 * The settings one ability was given, read by the implementation that wanted
 * them.
 *
 * <p>The generator has already checked every one against the catalog and filled
 * in the defaults, so a key named here is always present and always in range.
 * These readers therefore do no defaulting of their own - they throw, and
 * {@link Abilities#create} turns that into one logged ability rather than a
 * broken game.
 */
public record AbilityParams(String ability, JsonObject json) {

    /** Thrown when a parameter is missing or is not what it should be. */
    public static final class BadParam extends RuntimeException {
        BadParam(String message) {
            super(message);
        }
    }

    private JsonElement require(String key) {
        JsonElement value = json.get(key);
        if (value == null) {
            throw new BadParam(ability + ": missing \"" + key + "\"");
        }
        return value;
    }

    public int integer(String key) {
        return (int) number(key);
    }

    public float number(String key) {
        JsonElement value = require(key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new BadParam(ability + ": \"" + key + "\" must be a number");
        }
        return value.getAsFloat();
    }

    public boolean bool(String key) {
        JsonElement value = require(key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
            throw new BadParam(ability + ": \"" + key + "\" must be true or false");
        }
        return value.getAsBoolean();
    }

    public String text(String key) {
        JsonElement value = require(key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new BadParam(ability + ": \"" + key + "\" must be a string");
        }
        return value.getAsString();
    }

    public Identifier id(String key) {
        Identifier id = Identifier.tryParse(text(key));
        if (id == null) {
            throw new BadParam(ability + ": \"" + key + "\" is not a valid id");
        }
        return id;
    }

    /**
     * An attribute modifier operation, by the name the catalog allows.
     * Vanilla spells these the same way in its own data files.
     */
    public AttributeModifier.Operation operation(String key) {
        String name = text(key);
        for (AttributeModifier.Operation operation : AttributeModifier.Operation.values()) {
            if (operation.getSerializedName().equals(name)) {
                return operation;
            }
        }
        throw new BadParam(ability + ": no attribute operation called \"" + name + "\"");
    }

    /**
     * A mob effect from the registry.
     * <p>
     * Unlike everything else here, this can fail on a perfectly well-formed
     * definition: the generator cannot know which effects another mod will have
     * registered, so an id that is simply not there is a real possibility and
     * gets a message that says as much.
     */
    public Holder<MobEffect> mobEffect(String key) {
        Identifier id = id(key);
        return BuiltInRegistries.MOB_EFFECT.get(id)
            .orElseThrow(() -> new BadParam(ability + ": no mob effect called " + id));
    }

    /** An attribute from the registry, with the same caveat as effects. */
    public Holder<Attribute> attribute(String key) {
        Identifier id = id(key);
        return BuiltInRegistries.ATTRIBUTE.get(id)
            .orElseThrow(() -> new BadParam(ability + ": no attribute called " + id));
    }
}
