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
 * A bell, a skirt under its rim, and eight trailing tentacles.
 *
 * <p>The animation is the animal. A jellyfish does not swim so much as squeeze:
 * the bell flattens, the skirt flares, the tentacles lag behind and catch up,
 * and the whole cycle reads as one push. That is done here with part scaling
 * rather than rotation, which is the only place in this mod that needs it - a
 * hinge cannot express a thing getting shorter and wider at once.
 *
 * <p>The tentacles all share one small strip of the sheet. They are a pixel
 * across and identical, so eight copies of the same four-by-thirteen patch
 * costs nothing and leaves the sheet at 64 by 32.
 */
public class JellyfishModel extends EntityModel<JellyfishRenderState> {
    private static final int TENTACLES = 8;

    /** How much the bell squashes at the bottom of a stroke. */
    private static final float SQUASH = 0.22F;

    private final ModelPart bell;
    private final ModelPart skirt;
    private final ModelPart[] tentacles;

    public JellyfishModel(ModelPart root) {
        super(root);
        this.bell = root.getChild("bell");
        this.skirt = this.bell.getChild("skirt");
        this.tentacles = new ModelPart[TENTACLES];
        for (int i = 0; i < TENTACLES; i++) {
            this.tentacles[i] = this.bell.getChild("tentacle" + i);
        }
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // The dome. Wider than it is tall, which is what stops it reading as a
        // slime cube with a skirt on.
        PartDefinition bell = root.addOrReplaceChild("bell",
            CubeListBuilder.create().texOffs(0, 0).addBox(-5.0F, -5.0F, -5.0F, 10.0F, 6.0F, 10.0F),
            PartPose.offset(0.0F, 15.0F, 0.0F));

        // The rim, a size larger than the bell so it flares out past it.
        bell.addOrReplaceChild("skirt",
            CubeListBuilder.create().texOffs(0, 18).addBox(-6.0F, -1.0F, -6.0F, 12.0F, 2.0F, 12.0F),
            PartPose.offset(0.0F, 1.0F, 0.0F));

        // Eight, evenly around the rim and hanging straight down at rest.
        for (int i = 0; i < TENTACLES; i++) {
            double angle = (Math.PI * 2.0 / TENTACLES) * i;
            float x = (float) (Math.cos(angle) * 4.0);
            float z = (float) (Math.sin(angle) * 4.0);
            bell.addOrReplaceChild("tentacle" + i,
                CubeListBuilder.create().texOffs(50, 0)
                    .addBox(-0.5F, 0.0F, -0.5F, 1.0F, 12.0F, 1.0F),
                PartPose.offset(x, 1.0F, z));
        }

        return LayerDefinition.create(mesh, 64, 32);
    }

    @Override
    public void setupAnim(JellyfishRenderState state) {
        super.setupAnim(state);

        // One stroke: the bell shortens and widens together, so the volume
        // reads as roughly constant and it looks like a squeeze rather than a
        // stretch. Sine for the height, minus sine for the width.
        float stroke = Mth.sin(state.pulse);
        this.bell.yScale = 1.0F - stroke * SQUASH;
        this.bell.xScale = 1.0F + stroke * SQUASH * 0.5F;
        this.bell.zScale = this.bell.xScale;

        // The skirt flares a beat behind the bell, which is what sells the push.
        float flare = Mth.sin(state.pulse - 0.8F);
        this.skirt.xScale = 1.0F + flare * 0.18F;
        this.skirt.zScale = this.skirt.xScale;

        // The tentacles trail further behind again, each one offset around the
        // rim so the whole fringe ripples instead of moving as a plate.
        for (int i = 0; i < this.tentacles.length; i++) {
            float phase = state.pulse - 1.4F - i * 0.25F;
            this.tentacles[i].xRot = Mth.sin(phase) * 0.22F;
            this.tentacles[i].zRot = Mth.cos(phase) * 0.22F;
        }
    }
}
