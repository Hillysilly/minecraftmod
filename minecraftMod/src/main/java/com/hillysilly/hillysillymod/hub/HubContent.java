package com.hillysilly.hillysillymod.hub;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The network hub and the combat drone: a player's own network
 * ({@link HubNetwork}), its controller block, and the first device on it.
 */
public final class HubContent {
    public static final DeferredRegister<Block> BLOCKS =
        DeferredRegister.create(ForgeRegistries.BLOCKS, HillysillyMod.MODID);
    public static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(ForgeRegistries.ITEMS, HillysillyMod.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
        DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, HillysillyMod.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
        DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, HillysillyMod.MODID);
    public static final DeferredRegister<DataComponentType<?>> COMPONENTS =
        DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, HillysillyMod.MODID);
    public static final DeferredRegister<MenuType<?>> MENUS =
        DeferredRegister.create(ForgeRegistries.MENU_TYPES, HillysillyMod.MODID);

    /** The hub's suit dock, where a nanotech suit is linked to the network. */
    public static final RegistryObject<MenuType<SuitDockMenu>> SUIT_DOCK =
        MENUS.register("suit_dock", () -> new MenuType<>(SuitDockMenu::new, FeatureFlags.VANILLA_SET));

    /** The Network Controller; still {@code network_hub}, so placed ones survive the split. */
    private static final String HUB_ID = "network_hub";
    private static final String DRONE_HUB_ID = "network_drone_hub";
    private static final String SUIT_STATION_ID = "network_suit_station";
    private static final String ORBITAL_LASER_ID = "network_orbital_laser";
    private static final String DRONE_ID = "combat_drone";

    /**
     * Which network an item belongs to: a hub item remembers the network its
     * block ran, so placing it again brings that network back; a drone item
     * remembers the network it was linked to at a hub.
     */
    public static final RegistryObject<DataComponentType<UUID>> NETWORK =
        COMPONENTS.register("hub_network", () -> DataComponentType.<UUID>builder()
            .persistent(UUIDUtil.CODEC)
            .networkSynchronized(UUIDUtil.STREAM_CODEC)
            .build());

    public static final RegistryObject<Block> HUB = BLOCKS.register(HUB_ID, () -> new HubBlock(
        BlockBehaviour.Properties.of()
            .setId(BLOCKS.key(HUB_ID))
            .mapColor(MapColor.COLOR_CYAN)
            // Drops for any tool: losing a network's hub to the wrong tool
            // would be harsh. A pickaxe is just faster (mineable/pickaxe).
            .strength(5.0F, 1200.0F)
            .lightLevel(state -> 7)
            .sound(SoundType.COPPER)));

    public static final RegistryObject<Item> HUB_ITEM = ITEMS.register(HUB_ID, () -> new BlockItem(
        HUB.get(), new Item.Properties().setId(ITEMS.key(HUB_ID)).useBlockDescriptionPrefix()
            .rarity(Rarity.UNCOMMON)));

    /** Where drones are linked, stored, deployed and commanded. */
    public static final RegistryObject<Block> DRONE_HUB = BLOCKS.register(DRONE_HUB_ID,
        () -> new DroneHubBlock(device(DRONE_HUB_ID)));
    public static final RegistryObject<Item> DRONE_HUB_ITEM = blockItem(DRONE_HUB_ID, DRONE_HUB);

    /** Where a nanotech suit is docked to link its Jarvis to the network. */
    public static final RegistryObject<Block> SUIT_STATION = BLOCKS.register(SUIT_STATION_ID,
        () -> new SuitStationBlock(device(SUIT_STATION_ID)));
    public static final RegistryObject<Item> SUIT_STATION_ITEM = blockItem(SUIT_STATION_ID, SUIT_STATION);

    /** The module that gives a network Jarvis's orbital strike. */
    public static final RegistryObject<Block> ORBITAL_LASER = BLOCKS.register(ORBITAL_LASER_ID,
        () -> new OrbitalLaserBlock(device(ORBITAL_LASER_ID)));
    public static final RegistryObject<Item> ORBITAL_LASER_ITEM = blockItem(ORBITAL_LASER_ID, ORBITAL_LASER);
    public static final RegistryObject<BlockEntityType<OrbitalLaserBlockEntity>> ORBITAL_LASER_ENTITY =
        BLOCK_ENTITIES.register(ORBITAL_LASER_ID, () -> new BlockEntityType<>(OrbitalLaserBlockEntity::new,
            Set.of(ORBITAL_LASER.get())));

    /** The beam itself: never saved, seen from far off. */
    public static final RegistryObject<EntityType<OrbitalBeam>> ORBITAL_BEAM =
        ENTITIES.register("orbital_beam", () -> EntityType.Builder
            .<OrbitalBeam>of(OrbitalBeam::new, MobCategory.MISC)
            .sized(0.5F, 0.5F)
            .noSave()
            .fireImmune()
            .clientTrackingRange(16)
            .updateInterval(1)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "orbital_beam"))));

    public static final RegistryObject<BlockEntityType<HubBlockEntity>> HUB_ENTITY =
        BLOCK_ENTITIES.register(HUB_ID, () -> new BlockEntityType<>(HubBlockEntity::new, Set.of(HUB.get())));

    public static final RegistryObject<EntityType<CombatDrone>> DRONE =
        ENTITIES.register(DRONE_ID, () -> EntityType.Builder
            .of(CombatDrone::new, MobCategory.MISC)
            .sized(0.8F, 0.5F)
            .eyeHeight(0.25F)
            .clientTrackingRange(10)
            .build(ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(HillysillyMod.MODID, DRONE_ID))));

    public static final RegistryObject<Item> DRONE_ITEM = ITEMS.register(DRONE_ID, () -> new DroneItem(
        new Item.Properties().setId(ITEMS.key(DRONE_ID)).stacksTo(16).rarity(Rarity.UNCOMMON)));

    private HubContent() {}

    /** What the creative tab should show. */
    public static List<RegistryObject<Item>> tabItems() {
        return List.of(HUB_ITEM, DRONE_HUB_ITEM, SUIT_STATION_ITEM, ORBITAL_LASER_ITEM, DRONE_ITEM);
    }

    /** A network device's block: the controller's steel, a little softer. */
    private static BlockBehaviour.Properties device(String id) {
        return BlockBehaviour.Properties.of()
            .setId(BLOCKS.key(id))
            .mapColor(MapColor.COLOR_CYAN)
            .strength(3.5F, 1200.0F)
            .lightLevel(state -> 5)
            .sound(SoundType.COPPER);
    }

    private static RegistryObject<Item> blockItem(String id, RegistryObject<Block> block) {
        return ITEMS.register(id, () -> new BlockItem(block.get(),
            new Item.Properties().setId(ITEMS.key(id)).useBlockDescriptionPrefix()));
    }

    public static void register(BusGroup modBusGroup) {
        BLOCKS.register(modBusGroup);
        ITEMS.register(modBusGroup);
        BLOCK_ENTITIES.register(modBusGroup);
        ENTITIES.register(modBusGroup);
        COMPONENTS.register(modBusGroup);
        MENUS.register(modBusGroup);
        EntityAttributeCreationEvent.BUS.addListener(
            event -> event.put(DRONE.get(), CombatDrone.createAttributes().build()));
        HubSync.register();
        // a closing world puts every drone away, see CombatDrone#stowAll
        net.minecraftforge.event.server.ServerStoppingEvent.BUS.addListener(
            event -> CombatDrone.stowAll(event.getServer()));
    }
}
