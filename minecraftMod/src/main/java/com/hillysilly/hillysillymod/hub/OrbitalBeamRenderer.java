package com.hillysilly.hillysillymod.hub;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;

/**
 * Draws an orbital strike: vanilla's beacon beam, red and seven blocks
 * wide, standing from the beam's foot up into the sky, the way the suit's
 * unibeam is drawn but upright and much fatter.
 */
public class OrbitalBeamRenderer extends EntityRenderer<OrbitalBeam, OrbitalBeamRenderer.State> {
    private static final int RED = 0xFFFF2A1F;

    public OrbitalBeamRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    public static final class State extends EntityRenderState {
        float time;
        /** Grows in over the first few ticks and dies away over the last. */
        float strength;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    /** Seen from anywhere in range: the column is far taller than the entity at its foot. */
    @Override
    public boolean shouldRender(OrbitalBeam beam, Frustum culler, double camX, double camY, double camZ) {
        return true;
    }

    @Override
    public void extractRenderState(OrbitalBeam beam, State state, float partialTicks) {
        super.extractRenderState(beam, state, partialTicks);
        float age = beam.tickCount + partialTicks;
        state.time = beam.level().getGameTime() + partialTicks;
        state.strength = Math.min(1.0F, Math.min(age / 6.0F, (OrbitalBeam.LIFE_TICKS + 6 - age) / 6.0F));
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.strength > 0.0F) {
            float height = (float) OrbitalBeam.HEIGHT;
            float core = (float) OrbitalBeam.RADIUS * 0.8F * state.strength;
            float glow = (float) OrbitalBeam.RADIUS * state.strength;
            poseStack.pushPose();
            poseStack.scale(1.0F, height, 1.0F);
            // the beacon centres its beam on a block; this centres it on the foot
            poseStack.translate(-0.5F, 0.0F, -0.5F);
            BeaconRenderer.submitBeaconBeam(poseStack, collector, BeaconRenderer.BEAM_LOCATION,
                height, state.time, 0, 1, RED, core, glow);
            poseStack.popPose();
        }
        super.submit(state, poseStack, collector, camera);
    }
}
