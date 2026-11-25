package com.hillysilly.hillysillymod.ore;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

import java.util.Locale;
import java.util.Map;

/**
 * How capable an ore's own tools are: the "cannot harvest this" block tag they
 * carry. A netherite-level pickaxe is incorrect for nothing; a wooden one is
 * incorrect for most things.
 * <p>
 * Vanilla's ladder stops at netherite. Tiers past it are declared in
 * {@code tiers.json} on the generator side, which writes the block tags that
 * define them, so an unrecognised name here is not an error - it resolves to
 * {@code hillysillymod:incorrect_for_<name>_tool}, the tag the generator wrote.
 * That is what makes the ladder expandable without touching this mod: adding
 * "enderite" is a one-line edit to a JSON file, not a code change.
 */
public final class MiningLevel {
    private static final Map<String, TagKey<Block>> VANILLA = Map.of(
        "wood", BlockTags.INCORRECT_FOR_WOODEN_TOOL,
        "stone", BlockTags.INCORRECT_FOR_STONE_TOOL,
        "copper", BlockTags.INCORRECT_FOR_COPPER_TOOL,
        "iron", BlockTags.INCORRECT_FOR_IRON_TOOL,
        "gold", BlockTags.INCORRECT_FOR_GOLD_TOOL,
        "diamond", BlockTags.INCORRECT_FOR_DIAMOND_TOOL,
        "netherite", BlockTags.INCORRECT_FOR_NETHERITE_TOOL
    );

    private MiningLevel() {}

    /** The blocks tools of this level cannot harvest. */
    public static TagKey<Block> incorrectForDrops(String level) {
        String key = level.toLowerCase(Locale.ROOT);
        TagKey<Block> vanilla = VANILLA.get(key);
        if (vanilla != null) {
            return vanilla;
        }
        return TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(
            HillysillyMod.MODID, "incorrect_for_" + key + "_tool"));
    }

    /** Whether this level is one vanilla already knows about. */
    public static boolean isVanilla(String level) {
        return VANILLA.containsKey(level.toLowerCase(Locale.ROOT));
    }
}
