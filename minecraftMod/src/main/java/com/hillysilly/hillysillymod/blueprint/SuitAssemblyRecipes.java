package com.hillysilly.hillysillymod.blueprint;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.nanotech.NanotechSuit;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * What the Suit Assembly Station makes, and only it: the nanotech suit's
 * chain, from nanobots up.
 *
 * <pre>
 * 3 silver circuit + 3 gold-titanium alloy + 3 netherite ingot, any order  -> 3 nanobots
 * nanobots ringed by 8 drowned mithril                                       -> advanced nanobots
 * nether star reactor ringed by 8 advanced nanobots                          -> nanotech suit
 * </pre>
 *
 * <p>Kept here in Java rather than as data-pack recipes: they are the
 * station's alone, three of them, and a recipe type of its own would be more
 * machinery than recipes. A shaped recipe fills the whole 3x3, so it does not
 * slide around the grid; a shapeless one takes its items in any slots.
 */
public final class SuitAssemblyRecipes {
    /** One recipe: a full 3x3 pattern, or (pattern null) a shapeless list. */
    record Recipe(@Nullable String[] pattern, Map<Character, Supplier<Item>> key,
                  List<Supplier<Item>> shapeless, Supplier<ItemStack> result) {

        boolean matches(Container grid) {
            return this.pattern != null ? matchesShaped(grid) : matchesShapeless(grid);
        }

        private boolean matchesShaped(Container grid) {
            for (int slot = 0; slot < 9; slot++) {
                char want = this.pattern[slot / 3].charAt(slot % 3);
                ItemStack have = grid.getItem(slot);
                if (want == ' ' ? !have.isEmpty() : !have.is(this.key.get(want).get())) {
                    return false;
                }
            }
            return true;
        }

        private boolean matchesShapeless(Container grid) {
            List<Item> needed = new ArrayList<>();
            this.shapeless.forEach(item -> needed.add(item.get()));
            for (int slot = 0; slot < 9; slot++) {
                ItemStack have = grid.getItem(slot);
                if (!have.isEmpty() && !needed.remove(have.getItem())) {
                    return false;
                }
            }
            return needed.isEmpty();
        }
    }

    private static Supplier<Item> mod(String id) {
        return () -> ForgeRegistries.ITEMS.getValue(Identifier.fromNamespaceAndPath(HillysillyMod.MODID, id));
    }

    private static final Supplier<Item> CIRCUIT = mod("silver_circuit");
    private static final Supplier<Item> GOLD_TITANIUM = mod("gold_titanium_alloy");
    private static final Supplier<Item> MITHRIL = mod("drowned_mithril");
    private static final Supplier<Item> REACTOR = mod("nether_star_reactor");

    static final List<Recipe> ALL = List.of(
        new Recipe(null, Map.of(),
            List.of(CIRCUIT, CIRCUIT, CIRCUIT, GOLD_TITANIUM, GOLD_TITANIUM, GOLD_TITANIUM,
                () -> Items.NETHERITE_INGOT, () -> Items.NETHERITE_INGOT, () -> Items.NETHERITE_INGOT),
            () -> new ItemStack(BlueprintContent.NANOBOTS.get(), 3)),
        new Recipe(new String[] {"MMM", "MNM", "MMM"},
            ringOf('M', MITHRIL, 'N', () -> BlueprintContent.NANOBOTS.get()), List.of(),
            () -> new ItemStack(BlueprintContent.ADVANCED_NANOBOTS.get())),
        new Recipe(new String[] {"AAA", "ARA", "AAA"},
            ringOf('A', () -> BlueprintContent.ADVANCED_NANOBOTS.get(), 'R', REACTOR), List.of(),
            () -> new ItemStack(NanotechSuit.SUIT.get())));

    private SuitAssemblyRecipes() {}

    private static Map<Character, Supplier<Item>> ringOf(char ring, Supplier<Item> outer, char core,
                                                        Supplier<Item> inner) {
        Map<Character, Supplier<Item>> key = new HashMap<>();
        key.put(ring, outer);
        key.put(core, inner);
        return key;
    }

    /** What the grid makes, or null. */
    static @Nullable Recipe match(Container grid) {
        for (Recipe recipe : ALL) {
            if (recipe.matches(grid)) {
                return recipe;
            }
        }
        return null;
    }
}
