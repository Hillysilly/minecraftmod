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
 * Long, thin and mostly jaw.
 *
 * <p>Everything about the silhouette is length: the body is three times its own
 * height, the head is a wedge, and the underslung jaw runs the full depth of it.
 * Next to the shark it should look like a knife next to a club, which is the
 * right impression - it is fast and it does very little damage per bite.
 *
 * <p>The dorsal fin lays flat when it is alone and stands up when it has the
 * numbers. That is the only cue the player gets that a shoal has decided to
 * commit, and it is worth having: the state change is invisible otherwise, and
 * a mob that silently becomes dangerous is a mob that feels unfair.
 */
public class BarracudaModel extends EntityModel<BarracudaRenderState> {
    private static final float TAIL_SPEED = 0.35F;

    private final ModelPart body;
    private final ModelPart jaw;
    private final ModelPart dorsal;
    private final ModelPart tail;
    private final ModelPart fluke;

    public BarracudaModel(ModelPart root) {
        super(root);
        this.body = root.getChild("body");
        this.jaw = this.body.getChild("head").getChild("jaw");
        this.dorsal = this.body.getChild("dorsal");
        this.tail = this.body.getChild("tail");
        this.fluke = this.tail.getChild("fluke");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        PartDefinition body = root.addOrReplaceChild("body",
            CubeListBuilder.create().texOffs(0, 0).addBox(-2.0F, -2.5F, -6.0F, 4.0F, 5.0F, 12.0F),
            PartPose.offset(0.0F, 20.0F, 0.0F));

        PartDefinition head = body.addOrReplaceChild("head",
            CubeListBuilder.create().texOffs(0, 19).addBox(-2.0F, -2.5F, -5.0F, 4.0F, 5.0F, 5.0F),
            PartPose.offset(0.0F, 0.0F, -6.0F));

        // Under the head, hinged at its back edge - not against its front face,
        // which is how a jaw ends up floating off the end of a snout.
        head.addOrReplaceChild("jaw",
            CubeListBuilder.create().texOffs(20, 19).addBox(-1.5F, 0.0F, -5.0F, 3.0F, 2.0F, 5.0F),
            PartPose.offset(0.0F, 1.5F, 0.0F));

        body.addOrReplaceChild("dorsal",
            CubeListBuilder.create().texOffs(50, 12).addBox(-0.5F, -4.0F, -2.0F, 1.0F, 4.0F, 5.0F),
            PartPose.offset(0.0F, -2.5F, -1.0F));

        PartDefinition tail = body.addOrReplaceChild("tail",
            CubeListBuilder.create().texOffs(38, 0).addBox(-1.0F, -2.0F, 0.0F, 2.0F, 4.0F, 6.0F),
            PartPose.offset(0.0F, 0.0F, 6.0F));

        tail.addOrReplaceChild("fluke",
            CubeListBuilder.create().texOffs(38, 12).addBox(-0.5F, -4.0F, 0.0F, 1.0F, 8.0F, 4.0F),
            PartPose.offset(0.0F, 0.0F, 6.0F));

        return LayerDefinition.create(mesh, 64, 32);
    }

    @Override
    public void setupAnim(BarracudaRenderState state) {
        super.setupAnim(state);

        // state.yRot is already relative to the body - never subtract bodyRot.
        this.body.xRot = state.xRot * (float) (Math.PI / 180.0) * 0.5F;
        this.body.yRot = state.yRot * (float) (Math.PI / 180.0) * 0.3F;

        // Fast and shallow. The stroke is quicker than the shark and narrower
        // than the eel, which is what a fish this thin looks like moving.
        float phase = state.ageInTicks * TAIL_SPEED;
        float swing = state.isBold ? 0.42F : 0.24F;
        this.tail.yRot = Mth.sin(phase) * swing;
        this.fluke.yRot = Mth.sin(phase - 0.5F) * swing * 1.5F;

        // The tell. Flat when alone, raised and rigid once the shoal commits.
        this.dorsal.xRot = state.isBold ? 0.0F : 0.9F;
        this.jaw.xRot = state.isBold ? 0.35F : 0.05F;
    }
}
