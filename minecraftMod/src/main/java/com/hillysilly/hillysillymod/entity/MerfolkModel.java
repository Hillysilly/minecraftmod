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
 * Humanoid above, fish below.
 *
 * <p>Built swimming rather than standing: the torso lies along the direction of
 * travel with the head at the front and the tail trailing behind, because that
 * is how the entity actually moves. A merfolk posed upright would face one way
 * and swim another.
 *
 * <p>The tail borrows the sea dragon's trick - two nested joints carrying the
 * same sine wave a phase apart - and the arms drift on the same clock, so the
 * whole thing moves on one rhythm. The texture is laid out in two bands: skin
 * across the top of the sheet where the head, torso and arms take their faces,
 * scales across the bottom where the tail does.
 */
public class MerfolkModel extends EntityModel<MerfolkRenderState> {
    private static final float WAVE_SPEED = 0.18F;
    private static final float SEGMENT_PHASE = 0.9F;

    private final ModelPart head;
    private final ModelPart leftArm;
    private final ModelPart rightArm;
    private final ModelPart[] tail;

    public MerfolkModel(ModelPart root) {
        super(root);
        ModelPart body = root.getChild("body");
        this.head = body.getChild("head");
        this.leftArm = body.getChild("left_arm");
        this.rightArm = body.getChild("right_arm");
        ModelPart tailBase = body.getChild("tail");
        this.tail = new ModelPart[]{tailBase, tailBase.getChild("tail_end")};
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // The torso, lying along Z with its front at -Z. Skin lives in the top
        // half of the sheet, so every cube up here takes its faces from there.
        PartDefinition body = root.addOrReplaceChild("body",
            CubeListBuilder.create().texOffs(0, 24).addBox(-4.0F, -4.0F, -5.0F, 8.0F, 7.0F, 10.0F),
            PartPose.offset(0.0F, 17.0F, 0.0F));

        // The head sits at (0, 0) because the generator paints the face into
        // the front of the cube that claims that corner of the sheet.
        PartDefinition head = body.addOrReplaceChild("head",
            CubeListBuilder.create().texOffs(0, 0).addBox(-4.0F, -4.0F, -8.0F, 8.0F, 8.0F, 8.0F),
            PartPose.offset(0.0F, -1.0F, -5.0F));
        // fins where ears would be
        head.addOrReplaceChild("left_ear",
            CubeListBuilder.create().texOffs(40, 0).mirror().addBox(0.0F, -2.0F, 0.0F, 1.0F, 4.0F, 5.0F),
            PartPose.offsetAndRotation(4.0F, 0.0F, -4.0F, 0.0F, -0.4F, 0.0F));
        head.addOrReplaceChild("right_ear",
            CubeListBuilder.create().texOffs(40, 0).addBox(-1.0F, -2.0F, 0.0F, 1.0F, 4.0F, 5.0F),
            PartPose.offsetAndRotation(-4.0F, 0.0F, -4.0F, 0.0F, 0.4F, 0.0F));

        // Arms, swept back along the body the way a swimmer holds them.
        body.addOrReplaceChild("left_arm",
            CubeListBuilder.create().texOffs(40, 10).mirror().addBox(-1.0F, -1.0F, -1.0F, 3.0F, 3.0F, 9.0F),
            PartPose.offsetAndRotation(4.0F, -1.0F, -3.0F, 0.0F, -0.25F, -0.15F));
        body.addOrReplaceChild("right_arm",
            CubeListBuilder.create().texOffs(40, 10).addBox(-2.0F, -1.0F, -1.0F, 3.0F, 3.0F, 9.0F),
            PartPose.offsetAndRotation(-4.0F, -1.0F, -3.0F, 0.0F, 0.25F, 0.15F));

        // Below the waist it is all fish, and all from the scaled half of the
        // sheet: every tail cube sits at v >= 40.
        PartDefinition tail = body.addOrReplaceChild("tail",
            CubeListBuilder.create().texOffs(0, 42).addBox(-3.5F, -3.5F, 0.0F, 7.0F, 7.0F, 10.0F),
            PartPose.offset(0.0F, 0.0F, 5.0F));
        tail.addOrReplaceChild("dorsal",
            CubeListBuilder.create().texOffs(36, 42).addBox(-0.5F, -6.0F, 1.0F, 1.0F, 3.0F, 8.0F),
            PartPose.ZERO);

        PartDefinition tailEnd = tail.addOrReplaceChild("tail_end",
            CubeListBuilder.create().texOffs(0, 60).addBox(-2.0F, -2.5F, 0.0F, 4.0F, 5.0F, 10.0F),
            PartPose.offset(0.0F, 0.0F, 10.0F));
        // A horizontal fluke, the way a mermaid's tail is drawn, rather than a
        // fish's upright one.
        // 10 x 1 x 6 rather than anything wider: a box unwraps to
        // 2 * (depth + width) across the sheet, and this one has to start at 32
        // to clear the segment beside it, which leaves exactly 32 to fit in.
        tailEnd.addOrReplaceChild("fluke",
            CubeListBuilder.create().texOffs(32, 60).addBox(-5.0F, -0.5F, 0.0F, 10.0F, 1.0F, 6.0F),
            PartPose.offset(0.0F, 0.0F, 9.0F));

        return LayerDefinition.create(mesh, 64, 80);
    }

    @Override
    public void setupAnim(MerfolkRenderState state) {
        super.setupAnim(state);

        this.head.yRot = state.yRot * (float) (Math.PI / 180.0) * 0.6F;
        this.head.xRot = state.xRot * (float) (Math.PI / 180.0) * 0.4F;

        // The tail drives everything. Swimming widens the stroke; hanging still
        // leaves just enough for the animal to look alive rather than stuffed.
        float swing = state.isMoving ? 1.0F : 0.4F;
        for (int i = 0; i < this.tail.length; i++) {
            float phase = state.ageInTicks * WAVE_SPEED - i * SEGMENT_PHASE;
            this.tail[i].yRot = Mth.sin(phase) * 0.30F * swing * (0.6F + 0.4F * i);
        }

        // Arms drift on the same clock, a half beat behind, so they read as
        // part of the same motion rather than as two loops running side by side.
        float drift = Mth.cos(state.ageInTicks * WAVE_SPEED - 1.4F) * 0.18F * swing;
        this.leftArm.zRot = -0.15F - drift;
        this.rightArm.zRot = 0.15F + drift;
        this.leftArm.yRot = -0.25F + drift * 0.5F;
        this.rightArm.yRot = 0.25F - drift * 0.5F;
    }
}
