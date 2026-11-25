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
 * A carapace, two claws, six legs, and eyes on stalks.
 *
 * <p>The whole thing is built turned a quarter circle. An entity always moves
 * along its own facing, so a crab that is to move sideways has to be *drawn*
 * sideways - {@link #SIDEWAYS} is applied to the root and everything else
 * follows. It is one number and it is the entire read of the animal: nothing
 * else in this mod moves across its own shoulder.
 *
 * <p>The legs run in two alternating sets of three, which is close enough to a
 * real crab's gait and much closer than all six moving together. The claws
 * stay up when it has a target, because a crab that is not threatening you
 * keeps them tucked.
 */
public class CrabModel extends EntityModel<CrabRenderState> {
    /** A quarter circle. The reason it scuttles instead of walking. */
    private static final float SIDEWAYS = (float) (Math.PI / 2.0);

    private static final float STRIDE_SPEED = 1.1F;

    private final ModelPart root;
    private final ModelPart leftClaw;
    private final ModelPart rightClaw;
    private final ModelPart[] legs;

    public CrabModel(ModelPart root) {
        super(root);
        this.root = root.getChild("body");
        this.leftClaw = this.root.getChild("left_claw");
        this.rightClaw = this.root.getChild("right_claw");
        this.legs = new ModelPart[6];
        for (int i = 0; i < 6; i++) {
            this.legs[i] = this.root.getChild("leg" + i);
        }
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // Wide, flat and low. A crab is mostly lid.
        PartDefinition body = root.addOrReplaceChild("body",
            CubeListBuilder.create().texOffs(0, 0).addBox(-6.0F, -3.0F, -4.0F, 12.0F, 4.0F, 8.0F),
            PartPose.offset(0.0F, 20.0F, 0.0F));

        // Eye stalks, short and on top, where a crab keeps them.
        body.addOrReplaceChild("left_eye",
            CubeListBuilder.create().texOffs(0, 13).addBox(-0.5F, -3.0F, -0.5F, 1.0F, 3.0F, 1.0F),
            PartPose.offset(2.0F, -3.0F, -3.0F));
        body.addOrReplaceChild("right_eye",
            CubeListBuilder.create().texOffs(0, 13).addBox(-0.5F, -3.0F, -0.5F, 1.0F, 3.0F, 1.0F),
            PartPose.offset(-2.0F, -3.0F, -3.0F));

        // Claws, held out in front of the shell and a size too big for it.
        body.addOrReplaceChild("left_claw",
            CubeListBuilder.create().texOffs(30, 0).mirror().addBox(0.0F, -2.0F, -5.0F, 4.0F, 4.0F, 5.0F),
            PartPose.offsetAndRotation(6.0F, -0.5F, -3.0F, 0.0F, -0.45F, 0.0F));
        body.addOrReplaceChild("right_claw",
            CubeListBuilder.create().texOffs(30, 0).addBox(-4.0F, -2.0F, -5.0F, 4.0F, 4.0F, 5.0F),
            PartPose.offsetAndRotation(-6.0F, -0.5F, -3.0F, 0.0F, 0.45F, 0.0F));

        // Three a side, splayed out and down.
        for (int i = 0; i < 6; i++) {
            boolean left = i < 3;
            float z = -2.0F + (i % 3) * 2.5F;
            leg(body, "leg" + i, left ? 5.0F : -5.0F, z, left);
        }

        return LayerDefinition.create(mesh, 64, 32);
    }

    private static void leg(PartDefinition body, String name, float x, float z, boolean mirror) {
        CubeListBuilder cube = CubeListBuilder.create().texOffs(0, 18);
        if (mirror) {
            cube = cube.mirror();
        }
        body.addOrReplaceChild(name,
            cube.addBox(mirror ? 0.0F : -6.0F, -0.5F, -0.5F, 6.0F, 1.0F, 1.0F),
            PartPose.offsetAndRotation(x, 0.5F, z, 0.0F, 0.0F, mirror ? -0.5F : 0.5F));
    }

    @Override
    public void setupAnim(CrabRenderState state) {
        super.setupAnim(state);

        // The quarter turn, plus whatever the head would have been doing. A
        // fleeing crab turns a little further, so it is running more squarely
        // sideways - which is what a real one looks like getting away.
        this.root.yRot = SIDEWAYS + state.yRot * (float) (Math.PI / 180.0) * 0.2F
            + (state.isFleeing ? 0.35F : 0.0F);

        // Two alternating sets of three, the near and far tripod.
        float phase = state.walkAnimationPos * STRIDE_SPEED;
        float reach = 0.6F * Math.min(1.0F, state.walkAnimationSpeed * 4.0F);
        for (int i = 0; i < this.legs.length; i++) {
            float beat = (i % 2 == 0) ? phase : phase + (float) Math.PI;
            this.legs[i].xRot = Mth.cos(beat) * reach;
        }

        // Claws up when it means it.
        float raised = state.hasTarget ? -0.5F : 0.0F;
        this.leftClaw.xRot = raised;
        this.rightClaw.xRot = raised;
        this.leftClaw.yRot = -0.45F - Mth.cos(phase) * 0.12F;
        this.rightClaw.yRot = 0.45F + Mth.cos(phase) * 0.12F;
    }
}
