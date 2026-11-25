package com.hillysilly.hillysillymod.deep;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.effect.HillysillyEffects;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.DeathProtection;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ConsumeEffect;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.eventbus.api.bus.BusGroup;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The two deep-ocean blocks that do something.
 *
 * <p>Scoria is a {@code blockdef} - it is rock that happens to be red, and the
 * terrain-block schema says everything there is to say about it. These two are
 * not: one hurts you for standing on it and the other keeps a timer, and the
 * schema has no way to write either down. So they are here, hand-built,
 * beside the behaviour that is the only reason they exist - the same split
 * {@code ReefContent} makes for the same reason.
 */
public final class DeepContent {
    public static final DeferredRegister<Block> BLOCKS =
        DeferredRegister.create(ForgeRegistries.BLOCKS, HillysillyMod.MODID);
    public static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(ForgeRegistries.ITEMS, HillysillyMod.MODID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
        DeferredRegister.create(ForgeRegistries.BLOCK_ENTITY_TYPES, HillysillyMod.MODID);

    private static final String SCORCHING_MAGMA_ID = "scorching_magma";
    private static final String POISON_CORE_ID = "poison_core";
    private static final String ABYSS_TOTEM_ID = "abyss_totem";

    /** How long the abyss totem leaves you Worthy, in ticks: thirty seconds. */
    private static final int ABYSS_TOTEM_WORTHINESS = 600;

    /**
     * The floor of the hydrothermal vents. Vanilla's magma lit at 3; this
     * carries a little further, because the vent fields are the one place in
     * the dimension where the light on the seabed is the navigation.
     */
    public static final RegistryObject<Block> SCORCHING_MAGMA =
        BLOCKS.register(SCORCHING_MAGMA_ID, () -> new ScorchingMagmaBlock(
            BlockBehaviour.Properties.of()
                .setId(BLOCKS.key(SCORCHING_MAGMA_ID))
                .mapColor(MapColor.COLOR_PURPLE)
                .instrument(NoteBlockInstrument.BASEDRUM)
                .requiresCorrectToolForDrops()
                .lightLevel(state -> 5)
                .strength(0.5F)
                .sound(SoundType.BASALT)
                .emissiveRendering(state -> true)
                // Magma's own: after worldgen, look again at the block above,
                // which is what turns the water over a generated vent into a
                // bubble column - see ScorchingColumn.
                .postProcess((state, level, pos) -> pos.above())));

    /** The heart of a brimstone pool. See {@link PoisonCoreBlockEntity}. */
    public static final RegistryObject<Block> POISON_CORE =
        BLOCKS.register(POISON_CORE_ID, () -> new PoisonCoreBlock(
            BlockBehaviour.Properties.of()
                .setId(BLOCKS.key(POISON_CORE_ID))
                .mapColor(MapColor.COLOR_YELLOW)
                .instrument(NoteBlockInstrument.BASEDRUM)
                .requiresCorrectToolForDrops()
                .lightLevel(state -> 8)
                .strength(1.5F, 6.0F)
                .sound(SoundType.SULFUR)));

    public static final RegistryObject<Item> SCORCHING_MAGMA_ITEM =
        blockItem(SCORCHING_MAGMA_ID, SCORCHING_MAGMA);
    public static final RegistryObject<Item> POISON_CORE_ITEM =
        blockItem(POISON_CORE_ID, POISON_CORE);

    /**
     * A totem of undying, reforged in the deep - see the recipe in
     * {@code emit.py}. It saves you exactly as the vanilla totem does and then
     * leaves you {@link HillysillyEffects#WORTHINESS Worthy} for thirty seconds.
     *
     * <p>No class of its own, because a totem is not one: since 1.21.2 what
     * saves you is the {@code death_protection} data component, which the game
     * looks for on whatever is in either hand as you die, then consumes, plays
     * the totem animation for and applies. So this is an ordinary item carrying
     * that component, and vanilla does the rest.
     *
     * <p>The effects start from vanilla's own list rather than a copy of it -
     * clear everything, then Regeneration, Absorption and Fire Resistance -
     * so the "same as a normal totem" half stays true if Mojang ever changes
     * the numbers. Worthiness goes on the end, after the clear.
     *
     * <p>Rare rather than the vanilla totem's uncommon: one of the four things
     * that go into it is a totem.
     */
    public static final RegistryObject<Item> ABYSS_TOTEM =
        ITEMS.register(ABYSS_TOTEM_ID, () -> {
            List<ConsumeEffect> effects =
                new ArrayList<>(DeathProtection.TOTEM_OF_UNDYING.deathEffects());
            effects.add(new ApplyStatusEffectsConsumeEffect(new MobEffectInstance(
                HillysillyEffects.holderOf(HillysillyEffects.WORTHINESS),
                ABYSS_TOTEM_WORTHINESS)));
            return new Item(new Item.Properties()
                .setId(ITEMS.key(ABYSS_TOTEM_ID))
                .stacksTo(1)
                .rarity(Rarity.RARE)
                .component(DataComponents.DEATH_PROTECTION,
                    new DeathProtection(List.copyOf(effects))));
        });

    public static final RegistryObject<BlockEntityType<PoisonCoreBlockEntity>> POISON_CORE_ENTITY =
        BLOCK_ENTITIES.register(POISON_CORE_ID, () -> new BlockEntityType<>(
            PoisonCoreBlockEntity::new, Set.of(POISON_CORE.get())));

    private DeepContent() {}

    /** What the creative tab should show. */
    public static List<RegistryObject<Item>> tabItems() {
        return List.of(SCORCHING_MAGMA_ITEM, POISON_CORE_ITEM, ABYSS_TOTEM);
    }

    public static void register(BusGroup modBusGroup) {
        BLOCKS.register(modBusGroup);
        ITEMS.register(modBusGroup);
        BLOCK_ENTITIES.register(modBusGroup);
    }

    private static RegistryObject<Item> blockItem(String id, RegistryObject<Block> block) {
        return ITEMS.register(id, () -> new BlockItem(block.get(),
            new Item.Properties().setId(ITEMS.key(id)).useBlockDescriptionPrefix()));
    }
}
