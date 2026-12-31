package com.hillysilly.hillysillymod.aiplayer.task;

import java.util.regex.Pattern;
import java.util.regex.Matcher;
import net.minecraftforge.server.ServerLifecycleHooks;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.Items;
import net.minecraft.server.MinecraftServer;
import net.minecraft.core.component.DataComponents;
import com.hillysilly.hillysillymod.jarvis.JarvisStatus;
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
    /** "mending", "protection_4", "enchanted_book (mending 1)", "potion_of_healing": what, in which item, and at least how much. */
    private static final Pattern SPECIAL = Pattern.compile("(?:(enchanted_book|splash_potion|lingering_potion|potion|tipped_arrow)"
        + "(?:_of)?_*\\(?)?([a-z_]+?)(?:_(\\d+))?\\)?");

    private final List<Item> items = new ArrayList<>();
    /** What else has to be so, besides being one of those. */
    private Predicate<ItemStack> special = stack -> true;

    public ItemFilter(String name) {
        String plain = name.strip().toLowerCase(Locale.ROOT).replace(' ', '_');
        this.name = plain.startsWith("minecraft:") ? plain.substring("minecraft:".length()) : plain;
        boolean tag = this.name.startsWith("#");
        Identifier id = Identifier.tryParse(tag ? this.name.substring(1) : this.name);
        if (id == null && !this.special()) {
            throw new BadStep("\"" + name + "\" is not an item id");
        }
        if (id == null) {
            return;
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
        if (!this.special()) {
            throw new BadStep("there is no item called " + name);
        }
    }

    /** An enchantment stands for a book of it, and the name of a potion for that potion. False if it is neither. */
    private boolean special() {
        Matcher match = SPECIAL.matcher(this.name);
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (!match.matches() || server == null) {
            return false;
        }
        String in = match.group(1);
        String what = match.group(2);
        int level = match.group(3) == null ? 1 : Integer.parseInt(match.group(3));
        Identifier id = Identifier.tryParse(what);
        if (id == null) {
            return false;
        }
        if ((in == null || in.equals("enchanted_book"))
            && server.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).containsKey(id)) {
            this.items.add(Items.ENCHANTED_BOOK);
            this.special = stack -> stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY).entrySet()
                .stream().anyMatch(entry -> entry.getKey().is(id) && entry.getIntValue() >= level);
            return true;
        }
        if (!"enchanted_book".equals(in) && BuiltInRegistries.POTION.containsKey(id)) {
            if (in != null) {
                this.items.add(BuiltInRegistries.ITEM.getValue(Identifier.withDefaultNamespace(in)));
            } else {
                this.items.addAll(List.of(Items.POTION, Items.SPLASH_POTION, Items.LINGERING_POTION));
            }
            // The long and the strong kind will do as well.
            this.special = stack -> stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).potion()
                .flatMap(potion -> potion.unwrapKey()).map(key -> key.identifier().getPath())
                .filter(is -> is.equals(what) || is.equals("long_" + what) || is.equals("strong_" + what)).isPresent();
            return true;
        }
        return false;
    }

    public List<Item> items() {
        return this.items;
    }

    @Override
    public boolean test(ItemStack stack) {
        return this.items.contains(stack.getItem()) && this.special.test(stack);
    }

    /** An item's id, without {@code minecraft:}. */
    public static String id(Item item) {

        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        return id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id;
    }

    /** The same, with what is special about it: "enchanted_book (mending 1)". */
    public static String describe(ItemStack stack) {
        return id(stack.getItem()) + JarvisStatus.special(stack);
    }

    @Override
    public String toString() {
        return this.name;
    }
}
