package com.hillysilly.hillysillymod.jarvis;

import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The player as they are when they speak, sent with every message so Jarvis
 * never has to ask: health, food, armour, level, and everything they carry.
 *
 * <pre>
 * Albert: health 18/20 (+4 absorption), food 17/20, armour 12, level 5.
 * Hotbar (holding 1): 1 diamond_sword [87%, enchanted]; 2 torch x64; 4 bread x9.
 * Worn: head iron_helmet [90%]; chest hillysillymod:nanotech_suit. Offhand: shield [100%].
 * Backpack: cobblestone x128, iron_ingot x12. Free slots: 21.
 * </pre>
 *
 * <p>Short on purpose: it goes with every message and stays in the
 * conversation. The hotbar keeps its slot numbers, since "what's in slot 3"
 * is a fair question; the backpack is totalled by item, since nobody asks
 * which stack is where. Vanilla ids lose their {@code minecraft:}.
 */
public final class JarvisStatus {
    private JarvisStatus() {}

    public static String of(ServerPlayer player) {
        StringBuilder out = new StringBuilder();
        out.append(String.format(Locale.ROOT, "%s: health %.0f/%.0f", player.getGameProfile().name(),
            player.getHealth(), player.getMaxHealth()));
        if (player.getAbsorptionAmount() > 0.0F) {
            out.append(String.format(Locale.ROOT, " (+%.0f absorption)", player.getAbsorptionAmount()));
        }
        out.append(String.format(Locale.ROOT, ", food %d/20, armour %d, level %d.",
            player.getFoodData().getFoodLevel(), player.getArmorValue(), player.experienceLevel));

        Inventory inventory = player.getInventory();
        List<String> hotbar = new ArrayList<>();
        for (int slot = 0; slot < Inventory.SELECTION_SIZE; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty()) {
                hotbar.add((slot + 1) + " " + describe(stack));
            }
        }
        out.append(" Hotbar (holding ").append(inventory.getSelectedSlot() + 1).append("): ")
            .append(hotbar.isEmpty() ? "empty" : String.join("; ", hotbar)).append('.');

        List<String> worn = new ArrayList<>();
        for (EquipmentSlot slot : new EquipmentSlot[] {
                EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack stack = player.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                worn.add(slot.getName() + " " + describe(stack));
            }
        }
        out.append(" Worn: ").append(worn.isEmpty() ? "nothing" : String.join("; ", worn)).append('.');
        ItemStack offhand = player.getItemBySlot(EquipmentSlot.OFFHAND);
        out.append(" Offhand: ").append(offhand.isEmpty() ? "empty" : describe(offhand)).append('.');

        Map<String, Integer> backpack = new LinkedHashMap<>();
        int free = 0;
        List<ItemStack> main = inventory.getNonEquipmentItems();
        for (int slot = Inventory.SELECTION_SIZE; slot < main.size(); slot++) {
            ItemStack stack = main.get(slot);
            if (stack.isEmpty()) {
                free++;
            } else {
                backpack.merge(name(stack), stack.getCount(), Integer::sum);
            }
        }
        List<String> carried = new ArrayList<>();
        backpack.forEach((item, count) -> carried.add(count > 1 ? item + " x" + count : item));
        out.append(" Backpack: ").append(carried.isEmpty() ? "empty" : String.join(", ", carried))
            .append(". Free slots: ").append(free).append('.');
        return out.toString();
    }

    /** One stack: its name, how many, and its wear, enchantment and custom name. */
    private static String describe(ItemStack stack) {
        List<String> notes = new ArrayList<>();
        if (stack.isDamageableItem() && stack.getMaxDamage() > 0) {
            notes.add(Math.round(100.0 * (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage())
                + "%");
        }
        if (stack.has(DataComponents.CUSTOM_NAME)) {
            notes.add("named \"" + stack.getHoverName().getString() + "\"");
        }
        return name(stack) + (stack.getCount() > 1 ? " x" + stack.getCount() : "")
            + (notes.isEmpty() ? "" : " [" + String.join(", ", notes) + "]");
    }

    private static String name(ItemStack stack) {
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
        return (id.startsWith("minecraft:") ? id.substring("minecraft:".length()) : id) + special(stack);
    }

    /** What its id does not say: " (mending 1)", " (fire_resistance)"; empty for most things. */
    public static String special(ItemStack stack) {
        List<String> parts = new ArrayList<>();
        for (ItemEnchantments enchantments : List.of(stack.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY),
                stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY))) {
            enchantments.entrySet().forEach(entry -> parts.add(entry.getKey().unwrapKey()
                .map(key -> key.identifier().getPath()).orElse("?") + " " + entry.getIntValue()));
        }
        stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).potion().flatMap(potion -> potion.unwrapKey())
            .ifPresent(key -> parts.add(key.identifier().getPath()));
        return parts.isEmpty() ? "" : " (" + String.join(", ", parts) + ")";
    }
}
