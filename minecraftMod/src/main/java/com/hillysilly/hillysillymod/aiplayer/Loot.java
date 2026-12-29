package com.hillysilly.hillysillymod.aiplayer;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * What a player who has seen a few of them knows about each kind of structure:
 * what is worth having there, where in it that lies, and what guards it. Kept
 * as text in {@code loot.json}, by the start of the structure's id.
 */
public final class Loot {
    private static final Map<String, String> KNOWN = load();

    private Loot() {
    }

    private static Map<String, String> load() {
        try (InputStream in = Loot.class.getResourceAsStream("/hillysilly_aiplayer/loot.json");
             InputStreamReader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
            Map<String, String> known = new LinkedHashMap<>();
            json.entrySet().forEach(entry -> known.put(entry.getKey(), entry.getValue().getAsString()));
            return known;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Empty for a structure nobody told it about. */
    public static String about(String structure) {
        return KNOWN.entrySet().stream().filter(entry -> structure.startsWith(entry.getKey())).map(Map.Entry::getValue)
            .findFirst().orElse("");
    }
}
