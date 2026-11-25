package com.hillysilly.hillysillymod.trophy;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.logging.LogUtils;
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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Registers the one item each mob drops and nothing else does.
 *
 * <p>The thinnest content in the mod, and the only kind with no definition
 * record behind it. An ore has numbers, a weapon has a swing, a terrain block
 * has a hardness; a trophy has a name and a sprite, and that is the whole of
 * it. Its texture, model, loot table and translation are all generated data the
 * game picks up on its own, so the index carries ids and nothing else - there
 * would be nothing to put in a {@code TrophyDefinition} but the name already in
 * the list.
 *
 * <p>Which mob drops which, and how many, lives in the generated loot tables
 * under {@code data/hillysillymod/loot_table/entities/}. Nothing here needs to
 * know: an item does not care what killed for it.
 */
public final class TrophyContent {
    private static final String DIRECTORY = "/hillysilly_trophies";
    private static final String INDEX = DIRECTORY + "/index.json";

    private static final Logger LOGGER = LogUtils.getLogger();

    public static final DeferredRegister<Item> ITEMS =
        DeferredRegister.create(ForgeRegistries.ITEMS, HillysillyMod.MODID);

    private static final List<RegistryObject<Item>> ENTRIES = registerAll();

    private TrophyContent() {}

    /** Every trophy that loaded, in index order. */
    public static List<RegistryObject<Item>> entries() {
        return ENTRIES;
    }

    private static List<RegistryObject<Item>> registerAll() {
        List<String> ids = readIndex();
        List<RegistryObject<Item>> items = new ArrayList<>(ids.size());
        for (String id : ids) {
            items.add(ITEMS.register(id,
                () -> new Item(new Item.Properties().setId(ITEMS.key(id)))));
        }
        if (!items.isEmpty()) {
            LOGGER.info("Loaded {} mob trophy item(s) from {}", items.size(), INDEX);
        }
        return List.copyOf(items);
    }

    private static List<String> readIndex() {
        JsonObject root;
        try {
            root = readObject();
        } catch (IOException | JsonSyntaxException e) {
            // A pack with no mobs writes no index, which is a fine state to be
            // in - the same bargain the weapons and terrain blocks make.
            LOGGER.debug("No mob trophies to load ({})", e.getMessage());
            return List.of();
        }

        JsonElement listed = root.get("items");
        if (listed == null || !listed.isJsonArray()) {
            LOGGER.error("{} has no \"items\" array", INDEX);
            return List.of();
        }

        Set<String> ids = new LinkedHashSet<>();
        for (JsonElement element : listed.getAsJsonArray()) {
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                ids.add(element.getAsString());
            } else {
                LOGGER.error("{} contains a non-string item name: {}", INDEX, element);
            }
        }
        return List.copyOf(ids);
    }

    private static JsonObject readObject() throws IOException {
        try (InputStream stream = TrophyContent.class.getResourceAsStream(INDEX)) {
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
