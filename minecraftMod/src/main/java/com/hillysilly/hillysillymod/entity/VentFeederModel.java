package com.hillysilly.hillysillymod.entity;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;

/**
 * A body the size of a fist, two feeding arms and a tail fan.
 *
 * <p>Built to read at a distance as a cloud rather than as an animal. The arms
 * are the only part with much travel in them and they beat constantly, out of
 * phase with the tail, so a dozen of these together shimmer instead of
 * marching - which is what tells a player they are looking at plankton and not
 * at a shoal of something that will chase them out of the biome.
 */
public class VentFeederModel extends EntityModel<LivingEntityRenderState> {
    /** Fast. Nothing this small moves slowly. */
    private static final float BEAT = 0.6F;

    private final ModelPart body;
    private final ModelPart leftArm;
    private final ModelPart rightArm;
    private final ModelPart tail;

    public VentFeederModel(ModelPart root) {
        super(root);
        this.body = root.getChild("body");
        this.leftArm = this.body.getChild("left_arm");
        this.rightArm = this.body.getChild("right_arm");
        this.tail = this.body.getChild("tail");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        PartDefinition body = root.addOrReplaceChild("body",
            CubeListBuilder.create().texOffs(0, 0)
                .addBox(-2.0F, -2.0F, -3.0F, 4.0F, 4.0F, 6.0F),
            PartPose.offset(0.0F, 21.0F, 0.0F));

        // Hinged at the front of the body and swept back, so the beat pushes
        // water the right way round.
        body.addOrReplaceChild("right_arm",
            CubeListBuilder.create().texOffs(0, 11)
                .addBox(-4.0F, 0.0F, 0.0F, 4.0F, 1.0F, 3.0F),
            PartPose.offset(-2.0F, 0.0F, -2.0F));

        body.addOrReplaceChild("left_arm",
            CubeListBuilder.create().texOffs(15, 11)
                .addBox(0.0F, 0.0F, 0.0F, 4.0F, 1.0F, 3.0F),
            PartPose.offset(2.0F, 0.0F, -2.0F));

        body.addOrReplaceChild("tail",
            CubeListBuilder.create().texOffs(0, 17)
                .addBox(-1.5F, -1.5F, 0.0F, 3.0F, 3.0F, 4.0F),
            PartPose.offset(0.0F, 0.0F, 3.0F));

        return LayerDefinition.create(mesh, 32, 32);
    }

    @Override
    public void setupAnim(LivingEntityRenderState state) {
        super.setupAnim(state);

        this.body.xRot = state.xRot * (float) (Math.PI / 180.0) * 0.5F;
        this.body.yRot = state.yRot * (float) (Math.PI / 180.0) * 0.3F;

        float phase = state.ageInTicks * BEAT;
        this.tail.yRot = Mth.sin(phase) * 0.5F;
        // A quarter turn out of step with the tail, and mirrored between the
        // two arms, which is what makes the beat look like rowing.
        this.rightArm.zRot = Mth.sin(phase + 1.6F) * 0.7F;
        this.leftArm.zRot = -Mth.sin(phase + 1.6F) * 0.7F;
    }
}
