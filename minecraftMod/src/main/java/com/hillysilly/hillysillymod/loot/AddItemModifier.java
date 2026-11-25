package com.hillysilly.hillysillymod.loot;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifier;

/**
 * Adds one item to whatever a loot table already produced, when every
 * condition in the modifier's JSON passes.
 * <p>
 * Which table and how often are left to those conditions, so this one class
 * covers any "X also drops Y" rule. The elder guardian's eye is the first:
 * see {@code data/hillysillymod/loot_modifiers/elder_guardian_eye.json}, which
 * pairs {@code forge:loot_table_id} with {@code minecraft:random_chance}.
 * <p>
 * Adding to the drops rather than rewriting the table means vanilla keeps its
 * prismarine and sponge, and other mods' modifiers still get their turn.
 */
public final class AddItemModifier extends LootModifier {
    public static final MapCodec<AddItemModifier> CODEC = RecordCodecBuilder.mapCodec(
        instance -> codecStart(instance)
            .and(BuiltInRegistries.ITEM.byNameCodec()
                .fieldOf("item")
                .forGetter(modifier -> modifier.item))
            .apply(instance, AddItemModifier::new));

    private final Item item;

    public AddItemModifier(LootItemCondition[] conditions, Item item) {
        super(conditions);
        this.item = item;
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(LootTable table,
                                                 ObjectArrayList<ItemStack> generatedLoot,
                                                 LootContext context) {
        generatedLoot.add(new ItemStack(this.item));
        return generatedLoot;
    }

    @Override
    public MapCodec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
