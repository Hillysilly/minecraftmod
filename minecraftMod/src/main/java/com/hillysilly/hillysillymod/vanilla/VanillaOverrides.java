package com.hillysilly.hillysillymod.vanilla;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;
import com.mojang.logging.LogUtils;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.enchantment.Enchantable;
import net.minecraftforge.event.GatherComponentsEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Makes vanilla gear the numbers a definition says it should be.
 *
 * <p>An item's stats are components, and components are not data: no pack can
 * reach them. What can is {@code GatherComponentsEvent}, which fires once per
 * item as the game assembles its defaults and lets a mod put its own values in.
 *
 * <p><b>Existing modifiers are edited, not replaced.</b> A chestplate's armour
 * and its toughness live in one component together, so registering a fresh one
 * built only from what a definition mentions would quietly delete everything it
 * did not. Instead the original list is walked and the amounts of the named
 * attributes are swapped, which keeps every slot group, id and display rule the
 * item already had - and keeps working when a later version adds a modifier
 * nobody here has heard of.
 *
 * <p>Items are matched by description id rather than registry name on purpose.
 * The event's own documentation warns that {@code Items} references may not be
 * valid when it fires; an item's description id is built from the key handed to
 * its constructor, so it is answerable from the first moment the item exists.
 */
public final class VanillaOverrides {
    public static final String DIRECTORY = "/hillysilly_vanilla";
    private static final String INDEX = DIRECTORY + "/index.json";

    private static final Logger LOGGER = LogUtils.getLogger();

    /** description id -> what to change about the item that carries it. */
    private static Map<String, VanillaOverride> byDescriptionId = Map.of();

    private VanillaOverrides() {}

    /** Read the definitions and subscribe. Called from the mod constructor. */
    public static void register() {
        List<VanillaOverride> loaded = loadAll();
        if (loaded.isEmpty()) {
            return;                 // nothing to change: do not even listen
        }
        Map<String, VanillaOverride> index = new HashMap<>();
        for (VanillaOverride override : loaded) {
            index.put(override.descriptionId(), override);
        }
        byDescriptionId = Map.copyOf(index);
        GatherComponentsEvent.Item.BUS.addListener(VanillaOverrides::onGather);
        // Not common setup: an item's components are not bound that early, and
        // asking then throws. By the time a server is starting they are.
        ServerAboutToStartEvent.BUS.addListener(event -> report());
        LOGGER.info("Overriding the stats of {} vanilla item(s)", byDescriptionId.size());
    }

    private static void onGather(GatherComponentsEvent.Item event) {
        Item item = event.getOwner();
        VanillaOverride override = byDescriptionId.get(item.getDescriptionId());
        if (override == null) {
            return;
        }

        if (!override.attributes().isEmpty()) {
            ItemAttributeModifiers original = event.getOriginalComponentMap()
                .get(DataComponents.ATTRIBUTE_MODIFIERS);
            if (original != null) {
                event.register(DataComponents.ATTRIBUTE_MODIFIERS,
                    retune(original, override));
            } else {
                LOGGER.warn("{} has no attribute modifiers to change", override.target());
            }
        }
        if (override.durability() != null) {
            event.register(DataComponents.MAX_DAMAGE, override.durability());
        }
        if (override.enchantmentValue() != null) {
            event.register(DataComponents.ENCHANTABLE,
                new Enchantable(override.enchantmentValue()));
        }
    }

