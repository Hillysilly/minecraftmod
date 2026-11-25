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
 * A waterspout: a core with three flat bands turning around it.
 *
 * <p>Deliberately nothing like a blaze. A blaze is a cluster of rods orbiting a
 * head in a ring, and the eye reads it as a bundle of sticks; this is a stack of
 * slabs widening upward, each spinning at its own rate in its own direction, and
 * the eye reads it as something turning. Three cubes and a core do the whole
 * job - the shape is in the motion, not in the geometry.
 *
 * <p>The bands counter-rotate on purpose. Spun the same way they look like a
 * drill; spun against each other they churn, which is what water does.
 */
public class TyphoonSpiritModel extends EntityModel<TyphoonSpiritRenderState> {
    /** How fast each band turns, in radians per tick. Signs alternate. */
    private static final float[] BAND_SPEED = {0.22F, -0.15F, 0.09F};

    private final ModelPart core;
    private final ModelPart[] bands;

    public TyphoonSpiritModel(ModelPart root) {
        super(root);
        ModelPart body = root.getChild("body");
        this.core = body.getChild("core");
        this.bands = new ModelPart[]{
            body.getChild("band_low"), body.getChild("band_mid"), body.getChild("band_high")};
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
        PartDefinition body = root.addOrReplaceChild("body",
            CubeListBuilder.create(), PartPose.offset(0.0F, 14.0F, 0.0F));

        // The core, and the only part of it that looks back at you. Eight
        // across rather than six: the face is painted into this cube, and six
        // pixels is not enough room for one worth looking at.
        body.addOrReplaceChild("core",
            CubeListBuilder.create().texOffs(0, 0).addBox(-4.0F, -4.0F, -4.0F, 8.0F, 8.0F, 8.0F),
            PartPose.offset(0.0F, 0.0F, 0.0F));

        // Three slabs, narrow at the bottom and wide at the top, which is the
        // shape of a waterspout rather than of a column. Each needs a row of
        // its own on the sheet: a box unwraps to 2 * (depth + width) across,
        // so the widest of these alone wants eighty-eight pixels.
        band(body, "band_low", 10.0F, 6.0F, 0, 16);
        band(body, "band_mid", 16.0F, -1.0F, 0, 32);
        band(body, "band_high", 22.0F, -8.0F, 0, 56);

        return LayerDefinition.create(mesh, 128, 128);
    }

    private static void band(PartDefinition body, String name, float width, float y,
                             int u, int v) {
        float half = width / 2.0F;
        body.addOrReplaceChild(name,
            CubeListBuilder.create().texOffs(u, v)
                .addBox(-half, -1.0F, -half, width, 2.0F, width),
            PartPose.offset(0.0F, y, 0.0F));
    }

    @Override
    public void setupAnim(TyphoonSpiritRenderState state) {
        super.setupAnim(state);

        for (int i = 0; i < this.bands.length; i++) {
            this.bands[i].yRot = state.spin * BAND_SPEED[i];
            // a slight wobble off true, so the stack never looks machined
            this.bands[i].zRot = Mth.cos(state.spin * 0.07F + i) * 0.10F;
            this.bands[i].xRot = Mth.sin(state.spin * 0.05F + i * 2.0F) * 0.08F;
        }
        // the core turns to face you and bobs on its own clock
        this.core.yRot = state.yRot * (float) (Math.PI / 180.0);
        this.core.y = Mth.sin(state.spin * 0.10F) * 1.2F;
    }
}
