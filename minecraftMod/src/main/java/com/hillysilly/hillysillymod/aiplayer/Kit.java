package com.hillysilly.hillysillymod.aiplayer;

import com.hillysilly.hillysillymod.aiplayer.task.ItemFilter;
import com.hillysilly.hillysillymod.fakeplayer.FightBrain;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.level.Level;
import net.minecraft.core.HolderSet;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;



import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * What an AI player does with its inventory: the right tool for a block, its
 * weapon, food and shield where the fight brain looks for them, armour on.
 *
 * <p>Items only ever swap places, which any player could do with the
 * inventory open. The one liberty is that it takes no time.
 */
public final class Kit {
    /** Blocks nobody will miss, for bridges and pillars. */
    private static final Set<Item> THROWAWAY = Set.of(Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.DIRT,
        Items.STONE, Items.DEEPSLATE, Items.NETHERRACK, Items.ANDESITE, Items.DIORITE, Items.GRANITE, Items.TUFF,
        Items.BLACKSTONE, Items.BASALT, Items.END_STONE, Items.SANDSTONE);

    /** Worth going back for, besides gear better than stone. */
    private static final Set<Item> VALUABLE = Set.of(Items.IRON_INGOT, Items.GOLD_INGOT, Items.DIAMOND, Items.OBSIDIAN,
        Items.BUCKET, Items.WATER_BUCKET, Items.LAVA_BUCKET, Items.BLAZE_ROD, Items.BLAZE_POWDER, Items.ENDER_PEARL,
        Items.ENDER_EYE, Items.ARROW, Items.GOLDEN_APPLE);
    private static final HolderSet<Item> RAW = HolderSet.direct(Item::builtInRegistryHolder, Items.BEEF, Items.PORKCHOP,
        Items.MUTTON, Items.RABBIT, Items.COD, Items.SALMON, Items.POTATO);
    /** Building blocks it keeps; past this, rock is left lying. */
    private static final int ENOUGH_ROCK = 192;

    private Kit() {
    }

    // ---- tools -----------------------------------------------------------

    /** Ticks to mine this block standing still with the best thing carried. */
    static double ticks(ItemStack tool, BlockState state, float hardness) {
        if (hardness <= 0.0F) {
            return 1.0;
        }
        boolean drops = !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
        return Math.ceil(hardness * (drops ? 30.0 : 100.0) / tool.getDestroySpeed(state));
    }

    public static double breakTicks(AiPlayer bot, BlockState state, float hardness) {
        return ticks(bot.getInventory().getItem(toolSlot(bot, state, hardness)), state, hardness);
    }

    /** Whether anything carried would make this block drop something. */
    public static boolean canHarvest(AiPlayer bot, BlockState state) {
        return !state.requiresCorrectToolForDrops()
            || find(bot, stack -> stack.isCorrectToolForDrops(state)) >= 0;
    }

    /** Puts the best tool for this block in hand. */
    static void holdToolFor(AiPlayer bot, BlockState state, float hardness) {
        hold(bot, toolSlot(bot, state, hardness));
    }

