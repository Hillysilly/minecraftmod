package com.hillysilly.hillysillymod.weapon;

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
 * Reads the special weapon definitions the generator copied onto the classpath.
 *
 * <p>The same arrangement as the ores and for the same reason - an index rather
 * than a directory scan, so that a built jar and a development run behave
 * identically - but a separate directory, because the two are read by different
 * code and an index holding both would have to say which was which.
 *
 * <p>To add a weapon: drop a JSON into {@code python_scripts/weapondefs} and
 * re-run {@code generate_ore_mod.py}. No Java changes.
 */
public final class WeaponDefinitions {
    public static final String DIRECTORY = "/hillysilly_weapons";
    private static final String INDEX = DIRECTORY + "/index.json";

    private static final Logger LOGGER = LogUtils.getLogger();

    private WeaponDefinitions() {}

    /**
     * Load every listed weapon. A definition that fails to parse is dropped
     * with a loud log line rather than taking the game down, which is the same
     * bargain the ores make: one bad hand-edit costs one weapon.
     */
    public static List<WeaponDefinition> loadAll() {
        List<String> names = readIndex();
        List<WeaponDefinition> weapons = new ArrayList<>(names.size());
        for (String name : names) {
            String path = DIRECTORY + "/" + name + ".json";
            try {
                weapons.add(WeaponDefinition.parse(path, readObject(path)));
            } catch (WeaponDefinition.MalformedException | IOException
                     | JsonSyntaxException e) {
                LOGGER.error("Skipping special weapon '{}': {}", name, e.getMessage());
            }
        }
        if (!weapons.isEmpty()) {
            LOGGER.info("Loaded {} special weapon(s) from {}", weapons.size(), DIRECTORY);
        }
        return weapons;
    }

    private static List<String> readIndex() {
        JsonObject root;
        try {
            root = readObject(INDEX);
        } catch (IOException | JsonSyntaxException e) {
            // Unlike the ores, having none of these is a perfectly good state:
            // a pack with no special weapons writes no index at all.
            LOGGER.debug("No special weapons to load ({})", e.getMessage());
            return List.of();
        }

        JsonElement listed = root.get("weapons");
        if (listed == null || !listed.isJsonArray()) {
            LOGGER.error("{} has no \"weapons\" array", INDEX);
            return List.of();
        }

        Set<String> names = new LinkedHashSet<>();
        for (JsonElement element : listed.getAsJsonArray()) {
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                names.add(element.getAsString());
            } else {
                LOGGER.error("{} contains a non-string weapon name: {}", INDEX, element);
            }
        }
        return List.copyOf(names);
    }

    private static JsonObject readObject(String path) throws IOException {
        try (InputStream stream = WeaponDefinitions.class.getResourceAsStream(path)) {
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
