package com.hillysilly.hillysillymod.turtle;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * What the turtle-shell ritual is made of, read from the generator rather than
 * written down here.
 *
 * <p>The ritual itself is behaviour and so it is Java, but every <i>name</i> in
 * it is data: which armour goes on the stand, which item the shells come from,
 * how many of them, what the part-shelled looks are called, and how long the
 * glue takes. All of that has a generated counterpart - the stage assets are
 * textures the generator paints, the result's armour is an ore definition - and
 * two sides that each write the names down separately drift the moment one is
 * renamed. So the generator writes {@code /hillysilly_shelling/index.json} and
 * this reads it, the same bargain the ability catalog and the trophy index
 * make.
 *
 * <p>A pack with no ritual writes no index, which loads as {@link #isPresent()}
 * false and costs nothing further - the same bargain again.
 */
public final class ShellingConfig {
    private static final String INDEX = "/hillysilly_shelling/index.json";
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final ShellingConfig INSTANCE = read();

    private final String base;
    private final String result;
    private final int shells;
    private final String shellItem;
    private final String glueItem;
    private final int bondingTicks;
    private final List<ResourceKey<EquipmentAsset>> stageAssets;

    private ShellingConfig(String base, String result, int shells,
                           String shellItem, String glueItem, int bondingTicks,
                           List<ResourceKey<EquipmentAsset>> stageAssets) {
        this.base = base;
        this.result = result;
        this.shells = shells;
        this.shellItem = shellItem;
        this.glueItem = glueItem;
        this.bondingTicks = bondingTicks;
        this.stageAssets = List.copyOf(stageAssets);
    }

    public static ShellingConfig get() {
        return INSTANCE;
    }

    /** Whether this pack generated a ritual at all. */
    public boolean isPresent() {
        return base != null;
    }

    /** The armour material that goes on the stand, e.g. {@code drowned_mithril}. */
    public String base() {
        return base;
    }

    /** The armour material the ritual produces, e.g. {@code turtle_mithril}. */
    public String result() {
        return result;
    }

    /** How many shells a piece takes before the glue will go on. */
    public int shells() {
        return shells;
    }

    /** The item each shell comes from, as a namespaced id. */
    public String shellItem() {
        return shellItem;
    }

    /** The item that starts the bonding, as a namespaced id. */
    public String glueItem() {
        return glueItem;
    }

    /** How long the glue takes, in ticks. */
    public int bondingTicks() {
        return bondingTicks;
    }

    /**
     * The worn look for a piece carrying {@code fitted} shells.
     *
     * @param fitted how many shells are on, from 1 to {@link #shells()}
     */
    public ResourceKey<EquipmentAsset> stageAsset(int fitted) {
        return stageAssets.get(Math.min(fitted, stageAssets.size()) - 1);
    }

    // ------------------------------------------------------------------
    // reading it
    // ------------------------------------------------------------------

    private static ShellingConfig missing() {
        return new ShellingConfig(null, null, 0, null, null, 0, List.of());
    }

    private static ShellingConfig read() {
        JsonObject root;
        try (InputStream stream = ShellingConfig.class.getResourceAsStream(INDEX)) {
            if (stream == null) {
                LOGGER.debug("No turtle-shell ritual to load ({} is not on the "
                    + "classpath)", INDEX);
                return missing();
            }
            JsonElement parsed = JsonParser.parseReader(
                new InputStreamReader(stream, StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) {
                throw new JsonSyntaxException(INDEX + ": expected a JSON object");
            }
            root = parsed.getAsJsonObject();
        } catch (IOException | JsonSyntaxException e) {
            LOGGER.error("{} could not be read, so the turtle-shell ritual is "
                + "off: {}", INDEX, e.getMessage());
            return missing();
        }

        try {
            List<ResourceKey<EquipmentAsset>> stages = new ArrayList<>();
            for (JsonElement element : root.getAsJsonArray("stage_assets")) {
                stages.add(ResourceKey.create(EquipmentAssets.ROOT_ID,
                    Identifier.fromNamespaceAndPath(HillysillyMod.MODID,
                        element.getAsString())));
            }
            int shells = root.get("shells").getAsInt();
            if (stages.size() != shells) {
                // The stage a click lands on is looked up by index, so a short
                // list would be an out-of-range crash on the last shell rather
                // than here, where it can say what is wrong.
                LOGGER.error("{} asks for {} shell(s) but lists {} stage "
                    + "asset(s), so the ritual is off", INDEX, shells,
                    stages.size());
                return missing();
            }
            ShellingConfig config = new ShellingConfig(
                root.get("base").getAsString(),
                root.get("result").getAsString(),
                shells,
                root.get("shell_item").getAsString(),
                root.get("glue_item").getAsString(),
                root.get("bonding_ticks").getAsInt(),
                stages);
            LOGGER.info("Turtle-shell ritual: {} + {}x {} + {} -> {} after {} tick(s)",
                config.base, shells, config.shellItem, config.glueItem,
                config.result, config.bondingTicks);
            return config;
        } catch (RuntimeException e) {
            LOGGER.error("{} is missing a field the ritual needs, so it is off: {}",
                INDEX, e.toString());
            return missing();
        }
    }
}