    /**
     * The item's own modifiers, with the named amounts swapped out.
     * <p>
     * An attribute a definition names that the item does not already modify is
     * reported rather than added: where it would go - which equipment slot, and
     * whether the tooltip should show it - is not something this can guess, and
     * a silently misplaced modifier is worse than none.
     */
    private static ItemAttributeModifiers retune(ItemAttributeModifiers original,
                                                 VanillaOverride override) {
        List<ItemAttributeModifiers.Entry> entries = new ArrayList<>();
        Map<Identifier, Double> wanted = new HashMap<>(override.attributes());

        for (ItemAttributeModifiers.Entry entry : original.modifiers()) {
            Identifier id = BuiltInRegistries.ATTRIBUTE.getKey(entry.attribute().value());
            Double amount = id == null ? null : wanted.remove(id);
            if (amount == null) {
                entries.add(entry);
                continue;
            }
            AttributeModifier was = entry.modifier();
            entries.add(new ItemAttributeModifiers.Entry(
                entry.attribute(),
                new AttributeModifier(was.id(), amount, was.operation()),
                entry.slot(),
                entry.display()));
        }

        for (Identifier missing : wanted.keySet()) {
            LOGGER.warn("{} does not modify {}, so that line of its override was "
                + "ignored - only stats an item already has can be retuned",
                override.target(), missing);
        }
        return new ItemAttributeModifiers(List.copyOf(entries));
    }

    /**
     * Read back what each overridden item actually ended up with.
     * <p>
     * Worth doing out loud. Components are gathered lazily and this listener
     * has to be in place before the first item asks for its own, which is an
     * ordering easy to get wrong and impossible to see going wrong - the item
     * simply keeps its vanilla numbers. A line here is proof the change landed
     * rather than a hope that it did.
     * <p>
     * It runs as the server starts rather than at common setup because
     * {@code Item.components()} is not bound until later and throws if asked
     * early - which is the same lateness the whole mechanism depends on.
     */
    private static void report() {
        for (VanillaOverride override : byDescriptionId.values()) {
            Identifier id = Identifier.tryParse(override.target());
            var item = id == null ? java.util.Optional.<Holder.Reference<Item>>empty()
                : BuiltInRegistries.ITEM.get(id);
            if (item.isEmpty()) {
                LOGGER.warn("Override names {}, which is not an item", override.target());
                continue;
            }
            ItemAttributeModifiers modifiers = item.get().value().components()
                .get(DataComponents.ATTRIBUTE_MODIFIERS);
            StringBuilder line = new StringBuilder();
            if (modifiers != null) {
                for (ItemAttributeModifiers.Entry entry : modifiers.modifiers()) {
                    Identifier attribute =
                        BuiltInRegistries.ATTRIBUTE.getKey(entry.attribute().value());
                    if (attribute != null && override.attributes().containsKey(attribute)) {
                        line.append(line.isEmpty() ? "" : ", ")
                            .append(attribute.getPath()).append(' ')
                            .append(entry.modifier().amount());
                    }
                }
            }
            if (override.durability() != null) {
                line.append(line.isEmpty() ? "" : ", ")
                    .append("durability ").append(override.durability());
            }
            LOGGER.info("Retuned {}: {}", override.target(),
                line.isEmpty() ? "nothing took effect" : line);
        }
    }

    // ------------------------------------------------------------------
    // loading
    // ------------------------------------------------------------------

    private static List<VanillaOverride> loadAll() {
        List<String> names = readIndex();
        List<VanillaOverride> out = new ArrayList<>(names.size());
        for (String name : names) {
            String path = DIRECTORY + "/" + name + ".json";
            try {
                out.add(VanillaOverride.parse(path, readObject(path)));
            } catch (VanillaOverride.MalformedException | IOException
                     | JsonSyntaxException e) {
                LOGGER.error("Skipping vanilla override '{}': {}", name, e.getMessage());
            }
        }
        return out;
    }

    private static List<String> readIndex() {
        JsonObject root;
        try {
            root = readObject(INDEX);
        } catch (IOException | JsonSyntaxException e) {
            LOGGER.debug("No vanilla overrides to apply ({})", e.getMessage());
            return List.of();
        }
        JsonElement listed = root.get("items");
        if (listed == null || !listed.isJsonArray()) {
            return List.of();
        }
        List<String> names = new ArrayList<>();
        for (JsonElement element : listed.getAsJsonArray()) {
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                names.add(element.getAsString());
            }
        }
        return List.copyOf(names);
    }

    private static JsonObject readObject(String path) throws IOException {
        try (InputStream stream = VanillaOverrides.class.getResourceAsStream(path)) {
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
