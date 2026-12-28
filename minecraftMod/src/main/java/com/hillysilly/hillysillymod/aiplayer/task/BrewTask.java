package com.hillysilly.hillysillymod.aiplayer.task;

import com.google.gson.JsonObject;
import com.hillysilly.hillysillymod.aiplayer.AiPlayer;
import com.hillysilly.hillysillymod.aiplayer.Kit;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.BrewingStandMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionBrewing;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Brews up to three bottles of a potion. Finds out from the game's own recipes
 * what goes in and in which order, makes what it can of that by crafting,
 * fills bottles at the nearest water, and sees the stand through every step.
 */
public final class BrewTask extends Task {
    private static final int BOTTLES = 3;
    private static final int LOOK = 8;
    /** Ticks one step may take; it takes 400. */
    private static final int LONGEST = 600;

    /** What goes in, one after another, and the bottle it starts from. */
    private record Route(ItemStack from, List<Item> ingredients) {
    }

    private final Holder<Potion> potion;
    private final Item bottle;
    private final String name;
    private final int count;
    private @Nullable Route route;
    private @Nullable Task part;
    private String making = "";
    private final Set<String> tried = new HashSet<>();
    private @Nullable Station stand;
    private int open;
    private int step;
    private int brewing;
    private boolean loaded;
    private @Nullable String ending;
    private boolean worked;

    /** @param potion as the game calls it: fire_resistance, long_fire_resistance, strong_healing */
    public BrewTask(AiPlayer bot, String potion, boolean splash, int count) {
        super(bot);
        this.name = potion.strip().toLowerCase(Locale.ROOT).replace(' ', '_').replace("minecraft:", "").replace("potion_of_", "");
        Identifier id = Identifier.tryParse(this.name);
        this.potion = id == null ? null : BuiltInRegistries.POTION.get(id).orElse(null);
        if (this.potion == null) {
            throw new BadStep("there is no potion called \"" + potion + "\"; there are " + BuiltInRegistries.POTION.keySet().stream()
                .map(Identifier::getPath).sorted().collect(Collectors.joining(", ")));
        }
        this.bottle = splash ? Items.SPLASH_POTION : Items.POTION;
        this.count = Math.clamp(count, 1, BOTTLES);
    }

    // ---- what it takes ------------------------------------------------------------

    private static String key(ItemStack stack) {
        return ItemFilter.describe(stack);
    }

    /** The shortest way from this bottle to the potion; null if there is none. */
    private @Nullable Route from(ItemStack start) {
        PotionBrewing brewing = this.bot.level().potionBrewing();
        List<ItemStack> ingredients = BuiltInRegistries.ITEM.stream().map(ItemStack::new).filter(brewing::isIngredient).toList();
        String goal = key(PotionContents.createItemStack(this.bottle, this.potion));
        Map<String, Route> known = new LinkedHashMap<>();
        Deque<Map.Entry<ItemStack, Route>> next = new ArrayDeque<>();
        next.add(Map.entry(start, new Route(start, List.of())));
        while (!next.isEmpty()) {
            Map.Entry<ItemStack, Route> now = next.poll();
            if (known.putIfAbsent(key(now.getKey()), now.getValue()) != null) {
                continue;
            }
            if (key(now.getKey()).equals(goal)) {
                return now.getValue();
            }
            for (ItemStack ingredient : ingredients) {
                ItemStack made = brewing.mix(ingredient, now.getKey());
                if (!made.isEmpty() && !known.containsKey(key(made))) {
                    List<Item> longer = new ArrayList<>(now.getValue().ingredients());
                    longer.add(ingredient.getItem());
                    next.add(Map.entry(made, new Route(start, longer)));
                }
            }
        }
        return null;
    }

