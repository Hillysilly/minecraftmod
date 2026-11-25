package com.hillysilly.hillysillymod.hub;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.ChatFormatting;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/**
 * Draws a combat drone, and the beam of its last shot: vanilla's beacon beam,
 * cyan and thin, laid from the drone's lens to the middle of what it hit, the
 * same way the suit's unibeam is drawn ({@code client/NanotechLaserRenderer}).
 */
public class CombatDroneRenderer extends MobRenderer<CombatDrone, CombatDroneRenderState, CombatDroneModel> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "combat_drone"), "main");

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/combat_drone.png");

    private static final int CYAN = 0xFF40E0FF;

    public CombatDroneRenderer(EntityRendererProvider.Context context) {
        super(context, new CombatDroneModel(context.bakeLayer(LAYER)), 0.3F);
    }

    @Override
    public Identifier getTextureLocation(CombatDroneRenderState state) {
        return TEXTURE;
    }

    @Override
    public CombatDroneRenderState createRenderState() {
        return new CombatDroneRenderState();
    }

    /** Every drone says what it is doing, like a name tag, always shown in range. */
    @Override
    protected boolean shouldShowName(CombatDrone drone, double distanceSquared) {
        return true;
    }

    /**
     * Its mode, coloured by how far it reaches: green for hostile mobs, gold
     * for players, red for everything. A name from a name tag goes first.
     */
    @Override
    protected Component getNameTag(CombatDrone drone) {
        DroneMode mode = drone.shownMode();
        MutableComponent label = Component.literal(mode.label).withStyle(switch (mode) {
            case ENTITIES -> ChatFormatting.GREEN;
            case PLAYERS -> ChatFormatting.GOLD;
            case ALL -> ChatFormatting.RED;
        });
        return drone.hasCustomName()
            ? Component.empty().append(drone.getCustomName()).append(Component.literal(" · ")).append(label)
            : label;
    }

    /** A beam can cross the screen while the drone that fired it is off it. */
    @Override
    public boolean shouldRender(CombatDrone drone, Frustum culler, double camX, double camY, double camZ) {
        return drone.beamTicks > 0 || super.shouldRender(drone, culler, camX, camY, camZ);
    }

    @Override
    public void extractRenderState(CombatDrone drone, CombatDroneRenderState state, float partialTicks) {
        super.extractRenderState(drone, state, partialTicks);
        state.spin = (drone.tickCount + partialTicks) * 1.2F;
        state.beamLength = 0.0F;
        Entity target = drone.beamTarget();
        if (drone.beamTicks <= 0 || target == null) {
            return;
        }
        Vec3 from = drone.getPosition(partialTicks).add(0.0, 0.05, 0.0);
        Vec3 to = target.getPosition(partialTicks).add(0.0, target.getBbHeight() * 0.5, 0.0);
        Vec3 beam = to.subtract(from);
        state.beamLength = (float) beam.length();
        if (state.beamLength > 1.0E-3F) {
            state.beamDirection = beam.scale(1.0 / state.beamLength);
        }
        state.beamOffset = from.subtract(state.x, state.y, state.z);
        state.beamTime = drone.level().getGameTime() + partialTicks;
    }

    @Override
    public void submit(CombatDroneRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
                       CameraRenderState camera) {
        if (state.beamLength > 0.01F) {
            poseStack.pushPose();
            poseStack.translate(state.beamOffset.x, state.beamOffset.y, state.beamOffset.z);
            poseStack.mulPose(new Quaternionf().rotationTo(0.0F, 1.0F, 0.0F, (float) state.beamDirection.x,
                (float) state.beamDirection.y, (float) state.beamDirection.z));
            poseStack.scale(1.0F, state.beamLength, 1.0F);
            // the beacon centres its beam on a block; this centres it on the line
            poseStack.translate(-0.5F, 0.0F, -0.5F);
            BeaconRenderer.submitBeaconBeam(poseStack, collector, BeaconRenderer.BEAM_LOCATION,
                state.beamLength, state.beamTime, 0, 1, CYAN, 0.03F, 0.07F);
            poseStack.popPose();
        }
        super.submit(state, poseStack, collector, camera);
    }
}
