package com.hillysilly.hillysillymod.aiplayer.task;

import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractCraftingMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * Works out how to craft something from what an AI player carries, in-between
 * things included (planks and sticks on the way to a pickaxe), and does one
 * craft on an open menu, click by click.
 */
final class Recipes {
    private static final int MAX_DEPTH = 5;
    /** What {@link #craft} says when what it made has nowhere to go. */
    static final String FULL = "its inventory is full";

    /** The same recipe so many times. */
    static final class Batch {
        final Recipe<?> recipe;
        final Item result;
        int left;

        Batch(Recipe<?> recipe, Item result, int times) {
            this.recipe = recipe;
            this.result = result;
            this.left = times;
        }

        boolean needsTable() {
            return !fits(this.recipe, 2);
        }
    }

    /** What to craft, in order; or, if it can't be done, what is lacking. */
    record Plan(List<Batch> batches, Map<String, Integer> missing) {
        boolean possible() {
            return this.missing.isEmpty();
        }

        String lacking() {
            List<String> parts = new ArrayList<>();
            this.missing.forEach((name, count) -> parts.add(count + " " + name));
            return String.join(", ", parts);
        }
    }

    /** What it would carry part of the way through a plan. */
    private static final class Sim {
        final Map<Item, Integer> have;
        final List<Batch> batches;
        final Map<String, Integer> missing;

        Sim(Map<Item, Integer> have, List<Batch> batches, Map<String, Integer> missing) {
            this.have = new HashMap<>(have);
            this.batches = new ArrayList<>(batches);
            this.missing = new TreeMap<>(missing);
        }

        Sim copy() {
            return new Sim(this.have, this.batches, this.missing);
        }

        int lacking() {
            return this.missing.values().stream().mapToInt(Integer::intValue).sum();
        }
    }

    private final Map<Item, List<Recipe<?>>> byResult = new HashMap<>();

    private Recipes(AiPlayer bot) {
        for (RecipeHolder<?> holder : bot.level().getServer().getRecipeManager().getRecipes()) {
            Recipe<?> recipe = holder.value();
            if ((recipe instanceof ShapedRecipe || recipe instanceof ShapelessRecipe)
                && !recipe.placementInfo().isImpossibleToPlace() && fits(recipe, 3)) {
                this.byResult.computeIfAbsent(result(recipe).getItem(), key -> new ArrayList<>()).add(recipe);
            }
        }
    }

