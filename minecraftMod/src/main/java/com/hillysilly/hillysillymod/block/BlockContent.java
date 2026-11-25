package com.hillysilly.hillysillymod.block;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.ore.HarvestLevel;
import com.mojang.logging.LogUtils;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Registers one block for every terrain block found on the classpath.
 *
 * <p>Nothing here is new machinery. An ore's storage block is registered the
 * same way, from the same three numbers; the difference is only that a terrain
 * block belongs to no material, so its numbers come from its own definition
 * rather than from the ore that owns it.
 *
 * <p>Registration happens in a static initialiser for the same reason it does
 * in {@code OreContent} and {@code WeaponContent}: the deferred register has to
 * be full before the registry events fire.
 */
public final class BlockContent {
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final DeferredRegister<Block> BLOCKS =
        DeferredRegister.create(ForgeRegistries.BLOCKS, HillysillyMod.MODID);
    public static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(ForgeRegistries.ITEMS, HillysillyMod.MODID);

    /**
     * The sounds a definition may name. The generator holds the same list in
     * {@code orekit/blocks.py} and refuses anything outside it, so a name that
     * reaches here and is missing means the two have drifted - which is what
     * {@link #checkVocabulary} exists to say out loud.
     */
    private static final Map<String, SoundType> SOUNDS = Map.ofEntries(
        Map.entry("stone", SoundType.STONE),
        Map.entry("deepslate", SoundType.DEEPSLATE),
        Map.entry("tuff", SoundType.TUFF),
        Map.entry("calcite", SoundType.CALCITE),
        Map.entry("gravel", SoundType.GRAVEL),
        Map.entry("sand", SoundType.SAND),
        Map.entry("mud", SoundType.MUD),
        Map.entry("rooted_dirt", SoundType.ROOTED_DIRT),
        Map.entry("wet_grass", SoundType.WET_GRASS),
        Map.entry("metal", SoundType.METAL),
        Map.entry("wood", SoundType.WOOD),
        Map.entry("amethyst", SoundType.AMETHYST),
        // the deep ocean's volcanic end
        Map.entry("basalt", SoundType.BASALT),
        Map.entry("netherrack", SoundType.NETHERRACK),
        Map.entry("sulfur", SoundType.SULFUR));

    /** The map colours a definition may name, paired the same way. */
    private static final Map<String, MapColor> MAP_COLORS = Map.ofEntries(
        Map.entry("stone", MapColor.STONE),
        Map.entry("dirt", MapColor.DIRT),
        Map.entry("water", MapColor.WATER),
        Map.entry("sand", MapColor.SAND),
        Map.entry("color_blue", MapColor.COLOR_BLUE),
        Map.entry("color_light_blue", MapColor.COLOR_LIGHT_BLUE),
        Map.entry("color_cyan", MapColor.COLOR_CYAN),
        Map.entry("color_gray", MapColor.COLOR_GRAY),
        Map.entry("color_light_gray", MapColor.COLOR_LIGHT_GRAY),
        Map.entry("color_black", MapColor.COLOR_BLACK),
        Map.entry("terracotta_cyan", MapColor.TERRACOTTA_CYAN),
        Map.entry("terracotta_blue", MapColor.TERRACOTTA_BLUE),
        // the deep ocean's volcanic end
        Map.entry("color_red", MapColor.COLOR_RED),
        Map.entry("color_orange", MapColor.COLOR_ORANGE),
        Map.entry("color_purple", MapColor.COLOR_PURPLE),
        Map.entry("color_yellow", MapColor.COLOR_YELLOW),
        Map.entry("nether", MapColor.NETHER));

    private static final List<BlockEntry> ENTRIES = registerAll();

    private BlockContent() {}

    /** Every terrain block that loaded, in definition order. */
    public static List<BlockEntry> entries() {
        return ENTRIES;
    }

    /** One definition, the block it became, and the item that places it. */
    public record BlockEntry(BlockDefinition definition,
                             RegistryObject<Block> block,
                             RegistryObject<Item> item) {}

    private static List<BlockEntry> registerAll() {
        List<BlockDefinition> definitions = BlockDefinitions.loadAll();
        List<BlockEntry> entries = new ArrayList<>(definitions.size());
        for (BlockDefinition definition : definitions) {
            entries.add(register(definition));
        }
        return List.copyOf(entries);
    }

    private static BlockEntry register(BlockDefinition definition) {
        String id = definition.name();
        RegistryObject<Block> block = BLOCKS.register(id,
            () -> new Block(properties(definition)));
        RegistryObject<Item> item = ITEMS.register(id,
            () -> new BlockItem(block.get(), new Item.Properties()
                .setId(ITEMS.key(id))
                .useBlockDescriptionPrefix()));
        return new BlockEntry(definition, block, item);
    }

    private static BlockBehaviour.Properties properties(BlockDefinition definition) {
        BlockBehaviour.Properties properties = BlockBehaviour.Properties.of()
            .setId(BLOCKS.key(definition.name()))
            .mapColor(mapColor(definition))
            .instrument(NoteBlockInstrument.BASEDRUM)
            .sound(sound(definition))
            .strength(definition.hardness(), definition.blastResistance());

        // Two ways to end up needing a tool, and either is enough. A tier
        // named in the definition implies one; so does the flag on its own,
        // which is the state vanilla stone is in - a pickaxe of any tier.
        if (definition.requiresTool()
                || HarvestLevel.requiresCorrectTool(definition.harvestLevel())) {
            properties.requiresCorrectToolForDrops();
        }
        return properties;
    }

    /**
     * An unknown name costs the block its sound, not its existence. The
     * generator will not write one, so this only fires if the two lists have
     * drifted, and losing a step sound is a far better outcome than losing the
     * block that makes it.
     */
    private static SoundType sound(BlockDefinition definition) {
        SoundType found = SOUNDS.get(definition.sound());
        if (found == null) {
            LOGGER.error("Terrain block '{}' wants sound '{}', which is not one "
                + "this mod knows - falling back to stone",
                definition.name(), definition.sound());
            return SoundType.STONE;
        }
        return found;
    }

    private static MapColor mapColor(BlockDefinition definition) {
        MapColor found = MAP_COLORS.get(definition.mapColor());
        if (found == null) {
            LOGGER.error("Terrain block '{}' wants map colour '{}', which is not "
                + "one this mod knows - falling back to stone",
                definition.name(), definition.mapColor());
            return MapColor.STONE;
        }
        return found;
    }

    /**
     * Report any sound or map colour the generator will accept that this class
     * cannot turn into a real one.
     *
     * <p>The same contract the abilities keep, and for the same reason: the
     * generator refuses a name neither side knows, but only the mod can tell
     * whether a name the generator <em>allows</em> is one it can honour. Adding
     * a sound to {@code orekit/blocks.py} and forgetting the line here would
     * otherwise show up as a block that sounds wrong, months later, if at all.
     *
     * @param sounds    every name {@code blocks.py} will accept for "sound"
     * @param mapColors every name it will accept for "map_color"
     */
    public static void checkVocabulary(List<String> sounds, List<String> mapColors) {
        for (String name : sounds) {
            if (!SOUNDS.containsKey(name)) {
                LOGGER.error("The generator allows sound '{}', which BlockContent "
                    + "has no SoundType for - add it to SOUNDS", name);
            }
        }
        for (String name : mapColors) {
            if (!MAP_COLORS.containsKey(name)) {
                LOGGER.error("The generator allows map colour '{}', which "
                    + "BlockContent has no MapColor for - add it to MAP_COLORS",
                    name);
            }
        }
    }
}
