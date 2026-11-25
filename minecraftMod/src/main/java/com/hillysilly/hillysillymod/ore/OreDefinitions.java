package com.hillysilly.hillysillymod.ore;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.mojang.logging.LogUtils;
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
 * Reads the ore definitions the generator copied onto the classpath.
 * <p>
 * They live at {@code /hillysilly_ores}, listed by {@code index.json}, because
 * registration happens while the mod class is still loading - long before data
 * packs or any reloadable resource exist. An index is used rather than scanning
 * the directory so that this works identically from a built jar and from a
 * development run, where the same path is a plain folder.
 * <p>
 * To add an ore: drop a JSON into {@code python_scripts/oredefs} and re-run
 * {@code generate_ore_mod.py}, which rewrites both the definitions and the
 * index here.
 */
public final class OreDefinitions {
    public static final String DIRECTORY = "/hillysilly_ores";
    private static final String INDEX = DIRECTORY + "/index.json";
    private static final String ABILITIES = DIRECTORY + "/abilities.json";

    private static final Logger LOGGER = LogUtils.getLogger();

    private OreDefinitions() {}

    /**
     * Load every listed ore. A definition that fails to parse is dropped with a
     * loud log line rather than taking the whole game down with it, so one bad
     * hand-edit costs you one ore instead of the mod.
     */
    public static List<OreDefinition> loadAll() {
        List<String> names = readIndex();
        List<OreDefinition> ores = new ArrayList<>(names.size());
        for (String name : names) {
            String path = DIRECTORY + "/" + name + ".json";
            try {
                ores.add(OreDefinition.parse(path, readObject(path)));
            } catch (OreDefinition.MalformedException | IOException | JsonSyntaxException e) {
                LOGGER.error("Skipping ore '{}': {}", name, e.getMessage());
            }
        }
        LOGGER.info("Loaded {} ore definition(s) from {}", ores.size(), DIRECTORY);
        return ores;
    }

    /**
     * The generator's ability catalog, as it shipped.
     * <p>
     * The settings have already been resolved into each ore definition, so what
     * is left here is what the mod has to check itself against: which abilities
     * were promised to ore definitions, and which item components those
     * abilities expect to exist. See {@code Abilities.checkCatalog}.
     */
    public static JsonObject readAbilityCatalog() {
        JsonObject root;
        try {
            root = readObject(ABILITIES);
        } catch (IOException | JsonSyntaxException e) {
            LOGGER.warn("Could not read {} - abilities cannot be checked against "
                + "what the mod implements ({})", ABILITIES, e.getMessage());
            return new JsonObject();
        }
        JsonElement listed = root.get("abilities");
        if (listed == null || !listed.isJsonObject()) {
            LOGGER.error("{} has no \"abilities\" object", ABILITIES);
            return new JsonObject();
        }
        return listed.getAsJsonObject();
    }

    private static List<String> readIndex() {
        JsonObject root;
        try {
            root = readObject(INDEX);
        } catch (IOException | JsonSyntaxException e) {
            LOGGER.error("Could not read {} - no ores will be registered. "
                + "Run generate_ore_mod.py to create it. ({})", INDEX, e.getMessage());
            return List.of();
        }

        JsonElement listed = root.get("ores");
        if (listed == null || !listed.isJsonArray()) {
            LOGGER.error("{} has no \"ores\" array - no ores will be registered", INDEX);
            return List.of();
        }

        // LinkedHashSet: keep the generator's order, but never register twice
        Set<String> names = new LinkedHashSet<>();
        for (JsonElement element : listed.getAsJsonArray()) {
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                names.add(element.getAsString());
            } else {
                LOGGER.error("{} contains a non-string ore name: {}", INDEX, element);
            }
        }
        return List.copyOf(names);
    }

    private static JsonObject readObject(String path) throws IOException {
        try (InputStream stream = OreDefinitions.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IOException("not on the classpath: " + path);
            }
            JsonElement parsed = JsonParser.parseReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) {
                throw new JsonSyntaxException(path + ": expected a JSON object");
            }
            return parsed.getAsJsonObject();
        }
    }
}
