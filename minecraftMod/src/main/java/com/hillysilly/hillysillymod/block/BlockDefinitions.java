package com.hillysilly.hillysillymod.block;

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
 * Reads the terrain block definitions the generator copied onto the classpath.
 *
 * <p>The same arrangement as the ores and the special weapons, for the same
 * reasons - an index rather than a directory scan, so a built jar and a
 * development run behave identically, and a directory of its own because
 * an index holding two kinds would have to say which was which.
 *
 * <p>To add a block: drop a JSON into {@code python_scripts/blockdefs} and
 * re-run {@code generate_ore_mod.py}. No Java changes.
 */
public final class BlockDefinitions {
    public static final String DIRECTORY = "/hillysilly_blocks";
    private static final String INDEX = DIRECTORY + "/index.json";

    private static final Logger LOGGER = LogUtils.getLogger();

    private BlockDefinitions() {}

    /**
     * Load every listed block. A definition that fails to parse is dropped
     * with a loud log line rather than taking the game down - the same bargain
     * the ores and weapons make: one bad hand-edit costs one block.
     */
    public static List<BlockDefinition> loadAll() {
        List<String> names = readIndex();
        List<BlockDefinition> blocks = new ArrayList<>(names.size());
        for (String name : names) {
            String path = DIRECTORY + "/" + name + ".json";
            try {
                blocks.add(BlockDefinition.parse(path, readObject(path)));
            } catch (BlockDefinition.MalformedException | IOException
                     | JsonSyntaxException e) {
                LOGGER.error("Skipping terrain block '{}': {}", name, e.getMessage());
            }
        }
        if (!blocks.isEmpty()) {
            LOGGER.info("Loaded {} terrain block(s) from {}", blocks.size(), DIRECTORY);
        }
        return blocks;
    }

    /**
     * The names the generator will accept for a given field, as the index
     * lists them, so {@link BlockContent#checkVocabulary} can say whether this
     * side can honour all of them. An index too old to carry the list yields
     * an empty one, which checks vacuously - the right answer, since a
     * generator that does not publish its vocabulary has not agreed to one.
     */
    public static List<String> readVocabulary(String field) {
        try {
            return names(readObject(INDEX), field);
        } catch (IOException | JsonSyntaxException e) {
            return List.of();
        }
    }

    private static List<String> readIndex() {
        JsonObject root;
        try {
            root = readObject(INDEX);
        } catch (IOException | JsonSyntaxException e) {
            // As with the weapons, having none of these is a perfectly good
            // state: a pack with no terrain blocks writes no index at all.
            LOGGER.debug("No terrain blocks to load ({})", e.getMessage());
            return List.of();
        }

        return names(root, "blocks");
    }

    private static List<String> names(JsonObject root, String field) {
        JsonElement listed = root.get(field);
        if (listed == null || !listed.isJsonArray()) {
            LOGGER.error("{} has no \"{}\" array", INDEX, field);
            return List.of();
        }

        Set<String> names = new LinkedHashSet<>();
        for (JsonElement element : listed.getAsJsonArray()) {
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                names.add(element.getAsString());
            } else {
                LOGGER.error("{} contains a non-string entry in \"{}\": {}",
                    INDEX, field, element);
            }
        }
        return List.copyOf(names);
    }

    private static JsonObject readObject(String path) throws IOException {
        try (InputStream stream = BlockDefinitions.class.getResourceAsStream(path)) {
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
