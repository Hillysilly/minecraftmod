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
 * A ribbon: a head and four lengths of body, and almost no thickness anywhere.
 *
 * <p>The sea dragon's chain again, tuned the other way. A dragon is heavy and
 * sweeps slowly; an eel is light and whips, so the wave here runs twice as
 * fast, swings twice as far, and puts a wider phase between joints - which packs
 * more than one full S into the animal at any moment. That is the difference
 * between something swimming and something thrashing, and it is three numbers.
 */
public class ElectricEelModel extends EntityModel<ElectricEelRenderState> {
    private static final float WAVE_SPEED = 0.34F;
    private static final float SEGMENT_PHASE = 1.25F;
    private static final float WAVE_SWING = 0.45F;

    private final ModelPart head;
    private final ModelPart[] spine;

    public ElectricEelModel(ModelPart root) {
        super(root);
        ModelPart body = root.getChild("body");
        ModelPart mid = body.getChild("mid");
        ModelPart tail = mid.getChild("tail");
        ModelPart tip = tail.getChild("tip");
        this.head = body.getChild("head");
        this.spine = new ModelPart[]{body, mid, tail, tip};
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        PartDefinition body = root.addOrReplaceChild("body",
            CubeListBuilder.create().texOffs(0, 12).addBox(-2.0F, -2.5F, -4.0F, 4.0F, 5.0F, 8.0F),
            PartPose.offset(0.0F, 19.0F, -2.0F));

        // Barely wider than the body, the way an eel is - the jaw gives it away
        // rather than the skull.
        PartDefinition head = body.addOrReplaceChild("head",
            CubeListBuilder.create().texOffs(0, 0).addBox(-2.5F, -2.5F, -6.0F, 5.0F, 5.0F, 6.0F),
            PartPose.offset(0.0F, 0.0F, -4.0F));
        // Under the front of the head and touching it. Hung off the head's own
        // front face it ends up out in the water ahead of the animal, which is
        // exactly where the dragon's jaw was before it was measured.
        head.addOrReplaceChild("jaw",
            CubeListBuilder.create().texOffs(22, 0).addBox(-2.0F, 0.0F, -5.0F, 4.0F, 1.0F, 5.0F),
            PartPose.offset(0.0F, 2.5F, -1.0F));

        PartDefinition mid = body.addOrReplaceChild("mid",
            CubeListBuilder.create().texOffs(0, 26).addBox(-1.5F, -2.5F, 0.0F, 3.0F, 5.0F, 9.0F),
            PartPose.offset(0.0F, 0.0F, 4.0F));
        PartDefinition tail = mid.addOrReplaceChild("tail",
            CubeListBuilder.create().texOffs(0, 41).addBox(-1.0F, -2.5F, 0.0F, 2.0F, 5.0F, 9.0F),
            PartPose.offset(0.0F, 0.0F, 9.0F));
        PartDefinition tip = tail.addOrReplaceChild("tip",
            CubeListBuilder.create().texOffs(30, 41).addBox(-0.5F, -2.5F, 0.0F, 1.0F, 5.0F, 8.0F),
            PartPose.offset(0.0F, 0.0F, 9.0F));
        // the fin runs the length of the last stretch rather than sitting on the end
        tip.addOrReplaceChild("fin",
            CubeListBuilder.create().texOffs(44, 41).addBox(-0.5F, -5.0F, 0.0F, 1.0F, 5.0F, 8.0F),
            PartPose.offset(0.0F, -2.5F, 0.0F));

        return LayerDefinition.create(mesh, 64, 64);
    }

    @Override
    public void setupAnim(ElectricEelRenderState state) {
        super.setupAnim(state);

        this.spine[0].yRot = state.yRot * (float) (Math.PI / 180.0) * 0.3F;
        this.spine[0].xRot = state.xRot * (float) (Math.PI / 180.0) * 0.5F;
        this.head.yRot = state.yRot * (float) (Math.PI / 180.0) * 0.4F;

        float swing = state.isMoving ? 1.0F : 0.5F;
        for (int i = 0; i < this.spine.length; i++) {
            float phase = state.ageInTicks * WAVE_SPEED - i * SEGMENT_PHASE;
            float reach = WAVE_SWING * swing * (0.45F + 0.55F * i / (this.spine.length - 1));
            this.spine[i].yRot += Mth.sin(phase) * reach;
        }
    }
}