    /** From the furthest along of what it carries, or else from water. */
    private @Nullable Route route() {
        Route best = this.from(PotionContents.createItemStack(Items.POTION, Potions.WATER));
        for (int slot = 0; slot < 36; slot++) {
            ItemStack stack = this.bot.getInventory().getItem(slot);
            if (stack.has(DataComponents.POTION_CONTENTS) && best != null) {
                Route other = this.from(stack.copyWithCount(1));
                if (other != null && !other.ingredients().isEmpty() && other.ingredients().size() < best.ingredients().size()) {
                    best = other;
                }
            }
        }
        return best;
    }

    private int has(Item item) {
        return Kit.count(this.bot, stack -> stack.is(item));
    }

    private int bottles() {
        String from = key(this.route.from());
        return Kit.count(this.bot, stack -> key(stack).equals(from));
    }

    // ---- doing it -----------------------------------------------------------------

    @Override
    public Status tick() {
        if (this.ending != null) {
            if (this.stand != null && !this.stand.packed()) {
                return Status.RUNNING;
            }
            return this.worked ? this.done(this.ending) : this.failed(this.ending);
        }
        if (this.route == null) {
            this.route = this.route();
            if (this.route == null) {
                return this.failed("nothing brews into " + this.name);
            }
        }
        if (this.part != null) {
            Status status = this.part.tick();
            if (status == Status.RUNNING) {
                return status;
            }
            this.part.stop();
            String result = this.part.result();
            this.part = null;
            if (status == Status.FAILED) {
                return this.failed(this.making + " did not work: " + result + this.recipe());
            }
        }
        if (!this.loaded) {
            String lacking = this.prepare();
            if (lacking != null) {
                return this.failed(lacking + this.recipe());
            }
            if (this.part != null) {
                return Status.RUNNING;
            }
        }
        if (this.stand == null) {
            this.stand = new Station(this.bot, Blocks.BREWING_STAND, BrewingStandMenu.class);
        }
        return switch (this.stand.tick()) {
            case GOING -> Status.RUNNING;
            case FAILED -> this.failed(this.stand.problem());
            case OPEN -> this.brew((BrewingStandMenu) this.bot.containerMenu);
        };
    }

    private String recipe() {
        return ". " + this.name + (this.bottle == Items.SPLASH_POTION ? " (splash)" : "") + " takes "
            + ItemFilter.describe(this.route.from()) + " and then, one after another: "
            + this.route.ingredients().stream().map(ItemFilter::id).collect(Collectors.joining(", "))
            + "; one of each does three bottles. And a brewing_stand (blaze_rod and 3 cobblestone) with blaze_powder in it";
    }

    /** Sets about getting the next thing it lacks. Null, or what it can't get. */
    private @Nullable String prepare() {
        if (this.route.ingredients().isEmpty()) {
            return "it has that already";
        }
        Map<Item, Integer> takes = new LinkedHashMap<>();
        this.route.ingredients().forEach(item -> takes.merge(item, 1, Integer::sum));
        takes.merge(Items.BLAZE_POWDER, 1, Integer::sum);
        for (Map.Entry<Item, Integer> one : takes.entrySet()) {
            int lacks = one.getValue() - this.has(one.getKey());
            if (lacks > 0 && !this.craft(one.getKey(), lacks)) {
                return "it has no " + ItemFilter.id(one.getKey());
            }
            if (this.part != null) {
                return null;
            }
        }
        if (!Station.within(this.bot, Blocks.BREWING_STAND) && !this.craft(Items.BREWING_STAND, 1)) {
            return "there is no brewing stand near by, and it can't make one";
        }
        if (this.part != null) {
            return null;
        }
        int lacks = this.count - this.bottles();
        if (lacks > 0 && this.route.from().is(Items.POTION)
            && this.route.from().get(DataComponents.POTION_CONTENTS).is(Potions.WATER)) {
            int glass = this.has(Items.GLASS_BOTTLE);
            if (glass < lacks && !this.tried.contains("glass_bottle") && this.craft(Items.GLASS_BOTTLE, lacks - glass)) {
                return null;
            }
            if (glass > 0 && this.tried.add("water")) {
                JsonObject fill = new JsonObject();
                fill.addProperty("do", "use_item");
                fill.addProperty("item", "glass_bottle");
                fill.addProperty("block", "water");
                fill.addProperty("times", Math.min(glass, lacks));
                this.making = "filling bottles at the nearest water";
                this.part = Steps.parse(this.bot, fill);
                return null;
            }
        }
        return this.bottles() > 0 ? null : "it has no bottle of water, nor a glass_bottle to fill (3 glass make 3, glass is smelted sand)";
    }

