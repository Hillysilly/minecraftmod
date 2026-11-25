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
 * The silhouette everyone already knows: snout, dorsal, pectorals, and a tail
 * that is taller above the spine than below it.
 *
 * <p>Two joints rather than the four a serpent gets. A shark does not undulate
 * along its whole length - it is stiff through the body and moves from the tail,
 * which is why it looks like it is being driven rather than swimming. The stroke
 * is deliberately shallower than the eel's and slower than its own top speed
 * suggests, because the menace is in how little it appears to be trying.
 *
 * <p>The sheet is 64 by 96 rather than square, and each part has a row of its
 * own. A box unwraps to twice its depth plus width across, and the pectorals and
 * the caudal fin are both wider than they look - laid out on a square sheet they
 * ran off the edge of it.
 */
public class SharkModel extends EntityModel<SharkRenderState> {
    private static final float TAIL_SPEED = 0.22F;
    private static final float TAIL_SWING = 0.28F;

    private final ModelPart body;
    private final ModelPart tail;
    private final ModelPart fluke;

    public SharkModel(ModelPart root) {
        super(root);
        this.body = root.getChild("body");
        this.tail = this.body.getChild("tail");
        this.fluke = this.tail.getChild("fluke");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // Six wide and nine deep rather than eight and nine. A shark's section
        // is a tall oval, and the old near-square one read as a loaf.
        PartDefinition body = root.addOrReplaceChild("body",
            CubeListBuilder.create().texOffs(0, 0).addBox(-3.0F, -5.0F, -9.0F, 6.0F, 9.0F, 20.0F),
            PartPose.offset(0.0F, 17.0F, 1.0F));

        // The snout: narrower and longer than the body's front, pointed down a
        // little. Four deep against the body's nine is the taper that separates
        // a shark from a fish at a glance; the old one stepped down by a single
        // block and read as a snub nose.
        body.addOrReplaceChild("snout",
            CubeListBuilder.create().texOffs(0, 30).addBox(-2.0F, -2.5F, -8.0F, 4.0F, 4.0F, 8.0F),
            PartPose.offsetAndRotation(0.0F, 0.0F, -9.0F, 0.14F, 0.0F, 0.0F));

        // The fin everyone recognises - but it is a fin, not a sail. Six tall
        // on a body nine deep; the old eight stood nearly as high as the animal
        // was thick.
        body.addOrReplaceChild("dorsal",
            CubeListBuilder.create().texOffs(30, 30).addBox(-0.5F, -6.0F, -3.0F, 1.0F, 6.0F, 7.0F),
            PartPose.offsetAndRotation(0.0F, -5.0F, -1.0F, 0.30F, 0.0F, 0.0F));

        // Pectorals at six, not nine. Nine a side on a body six wide gave a
        // twenty-one block span - a glider rather than a fish - and they now
        // rake back rather than sticking straight out.
        body.addOrReplaceChild("left_fin",
            CubeListBuilder.create().texOffs(0, 44).mirror().addBox(0.0F, -0.5F, -2.0F, 6.0F, 1.0F, 5.0F),
            PartPose.offsetAndRotation(3.0F, 2.5F, -3.0F, 0.0F, -0.45F, -0.25F));
        body.addOrReplaceChild("right_fin",
            CubeListBuilder.create().texOffs(0, 44).addBox(-6.0F, -0.5F, -2.0F, 6.0F, 1.0F, 5.0F),
            PartPose.offsetAndRotation(-3.0F, 2.5F, -3.0F, 0.0F, 0.45F, 0.25F));

        // The tail tapers from the body rather than continuing it.
        PartDefinition tail = body.addOrReplaceChild("tail",
            CubeListBuilder.create().texOffs(0, 52).addBox(-1.5F, -3.0F, 0.0F, 3.0F, 6.0F, 12.0F),
            PartPose.offset(0.0F, 0.0F, 11.0F));

        // Asymmetric on purpose: the upper lobe is longer than the lower one,
        // the way a real caudal fin is, and a symmetric one reads as a dolphin.
        // Eleven tall, not sixteen - the old one was taller than the animal was
        // long is wide, and swung like a paddle.
        tail.addOrReplaceChild("fluke",
            CubeListBuilder.create().texOffs(34, 52).addBox(-0.5F, -7.5F, 0.0F, 1.0F, 11.0F, 8.0F),
            PartPose.offsetAndRotation(0.0F, -1.0F, 11.0F, -0.15F, 0.0F, 0.0F));

        return LayerDefinition.create(mesh, 64, 96);
    }

    @Override
    public void setupAnim(SharkRenderState state) {
        super.setupAnim(state);

        this.body.xRot = state.xRot * (float) (Math.PI / 180.0) * 0.6F;
        this.body.yRot = state.yRot * (float) (Math.PI / 180.0) * 0.35F;

        // Everything comes from the tail. A frenzied shark beats it faster
        // rather than wider, which is what reads as urgency.
        float rate = state.isFrenzied ? TAIL_SPEED * 2.0F : TAIL_SPEED;
        float swing = state.isMoving ? TAIL_SWING : TAIL_SWING * 0.35F;
        float phase = state.ageInTicks * rate;
        this.tail.yRot = Mth.sin(phase) * swing;
        this.fluke.yRot = Mth.sin(phase - 0.7F) * swing * 1.4F;
    }
}
