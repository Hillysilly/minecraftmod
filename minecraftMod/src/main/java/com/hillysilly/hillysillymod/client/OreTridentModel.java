package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.object.projectile.TridentModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.NoDataSpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Unit;
import org.joml.Vector3fc;

import java.util.function.Consumer;

/**
 * Vanilla's 3D trident, wearing a texture of our choosing.
 *
 * <p>This is the thing that was in the way. An item model may ask for a
 * {@code minecraft:special} model, and {@code minecraft:trident} is the one
 * that draws a real trident - but {@code TridentSpecialRenderer} passes
 * {@code TridentModel.TEXTURE}, a constant, so every trident in the game is
 * drawn teal no matter what its sprite looks like. An ore trident used to get
 * a flat handheld model everywhere for exactly that reason: the right colour
 * and the wrong shape beats the right shape and the wrong colour.
 *
 * <p>What makes the fix small is that the special-model *type* is not a fixed
 * list. {@code SpecialModelRenderers.ID_MAPPER} maps an {@link Identifier} to
 * a codec and is bound late, by design, so another id can be added to it -
 * and the only difference between this renderer and vanilla's is which
 * {@code Identifier} reaches {@code submitModel}. The geometry, the glint
 * pass and the extents are vanilla's own, untouched.
 *
 * <p>The one thing that had to be opened up is the mapper itself, which is
 * private; see the access transformer.
 */
public final class OreTridentModel {
    /** The type an item definition names: {@code "type": "hillysillymod:trident"}. */
    public static final Identifier ID =
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "trident");

    private OreTridentModel() {}

    /**
     * Teach the special-model codec about this type.
     *
     * <p>Late is fine and late is the point - {@code LateBoundIdMapper} exists
     * so that entries can arrive after the codec built from it. It has to be
     * before the first resource load reads any item definition, which client
     * setup comfortably is.
     */
    public static void register() {
        SpecialModelRenderers.ID_MAPPER.put(ID, Unbaked.MAP_CODEC);
    }

    /** The declaration in JSON: a type and the sheet to wrap it in. */
    public record Unbaked(Identifier texture) implements NoDataSpecialModelRenderer.Unbaked {
        public static final MapCodec<Unbaked> MAP_CODEC = RecordCodecBuilder.mapCodec(
            instance -> instance.group(
                Identifier.CODEC.fieldOf("texture").forGetter(Unbaked::texture)
            ).apply(instance, Unbaked::new));

        @Override
        public MapCodec<Unbaked> type() {
            return MAP_CODEC;
        }

        @Override
        public SpecialModelRenderer<Void> bake(SpecialModelRenderer.BakingContext context) {
            // Vanilla's own layer. Baking our own copy of the same geometry
            // would be a second thing to keep in step with Mojang for no gain.
            return new Baked(new TridentModel(
                context.entityModelSet().bakeLayer(ModelLayers.TRIDENT)),
                this.texture);
        }
    }

    /** Vanilla's {@code TridentSpecialRenderer}, with the texture a field. */
    private record Baked(TridentModel model, Identifier texture)
            implements NoDataSpecialModelRenderer {
        @Override
        public void submit(PoseStack pose, SubmitNodeCollector collector, int light,
                           int overlay, boolean foil, int outlineColor) {
            collector.order(0).submitModel(this.model, Unit.INSTANCE, pose,
                this.texture, light, overlay, outlineColor, null);
            if (foil) {
                collector.order(1).submitModel(this.model, Unit.INSTANCE, pose,
                    RenderTypes.entityGlint(), light, overlay, outlineColor, null);
            }
        }

        @Override
        public void getExtents(Consumer<Vector3fc> output) {
            this.model.root().getExtentsForGui(new PoseStack(), output);
        }
    }
}