    /** Sets about crafting this, if it has what that takes. */
    private boolean craft(Item item, int count) {
        String id = ItemFilter.id(item);
        if (!this.tried.add(id) || !CraftTask.possible(this.bot, item)) {
            return false;
        }
        this.making = "crafting " + id;
        this.part = new CraftTask(this.bot, new ItemFilter(id), count);
        return true;
    }

    private Status brew(BrewingStandMenu menu) {
        this.bot.actions.stopAll();
        if (this.open++ == 0 && !this.loaded) {
            this.empty(menu); // what somebody left in it
            if (menu.getFuel() == 0) {
                Slots.put(this.bot, menu, menu.getSlot(4), stack -> stack.is(Items.BLAZE_POWDER), 1);
            }
            String from = key(this.route.from());
            for (int i = 0; i < this.count; i++) {
                Slots.put(this.bot, menu, menu.getSlot(i), stack -> key(stack).equals(from), 1);
            }
            this.loaded = true;
            return Status.RUNNING;
        }
        if (this.open < LOOK) {
            return Status.RUNNING;
        }
        if (menu.getSlot(3).hasItem()) {
            if (menu.getBrewingTicks() == 0 && ++this.brewing > 2 * LOOK || ++this.brewing > LONGEST) {
                return this.end(menu, false, "the stand does nothing with " + ItemFilter.id(menu.getSlot(3).getItem().getItem())
                    + (menu.getFuel() == 0 ? ": it is out of blaze_powder" : ""));
            }
            return Status.RUNNING;
        }
        this.brewing = 0;
        if (this.step >= this.route.ingredients().size()) {
            int made = 0;
            for (int i = 0; i < BOTTLES; i++) {
                made += menu.getSlot(i).hasItem() ? 1 : 0;
            }
            return this.end(menu, made > 0, "brewed " + made + " " + key(PotionContents.createItemStack(this.bottle, this.potion))
                + "; use_item " + this.name + (this.bottle == Items.SPLASH_POTION ? " throws one" : " drinks one"));
        }
        Item next = this.route.ingredients().get(this.step++);
        if (Slots.put(this.bot, menu, menu.getSlot(3), stack -> stack.is(next), 1) == 0) {
            return this.end(menu, false, "it lost its " + ItemFilter.id(next));
        }
        return Status.RUNNING;
    }

    private void empty(BrewingStandMenu menu) {
        for (int slot = 0; slot < 4; slot++) {
            menu.clicked(slot, 0, ContainerInput.QUICK_MOVE, this.bot);
        }
    }

    private Status end(BrewingStandMenu menu, boolean worked, String how) {
        this.empty(menu);
        this.worked = worked;
        this.ending = how;
        return Status.RUNNING;
    }

    @Override
    public void stop() {
        if (this.part != null) {
            this.part.stop();
        }
        if (this.bot.containerMenu instanceof BrewingStandMenu menu) {
            this.empty(menu); // nothing is left behind, however suddenly it ends
            this.bot.closeContainer();
        }
        super.stop();
    }

    @Override
    public void resume() {
        this.open = 0;
        this.step = 0;
        this.brewing = 0;
        if (this.loaded) { // on from how far the bottles have come
            this.loaded = false;
            this.route = null;
        }
        if (this.part != null) {
            this.part.resume();
        }
        if (this.stand != null) {
            this.stand.resume();
        }
    }

    @Override
    public String describe() {
        return "brewing " + this.name + (this.part != null ? " (" + this.making + ")" : this.route != null && this.loaded
            ? ", step " + this.step + " of " + this.route.ingredients().size() : "");
    }
}
