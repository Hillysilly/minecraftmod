package com.hillysilly.hillysillymod.entity;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/**
 * A shell on legs, with the legs long enough to matter.
 *
 * <p>The proportions are the mechanic. The body sits high on four pillars so
 * there is a room underneath it, because the only way to hurt one is to be in
 * that room - a tortoise drawn squat on the ground would have nowhere to get to
 * and the fight would have no answer.
 *
 * <p>Scutes on top and skin below, split the way the merfolk's sheet is: the
 * shell takes its faces from the top band and everything soft from the bottom.
 */
public class TortoiseModel extends EntityModel<TortoiseRenderState> {
    /** How fast the legs cycle when it walks. Slow - it weighs a great deal. */
    private static final float STRIDE_SPEED = 0.55F;

    private final ModelPart head;
    private final ModelPart[] legs;

    public TortoiseModel(ModelPart root) {
        super(root);
        ModelPart body = root.getChild("body");
        this.head = body.getChild("head");
        this.legs = new ModelPart[]{
            body.getChild("front_left_leg"), body.getChild("front_right_leg"),
            body.getChild("back_left_leg"), body.getChild("back_right_leg")};
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // The shell, held well clear of the ground. Everything hangs off it.
        PartDefinition body = root.addOrReplaceChild("body",
            CubeListBuilder.create().texOffs(0, 0).addBox(-14.0F, -8.0F, -18.0F, 28.0F, 10.0F, 36.0F),
            PartPose.offset(0.0F, 10.0F, 0.0F));
        // the dome on top, narrower, so the shell reads as curved rather than a slab
        body.addOrReplaceChild("dome",
            CubeListBuilder.create().texOffs(0, 48).addBox(-11.0F, -5.0F, -14.0F, 22.0F, 5.0F, 28.0F),
            PartPose.offset(0.0F, -8.0F, 0.0F));
        // The plastron - the belly plate, and the thing you are aiming at. Its
        // faces come from the soft half of the sheet, unlike the shell above it.
        body.addOrReplaceChild("plastron",
            CubeListBuilder.create().texOffs(0, 86).addBox(-11.0F, 0.0F, -14.0F, 22.0F, 2.0F, 28.0F),
            PartPose.offset(0.0F, 2.0F, 0.0F));

        PartDefinition head = body.addOrReplaceChild("head",
            CubeListBuilder.create().texOffs(80, 86).addBox(-4.0F, -4.0F, -9.0F, 8.0F, 8.0F, 9.0F),
            PartPose.offset(0.0F, -1.0F, -18.0F));
        head.addOrReplaceChild("neck",
            CubeListBuilder.create().texOffs(80, 106).addBox(-3.0F, -3.0F, 0.0F, 6.0F, 6.0F, 6.0F),
            PartPose.offset(0.0F, 0.0F, -1.0F));

        // Four pillars. The room under the animal is as tall as these are long.
        leg(body, "front_left_leg", 9.0F, -12.0F, true);
        leg(body, "front_right_leg", -9.0F, -12.0F, false);
        leg(body, "back_left_leg", 9.0F, 12.0F, true);
        leg(body, "back_right_leg", -9.0F, 12.0F, false);

        return LayerDefinition.create(mesh, 128, 128);
    }

    private static void leg(PartDefinition body, String name, float x, float z, boolean mirror) {
        CubeListBuilder cube = CubeListBuilder.create().texOffs(80, 48);
        if (mirror) {
            cube = cube.mirror();
        }
        body.addOrReplaceChild(name,
            cube.addBox(-4.0F, 0.0F, -4.0F, 8.0F, 20.0F, 8.0F),
            PartPose.offset(x, 2.0F, z));
    }

    @Override
    public void setupAnim(TortoiseRenderState state) {
        super.setupAnim(state);

        this.head.yRot = state.yRot * (float) (Math.PI / 180.0) * 0.4F;
        this.head.xRot = state.xRot * (float) (Math.PI / 180.0) * 0.3F;

        // Diagonal gait: front-left with back-right, front-right with back-left,
        // which is how a four-legged animal actually walks and what stops this
        // looking like a table sliding across the floor.
        float phase = state.walkAnimationPos * STRIDE_SPEED;
        float reach = 0.55F * Math.min(1.0F, state.walkAnimationSpeed * 3.0F);
        this.legs[0].xRot = Mth.cos(phase) * reach;
        this.legs[3].xRot = Mth.cos(phase) * reach;
        this.legs[1].xRot = Mth.cos(phase + (float) Math.PI) * reach;
        this.legs[2].xRot = Mth.cos(phase + (float) Math.PI) * reach;
    }
}
