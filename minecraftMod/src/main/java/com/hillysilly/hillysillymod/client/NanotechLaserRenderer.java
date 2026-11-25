package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.nanotech.NanotechLaser;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * Draws a beam - the suit's unibeam or a hand's repulsor, or any other
 * {@link NanotechLaser}, such as the transformations' ki blast - with
 * vanilla's own beacon beam, in the beam's colour and thickness, laid along
 * the line from where it leaves the body to the crosshair.
 *
 * <p>The beacon beam is built standing up from a block corner, a whole number
 * of blocks tall. Here it is one block tall, stretched to the beam's length,
 * turned from straight up to the direction of fire, and shifted so its centre
 * line runs through the reactor - and its texture is told the real length, so
 * the stripes scroll at a beacon's spacing rather than stretched with it.
 */
public class NanotechLaserRenderer<T extends NanotechLaser> extends EntityRenderer<T, NanotechLaserRenderer.State> {
    public NanotechLaserRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    public static final class State extends EntityRenderState {
        /** From the entity's own position to the reactor. */
        Vec3 offset = Vec3.ZERO;
        Vec3 direction = new Vec3(0.0, 1.0, 0.0);
        float length;
        float time;
        float coreRadius;
        float glowRadius;
        int color;
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    /** Always drawn: the beam can cross the screen while its entity sits behind the camera. */
    @Override
    public boolean shouldRender(T entity, Frustum culler, double camX, double camY, double camZ) {
        return entity.owner() != null;
    }

    @Override
    public void extractRenderState(T entity, State state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.length = 0.0F;
        Player owner = entity.owner();
        if (owner == null) {
            return;
        }
        // From the owner at this frame, not from the entity, which is a tick
        // behind and would trail the wearer's aim.
        state.coreRadius = entity.coreRadius();
        state.glowRadius = entity.glowRadius();
        state.color = entity.color();
        Vec3 from = entity.from(owner, partialTicks);
        Vec3 beam = NanotechLaser.target(owner, partialTicks).subtract(from);
        state.offset = from.subtract(state.x, state.y, state.z);
        state.length = (float) beam.length();
        state.direction = state.length > 1.0E-4F ? beam.scale(1.0 / state.length) : state.direction;
        state.time = owner.level().getGameTime() + partialTicks;
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        if (state.length > 0.01F) {
            poseStack.pushPose();
            poseStack.translate(state.offset.x, state.offset.y, state.offset.z);
            poseStack.mulPose(new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F,
                (float) state.direction.x, (float) state.direction.y, (float) state.direction.z));
            poseStack.scale(1.0F, state.length, 1.0F);
            // the beacon centres its beam on a block; this centres it on the line
            poseStack.translate(-0.5F, 0.0F, -0.5F);
            BeaconRenderer.submitBeaconBeam(poseStack, collector, BeaconRenderer.BEAM_LOCATION,
                state.length, state.time, 0, 1, state.color, state.coreRadius, state.glowRadius);
            poseStack.popPose();
        }
        super.submit(state, poseStack, collector, camera);
    }
}
