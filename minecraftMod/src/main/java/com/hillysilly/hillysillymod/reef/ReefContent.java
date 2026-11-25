package com.hillysilly.hillysillymod.reef;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;
import java.util.Set;

/**
 * The reef's two hiding animals: a block each, an entity each, and the one
 * block entity that turns the first into the second.
 *
 * <p>Kept out of {@code BlockContent} and {@code EntityContent} on purpose.
 * Those two are about kinds of content - a terrain block, a mob - and these
 * are one piece of content that happens to be both, with the block and the
 * entity meaningless apart. Splitting them across the two classes would hide
 * the only interesting thing about them.
 */
public final class ReefContent {
    public static final DeferredRegister<Block> BLOCKS =
        DeferredRegister.create(ForgeRegistries.BLOCKS, HillysillyMod.MODID);
    public static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(ForgeRegistries.ITEMS, HillysillyMod.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
        DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, HillysillyMod.MODID);
    public static final DeferredRegister<EntityType<?>> ENTITIES =
        DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, HillysillyMod.MODID);

    // -- the block halves ---------------------------------------------------

    public static final RegistryObject<Block> STARFISH_BLOCK = dormant(ReefKind.STARFISH,
        MapColor.COLOR_ORANGE);
    public static final RegistryObject<Block> CLAM_BLOCK = dormant(ReefKind.CLAM,
        MapColor.SAND);

    public static final RegistryObject<Item> STARFISH_ITEM = blockItem(ReefKind.STARFISH,
        STARFISH_BLOCK);
    public static final RegistryObject<Item> CLAM_ITEM = blockItem(ReefKind.CLAM, CLAM_BLOCK);

    /**
     * One type for both blocks. A block entity type is a list of the blocks it
     * is valid on, and the behaviour here does not differ between them - which
     * animal wakes is read off {@link DormantBlock#kind()}.
     */
    public static final RegistryObject<BlockEntityType<DormantBlockEntity>> DORMANT_BLOCK_ENTITY =
        BLOCK_ENTITIES.register("dormant_reef", () -> new BlockEntityType<>(
            DormantBlockEntity::new,
            Set.of(STARFISH_BLOCK.get(), CLAM_BLOCK.get())));

    // -- the entity halves --------------------------------------------------

    public static final RegistryObject<EntityType<Starfish>> STARFISH =
        ENTITIES.register(ReefKind.STARFISH.id(), () -> EntityType.Builder
            .of(Starfish::new, MobCategory.WATER_AMBIENT)
            .sized(0.7F, 0.3F)
            .eyeHeight(0.2F)
            .clientTrackingRange(6)
            .build(entityKey(ReefKind.STARFISH)));

    public static final RegistryObject<EntityType<Clam>> CLAM =
        ENTITIES.register(ReefKind.CLAM.id(), () -> EntityType.Builder
            .of(Clam::new, MobCategory.WATER_AMBIENT)
            .sized(0.6F, 0.4F)
            .eyeHeight(0.3F)
            .clientTrackingRange(6)
            .build(entityKey(ReefKind.CLAM)));

    private ReefContent() {}

    /** The block a woken animal folds back into. */
    public static RegistryObject<Block> blockFor(ReefKind kind) {
        return kind == ReefKind.STARFISH ? STARFISH_BLOCK : CLAM_BLOCK;
    }

    /** The animal a block wakes into. */
    @SuppressWarnings("unchecked")
    public static RegistryObject<? extends EntityType<? extends ReefCreature>> entityFor(
            ReefKind kind) {
        return kind == ReefKind.STARFISH ? STARFISH : CLAM;
    }

    /** What the creative tab should show. */
    public static List<RegistryObject<Item>> tabItems() {
        return List.of(STARFISH_ITEM, CLAM_ITEM);
    }

    public static void register(BusGroup modBusGroup) {
        BLOCKS.register(modBusGroup);
        ITEMS.register(modBusGroup);
        BLOCK_ENTITIES.register(modBusGroup);
        ENTITIES.register(modBusGroup);
        // fired after registration and before common setup, on its own bus
        EntityAttributeCreationEvent.BUS.addListener(ReefContent::attributes);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(STARFISH.get(), ReefCreature.attributes().build());
        event.put(CLAM.get(), ReefCreature.attributes().build());
    }

    // ------------------------------------------------------------------

    private static RegistryObject<Block> dormant(ReefKind kind, MapColor color) {
        String id = kind.id();
        return BLOCKS.register(id, () -> new DormantBlock(kind,
            BlockBehaviour.Properties.of()
                .setId(BLOCKS.key(id))
                .mapColor(color)
                // an animal is not cover, and it comes away in one hit
                .noCollision()
                .noOcclusion()
                .instabreak()
                .sound(SoundType.WET_GRASS)
                .pushReaction(PushReaction.DESTROY)));
    }

    private static RegistryObject<Item> blockItem(ReefKind kind, RegistryObject<Block> block) {
        String id = kind.id();
        return ITEMS.register(id, () -> new BlockItem(block.get(),
            new Item.Properties().setId(ITEMS.key(id)).useBlockDescriptionPrefix()));
    }

    private static ResourceKey<EntityType<?>> entityKey(ReefKind kind) {
        return ResourceKey.create(Registries.ENTITY_TYPE,
            Identifier.fromNamespaceAndPath(HillysillyMod.MODID, kind.id()));
    }
}
