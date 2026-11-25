package com.hillysilly.hillysillymod.ore;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.hillysilly.hillysillymod.ability.AbilityEntry;
import net.minecraft.world.item.equipment.ArmorType;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * One ore, exactly as {@code generate_ore_mod.py} wrote it into
 * {@code /hillysilly_ores}.
 * <p>
 * The generator normalises every definition before copying it here, so each
 * field is always present and already range-checked; this class only has to
 * read it. Anything the generator needs but the game does not - the three
 * colours, the texture templates, the worldgen numbers that became data files -
 * is simply ignored.
 */
public record OreDefinition(
    String name,
    String displayName,
    OreBlock ore,
    StorageBlock storageBlock,
    Tools tools,
    Armor armor,
    Smithing smithing,
    List<AbilityEntry> abilities
) {
    /** The ore block itself, and what it drops. */
    public record OreBlock(
        boolean enabled,
        String harvestLevel,
        float hardness,
        float blastResistance,
        float deepslateHardness,
        boolean deepslateVariant,
        int experienceMin,
        int experienceMax,
        boolean rawItem
    ) {}

    /** The 9-of-them storage block. */
    public record StorageBlock(
        boolean enabled,
        float hardness,
        float blastResistance,
        String harvestLevel
    ) {}

    /**
     * The five tools made from this ore, plus whichever of the weapon classes
     * it carries and the trident if it has one.
     *
     * <p>The three weapon classes default to on in the generator and the
     * trident to off, which is the difference between them: a trident is a
     * progression of its own that an ore opts into, while a scythe, a dagger
     * and a boomerang are simply what a tool set contains here.
     */
    public record Tools(
        boolean enabled,
        int durability,
        float miningSpeed,
        float attackDamageBonus,
        int enchantmentValue,
        String miningLevel,
        boolean trident,
        boolean scythe,
        boolean dagger,
        boolean boomerang
    ) {}

    /** The four armour pieces made from this ore. */
    public record Armor(
        boolean enabled,
        int durabilityMultiplier,
        Map<ArmorType, Integer> defense,
        float toughness,
        float knockbackResistance,
        int enchantmentValue,
        EquipSound equipSound
    ) {}


    /**
     * How this ore's gear is made. When it is smithed the generator writes no
     * crafting recipe for it, so the only route is the smithing table; all the
     * Java side needs to know is whether a template item has to exist and what
     * gear it applies to, since the recipes themselves are data.
     */
    public record Smithing(
        boolean enabled,
        boolean tools,
        boolean armor,
        boolean template
    ) {}

    /** Thrown when a definition on the classpath cannot be read. */
    public static final class MalformedException extends RuntimeException {
        public MalformedException(String message) {
            super(message);
        }
    }

    // ------------------------------------------------------------------
    // parsing
    // ------------------------------------------------------------------

    public static OreDefinition parse(String source, JsonObject root) {
        String name = string(source, root, "name");
        JsonObject ore = object(source, root, "ore");
        JsonObject storage = object(source, root, "storage_block");
        JsonObject tool = object(source, root, "tool");
        JsonObject armor = object(source, root, "armor");
        JsonObject smithing = object(source, root, "smithing");
        JsonArray abilities = array(source, root, "abilities");
        JsonObject experience = object(source, ore, "experience");
        JsonObject defense = object(source, armor, "defense");

        Map<ArmorType, Integer> defenseByType = new EnumMap<>(ArmorType.class);
        defenseByType.put(ArmorType.HELMET, integer(source, defense, "helmet"));
        defenseByType.put(ArmorType.CHESTPLATE, integer(source, defense, "chestplate"));
        defenseByType.put(ArmorType.LEGGINGS, integer(source, defense, "leggings"));
        defenseByType.put(ArmorType.BOOTS, integer(source, defense, "boots"));

        return new OreDefinition(
            name,
            string(source, root, "display_name"),
            new OreBlock(
                bool(source, ore, "enabled"),
                string(source, ore, "harvest_level"),
                number(source, ore, "hardness"),
                number(source, ore, "blast_resistance"),
                number(source, ore, "deepslate_hardness"),
                bool(source, ore, "deepslate_variant"),
                integer(source, experience, "min"),
                integer(source, experience, "max"),
                bool(source, ore, "raw_item")
            ),
            new StorageBlock(
                bool(source, storage, "enabled"),
                number(source, storage, "hardness"),
                number(source, storage, "blast_resistance"),
                string(source, storage, "harvest_level")
            ),
            new Tools(
                bool(source, tool, "enabled"),
                integer(source, tool, "durability"),
                number(source, tool, "mining_speed"),
                number(source, tool, "attack_damage_bonus"),
                integer(source, tool, "enchantment_value"),
                string(source, tool, "mining_level"),
                bool(source, tool, "trident"),
                bool(source, tool, "scythe"),
                bool(source, tool, "dagger"),
                bool(source, tool, "boomerang")
            ),
            new Armor(
                bool(source, armor, "enabled"),
                integer(source, armor, "durability_multiplier"),
                defenseByType,
                number(source, armor, "toughness"),
                number(source, armor, "knockback_resistance"),
                integer(source, armor, "enchantment_value"),
                EquipSound.byName(source, string(source, armor, "equip_sound"))
            ),
            new Smithing(
                bool(source, smithing, "enabled"),
                bool(source, smithing, "tools"),
                bool(source, smithing, "armor"),
                bool(source, object(source, smithing, "template"), "enabled")
            ),
            parseAbilities(source, abilities)
        );
    }

    private static List<AbilityEntry> parseAbilities(String source, JsonArray listed) {
        List<AbilityEntry> abilities = new ArrayList<>(listed.size());
        for (JsonElement element : listed) {
            if (!element.isJsonObject()) {
                throw new MalformedException(source + ": every ability must be an object");
            }
            JsonObject entry = element.getAsJsonObject();
            abilities.add(new AbilityEntry(
                string(source, entry, "ability"),
                string(source, entry, "trigger"),
                object(source, entry, "params")));
        }
        return List.copyOf(abilities);
    }

    private static JsonArray array(String source, JsonObject owner, String key) {
        JsonElement value = require(source, owner, key);
        if (!value.isJsonArray()) {
            throw new MalformedException(source + ": \"" + key + "\" must be a list");
        }
        return value.getAsJsonArray();
    }

    private static JsonElement require(String source, JsonObject owner, String key) {
        JsonElement value = owner.get(key);
        if (value == null) {
            throw new MalformedException(source + ": missing \"" + key + "\"");
        }
        return value;
    }

    private static JsonObject object(String source, JsonObject owner, String key) {
        JsonElement value = require(source, owner, key);
        if (!value.isJsonObject()) {
            throw new MalformedException(source + ": \"" + key + "\" must be an object");
        }
        return value.getAsJsonObject();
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

    private static int integer(String source, JsonObject owner, String key) {
        return (int) number(source, owner, key);
    }

    private static boolean bool(String source, JsonObject owner, String key) {
        JsonElement value = require(source, owner, key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) {
            throw new MalformedException(source + ": \"" + key + "\" must be true or false");
        }
        return value.getAsBoolean();
    }
}
