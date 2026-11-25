package com.hillysilly.hillysillymod.food;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * One cut of meat, exactly as {@code generate_ore_mod.py} wrote it into
 * {@code /hillysilly_foods}.
 *
 * <p>Two numbers and a name. Everything else about a piece of meat - what it
 * looks like, what drops it, how it is cooked and what it is called - is data
 * the game reads for itself.
 *
 * @param nutrition  hunger restored, in half-drumsticks. Vanilla's raw cod is
 *                   2, cooked cod 5, steak 8.
 * @param saturation the saturation <em>modifier</em>, not the saturation. The
 *                   builder multiplies it by the nutrition, which is why
 *                   vanilla writes 0.1 for raw cod and 0.8 for steak rather
 *                   than a number that looks like hunger.
 */
public record FoodDefinition(String id, int nutrition, float saturation) {
    /** Thrown when an entry in the index cannot be read. */
    public static final class MalformedException extends RuntimeException {
        public MalformedException(String message) {
            super(message);
        }
    }

    public static FoodDefinition parse(String source, JsonObject root) {
        String id = string(source, root, "id");
        int nutrition = (int) number(source, root, "nutrition");
        float saturation = number(source, root, "saturation");
        // A cut that restores nothing is a hand-edit gone wrong, not a design
        // choice: the item would be edible and do nothing at all, which looks
        // like a bug to whoever eats it and gives no hint where to look.
        if (nutrition <= 0) {
            throw new MalformedException(
                source + ": \"" + id + "\" has nutrition " + nutrition
                    + ", so eating it would do nothing");
        }
        return new FoodDefinition(id, nutrition, saturation);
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

    private static float number(String source, JsonObject owner, String key) {
        JsonElement value = require(source, owner, key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new MalformedException(source + ": \"" + key + "\" must be a number");
        }
        return value.getAsFloat();
    }
}
