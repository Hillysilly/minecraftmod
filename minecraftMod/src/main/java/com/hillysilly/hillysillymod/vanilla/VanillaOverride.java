package com.hillysilly.hillysillymod.vanilla;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One change to a vanilla item's stats, as the generator wrote it into
 * {@code /hillysilly_vanilla}.
 *
 * <p>Only items are here. A block's drops are a loot table, which the generator
 * writes straight into {@code data/minecraft} where it replaces vanilla's own
 * without any code being involved at all - see {@code orekit/overrides.py}.
 *
 * @param descriptionId what the mod matches on. An item knows this about itself
 *                      from the moment it is constructed, which is earlier than
 *                      the registry can be asked anything - and components are
 *                      gathered early. See {@link VanillaOverrides}.
 * @param attributes    attribute id to the amount its modifier should carry,
 *                      already converted out of the units a definition uses
 */
public record VanillaOverride(
    String target,
    String descriptionId,
    Map<Identifier, Double> attributes,
    @Nullable Integer durability,
    @Nullable Integer enchantmentValue
) {
    /** Thrown when a definition on the classpath cannot be read. */
    public static final class MalformedException extends RuntimeException {
        public MalformedException(String message) {
            super(message);
        }
    }

    public VanillaOverride {
        attributes = Map.copyOf(attributes);
    }

    public static VanillaOverride parse(String source, JsonObject root) {
        Map<Identifier, Double> attributes = new LinkedHashMap<>();
        JsonElement listed = root.get("attributes");
        if (listed != null && listed.isJsonObject()) {
            for (Map.Entry<String, JsonElement> entry
                    : listed.getAsJsonObject().entrySet()) {
                Identifier id = Identifier.tryParse(entry.getKey());
                if (id == null) {
                    throw new MalformedException(
                        source + ": \"" + entry.getKey() + "\" is not an attribute id");
                }
                attributes.put(id, entry.getValue().getAsDouble());
            }
        }
        return new VanillaOverride(
            string(source, root, "target"),
            string(source, root, "description_id"),
            attributes,
            optionalInt(root, "durability"),
            optionalInt(root, "enchantment_value"));
    }

    private static String string(String source, JsonObject owner, String key) {
        JsonElement value = owner.get(key);
        if (value == null || !value.isJsonPrimitive()
            || !value.getAsJsonPrimitive().isString()) {
            throw new MalformedException(source + ": \"" + key + "\" must be a string");
        }
        return value.getAsString();
    }

    private static @Nullable Integer optionalInt(JsonObject owner, String key) {
        JsonElement value = owner.get(key);
        return value == null || value.isJsonNull() ? null : value.getAsInt();
    }
}