    /**
     * How to make {@code count} more of any one of these.
     *
     * @param table whether there is a crafting table to hand; if not and one is needed, it comes first
     */
    static Plan plan(AiPlayer bot, List<Item> wanted, int count, boolean table) {
        Recipes recipes = new Recipes(bot);
        Map<Item, Integer> have = new HashMap<>();
        for (int slot = 0; slot < Inventory.INVENTORY_SIZE; slot++) {
            ItemStack stack = bot.getInventory().getItem(slot);
            if (!stack.isEmpty()) {
                have.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
        }
        Sim start = new Sim(have, List.of(), Map.of());
        Sim best = recipes.best(wanted, count, start);
        if (best == null) {
            return new Plan(List.of(), Map.of());
        }
        if (!table && best.batches.stream().anyMatch(Batch::needsTable)) {
            Sim first = recipes.best(List.of(Items.CRAFTING_TABLE), 1, start);
            if (first != null) {
                first.have.merge(Items.CRAFTING_TABLE, -1, Integer::sum);
                best = recipes.best(wanted, count, first);
            }
        }
        return new Plan(best.batches, best.missing);
    }

    private @Nullable Sim best(List<Item> wanted, int count, Sim from) {
        Sim best = null;
        for (Item item : wanted) {
            Sim made = this.make(item, count, from, new HashSet<>());
            if (made != null && (best == null || made.lacking() < best.lacking())) {
                best = made;
            }
        }
        return best;
    }

    /** What it is like after making so many; null if there is no recipe at all. */
    private @Nullable Sim make(Item item, int count, Sim from, Set<Item> making) {
        Sim best = null;
        boolean dyed = false;
        making.add(item);
        for (Recipe<?> recipe : this.byResult.getOrDefault(item, List.of())) {
            int each = result(recipe).getCount();
            int times = (count + each - 1) / each;
            Sim trial = from.copy();
            for (Ingredient ingredient : recipe.placementInfo().ingredients()) {
                this.take(ingredient, times, trial, making);
            }
            trial.batches.add(new Batch(recipe, item, times));
            trial.have.merge(item, times * each, Integer::sum);
            // "A bed takes another bed" is true, but no help to somebody without one.
            boolean dyes = trial.lacking() > from.lacking() && recolours(recipe, item);
            if (best == null || dyed && !dyes || trial.lacking() < best.lacking() && (dyed || !dyes)) {
                best = trial;
                dyed = dyes;
            }
        }
        making.remove(item);
        return best;
    }

    /** Whether it only turns the same thing in one colour into another. */
    private static boolean recolours(Recipe<?> recipe, Item item) {
        String kind = kind(item);
        return recipe.placementInfo().ingredients().stream().anyMatch(ingredient -> ingredient.items()
            .anyMatch(holder -> holder.value() != item && kind(holder.value()).equals(kind)));
    }

    private static String kind(Item item) {
        String id = ItemFilter.id(item);
        return id.substring(id.lastIndexOf('_') + 1);
    }

    /** Takes so many of an ingredient, making what is short if it can. */
    private void take(Ingredient ingredient, int count, Sim sim, Set<Item> making) {
        List<Item> options = ingredient.items().map(holder -> holder.value()).toList();
        while (count > 0) {
            Item most = null;
            for (Item option : options) {
                if (sim.have.getOrDefault(option, 0) > (most == null ? 0 : sim.have.get(most))) {
                    most = option;
                }
            }
            if (most == null) {
                break;
            }
            int taken = Math.min(count, sim.have.get(most));
            sim.have.merge(most, -taken, Integer::sum);
            count -= taken;
        }
        if (count == 0) {
            return;
        }
        if (making.size() < MAX_DEPTH) {
            for (Item option : options) {
                if (making.contains(option)) {
                    continue;
                }
                Sim made = this.make(option, count, sim, making);
                if (made != null && made.lacking() == sim.lacking()) {
                    made.have.merge(option, -count, Integer::sum);
                    sim.have.clear();
                    sim.have.putAll(made.have);
                    sim.batches.clear();
                    sim.batches.addAll(made.batches);
                    return;
                }
            }
        }
        sim.missing.merge(ItemFilter.id(options.getFirst()) + (options.size() > 1 ? " (or the like)" : ""), count,
            Integer::sum);
    }

    // ---- recipes -----------------------------------------------------------

    private static ItemStack result(Recipe<?> recipe) {
        return recipe instanceof ShapedRecipe shaped ? shaped.assemble(CraftingInput.EMPTY)
            : ((ShapelessRecipe) recipe).assemble(CraftingInput.EMPTY);
    }

    private static boolean fits(Recipe<?> recipe, int size) {
        return recipe instanceof ShapedRecipe shaped ? shaped.getWidth() <= size && shaped.getHeight() <= size
            : recipe.placementInfo().ingredients().size() <= size * size;
    }

    // ---- crafting ------------------------------------------------------------

    /** One craft on this open menu. Null, or why it didn't work. */
    static @Nullable String craft(AiPlayer bot, AbstractCraftingMenu menu, Recipe<?> recipe) {
        List<Slot> grid = menu.getInputGridSlots();
        clear(bot, menu, grid);
        List<Optional<Ingredient>> cells = new ArrayList<>();
        int width = menu.getGridWidth();
        if (recipe instanceof ShapedRecipe shaped) {
            for (int i = 0; i < grid.size(); i++) {
                int x = i % width;
                int y = i / width;
                cells.add(x < shaped.getWidth() && y < shaped.getHeight()
                    ? shaped.getIngredients().get(y * shaped.getWidth() + x) : Optional.empty());
            }
        } else {
            recipe.placementInfo().ingredients().forEach(ingredient -> cells.add(Optional.of(ingredient)));
        }
        for (int i = 0; i < cells.size(); i++) {
            Ingredient ingredient = cells.get(i).orElse(null);
            if (ingredient == null) {
                continue;
            }
            Slot from = null;
            for (Slot slot : menu.slots) {
                if (carried(bot, slot) && ingredient.test(slot.getItem())
                    && (from == null || slot.getItem().getCount() > from.getItem().getCount())) {
                    from = slot;
                }
            }
            if (from == null) {
                clear(bot, menu, grid);
                return "it ran out of ingredients";
            }
            menu.clicked(from.index, 0, ContainerInput.PICKUP, bot);
            menu.clicked(grid.get(i).index, 1, ContainerInput.PICKUP, bot);
            menu.clicked(from.index, 0, ContainerInput.PICKUP, bot);
        }
        Slot result = menu.getResultSlot();
        if (!result.hasItem()) {
            clear(bot, menu, grid);
            return "nothing came of the recipe";
        }
        Item made = result.getItem().getItem();
        int before = Kit.count(bot, stack -> stack.is(made));
        menu.clicked(result.index, 0, ContainerInput.QUICK_MOVE, bot);
        clear(bot, menu, grid);
        return Kit.count(bot, stack -> stack.is(made)) > before ? null : FULL;
    }

    /** Whether this menu slot is one of the 36 of its own inventory, with something in it. */
    static boolean carried(AiPlayer bot, Slot slot) {
        return slot.container == bot.getInventory() && slot.getContainerSlot() < Inventory.INVENTORY_SIZE
            && slot.hasItem();
    }

    private static void clear(AiPlayer bot, AbstractCraftingMenu menu, List<Slot> grid) {
        for (Slot slot : grid) {
            if (slot.hasItem()) {
                menu.clicked(slot.index, 0, ContainerInput.QUICK_MOVE, bot);
            }
        }
    }
}
