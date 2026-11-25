package com.hillysilly.hillysillymod.sea;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * How deep you may go, and what it costs past that.
 *
 * <p>The Deep Sea is the only thing in the mod that fights back by simply
 * existing. Below {@link #baselineY} the water crushes anyone not dressed for
 * it, the rate grows with how far past the line they are, and the only thing
 * that moves the line is what they are wearing. That is what turns the ore
 * ladder into a route downward rather than a shopping list: sunken silver buys
 * the water down to 175, which is where drowned mithril is, which buys it down
 * to 80, which is where abyssal aquamarine is.
 *
 * @param baselineY       where the water starts to bite with nothing on
 * @param blocksPerDamage the slope - this many blocks deeper is one more
 *                        damage a second
 * @param intervalTicks   how often the toll is taken
 * @param safeY           material name to the depth a <em>full set</em> of it
 *                        reaches
 */
public record CrushTable(int baselineY, double blocksPerDamage, int intervalTicks,
                         Map<String, Integer> safeY) {
    /** Thrown when the table cannot be read. */
    public static final class MalformedException extends RuntimeException {
        public MalformedException(String message) {
            super(message);
        }
    }

    /**
     * The depth a set of armour reaches, given how many pieces of each
     * material are being worn.
     *
     * <p>Each of the four slots is worth a quarter of the distance from the
     * baseline to that material's own depth. A full set of drowned mithril
     * therefore reaches exactly the 80 the plan gives it, and two pieces reach
     * half way from 250 to 80.
     *
     * <p>Interpolating rather than demanding a full set is a deliberate
     * reading of "full armor can withstand up to y &gt; -30". Four hard walls
     * would mean three of four aquamarine pieces are worth nothing at all,
     * which makes the last piece of a set feel like a toll rather than a
     * reward - and it would make mixing tiers, which is the natural thing to
     * do while climbing the ladder, strictly pointless.
     *
     * @param worn one entry per armour slot: the material, or null for a slot
     *             that is empty or holds something this table has never heard
     *             of
     */
    public double safeDepth(String[] worn) {
        double depth = this.baselineY;
        for (String material : worn) {
            Integer full = material == null ? null : this.safeY.get(material);
            if (full != null) {
                depth += (full - this.baselineY) / (double) worn.length;
            }
        }
        return depth;
    }

    /** Suffixes an armour item's id ends in. */
    private static final String[] PIECES = {
        "_chestplate", "_leggings", "_helmet", "_boots",
    };

    /**
     * Which of this mod's materials a piece of armour is made of, or null if
     * the stack is not a piece of this mod's armour.
     *
     * <p>Read off the item id rather than from a table, because the items
     * themselves are generated: every ore in {@code oredefs} produces
     * {@code <material>_helmet} and the rest, so the id is the only place the
     * material is written down that both sides already agree on.
     *
     * <p>Lives here, on the thing being keyed into, so that the damage and the
     * tooltip cannot come to different conclusions about what someone is
     * wearing.
     */
    public static String materialOf(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id == null || !HillysillyMod.MODID.equals(id.getNamespace())) {
            return null;
        }
        String path = id.getPath();
        for (String piece : PIECES) {
            if (path.endsWith(piece)) {
                return path.substring(0, path.length() - piece.length());
            }
        }
        return null;
    }

    /** Damage a second at this height, or zero if the water is not biting. */
    public double damagePerSecond(double y, double safeDepth) {
        if (y >= safeDepth) {
            return 0.0;
        }
        return (safeDepth - y) / this.blocksPerDamage;
    }

    public static CrushTable parse(String source, JsonObject root) {
        Map<String, Integer> safe = new LinkedHashMap<>();
        JsonElement listed = root.get("armor");
        if (listed == null || !listed.isJsonArray()) {
            throw new MalformedException(source + ": crush needs an \"armor\" list");
        }
        for (JsonElement element : listed.getAsJsonArray()) {
            if (!element.isJsonObject()) {
                throw new MalformedException(source + ": a crush armor entry is "
                    + "not an object");
            }
            JsonObject entry = element.getAsJsonObject();
            safe.put(string(source, entry, "material"),
                (int) number(source, entry, "safe_y"));
        }
        return new CrushTable(
            (int) number(source, root, "baseline_y"),
            number(source, root, "blocks_per_damage"),
            (int) number(source, root, "interval_ticks"),
            Map.copyOf(safe));
    }

    private static JsonElement require(String source, JsonObject owner, String key) {
        JsonElement value = owner.get(key);
        if (value == null) {
            throw new MalformedException(source + ": crush is missing \""
                + key + "\"");
        }
        return value;
    }

    private static String string(String source, JsonObject owner, String key) {
        JsonElement value = require(source, owner, key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new MalformedException(source + ": \"" + key
                + "\" must be a string");
        }
        return value.getAsString();
    }

    private static double number(String source, JsonObject owner, String key) {
        JsonElement value = require(source, owner, key);
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
            throw new MalformedException(source + ": \"" + key
                + "\" must be a number");
        }
        return value.getAsDouble();
    }
}