    private static int toolSlot(AiPlayer bot, BlockState state, float hardness) {
        Inventory inventory = bot.getInventory();
        // What is in hand wins a tie, so nothing is swapped, or worn out, for nothing.
        int best = inventory.getSelectedSlot();
        double least = price(inventory.getItem(best), state, hardness);
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            double ticks = price(inventory.getItem(slot), state, hardness);
            if (ticks < least) {
                least = ticks;
                best = slot;
            }
        }
        return best;
    }

    /** Ticks, but dearer for tools worth keeping: stone is for wearing out a stone pickaxe on. */
    private static double price(ItemStack tool, BlockState state, float hardness) {
        return ticks(tool, state, hardness) * (tool.getMaxDamage() > 200 ? 2.1 : 1.0);
    }

    // ---- building blocks -------------------------------------------------

    public static int throwaways(AiPlayer bot) {
        return count(bot, stack -> THROWAWAY.contains(stack.getItem()));
    }

    /** Whether this is rock or dirt, which only ever fills a gap. */
    public static boolean isFiller(String item) {
        return THROWAWAY.stream().anyMatch(filler -> named(item).test(new ItemStack(filler)));
    }

    public static boolean holdThrowaway(AiPlayer bot) {
        return THROWAWAY.contains(bot.getMainHandItem().getItem())
            || hold(bot, find(bot, stack -> THROWAWAY.contains(stack.getItem())));
    }

    /** Whether it has more than enough of this common rock already. */
    public static boolean isSurplus(AiPlayer bot, ItemStack stack) {
        return THROWAWAY.contains(stack.getItem()) && throwaways(bot) >= ENOUGH_ROCK;
    }

    /** Throws out rock it has too much of. False if that made no room. */
    public static boolean tidy(AiPlayer bot) {
        for (int slot = Inventory.INVENTORY_SIZE - 1; slot >= 0 && throwaways(bot) > ENOUGH_ROCK; slot--) {
            ItemStack stack = bot.getInventory().getItem(slot);
            if (THROWAWAY.contains(stack.getItem())) {
                bot.throwOut(bot.getInventory().removeItem(slot, stack.getCount()));

            }
        }
        return bot.getInventory().getFreeSlot() >= 0;
    }

    // ---- finding and holding ---------------------------------------------

    /** The first slot, hotbar first, holding something like this; -1 if none does. */
    public static int find(AiPlayer bot, Predicate<ItemStack> test) {
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = bot.getInventory().getItem(slot);
            if (!stack.isEmpty() && test.test(stack)) {
                return slot;
            }
        }
        return -1;
    }

    public static int count(AiPlayer bot, Predicate<ItemStack> test) {
        int count = 0;
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = bot.getInventory().getItem(slot);
            if (!stack.isEmpty() && test.test(stack)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    /** Matches an item id, with or without {@code minecraft:}. */
    public static Predicate<ItemStack> named(String id) {
        String full = id.contains(":") ? id : "minecraft:" + id;
        return stack -> BuiltInRegistries.ITEM.getKey(stack.getItem()).toString().equals(full);
    }

    /** Puts what is in this slot in the main hand, by way of the hotbar. False for -1. */
    public static boolean hold(AiPlayer bot, int slot) {
        if (slot < 0) {
            return false;
        }
        Inventory inventory = bot.getInventory();
        if (!Inventory.isHotbarSlot(slot)) {
            int to = inventory.getSuitableHotbarSlot();
            swap(inventory, slot, to);
            slot = to;
        }
        if (slot != inventory.getSelectedSlot()) {
            bot.actions.hotbar(slot);
        }
        return true;
    }

    private static void swap(Inventory inventory, int a, int b) {
        ItemStack held = inventory.getItem(a);
        inventory.setItem(a, inventory.getItem(b));
        inventory.setItem(b, held);
    }

    public static int foodSlot(AiPlayer bot) {
        int best = -1;
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            if (nutrition(bot.getInventory().getItem(slot))
                > (best < 0 ? 0 : nutrition(bot.getInventory().getItem(best)))) {
                best = slot;
            }
        }
        if (best < 0 && bot.getFoodData().getFoodLevel() < 18 && bot.getHealth() < bot.getMaxHealth() * 0.6F) {
            // It makes one hungry, but gives back several times what that costs, and without food nothing heals.
            return find(bot, stack -> stack.is(Items.ROTTEN_FLESH));
        }
        return best;
    }

    /** Whether the best it has to eat would be a waste to eat raw while it isn't starving. */
    public static boolean betterCooked(AiPlayer bot) {
        int slot = foodSlot(bot);
        return slot >= 0 && bot.getInventory().getItem(slot).is(RAW) && bot.getFoodData().getFoodLevel() > 6;
    }

    /** How filling this is; 0 for what it won't eat of its own accord. */
    private static int nutrition(ItemStack stack) {
        // Golden apples are for fights, and the rest of these do more harm than good.
        return !stack.has(DataComponents.FOOD) || !stack.has(DataComponents.CONSUMABLE)
            || stack.is(Items.GOLDEN_APPLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE)
            || stack.is(Items.ROTTEN_FLESH) || stack.is(Items.SPIDER_EYE) || stack.is(Items.POISONOUS_POTATO)
            || stack.is(Items.PUFFERFISH) || stack.is(Items.CHORUS_FRUIT) || stack.is(Items.SUSPICIOUS_STEW)
            || stack.is(Items.CHICKEN) ? 0 : stack.get(DataComponents.FOOD).nutrition();
    }

    /** What it carries that would be worth going back for, in words; empty if nothing is. */
    static String valuables(AiPlayer bot) {
        Map<String, Integer> found = new LinkedHashMap<>();
        for (int slot = 0; slot < bot.getInventory().getContainerSize(); slot++) {
            ItemStack stack = bot.getInventory().getItem(slot);
            if (stack.getMaxDamage() > 131 || VALUABLE.contains(stack.getItem())) {
                found.merge(ItemFilter.id(stack.getItem()), stack.getCount(), Integer::sum);
            }
        }
        return found.entrySet().stream().map(e -> (e.getValue() > 1 ? e.getValue() + " " : "") + e.getKey())
            .collect(Collectors.joining(", "));
    }

    // ---- getting ready to fight --------------------------------------------

    /**
     * The fight brain only looks in the hotbar and off hand, so everything it
     * can use goes there: the best weapon, an axe for shields, golden apples,
     * food, blocks to build with, a shield.
     */
    public static void readyForFight(AiPlayer bot) {
        wearBest(bot);
        Inventory inventory = bot.getInventory();
        int weapon = -1;
        double best = FightBrain.damagePerSecond(ItemStack.EMPTY);
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            double score = FightBrain.damagePerSecond(inventory.getItem(slot));
            if (score > best) {
                best = score;
                weapon = slot;
            }
        }
        toHotbar(inventory, weapon, 0);
        toHotbar(inventory, find(bot, stack -> stack.is(net.minecraft.tags.ItemTags.AXES)), 1);
        toHotbar(inventory, find(bot, stack -> stack.is(Items.ENCHANTED_GOLDEN_APPLE)
            || stack.is(Items.GOLDEN_APPLE)), 2);
        toHotbar(inventory, foodSlot(bot), 3);
        toHotbar(inventory, find(bot, stack -> THROWAWAY.contains(stack.getItem())), 4);
        if (!bot.getOffhandItem().has(DataComponents.BLOCKS_ATTACKS)) {
            int shield = find(bot, stack -> stack.has(DataComponents.BLOCKS_ATTACKS));
            if (shield >= 0) {
                swap(inventory, shield, Inventory.SLOT_OFFHAND);
            }
        }
    }

    /** Into its own hotbar slot, unless it is in the hotbar somewhere already. */
    private static void toHotbar(Inventory inventory, int slot, int to) {
        if (slot >= Inventory.SELECTION_SIZE) {
            swap(inventory, slot, to);
        }
    }

    /** Puts on any armour better than what is worn. */
    public static void wearBest(AiPlayer bot) {
        Inventory inventory = bot.getInventory();
        boolean nether = bot.level().dimension() == Level.NETHER;
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = inventory.getItem(slot);
            Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
            if (equippable == null || equippable.slot().getType() != EquipmentSlot.Type.HUMANOID_ARMOR) {
                continue;
            }
            ItemStack worn = bot.getItemBySlot(equippable.slot());
            // Piglins leave whoever wears gold alone, so one piece stays on in the Nether.
            if (nether && worn.is(ItemTags.PIGLIN_SAFE_ARMOR)) {
                continue;
            }
            if (nether && stack.is(ItemTags.PIGLIN_SAFE_ARMOR) && !PiglinAi.isWearingSafeArmor(bot)) {
                inventory.setItem(slot, worn.copy());
                bot.setItemSlot(equippable.slot(), stack);
                continue;
            }
            if (armour(stack, equippable.slot()) > armour(worn, equippable.slot())) {
                inventory.setItem(slot, worn.copy());
                bot.setItemSlot(equippable.slot(), stack);
            }
        }
    }

    private static double armour(ItemStack stack, EquipmentSlot slot) {
        ItemAttributeModifiers modifiers = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS,
            ItemAttributeModifiers.EMPTY);
        return modifiers.compute(Attributes.ARMOR, 0.0, slot)
            + 0.5 * modifiers.compute(Attributes.ARMOR_TOUGHNESS, 0.0, slot);
    }
}
