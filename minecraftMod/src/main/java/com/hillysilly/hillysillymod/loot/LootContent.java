package com.hillysilly.hillysillymod.loot;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.serialization.MapCodec;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * The mod's global loot modifiers.
 * <p>
 * Only the codecs are registered here; which tables they touch is decided by
 * the JSON under {@code data/hillysillymod/loot_modifiers}, and a modifier is
 * inert until {@code data/forge/loot_modifiers/global_loot_modifiers.json}
 * lists it. The generator writes both.
 */
public final class LootContent {
    public static final DeferredRegister<MapCodec<? extends IGlobalLootModifier>> SERIALIZERS =
        DeferredRegister.create(ForgeRegistries.GLOBAL_LOOT_MODIFIER_SERIALIZERS,
            HillysillyMod.MODID);

    public static final RegistryObject<MapCodec<? extends IGlobalLootModifier>> ADD_ITEM =
        SERIALIZERS.register("add_item", () -> AddItemModifier.CODEC);

    private LootContent() {}
}
