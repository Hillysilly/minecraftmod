package com.hillysilly.hillysillymod.weapon;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.hillysilly.hillysillymod.ability.AbilityEntry;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * One special weapon, exactly as {@code generate_ore_mod.py} wrote it into
 * {@code /hillysilly_weapons}.
 *
 * <p>As with the ores, the generator has already filled in every default and
 * checked every range, so this only has to read. The texture, the model, the
 * recipe and the tags are all data the game picks up on its own - what is left
 * for the mod is the item itself and the numbers behind a swing.
 *
 * @param attackSpeed swings per second, the way a player reads it: a diamond
 *                    sword is 1.6 and vanilla's mace 0.6. The attribute wants
 *                    the difference from {@code 4.0}, which {@link WeaponContent}
 *                    works out.
 * @param damage      the attack damage modifier, as vanilla's own item data
 *                    uses it - the tooltip adds the one point every hand has.
 * @param repair      the item or {@code #tag} that mends it, or null for none
 * @param scaling     set when the weapon's length is the player's to change,
 *                    in which case {@code damage} and {@code attackSpeed} are
 *                    derived from it and the values here are unused. Null for
 *                    every ordinary weapon.
 */
public record WeaponDefinition(
    String name,
    String displayName,
    int durability,
    float damage,
    float attackSpeed,
    float knockback,
    int enchantmentValue,
    @Nullable String repair,
    @Nullable Scaling scaling,
    boolean placed,
    boolean combo,
    boolean charge,
    List<AbilityEntry> abilities
) {
    /**
     * The rules a scaling weapon's numbers follow from its length.
     *
     * <p>Rules rather than values: damage and reach are proportional to the
     * length, speed is inverse to it, and the definition writes the constants.
     * See {@code _scaling} in {@code orekit/weapons.py} for what that means for
     * balance, which is not obvious.
     */
    public record Scaling(
        int minLength,
        int maxLength,
        int length,
        double damagePerBlock,
        double reachPerBlock,
        double speedConstant,
        double minSpeed,
        double maxSpeed
    ) {
        static Scaling parse(String source, JsonObject root) {
            return new Scaling(
                (int) number(source, root, "min_length"),
                (int) number(source, root, "max_length"),
                (int) number(source, root, "length"),
                number(source, root, "damage_per_block"),
                number(source, root, "reach_per_block"),
                number(source, root, "speed_constant"),
                number(source, root, "min_speed"),
                number(source, root, "max_speed"));
        }
    }

    /** Thrown when a definition on the classpath cannot be read. */
    public static final class MalformedException extends RuntimeException {
        public MalformedException(String message) {
            super(message);
        }
    }

    private static @Nullable Scaling scaling(String source, JsonObject root) {
        JsonElement value = root.get("scaling");
        if (value == null || value.isJsonNull()) {
            return null;
        }
        if (!value.isJsonObject()) {
            throw new MalformedException(source + ": \"scaling\" must be an object");
        }
        return Scaling.parse(source, value.getAsJsonObject());
    }

    public static WeaponDefinition parse(String source, JsonObject root) {
        JsonElement repair = root.get("repair");
        return new WeaponDefinition(
            string(source, root, "name"),
            string(source, root, "display_name"),
            (int) number(source, root, "durability"),
            number(source, root, "damage"),
            number(source, root, "attack_speed"),
            number(source, root, "knockback"),
            (int) number(source, root, "enchantment_value"),
            repair == null || repair.isJsonNull() ? null : repair.getAsString(),
            scaling(source, root),
            root.has("placed") && root.get("placed").getAsBoolean(),
            root.has("combo") && root.get("combo").getAsBoolean(),
            root.has("charge") && root.get("charge").getAsBoolean(),
            parseAbilities(source, root));
    }

    /**
     * What mends this weapon, if anything: an item id, or a {@code #tag} of
     * them. Null when the definition named neither, or named something
     * unparseable - a weapon that cannot be repaired is a lesser weapon, not a
     * broken mod.
     */
    public @Nullable Identifier repairId() {
        if (this.repair == null) {
            return null;
        }
        return Identifier.tryParse(this.repair.startsWith("#")
            ? this.repair.substring(1) : this.repair);
    }

    public boolean repairIsTag() {
        return this.repair != null && this.repair.startsWith("#");
    }

    private static JsonElement require(String source, JsonObject owner, String key) {
        JsonElement value = owner.get(key);
        if (value == null) {
            throw new MalformedException(source + ": missing \"" + key + "\"");
        }
        return value;
    }

    /**
     * The abilities this weapon carries, or none.
     *
     * <p>Tolerant of the key being absent, unlike most of this file: a weapon
     * without abilities is the ordinary case and every definition written
     * before they existed is one.
     */
    private static List<AbilityEntry> parseAbilities(String source, JsonObject root) {
        JsonElement listed = root.get("abilities");
        if (listed == null || listed.isJsonNull()) {
            return List.of();
        }
        if (!listed.isJsonArray()) {
            throw new MalformedException(source + ": \"abilities\" must be a list");
        }
        JsonArray array = listed.getAsJsonArray();
        List<AbilityEntry> abilities = new ArrayList<>(array.size());
        for (JsonElement element : array) {
            if (!element.isJsonObject()) {
                throw new MalformedException(
                    source + ": every ability must be an object");
            }
            JsonObject entry = element.getAsJsonObject();
            JsonElement params = entry.get("params");
            abilities.add(new AbilityEntry(
                string(source, entry, "ability"),
                string(source, entry, "trigger"),
                params != null && params.isJsonObject()
                    ? params.getAsJsonObject() : new JsonObject()));
        }
        return List.copyOf(abilities);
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
