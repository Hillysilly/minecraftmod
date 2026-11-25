package com.hillysilly.hillysillymod.sea;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.hillysilly.hillysillymod.dimension.DeepSea;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The depth bands, read once at startup and asked for by height thereafter.
 *
 * <p>Loaded eagerly rather than on a data-pack reload for the same reason the
 * ores are: this is read by the client's fog code every frame and by a server
 * tick handler, and neither wants to wonder whether the data has arrived yet.
 */
public final class SeaBands {
    private static final String INDEX = "/hillysilly_bands/index.json";

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final JsonObject ROOT = readRoot();
    private static final List<SeaBand> BANDS = load();

    /** Biome id -> the colour that biome takes off the band. See {@link SeaTint}. */
    private static final Map<Identifier, SeaTint> TINTS = loadTints();

    /** How deep armour lets you go. Null if the pack has no table. */
    private static final CrushTable CRUSH = loadCrush();

    /**
     * How many blocks a boundary takes to cross, centred on it. Zero is a hard
     * edge; the default of five means the two bands are mixed from two and a
     * half blocks below the line to two and a half above.
     */
    private static final float BLEND = readBlend();

    private SeaBands() {}

    public static List<SeaBand> all() {
        return BANDS;
    }

    public static float blend() {
        return BLEND;
    }

    /**
     * The crushing depth table, or null if this pack has none.
     *
     * <p>Null is a fine state, the same as having no bands: the dimension is
     * then simply survivable at any depth, which is how it behaved before the
     * table existed.
     */
    public static @Nullable CrushTable crush() {
        return CRUSH;
    }

    /** Every biome that recolours the water, for logging and for tests. */
    public static Map<Identifier, SeaTint> tints() {
        return TINTS;
    }

    /**
     * What a biome does to the colour of the water, or null if it does nothing.
     *
     * <p>Null is the answer for almost everywhere, and is not a failure: a
     * biome with no tint is one that is happy with whatever the band says,
     * which is how the whole dimension behaved before tints existed.
     */
    public static @Nullable SeaTint tintFor(@Nullable Identifier biome) {
        return biome == null ? null : TINTS.get(biome);
    }

    /** Whether this level is the one bands apply to. */
    public static boolean applies(@Nullable Level level) {
        return level != null && level.dimension().equals(DeepSea.LEVEL);
    }

    /**
     * The band a given height falls in, or null if there is none.
     *
     * <p>Null is a normal answer, not a failure: a pack with no bands, or a
     * height outside every band, both mean "behave the way the game does
     * without this feature", and every caller is written to accept that.
     */
    public static @Nullable SeaBand at(int y) {
        for (SeaBand band : BANDS) {
            if (band.contains(y)) {
                return band;
            }
        }
        return null;
    }

    /**
     * What the water looks like at an exact height, boundaries blended.
     *
     * <p>Takes a double rather than a block y on purpose: the whole point is
     * that crossing a boundary is gradual, and a value rounded to the block
     * would step five times instead of once, which is a worse snap than the one
     * this replaces.
     */
    public static @Nullable SeaView viewAt(double y) {
        SeaBand band = at(Mth.floor(y));
        if (band == null) {
            return null;
        }
        float half = BLEND / 2.0F;
        if (half <= 0.0F) {
            return SeaView.of(band);
        }

        // Which boundary is near, if either. Only one can be: the generator
        // refuses a blend wider than the thinnest band.
        double below = y - band.minY();
        double above = band.maxY() - y;
        SeaBand other = null;
        float t = 0.0F;
        if (below < half) {
            other = at(band.minY() - 1);
            t = (float) (0.5 * (1.0 - below / half));
        } else if (above < half) {
            other = at(band.maxY());
            t = (float) (0.5 * (1.0 - above / half));
        }
        if (other == null) {
            // The floor of the bottom band and the ceiling of the top one have
            // nothing on the far side to mix with.
            return SeaView.of(band);
        }
        return SeaView.lerp(band, other, t);
    }

    /** What the water looks like around an entity, or null if bands do not apply. */
    public static @Nullable SeaView around(@Nullable Entity entity) {
        if (entity == null || !applies(entity.level())) {
            return null;
        }
        return viewAt(entity.getY());
    }

    private static @Nullable JsonObject readRoot() {
        try {
            return readObject();
        } catch (IOException | JsonSyntaxException e) {
            // A pack with no bands is fine - the dimension is then the same
            // from the bedrock to the sky, which is how it started.
            LOGGER.debug("No depth bands to load ({})", e.getMessage());
            return null;
        }
    }

    private static float readBlend() {
        if (ROOT == null) {
            return 0.0F;
        }
        JsonElement value = ROOT.get("blend");
        if (value == null || !value.isJsonPrimitive()
                || !value.getAsJsonPrimitive().isNumber()) {
            return 0.0F;
        }
        return value.getAsFloat();
    }

    private static List<SeaBand> load() {
        JsonObject root = ROOT;
        if (root == null) {
            return List.of();
        }

        JsonElement listed = root.get("bands");
        if (listed == null || !listed.isJsonArray()) {
            LOGGER.error("{} has no \"bands\" array", INDEX);
            return List.of();
        }

        List<SeaBand> bands = new ArrayList<>();
        for (JsonElement element : listed.getAsJsonArray()) {
            if (!element.isJsonObject()) {
                LOGGER.error("{} contains a non-object band: {}", INDEX, element);
                continue;
            }
            try {
                bands.add(SeaBand.parse(INDEX, element.getAsJsonObject()));
            } catch (SeaBand.MalformedException e) {
                LOGGER.error("Skipping a depth band: {}", e.getMessage());
            }
        }
        if (!bands.isEmpty()) {
            LOGGER.info("Loaded {} depth band(s) of the Deep Sea", bands.size());
        }
        return List.copyOf(bands);
    }

    private static Map<Identifier, SeaTint> loadTints() {
        JsonObject root = ROOT;
        if (root == null) {
            return Map.of();
        }
        JsonElement listed = root.get("tints");
        if (listed == null || !listed.isJsonArray()) {
            // Absent is normal: a pack may simply have no biome that argues
            // with its bands.
            return Map.of();
        }

        Map<Identifier, SeaTint> tints = new LinkedHashMap<>();
        for (JsonElement element : listed.getAsJsonArray()) {
            if (!element.isJsonObject()) {
                LOGGER.error("{} contains a non-object tint: {}", INDEX, element);
                continue;
            }
            try {
                SeaTint tint = SeaTint.parse(INDEX, element.getAsJsonObject());
                tints.put(tint.biome(), tint);
            } catch (SeaBand.MalformedException e) {
                LOGGER.error("Skipping a water tint: {}", e.getMessage());
            }
        }
        return Map.copyOf(tints);
    }

    private static @Nullable CrushTable loadCrush() {
        JsonObject root = ROOT;
        if (root == null) {
            return null;
        }
        JsonElement crush = root.get("crush");
        if (crush == null || !crush.isJsonObject()) {
            return null;
        }
        try {
            return CrushTable.parse(INDEX, crush.getAsJsonObject());
        } catch (CrushTable.MalformedException e) {
            LOGGER.error("Ignoring the crushing depth table: {}", e.getMessage());
            return null;
        }
    }

    private static JsonObject readObject() throws IOException {
        try (InputStream stream = SeaBands.class.getResourceAsStream(INDEX)) {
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
