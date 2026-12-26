package com.hillysilly.hillysillymod.aiplayer.task;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * A kind of item, as Claude names it: an id ({@code iron_ingot}), or any of a
 * tag ({@code #logs}; {@code planks} will do too, there being no such item).
 */
public final class ItemFilter implements Predicate<ItemStack> {
    private final String name;
    private final List<Item> items = new ArrayList<>();

    public ItemFilter(String name) {
        String plain = name.strip().toLowerCase(Locale.ROOT).replace(' ', '_');
        this.name = plain.startsWith("minecraft:") ? plain.substring("minecraft:".length()) : plain;
        boolean tag = this.name.startsWith("#");
        Identifier id = Identifier.tryParse(tag ? this.name.substring(1) : this.name);
        if (id == null) {
            throw new BadStep("\"" + name + "\" is not an item id");
        }
        if (!tag && BuiltInRegistries.ITEM.containsKey(id)) {
            this.items.add(BuiltInRegistries.ITEM.getValue(id));
            return;
        }
        for (Identifier maybe : List.of(id, id.withSuffix("s"))) {
            BuiltInRegistries.ITEM.get(TagKey.create(Registries.ITEM, maybe))
                .ifPresent(set -> set.forEach(item -> this.items.add(item.value())));
            if (!this.items.isEmpty()) {
                return;
            }
        }
        throw new BadStep("there is no item called " + name);
    }

    public List<Item> items() {
        return this.items;
    }

    @Override
    public boolean test(ItemStack stack) {
        return this.items.contains(stack.getItem());
    }

    /** An item's id, without {@code minecraft:}. */
    public static String id(Item item) {

        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
    }

    @Override
    public String toString() {
        return this.name;
    }
}
