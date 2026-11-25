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
 * A deep, blunt fish on four stubby fins.
 *
 * <p>The fins are the whole reason to model this animal rather than reskin a
 * cod. A coelacanth carries its paired fins on fleshy stalks that stick out
 * from the body and move in a slow diagonal, like something walking that has
 * not been told there is no floor - and that, rather than the colour, is what
 * makes it read as old.
 *
 * <p>The tail is three-lobed: an upper and a lower fluke with a small spike
 * between them. It is one extra box and it is the other thing nobody else in
 * the water has.
 */
public class CoelacanthModel extends EntityModel<CoelacanthRenderState> {
    private static final float SWIM_SPEED = 0.12F;

    private final ModelPart body;
    private final ModelPart tail;
    private final ModelPart fluke;
    private final ModelPart[] fins;

    public CoelacanthModel(ModelPart root) {
        super(root);
        this.body = root.getChild("body");
        this.tail = this.body.getChild("tail");
        this.fluke = this.tail.getChild("fluke");
        this.fins = new ModelPart[] {
            this.body.getChild("front_left_fin"),
            this.body.getChild("front_right_fin"),
            this.body.getChild("back_left_fin"),
            this.body.getChild("back_right_fin"),
        };
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        PartDefinition body = root.addOrReplaceChild("body",
            CubeListBuilder.create().texOffs(0, 0).addBox(-2.5F, -3.0F, -6.0F, 5.0F, 6.0F, 12.0F),
            PartPose.offset(0.0F, 19.0F, 0.0F));

        body.addOrReplaceChild("head",
            CubeListBuilder.create().texOffs(0, 20).addBox(-2.5F, -3.0F, -4.0F, 5.0F, 6.0F, 4.0F),
            PartPose.offset(0.0F, 0.0F, -6.0F));

        body.addOrReplaceChild("dorsal",
            CubeListBuilder.create().texOffs(20, 20).addBox(-0.5F, -3.0F, -2.0F, 1.0F, 3.0F, 4.0F),
            PartPose.offset(0.0F, -3.0F, -1.0F));

        // The four lobed fins, on stalks, well clear of the body.
        fin(body, "front_left_fin", 2.5F, -3.0F, true);
        fin(body, "front_right_fin", -2.5F, -3.0F, false);
        fin(body, "back_left_fin", 2.5F, 2.0F, true);
        fin(body, "back_right_fin", -2.5F, 2.0F, false);

        PartDefinition tail = body.addOrReplaceChild("tail",
            CubeListBuilder.create().texOffs(36, 0).addBox(-1.5F, -2.5F, 0.0F, 3.0F, 5.0F, 5.0F),
            PartPose.offset(0.0F, 0.0F, 6.0F));

        tail.addOrReplaceChild("fluke",
            CubeListBuilder.create().texOffs(36, 12).addBox(-0.5F, -4.0F, 0.0F, 1.0F, 8.0F, 4.0F),
            PartPose.offset(0.0F, 0.0F, 5.0F));

        return LayerDefinition.create(mesh, 64, 32);
    }

    private static void fin(PartDefinition body, String name, float x, float z, boolean mirror) {
        CubeListBuilder cube = CubeListBuilder.create().texOffs(48, 12);
        if (mirror) {
            cube = cube.mirror();
        }
        body.addOrReplaceChild(name,
            cube.addBox(mirror ? 0.0F : -4.0F, -0.5F, -1.5F, 4.0F, 1.0F, 3.0F),
            PartPose.offsetAndRotation(x, 1.5F, z, 0.0F, 0.0F, mirror ? -0.4F : 0.4F));
    }

    @Override
    public void setupAnim(CoelacanthRenderState state) {
        super.setupAnim(state);

        // state.yRot is already relative to the body - never subtract bodyRot.
        this.body.xRot = state.xRot * (float) (Math.PI / 180.0) * 0.4F;
        this.body.yRot = state.yRot * (float) (Math.PI / 180.0) * 0.25F;

        float phase = state.ageInTicks * SWIM_SPEED;
        float swing = state.isMoving ? 0.25F : 0.08F;
        this.tail.yRot = Mth.sin(phase) * swing;
        this.fluke.yRot = Mth.sin(phase - 0.6F) * swing * 1.3F;

        // Diagonal pairs, a quarter cycle apart: front left with back right.
        // It is a gait rather than a flap, which is the point of the fins.
        for (int i = 0; i < this.fins.length; i++) {
            float beat = phase * 0.8F + (i % 2 == 0 ? 0.0F : (float) Math.PI)
                + (i < 2 ? 0.0F : (float) (Math.PI / 2.0));
            this.fins[i].xRot = Mth.cos(beat) * 0.35F;
        }
    }
}
