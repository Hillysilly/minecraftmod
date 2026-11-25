package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.object.projectile.TridentModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ThrownTridentRenderer;
import net.minecraft.client.renderer.entity.state.ThrownTridentRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * A thrown ore trident, in its own colour rather than vanilla's teal.
 *
 * <p>{@link OreTridentModel} fixes the trident you are holding; this fixes the
 * one in the air, and they are separate problems because they are drawn by
 * completely different code. The held one is an item model. The thrown one is
 * an *entity*, and {@code ThrownTridentRenderer} hardcodes
 * {@code TRIDENT_LOCATION} the same way the special renderer hardcoded its
 * own. There is no hook to change it, so this replaces the renderer for
 * {@code EntityType.TRIDENT} outright.
 *
 * <p>Replacing a vanilla renderer is worth being uneasy about, so this one is
 * a transcription rather than a reinterpretation: the same two rotations, the
 * same submit and glint passes, the same state. The only new line is which
 * texture goes in.
 *
 * <p>The texture is derived from the item's own id rather than looked up in a
 * table the generator would also have to write. An ore trident is registered
 * as {@code hillysillymod:<ore>_trident} and its sheet is written to
 * {@code hillysillymod:entity/trident/<ore>}, so one naming rule, stated
 * here, keeps the two in step. Anything else thrown - vanilla's trident,
 * another mod's - falls through to vanilla's texture and is drawn exactly as
 * before.
 */
public class OreTridentRenderer extends EntityRenderer<ThrownTrident, OreTridentRenderer.State> {
    private static final String SUFFIX = "_trident";

    private final TridentModel model;

    public OreTridentRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.model = new TridentModel(context.bakeLayer(ModelLayers.TRIDENT));
    }

    /** Vanilla's state plus the one thing vanilla had no reason to carry. */
    public static class State extends ThrownTridentRenderState {
        public Identifier texture = ThrownTridentRenderer.TRIDENT_LOCATION;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(ThrownTrident trident, State state, float partialTick) {
        super.extractRenderState(trident, state, partialTick);
        state.yRot = trident.getYRot(partialTick);
        state.xRot = trident.getXRot(partialTick);
        state.isFoil = trident.isFoil();
        state.texture = textureFor(trident.getWeaponItem());
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector,
                       CameraRenderState camera) {
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(state.yRot - 90.0F));
        pose.mulPose(Axis.ZP.rotationDegrees(state.xRot + 90.0F));
        collector.order(0).submitModel(this.model, Unit.INSTANCE, pose, state.texture,
            state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor, null);
        if (state.isFoil) {
            collector.order(1).submitModel(this.model, Unit.INSTANCE, pose,
                RenderTypes.entityGlint(), state.lightCoords, OverlayTexture.NO_OVERLAY,
                state.outlineColor, null);
        }
        pose.popPose();
        super.submit(state, pose, collector, camera);
    }

    /** This mod's sheet if the stack is one of ours, vanilla's otherwise. */
    private static Identifier textureFor(ItemStack stack) {
        Identifier id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null || !id.getNamespace().equals(HillysillyMod.MODID)
            || !id.getPath().endsWith(SUFFIX)) {
            return ThrownTridentRenderer.TRIDENT_LOCATION;
        }
        String ore = id.getPath().substring(0, id.getPath().length() - SUFFIX.length());
        return Identifier.fromNamespaceAndPath(HillysillyMod.MODID,
            "entity/trident/" + ore);
    }
}
