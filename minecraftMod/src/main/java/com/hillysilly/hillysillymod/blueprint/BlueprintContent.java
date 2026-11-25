package com.hillysilly.hillysillymod.blueprint;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.resources.Identifier;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The blueprint table and the five blueprints it draws.
 *
 * <p>A blueprint is a drawing of an item: put the item and a sheet of paper
 * on the table and take the print. The paper is used up; the item is not,
 * since drawing a thing does not destroy it. Which item makes which print is
 * {@link #PRINTS}.
 */
public final class BlueprintContent {
    public static final DeferredRegister<Block> BLOCKS =
        DeferredRegister.create(ForgeRegistries.BLOCKS, HillysillyMod.MODID);
    public static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(ForgeRegistries.ITEMS, HillysillyMod.MODID);
    public static final DeferredRegister<MenuType<?>> MENUS =
        DeferredRegister.create(ForgeRegistries.MENU_TYPES, HillysillyMod.MODID);

    private static final String TABLE_ID = "blueprint_table";
    private static final String ASSEMBLY_ID = "suit_assembly_station";

    public static final RegistryObject<Block> TABLE = BLOCKS.register(TABLE_ID, () -> new BlueprintTableBlock(
        BlockBehaviour.Properties.of()
            .setId(BLOCKS.key(TABLE_ID))
            .mapColor(MapColor.WOOD)
            .instrument(NoteBlockInstrument.BASS)
            .strength(2.5F)
            .sound(SoundType.WOOD)
            .ignitedByLava()));
    public static final RegistryObject<Item> TABLE_ITEM = ITEMS.register(TABLE_ID, () -> new BlockItem(
        TABLE.get(), new Item.Properties().setId(ITEMS.key(TABLE_ID)).useBlockDescriptionPrefix()));

    /**
     * Where suits are put together: made from all five blueprints, a crafting
     * table and three blocks of titanium. It crafts the nanotech suit's chain,
     * like a crafting table with recipes of its own ({@link SuitAssemblyRecipes}).
     */
    public static final RegistryObject<Block> ASSEMBLY_STATION = BLOCKS.register(ASSEMBLY_ID,
        () -> new SuitAssemblyStationBlock(
        BlockBehaviour.Properties.of()
            .setId(BLOCKS.key(ASSEMBLY_ID))
            .mapColor(MapColor.METAL)
            .requiresCorrectToolForDrops()
            .strength(5.0F, 6.0F)
            .sound(SoundType.NETHERITE_BLOCK)));
    public static final RegistryObject<Item> ASSEMBLY_STATION_ITEM = ITEMS.register(ASSEMBLY_ID,
        () -> new BlockItem(ASSEMBLY_STATION.get(), new Item.Properties().setId(ITEMS.key(ASSEMBLY_ID))
            .useBlockDescriptionPrefix().rarity(Rarity.RARE)));

    public static final RegistryObject<MenuType<SuitAssemblyMenu>> ASSEMBLY_MENU =
        MENUS.register(ASSEMBLY_ID, () -> new MenuType<>(SuitAssemblyMenu::new, FeatureFlags.VANILLA_SET));

    /** Made at the Suit Assembly Station; the steps to the nanotech suit. */
    public static final RegistryObject<Item> NANOBOTS = ITEMS.register("nanobots",
        () -> new Item(new Item.Properties().setId(ITEMS.key("nanobots")).rarity(Rarity.UNCOMMON)));
    public static final RegistryObject<Item> ADVANCED_NANOBOTS = ITEMS.register("advanced_nanobots",
        () -> new Item(new Item.Properties().setId(ITEMS.key("advanced_nanobots")).rarity(Rarity.RARE)));

    public static final RegistryObject<MenuType<BlueprintTableMenu>> TABLE_MENU =
        MENUS.register(TABLE_ID, () -> new MenuType<>(BlueprintTableMenu::new, FeatureFlags.VANILLA_SET));

    public static final RegistryObject<Item> EGG_PRINT = print("egg_print");
    public static final RegistryObject<Item> FLYING_PRINT = print("flying_print");
    public static final RegistryObject<Item> TOTEM_PRINT = print("totem_print");
    public static final RegistryObject<Item> FUEL_PRINT = print("fuel_print");
    public static final RegistryObject<Item> ORE_PRINT = print("ore_print");

    /** What each print is drawn from. The titanium is this mod's ingot. */
    private static final Map<Supplier<Item>, RegistryObject<Item>> PRINTS = Map.of(
        () -> Items.DRAGON_EGG, EGG_PRINT,
        () -> Items.ELYTRA, FLYING_PRINT,
        () -> Items.TOTEM_OF_UNDYING, TOTEM_PRINT,
        () -> Items.LAVA_BUCKET, FUEL_PRINT,
        () -> ForgeRegistries.ITEMS.getValue(Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "titanium")),
        ORE_PRINT);

    private BlueprintContent() {}

    /** The print an item is drawn into, or null if it is not one of the five. */
    public static @Nullable Item printFor(ItemStack subject) {
        if (subject.isEmpty()) {
            return null;
        }
        for (Map.Entry<Supplier<Item>, RegistryObject<Item>> entry : PRINTS.entrySet()) {
            if (subject.is(entry.getKey().get())) {
                return entry.getValue().get();
            }
        }
        return null;
    }

    /** What the creative tab should show. */
    public static List<RegistryObject<Item>> tabItems() {
        return List.of(TABLE_ITEM, EGG_PRINT, FLYING_PRINT, TOTEM_PRINT, FUEL_PRINT, ORE_PRINT,
            ASSEMBLY_STATION_ITEM, NANOBOTS, ADVANCED_NANOBOTS);
    }

    public static void register(BusGroup modBusGroup) {
        BLOCKS.register(modBusGroup);
        ITEMS.register(modBusGroup);
        MENUS.register(modBusGroup);
    }

    private static RegistryObject<Item> print(String id) {
        return ITEMS.register(id, () -> new Item(new Item.Properties().setId(ITEMS.key(id))
            .stacksTo(16).rarity(Rarity.UNCOMMON)));
    }
}
