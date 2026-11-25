package com.hillysilly.hillysillymod.food;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.logging.LogUtils;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Registers the cuts of meat the mod's mobs drop.
 *
 * <p>The sibling of {@code TrophyContent}, and the difference between them is
 * the whole reason they are separate. A trophy is a name and a sprite, so its
 * index carries names. A cut carries <em>numbers</em> - how much hunger it
 * restores and how much saturation - so there is a definition to read, and an
 * item that behaves differently because of it.
 *
 * <p>Which mob drops which, how many, and whether dying on fire cooks it are
 * all in the generated loot tables. Nothing here needs to know; a piece of meat
 * does not care what it came off.
 *
 * <p>Vanilla's own numbers for scale: raw cod is 2 with a 0.1 modifier, cooked
 * cod 5 and 0.6, steak 8 and 0.8.
 */
public final class FoodContent {
    private static final String DIRECTORY = "/hillysilly_foods";
    private static final String INDEX = DIRECTORY + "/index.json";

    private static final Logger LOGGER = LogUtils.getLogger();

    public static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(ForgeRegistries.ITEMS, HillysillyMod.MODID);

    private static final List<FoodEntry> ENTRIES = registerAll();

    private FoodContent() {}

    /** Every cut that loaded, in index order. */
    public static List<FoodEntry> entries() {
        return ENTRIES;
    }

    /** One cut and the item it became. */
    public record FoodEntry(FoodDefinition definition, RegistryObject<Item> item) {}

    private static List<FoodEntry> registerAll() {
        List<FoodDefinition> definitions = readIndex();
        List<FoodEntry> entries = new ArrayList<>(definitions.size());
        for (FoodDefinition definition : definitions) {
            entries.add(new FoodEntry(definition, register(definition)));
        }
        if (!entries.isEmpty()) {
            LOGGER.info("Loaded {} cut(s) of meat from {}", entries.size(), INDEX);
        }
        return List.copyOf(entries);
    }

    private static RegistryObject<Item> register(FoodDefinition definition) {
        String id = definition.id();
        return ITEMS.register(id, () -> new Item(new Item.Properties()
            .setId(ITEMS.key(id))
            .food(new FoodProperties.Builder()
                .nutrition(definition.nutrition())
                .saturationModifier(definition.saturation())
                .build())));
    }

    private static List<FoodDefinition> readIndex() {
        JsonObject root;
        try {
            root = readObject();
        } catch (IOException | JsonSyntaxException e) {
            // A pack whose mobs are all inedible writes no index, which is a
            // fine state - the same bargain the trophies and weapons make.
            LOGGER.debug("No meat to load ({})", e.getMessage());
            return List.of();
        }

        JsonElement listed = root.get("foods");
        if (listed == null || !listed.isJsonArray()) {
            LOGGER.error("{} has no \"foods\" array", INDEX);
            return List.of();
        }

        List<FoodDefinition> foods = new ArrayList<>();
        for (JsonElement element : listed.getAsJsonArray()) {
            if (!element.isJsonObject()) {
                LOGGER.error("{} contains a non-object entry: {}", INDEX, element);
                continue;
            }
            try {
                foods.add(FoodDefinition.parse(INDEX, element.getAsJsonObject()));
            } catch (FoodDefinition.MalformedException e) {
                // One bad hand-edit costs one cut, not the game.
                LOGGER.error("Skipping a cut of meat: {}", e.getMessage());
            }
        }
        return foods;
    }

    private static JsonObject readObject() throws IOException {
        try (InputStream stream = FoodContent.class.getResourceAsStream(INDEX)) {
            if (stream == null) {
                throw new IOException("not on the classpath: " + INDEX);
            }
            JsonElement parsed = JsonParser.parseReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) {
                throw new JsonSyntaxException(INDEX + ": expected a JSON object");
            }
            return parsed.getAsJsonObject();
        }
    }
}
