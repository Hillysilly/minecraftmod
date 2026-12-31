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
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import net.minecraft.world.level.Level;
import net.minecraft.core.HolderSet;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;



import java.util.LinkedHashMap;
import java.util.List;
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
        Items.BLACKSTONE, Items.BASALT, Items.END_STONE, Items.SANDSTONE, Items.STONE_BRICKS, Items.MOSSY_STONE_BRICKS,
        Items.CRACKED_STONE_BRICKS, Items.MOSSY_COBBLESTONE);

    private static final Set<Item> JUNK = Set.of(Items.GRAVEL, Items.WHEAT_SEEDS, Items.SPIDER_EYE, Items.POISONOUS_POTATO,
        Items.POINTED_DRIPSTONE, Items.WARPED_FUNGUS, Items.CRIMSON_FUNGUS, Items.WARPED_ROOTS, Items.CRIMSON_ROOTS,
        Items.WARPED_NYLIUM, Items.CRIMSON_NYLIUM, Items.WARPED_WART_BLOCK, Items.NETHER_WART_BLOCK, Items.RAIL,
        Items.INK_SAC, Items.NETHER_SPROUTS, Items.TWISTING_VINES, Items.WEEPING_VINES, Items.RAW_COPPER);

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

    /** How many of these it can throw away and still have enough to build its way out with. */
    public static int spareBlocks(AiPlayer bot, Predicate<ItemStack> what) {
        if (count(bot, stack -> what.test(stack) && THROWAWAY.contains(stack.getItem())) == 0) {
            return Integer.MAX_VALUE;
        }
        return Math.max(0, throwaways(bot) - (bot.level().dimension() == Level.OVERWORLD ? 16 : 64));
    }

    /** Whether this is rock or dirt, which only ever fills a gap. */
    public static boolean isFiller(String item) {
        return THROWAWAY.stream().anyMatch(filler -> named(item).test(new ItemStack(filler)));
    }

    /** Some rock or dirt that it carries, by its id. */
    public static String filler(AiPlayer bot) {
        int slot = find(bot, stack -> THROWAWAY.contains(stack.getItem()));
        return slot < 0 ? "cobblestone" : ItemFilter.id(bot.getInventory().getItem(slot).getItem());
    }

    public static boolean holdThrowaway(AiPlayer bot) {
        return THROWAWAY.contains(bot.getMainHandItem().getItem())
            || hold(bot, find(bot, stack -> THROWAWAY.contains(stack.getItem())));
    }

    /** Any whole block that stays where it is put, to shut a hole with: rock if there is some, else planks, logs, wool. */
    public static boolean holdLid(AiPlayer bot) {
        return holdThrowaway(bot) || hold(bot, find(bot, Kit::isLid));
    }

    public static boolean hasLid(AiPlayer bot) {
        return throwaways(bot) > 0 || find(bot, Kit::isLid) >= 0;
    }

    private static boolean isLid(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item && !VALUABLE.contains(item) && !(item.getBlock() instanceof FallingBlock)
            && !(item.getBlock() instanceof EntityBlock) && item.getBlock().defaultBlockState()
                .isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    /** Away from the Overworld and out of rock it builds with planks, logs, wool and the like: with twelve logs it was stranded 45 blocks from its portal. */
    private static boolean bridgesWithAnything(AiPlayer bot) {
        return bot.level().dimension() != Level.OVERWORLD && throwaways(bot) == 0;
    }

    private static boolean isSpare(ItemStack stack) {
        return isLid(stack) && !stack.is(Items.CRAFTING_TABLE) && !stack.is(Items.TNT);
    }

    /** Blocks it has to bridge and climb with. */
    public static int toBuildWith(AiPlayer bot) {
        return bridgesWithAnything(bot) ? count(bot, Kit::isSpare) : throwaways(bot);
    }

    public static boolean holdToBuild(AiPlayer bot) {
        return holdThrowaway(bot) || bridgesWithAnything(bot) && (isSpare(bot.getMainHandItem()) || hold(bot, find(bot, Kit::isSpare)));
    }

    /** Sand and gravel: no roof, but they shut a tunnel, one on top of the other. */
    public static boolean isLoose(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item && item.getBlock() instanceof FallingBlock
            && item.getBlock().defaultBlockState().isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    public static boolean holdLoose(AiPlayer bot) {
        return isLoose(bot.getMainHandItem()) || hold(bot, find(bot, Kit::isLoose));
    }

    /** Whether it has more than enough of this common rock already. */
    public static boolean isSurplus(AiPlayer bot, ItemStack stack) {
        return THROWAWAY.contains(stack.getItem()) && throwaways(bot) >= ENOUGH_ROCK;
    }

    /** Throws out rock it has too much of, then what is no use, then odd bits of rock, but not what was asked for. False if that made no room. */
    public static boolean tidy(AiPlayer bot, Predicate<ItemStack> wanted) {
        for (int slot = Inventory.INVENTORY_SIZE - 1; slot >= 0 && throwaways(bot) > ENOUGH_ROCK; slot--) {
            ItemStack stack = bot.getInventory().getItem(slot);
            if (THROWAWAY.contains(stack.getItem())) {
                bot.throwOut(bot.getInventory().removeItem(slot, stack.getCount()));

            }
        }
        if (bot.getInventory().getFreeSlot() < 0) {
            int slot = find(bot, stack -> isJunk(stack) && !wanted.test(stack));
            if (slot < 0) {
                slot = surplusGear(bot, wanted);
            }
            if (slot < 0) {
                slot = smallestRock(bot, wanted);
            }
            if (slot >= 0) {
                bot.throwOut(bot.getInventory().removeItem(slot, Integer.MAX_VALUE));
            }
        }
        return bot.getInventory().getFreeSlot() >= 0;
    }

    // ---- what stays and what may go ------------------------------------------

    /** The way to the dragon goes through these, however many it has. */
    private static final Set<Item> ALL_NEEDED = Set.of(Items.ENDER_EYE, Items.ENDER_PEARL, Items.BLAZE_ROD, Items.BLAZE_POWDER,
        Items.DIAMOND, Items.ARROW);
    /** One of each has to stay. */
    private static final List<Predicate<ItemStack>> ONE_NEEDED = List.of(stack -> stack.is(ItemTags.BEDS),
        stack -> stack.is(ItemTags.BOATS), stack -> stack.is(Items.BOW), stack -> stack.is(Items.SHIELD),
        stack -> stack.is(Items.FLINT_AND_STEEL), stack -> stack.is(Items.BUCKET) || stack.is(Items.WATER_BUCKET),
        stack -> stack.is(ItemTags.SWORDS), stack -> stack.is(ItemTags.PICKAXES));
    /** Nothing it can do without a second thought, but not to be offered as rubbish either. */
    private static final Set<Item> OF_USE = Set.of(Items.COAL, Items.CHARCOAL, Items.STICK, Items.STRING, Items.FLINT,
        Items.FEATHER, Items.CRAFTING_TABLE, Items.FURNACE, Items.CHEST, Items.TORCH, Items.RAW_IRON, Items.IRON_INGOT,
        Items.GOLD_INGOT, Items.OBSIDIAN, Items.LAVA_BUCKET);

    /** How many of these must not be thrown away. */
    public static int needed(AiPlayer bot, Predicate<ItemStack> what) {
        int needed = count(bot, stack -> what.test(stack) && ALL_NEEDED.contains(stack.getItem()));
        for (Predicate<ItemStack> kind : ONE_NEEDED) {
            // Only if what goes is the last of its kind.
            if (count(bot, stack -> kind.test(stack) && what.test(stack)) > 0
                && count(bot, stack -> kind.test(stack) && !what.test(stack)) == 0) {
                needed++;
            }
        }
        return needed;
    }

    /** That its pack is full, and what in there it could best do without. */
    public static String full(AiPlayer bot) {
        Map<String, Integer> idle = new LinkedHashMap<>();
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = bot.getInventory().getItem(slot);
            boolean food = stack.has(DataComponents.FOOD) && !stack.is(Items.ROTTEN_FLESH);
            if (!stack.isEmpty() && !stack.isDamageableItem() && !food && !ALL_NEEDED.contains(stack.getItem())
                && !OF_USE.contains(stack.getItem()) && !THROWAWAY.contains(stack.getItem()) && !stack.is(ItemTags.LOGS)
                && !stack.is(ItemTags.PLANKS) && !isPotion(stack) && ONE_NEEDED.stream().noneMatch(kind -> kind.test(stack))) {
                idle.merge(ItemFilter.id(stack.getItem()), stack.getCount(), Integer::sum);
            }
        }
        return "its inventory is full" + (idle.isEmpty() ? "" : "; of least use in there: " + idle.entrySet().stream().limit(8)
            .map(item -> item.getValue() + " " + item.getKey()).collect(Collectors.joining(", ")));
    }

    /** Comes along with digging and is good for nothing it does. */
    public static boolean isJunk(ItemStack stack) {
        return JUNK.contains(stack.getItem()) || stack.is(ItemTags.SAPLINGS);
    }

    /** The worst of what it has more of than it can use: a third pickaxe, a second sword, armour no better than what it wears. */
    private static int surplusGear(AiPlayer bot, Predicate<ItemStack> wanted) {
        int worst = -1;
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = bot.getInventory().getItem(slot);
            if (!stack.isDamageableItem() || stack.isEnchanted() || wanted.test(stack)) {
                continue;
            }
            int at = slot;
            Equippable wearable = stack.get(DataComponents.EQUIPPABLE);
            boolean surplus;
            if (wearable != null && wearable.slot().getType() == EquipmentSlot.Type.HUMANOID_ARMOR) {
                boolean onlyGold = stack.is(ItemTags.PIGLIN_SAFE_ARMOR) && !PiglinAi.isWearingSafeArmor(bot)
                    && !better(bot, slot, other -> other.is(ItemTags.PIGLIN_SAFE_ARMOR), 1);
                surplus = !onlyGold && !outdoes(stack, bot.getItemBySlot(wearable.slot()), wearable.slot());
            } else if (stack.is(ItemTags.PICKAXES)) {
                surplus = better(bot, slot, other -> other.is(ItemTags.PICKAXES), 2);
            } else if (stack.is(Items.SHIELD)) {
                surplus = better(bot, slot, other -> other.is(Items.SHIELD), 1);
            } else {
                surplus = List.of(ItemTags.SWORDS, ItemTags.AXES, ItemTags.SHOVELS, ItemTags.HOES).stream()
                    .anyMatch(tag -> stack.is(tag) && better(bot, at, other -> other.is(tag), 1));
            }
            if (surplus && (worst < 0 || left(stack) < left(bot.getInventory().getItem(worst)))) {
                worst = slot;
            }
        }
        return worst;
    }

    /** Uses left in this, which goes by what it is made of too. */
    private static int left(ItemStack stack) {
        return stack.getMaxDamage() - stack.getDamageValue();
    }

    /** Whether it carries so many of the kind that will last longer than the one in this slot. */
    private static boolean better(AiPlayer bot, int slot, Predicate<ItemStack> kind, int enough) {
        int left = left(bot.getInventory().getItem(slot));
        int better = 0;
        for (int other = 0; other < Inventory.INVENTORY_SIZE; other++) {
            ItemStack stack = bot.getInventory().getItem(other);
            if (other != slot && kind.test(stack) && (left(stack) > left || left(stack) == left && other < slot)) {
                better++;
            }
        }
        return better >= enough;
    }

    /** Eight dirt and five diorite take up two slots; it can do without as long as it has a stack of rock left. */
    private static int smallestRock(AiPlayer bot, Predicate<ItemStack> wanted) {
        int smallest = -1;
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = bot.getInventory().getItem(slot);
            if (THROWAWAY.contains(stack.getItem()) && !wanted.test(stack) && throwaways(bot) - stack.getCount() >= 64
                && (smallest < 0 || stack.getCount() < bot.getInventory().getItem(smallest).getCount())) {
                smallest = slot;
            }
        }
        return smallest;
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
        return slot >= 0 && bot.getInventory().getItem(slot).is(RAW) && bot.getFoodData().getFoodLevel() > 6
            && bot.getHealth() >= bot.getMaxHealth() * 0.5F; // hurt, it needs it now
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
            if (isGood(stack)) {
                found.merge(ItemFilter.id(stack.getItem()), stack.getCount(), Integer::sum);
            }
        }
        return found.entrySet().stream().map(e -> (e.getValue() > 1 ? e.getValue() + " " : "") + e.getKey())
            .collect(Collectors.joining(", "));
    }

    /** Gear better than stone, and what is hard to come by. */
    public static boolean isGood(ItemStack stack) {
        return stack.getMaxDamage() > 131 || VALUABLE.contains(stack.getItem()) || isPotion(stack);
    }

    /** One that does something, not a bottle of water. */
    private static boolean isPotion(ItemStack stack) {
        return stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).hasEffects();
    }

    /** The different potions or books it carries that this fits, if there are several; else empty. */
    public static String sorts(AiPlayer bot, Predicate<ItemStack> what) {
        java.util.Set<String> sorts = new java.util.TreeSet<>();
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = bot.getInventory().getItem(slot);
            if (what.test(stack) && (stack.has(DataComponents.POTION_CONTENTS) || stack.has(DataComponents.STORED_ENCHANTMENTS))) {
                sorts.add(com.hillysilly.hillysillymod.aiplayer.task.ItemFilter.describe(stack));
            }
        }
        return sorts.size() < 2 ? "" : String.join(" or ", sorts);
    }

    /** A potion against fire, to drink or to throw. */
    public static boolean isFireproof(ItemStack stack) {
        PotionContents contents = stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY);
        return (stack.is(Items.POTION) || stack.is(Items.SPLASH_POTION))
            && (contents.is(Potions.FIRE_RESISTANCE) || contents.is(Potions.LONG_FIRE_RESISTANCE));
    }

    // ---- getting ready to fight --------------------------------------------

    /** Takes what does the most damage into its hand; its bare hand if it has nothing. */
    public static void holdWeapon(AiPlayer bot) {
        int best = -1;
        double most = FightBrain.damagePerSecond(ItemStack.EMPTY);
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            double damage = FightBrain.damagePerSecond(bot.getInventory().getItem(slot));
            if (damage > most) {
                most = damage;
                best = slot;
            }
        }
        hold(bot, best);
    }

    /** What does most in one blow, an axe rather than a sword: for a target that is only now and then within reach. */
    public static void holdHeaviest(AiPlayer bot) {
        int best = -1;
        double most = 1.0;
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = bot.getInventory().getItem(slot);
            if (FightBrain.damagePerSecond(stack) > 0.0) {
                double damage = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY)
                    .compute(Attributes.ATTACK_DAMAGE, 1.0, EquipmentSlot.MAINHAND);
                if (damage > most) {
                    most = damage;
                    best = slot;
                }
            }
        }
        hold(bot, best);
    }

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
            if (outdoes(stack, worn, equippable.slot())) {
                inventory.setItem(slot, worn.copy());
                bot.setItemSlot(equippable.slot(), stack);
            }
        }
    }

    /** Puts on the piece in this slot, whatever it wears there now. False if it is nothing to wear. */
    public static boolean wear(AiPlayer bot, int slot) {
        ItemStack stack = slot < 0 ? ItemStack.EMPTY : bot.getInventory().getItem(slot);
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        if (equippable == null || equippable.slot().getType() != EquipmentSlot.Type.HUMANOID_ARMOR || stack.getCount() != 1) {
            return false;
        }
        bot.getInventory().setItem(slot, bot.getItemBySlot(equippable.slot()).copy());
        bot.setItemSlot(equippable.slot(), stack);
        return true;
    }

    /** More armour, or as much and clearly less worn: by a margin, or two worn pieces would trade places at every hit. */
    private static boolean outdoes(ItemStack stack, ItemStack worn, EquipmentSlot slot) {
        double more = armour(stack, slot) - armour(worn, slot);
        return more > 0.0 || more == 0.0 && stack.isDamageableItem() && left(stack) > left(worn) + 20;
    }

    /** Takes off the first thing it wears like this, into a free slot. False if there is none, or no room. */
    public static boolean takeOff(AiPlayer bot, Predicate<ItemStack> what) {
        int free = bot.getInventory().getFreeSlot();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (free >= 0 && slot != EquipmentSlot.MAINHAND && !bot.getItemBySlot(slot).isEmpty()
                && what.test(bot.getItemBySlot(slot))) {
                ItemStack worn = bot.getItemBySlot(slot).copy();
                bot.setItemSlot(slot, ItemStack.EMPTY);
                bot.getInventory().setItem(free, worn);
                return true;
            }
        }
        return false;
    }

    private static double armour(ItemStack stack, EquipmentSlot slot) {
        ItemAttributeModifiers modifiers = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS,
            ItemAttributeModifiers.EMPTY);
        double enchanted = stack.getEnchantments().entrySet().stream().mapToInt(entry -> entry.getIntValue()).sum();
        return modifiers.compute(Attributes.ARMOR, 0.0, slot)
            + 0.5 * modifiers.compute(Attributes.ARMOR_TOUGHNESS, 0.0, slot) + 0.3 * enchanted;
    }
}
