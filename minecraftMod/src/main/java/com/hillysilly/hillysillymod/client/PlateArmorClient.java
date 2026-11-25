package com.hillysilly.hillysillymod.client;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.hillysilly.hillysillymod.HillysillyMod;
import com.hillysilly.hillysillymod.armor.PlateArmorContent;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.Reader;
import java.util.EnumMap;
import java.util.Map;

/**
 * Wears tungsten-titanium plate in its own shape rather than vanilla's.
 *
 * <p>Vanilla draws every armour set on the same few boxes, the player's own
 * blown up a little. This set has more: pauldrons, a breastplate, a crest and
 * so on. The generator writes the boxes as {@code armor_models/<set>.json}
 * beside the sheet it paints for them (see {@code orekit/plate_armor.py}), and
 * this builds one model per slot from that file, the first time one is worn.
 * Forge asks the item for its armour model each time a piece is drawn, and gets
 * one of these back instead of vanilla's.
 *
 * <p>Each slot's model is a whole humanoid - it has to be, since the game poses
 * it as one - with only that slot's parts filled in. The parts hang from the
 * same pivots as vanilla's so the animation moves them the same way. Anything
 * the file adds beneath a part (a pauldron beneath an arm) is a child of it,
 * and moves with it.
 *
 * <p>If the file cannot be read, pieces fall back to vanilla's model, drawn
 * with a sheet laid out for something else. That looks wrong, but it is the
 * only failure, and the log says why.
 */
public final class PlateArmorClient implements IClientItemExtensions {
    public static final PlateArmorClient INSTANCE = new PlateArmorClient();

    private static final Logger LOGGER = LogUtils.getLogger();

    private static final Identifier SHAPE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "armor_models/" + PlateArmorContent.SET + ".json");

    /** Vanilla's humanoid pivots, for the parts a slot leaves empty. */
    private static final Map<String, PartPose> PIVOTS = Map.of(
        "head", PartPose.ZERO,
        "body", PartPose.ZERO,
        "right_arm", PartPose.offset(-5.0F, 2.0F, 0.0F),
        "left_arm", PartPose.offset(5.0F, 2.0F, 0.0F),
        "right_leg", PartPose.offset(-1.9F, 12.0F, 0.0F),
        "left_leg", PartPose.offset(1.9F, 12.0F, 0.0F));

    private @Nullable Map<EquipmentSlot, HumanoidModel<HumanoidRenderState>> models;
    private boolean failed;

    private PlateArmorClient() {}

    @Override
    public @NotNull HumanoidModel<?> getHumanoidArmorModel(LivingEntityRenderState state, ItemStack stack,
                                                           EquipmentSlot slot, HumanoidModel<?> original) {
        // The set has no baby-sized shape, and its sheet has no baby layer to
        // draw one with.
        if (state.isBaby) {
            return original;
        }
        HumanoidModel<HumanoidRenderState> model = this.model(slot);
        return model == null ? original : model;
    }

    /** The worn model for one slot, or null if the shape could not be read. */
    public @Nullable HumanoidModel<HumanoidRenderState> model(EquipmentSlot slot) {
        Map<EquipmentSlot, HumanoidModel<HumanoidRenderState>> built = this.models();
        return built == null ? null : built.get(slot);
    }

    private @Nullable Map<EquipmentSlot, HumanoidModel<HumanoidRenderState>> models() {
        if (this.models == null && !this.failed) {
            try {
                this.models = load();
            } catch (Exception e) {
                // Once: this is asked every frame a piece is on screen.
                this.failed = true;
                LOGGER.error("Could not build the {} armour from {}; drawing vanilla's shape instead",
                    PlateArmorContent.SET, SHAPE, e);
            }
        }
        return this.models;
    }

    private static Map<EquipmentSlot, HumanoidModel<HumanoidRenderState>> load() throws Exception {
        JsonObject root;
        try (Reader reader = Minecraft.getInstance().getResourceManager().openAsReader(SHAPE)) {
            root = JsonParser.parseReader(reader).getAsJsonObject();
        }
        int width = root.getAsJsonArray("texture_size").get(0).getAsInt();
        int height = root.getAsJsonArray("texture_size").get(1).getAsInt();
        JsonObject slots = root.getAsJsonObject("slots");

        Map<EquipmentSlot, HumanoidModel<HumanoidRenderState>> models = new EnumMap<>(EquipmentSlot.class);
        for (EquipmentSlot slot : new EquipmentSlot[]{
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            JsonObject parts = slots.getAsJsonObject(key(slot));
            MeshDefinition mesh = new MeshDefinition();
            PartDefinition meshRoot = mesh.getRoot();
            for (Map.Entry<String, PartPose> pivot : PIVOTS.entrySet()) {
                JsonElement part = parts == null ? null : parts.get(pivot.getKey());
                if (part == null) {
                    meshRoot.addOrReplaceChild(pivot.getKey(), CubeListBuilder.create(), pivot.getValue());
                } else {
                    addPart(meshRoot, pivot.getKey(), part.getAsJsonObject());
                }
            }
            // HumanoidModel looks for a hat under the head; armour never has one.
            meshRoot.getChild("head").addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
            models.put(slot, new HumanoidModel<>(LayerDefinition.create(mesh, width, height).bakeRoot()));
        }
        return models;
    }

    private static String key(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> "head";
            case CHEST -> "chest";
            case LEGS -> "legs";
            default -> "feet";
        };
    }

    private static void addPart(PartDefinition parent, String name, JsonObject part) {
        CubeListBuilder cubes = CubeListBuilder.create();
        for (JsonElement element : part.getAsJsonArray("cubes")) {
            JsonObject cube = element.getAsJsonObject();
            float[] origin = floats(cube, "origin");
            float[] size = floats(cube, "size");
            float[] uv = floats(cube, "uv");
            cubes.texOffs((int) uv[0], (int) uv[1])
                .mirror(cube.get("mirror").getAsBoolean())
                .addBox(origin[0], origin[1], origin[2], size[0], size[1], size[2],
                    new CubeDeformation(cube.get("inflate").getAsFloat()));
        }
        float[] offset = floats(part, "offset");
        float[] rotation = floats(part, "rotation");
        PartDefinition added = parent.addOrReplaceChild(name, cubes, PartPose.offsetAndRotation(
            offset[0], offset[1], offset[2], rotation[0], rotation[1], rotation[2]));
        JsonObject children = part.getAsJsonObject("children");
        for (Map.Entry<String, JsonElement> child : children.entrySet()) {
            addPart(added, child.getKey(), child.getValue().getAsJsonObject());
        }
    }

    private static float[] floats(JsonObject owner, String key) {
        var array = owner.getAsJsonArray(key);
        float[] out = new float[array.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = array.get(i).getAsFloat();
        }
        return out;
    }
}
