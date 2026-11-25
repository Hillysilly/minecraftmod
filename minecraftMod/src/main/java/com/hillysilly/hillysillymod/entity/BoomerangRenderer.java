package com.hillysilly.hillysillymod.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;

/**
 * Draws a thrown boomerang: a real model, lying flat and turning like a frisbee.
 *
 * <p><b>The billboard had to go, and it is the whole of what was wrong.</b>
 * This used to be vanilla's thrown-item renderer with a spin added about the
 * camera's own axis - which is the best that can be done with a flat sprite,
 * and is also why a 3D model would have changed nothing on its own:
 * {@code ThrownItemRenderer.submit} calls
 * {@code poseStack.mulPose(camera.orientation)} before it draws, so whatever
 * the model is, it gets turned to face the viewer. A boomerang billboarded
 * into the screen plane is a picture of a boomerang held up at you, and it
 * spins in a way no thrown object does.
 *
 * <p>So this does not billboard. The model lies in its own horizontal plane
 * and turns about y, which is the axis through its middle - a boomerang seen
 * from the side foreshortens to a bar and from above to its full shape, which
 * is exactly what one does. {@link #TILT} keeps it off dead-flat so that a
 * throw at eye level is not edge-on for its whole flight.
 *
 * <p>The spin is still a pure function of the tick count, so nothing had to be
 * synced for it - the safe half of the rule three of this mod's mobs broke.
 */
public class BoomerangRenderer extends EntityRenderer<BoomerangProjectile, BoomerangRenderState> {
    /** Degrees per tick. Fast enough to blur at a distance, slow enough to
     *  follow with your eye when it is coming back at you. */
    private static final float SPIN_RATE = 36.0F;

    /**
     * How far off horizontal it flies, in degrees.
     * <p>
     * Dead flat is the honest pose for a returning boomerang and it is unviewable:
     * a two-unit-thick plate seen from the height it was thrown at is a line.
     * Twenty degrees is enough to keep the shape in view from the thrower's own
     * eye without it reading as tumbling.
     */
    private static final float TILT = 20.0F;

    private final ItemModelResolver itemModelResolver;

    public BoomerangRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.itemModelResolver = context.getItemModelResolver();
    }

    @Override
    public BoomerangRenderState createRenderState() {
        return new BoomerangRenderState();
    }

    @Override
    public void extractRenderState(BoomerangProjectile entity, BoomerangRenderState state,
                                   float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.spin = (entity.tickCount + partialTicks) * SPIN_RATE;
        this.itemModelResolver.updateForNonLiving(state.item, entity.getItem(),
            ItemDisplayContext.GROUND, entity);
    }

    @Override
    public void submit(BoomerangRenderState state, PoseStack poseStack,
                       SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        // Order matters: tilt the plane first, then spin within it. Spinning
        // first and tilting after would wobble the plane instead of turning
        // the boomerang in it.
        poseStack.mulPose(Axis.XP.rotationDegrees(TILT));
        poseStack.mulPose(Axis.YP.rotationDegrees(state.spin));
        state.item.submit(poseStack, collector, state.lightCoords,
            OverlayTexture.NO_OVERLAY, state.outlineColor);
        poseStack.popPose();
        super.submit(state, poseStack, collector, camera);
    }
}
