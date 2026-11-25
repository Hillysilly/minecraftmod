package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.nanotech.NanotechMissile;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;

/**
 * A shoulder micro-missile: a silver body with a red band, a red nose, four
 * red fins at the back and a lit exhaust, pointing the way it flies. Boxes in
 * the suit's colours, drawn the way the arm blade is.
 *
 * <p>Turned the way vanilla turns an arrow - the projectile's yaw less a
 * quarter turn, then its pitch - with the missile built along +x.
 */
public class NanotechMissileRenderer extends EntityRenderer<NanotechMissile, NanotechMissileRenderer.State> {
    private static final int RED = 0xFFB01E23;
    private static final int SILVER = 0xFFC9D1DA;
    private static final int EXHAUST = 0xFFFFC27A;

    public NanotechMissileRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    public static final class State extends EntityRenderState {
        float yRot;
        float xRot;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(NanotechMissile entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.yRot = Mth.rotLerp(partialTicks, entity.yRotO, entity.getYRot());
        state.xRot = Mth.lerp(partialTicks, entity.xRotO, entity.getXRot());
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(state.yRot - 90.0F));
        poseStack.mulPose(Axis.ZP.rotationDegrees(state.xRot));
        int light = state.lightCoords;
        collector.submitCustomGeometry(poseStack, NanotechBlade.RENDER_TYPE, (pose, buffer) -> {
            // body, nose, band
            NanotechBlade.box(pose, buffer, -4.0F, -1.0F, -1.0F, 4.0F, 1.0F, 1.0F, SILVER, light);
            NanotechBlade.box(pose, buffer, 4.0F, -0.7F, -0.7F, 6.0F, 0.7F, 0.7F, RED, light);
            NanotechBlade.box(pose, buffer, 6.0F, -0.35F, -0.35F, 7.0F, 0.35F, 0.35F, RED, light);
            NanotechBlade.box(pose, buffer, 1.0F, -1.1F, -1.1F, 2.0F, 1.1F, 1.1F, RED, light);
            // fins, crossed
            NanotechBlade.box(pose, buffer, -4.0F, -2.5F, -0.2F, -2.0F, 2.5F, 0.2F, RED, light);
            NanotechBlade.box(pose, buffer, -4.0F, -0.2F, -2.5F, -2.0F, 0.2F, 2.5F, RED, light);
            // exhaust, lit
            NanotechBlade.box(pose, buffer, -5.0F, -0.6F, -0.6F, -4.0F, 0.6F, 0.6F, EXHAUST,
                LightCoordsUtil.FULL_BRIGHT);
        });
        poseStack.popPose();
        super.submit(state, poseStack, collector, camera);
    }
}
