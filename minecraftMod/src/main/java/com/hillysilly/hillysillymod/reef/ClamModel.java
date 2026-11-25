package com.hillysilly.hillysillymod.reef;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

/**
 * Two shells on a hinge.
 *
 * <p>It breathes rather than snaps: the gape rides a slow sine and never quite
 * closes, so a clam at rest is still visibly alive. The hinge is at the back
 * of both halves, which is the whole trick - rotate two boxes about a shared
 * back edge and the front opens on its own.
 */
public class ClamModel extends EntityModel<ReefRenderState> {
    /** Widest the shell opens, in radians. */
    private static final float GAPE = 0.38F;

    /** Radians per tick. Slow: this is breathing, not chewing. */
    private static final float BREATH_SPEED = 0.05F;

    private final ModelPart upper;
    private final ModelPart lower;

    public ClamModel(ModelPart root) {
        super(root);
        ModelPart body = root.getChild("body");
        this.upper = body.getChild("upper");
        this.lower = body.getChild("lower");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // an empty hinge part: both halves hang off it at the shell's back edge
        PartDefinition body = root.addOrReplaceChild("body",
            CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 2.0F));

        body.addOrReplaceChild("upper",
            CubeListBuilder.create().texOffs(0, 0).addBox(-3.0F, -1.0F, -5.0F, 6.0F, 1.0F, 5.0F),
            PartPose.ZERO);
        body.addOrReplaceChild("lower",
            CubeListBuilder.create().texOffs(0, 7).addBox(-3.0F, 0.0F, -5.0F, 6.0F, 1.0F, 5.0F),
            PartPose.ZERO);
        return LayerDefinition.create(mesh, 32, 16);
    }

    @Override
    public void setupAnim(ReefRenderState state) {
        super.setupAnim(state);
        // half a sine, so the shell opens and rests rather than swinging shut
        float open = (Mth.sin(state.ageInTicks * BREATH_SPEED) + 1.0F) * 0.5F * GAPE;
        this.upper.xRot = -open;
        this.lower.xRot = open;
    }
}
