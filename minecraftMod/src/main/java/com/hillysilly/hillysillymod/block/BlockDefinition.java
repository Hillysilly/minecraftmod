package com.hillysilly.hillysillymod.block;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * One terrain block, exactly as {@code generate_ore_mod.py} wrote it into
 * {@code /hillysilly_blocks}.
 *
 * <p>The least there is to a registered thing in this mod. An ore brings a
 * material, a set of gear and somewhere to generate; a special weapon brings
 * the numbers behind a swing. A terrain block brings only how hard it is to
 * break and what it sounds like doing so - its texture, model, loot table,
 * recipes and tags are all data the game picks up without the mod's help.
 *
 * <p>As everywhere else here, the generator has already filled in every
 * default and checked every value against a closed list, so this only has to
 * read.
 *
 * @param tool         which tool breaks it faster, or {@code "none"}. Only the
 *                     block tags act on this; it is carried for logging.
 * @param requiresTool whether the right tool is needed to get anything at all.
 *                     Separate from {@link #harvestLevel} because vanilla
 *                     stone needs a pickaxe of <em>any</em> tier, a state no
 *                     harvest level can express - vanilla ships no
 *                     {@code needs_wooden_tool} tag.
 * @param harvestLevel the tier required, or {@code "none"}. Which tools
 *                     qualify is decided entirely by the generated block tags,
 *                     so the block only needs the boolean this implies - the
 *                     same bargain {@code HarvestLevel} makes for the ores.
 */
public record BlockDefinition(
    String name,
    String displayName,
    String tool,
    boolean requiresTool,
    String harvestLevel,
    float hardness,
    float blastResistance,
    String sound,
    String mapColor
) {
    /** Thrown when a definition on the classpath cannot be read. */
    public static final class MalformedException extends RuntimeException {
        public MalformedException(String message) {
            super(message);
        }
    }

    public static BlockDefinition parse(String source, JsonObject root) {
        return new BlockDefinition(
            string(source, root, "name"),
            string(source, root, "display_name"),
            string(source, root, "tool"),
            bool(source, root, "requires_tool"),
            string(source, root, "harvest_level"),
            number(source, root, "hardness"),
            number(source, root, "blast_resistance"),
            string(source, root, "sound"),
            string(source, root, "map_color"));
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
