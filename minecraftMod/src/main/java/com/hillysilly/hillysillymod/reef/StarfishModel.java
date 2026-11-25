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
 * A disc and five arms, laid flat.
 *
 * <p>The arms are placed by angle rather than by hand, which is the only way
 * five of anything comes out even. Each one curls on a slow sine offset by its
 * own index, so the animal ripples around itself instead of flapping - a real
 * starfish moves by passing a wave down each arm, and one number is enough to
 * suggest it.
 */
public class StarfishModel extends EntityModel<ReefRenderState> {
    private static final int ARMS = 5;

    /** How far an arm lifts at the peak of its wave, in radians. */
    private static final float CURL = 0.30F;

    /** Radians per tick of the travelling wave. */
    private static final float WAVE_SPEED = 0.08F;

    private final ModelPart[] arms = new ModelPart[ARMS];

    public StarfishModel(ModelPart root) {
        super(root);
        ModelPart body = root.getChild("body");
        for (int i = 0; i < ARMS; i++) {
            this.arms[i] = body.getChild("arm" + i);
        }
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        PartDefinition body = root.addOrReplaceChild("body",
            CubeListBuilder.create().texOffs(0, 0).addBox(-2.0F, -1.0F, -2.0F, 4.0F, 1.0F, 4.0F),
            PartPose.offset(0.0F, 24.0F, 0.0F));

        for (int i = 0; i < ARMS; i++) {
            float yRot = (float) (i * 2.0 * Math.PI / ARMS);
            body.addOrReplaceChild("arm" + i,
                CubeListBuilder.create().texOffs(0, 6).addBox(-1.0F, -1.0F, -5.0F, 2.0F, 1.0F, 5.0F),
                PartPose.offsetAndRotation(0.0F, 0.0F, 0.0F, 0.0F, yRot, 0.0F));
        }
        return LayerDefinition.create(mesh, 32, 16);
    }

    @Override
    public void setupAnim(ReefRenderState state) {
        super.setupAnim(state);
        for (int i = 0; i < ARMS; i++) {
            float phase = state.ageInTicks * WAVE_SPEED + i * (float) (2.0 * Math.PI / ARMS);
            this.arms[i].xRot = Mth.sin(phase) * CURL;
        }
    }
}
