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
 * A serpentine dragon: head, four body segments, a tail fin, and fins along the
 * way.
 *
 * <p>The segments are nested rather than laid side by side, each one a child of
 * the one in front, so a rotation near the head carries down the whole length.
 * That is what makes the swim read as a single animal moving through water
 * instead of a train of boxes: {@link #setupAnim} gives each joint the same
 * sine wave a fixed phase apart, and the body follows itself.
 *
 * <p>The texture is a sheet of scales with no particular layout - the generator
 * paints the whole 128x128 as hide - so the UVs below only have to not overlap,
 * and any face lands on something that looks like a dragon. The exception is
 * the head, whose eyes the generator paints at the coordinates its cube claims
 * here.
 */
public class SeaDragonModel extends EntityModel<SeaDragonRenderState> {
    /** How far apart in the wave two neighbouring joints sit, in radians. */
    private static final float SEGMENT_PHASE = 0.8F;
    /** How fast the body wave travels. */
    private static final float WAVE_SPEED = 0.16F;
    /** How far each joint swings, in radians. */
    private static final float WAVE_SWING = 0.22F;

    private final ModelPart head;
    private final ModelPart jaw;
    private final ModelPart[] spine;

    public SeaDragonModel(ModelPart root) {
        super(root);
        ModelPart body = root.getChild("body");
        ModelPart middle = body.getChild("middle");
        ModelPart tail = middle.getChild("tail");
        ModelPart tailTip = tail.getChild("tail_tip");
        this.head = body.getChild("head");
        this.jaw = this.head.getChild("jaw");
        // front to back, which is the order the wave travels
        this.spine = new ModelPart[]{body, middle, tail, tailTip};
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // The chest, and the anchor everything else hangs from. Sat at y=16 so
        // the animal floats around the middle of its collision box rather than
        // standing on the floor of it, and set back along z so the head - a
        // block and a half of animal out in front of the chest - lands inside
        // the hitbox rather than hanging out where nothing can reach it.
        PartDefinition body = root.addOrReplaceChild("body",
            CubeListBuilder.create().texOffs(0, 40).addBox(-5.0F, -5.0F, -7.0F, 10.0F, 9.0F, 14.0F),
            PartPose.offset(0.0F, 16.0F, 4.0F));

        // a ridge of spines down the back, in two pieces so it bends with the body
        body.addOrReplaceChild("crest",
            CubeListBuilder.create().texOffs(96, 0).addBox(-0.5F, -4.0F, -6.0F, 1.0F, 4.0F, 12.0F),
            PartPose.offset(0.0F, -5.0F, 0.0F));

        // Pectoral fins, swept back and angled down, the way a sea creature
        // holds them when it is not turning.
        body.addOrReplaceChild("left_fin",
            CubeListBuilder.create().texOffs(72, 44).mirror().addBox(0.0F, -1.0F, -3.0F, 11.0F, 1.0F, 8.0F),
            PartPose.offsetAndRotation(5.0F, 1.0F, -1.0F, 0.0F, -0.35F, -0.45F));
        body.addOrReplaceChild("right_fin",
            CubeListBuilder.create().texOffs(72, 44).addBox(-11.0F, -1.0F, -3.0F, 11.0F, 1.0F, 8.0F),
            PartPose.offsetAndRotation(-5.0F, 1.0F, -1.0F, 0.0F, 0.35F, 0.45F));

        PartDefinition middle = body.addOrReplaceChild("middle",
            CubeListBuilder.create().texOffs(0, 66).addBox(-4.0F, -4.0F, 0.0F, 8.0F, 8.0F, 13.0F),
            PartPose.offset(0.0F, 0.0F, 7.0F));
        middle.addOrReplaceChild("middle_crest",
            CubeListBuilder.create().texOffs(96, 18).addBox(-0.5F, -3.0F, 1.0F, 1.0F, 3.0F, 11.0F),
            PartPose.offset(0.0F, -4.0F, 0.0F));

        PartDefinition tail = middle.addOrReplaceChild("tail",
            CubeListBuilder.create().texOffs(0, 90).addBox(-3.0F, -3.0F, 0.0F, 6.0F, 6.0F, 13.0F),
            PartPose.offset(0.0F, 0.0F, 13.0F));

        PartDefinition tailTip = tail.addOrReplaceChild("tail_tip",
            CubeListBuilder.create().texOffs(44, 90).addBox(-2.0F, -2.0F, 0.0F, 4.0F, 4.0F, 12.0F),
            PartPose.offset(0.0F, 0.0F, 13.0F));
        // the fluke, stood upright like an eel's rather than flat like a whale's
        tailTip.addOrReplaceChild("fluke",
            CubeListBuilder.create().texOffs(96, 34).addBox(-0.5F, -7.0F, 0.0F, 1.0F, 14.0F, 9.0F),
            PartPose.offset(0.0F, 0.0F, 11.0F));

        // The head. Its cube is first on the sheet, at (0,0), because the
        // generator paints eyes into the faces this box claims.
        PartDefinition head = body.addOrReplaceChild("head",
            CubeListBuilder.create().texOffs(0, 0).addBox(-4.0F, -4.0F, -9.0F, 8.0F, 7.0F, 9.0F),
            PartPose.offset(0.0F, 0.0F, -7.0F));
        head.addOrReplaceChild("snout",
            CubeListBuilder.create().texOffs(36, 0).addBox(-2.5F, -1.0F, -5.0F, 5.0F, 4.0F, 5.0F),
            PartPose.offset(0.0F, -1.0F, -9.0F));
        // Shut against the underside of the snout, not a pixel below it: the
        // jaw's top edge has to be exactly the snout's bottom or the mouth
        // reads as hanging open even when it is closed.
        head.addOrReplaceChild("jaw",
            CubeListBuilder.create().texOffs(36, 12).addBox(-2.5F, 0.0F, -5.0F, 5.0F, 2.0F, 5.0F),
            PartPose.offset(0.0F, 2.0F, -9.0F));

        // Horns and frills sit on the skull, forward of where it meets the
        // body. Hung off the back of the head they end up inside the
        // shoulders, which is where they were.
        head.addOrReplaceChild("left_horn",
            CubeListBuilder.create().texOffs(60, 0).mirror().addBox(0.0F, -6.0F, 0.0F, 1.0F, 6.0F, 2.0F),
            PartPose.offsetAndRotation(2.5F, -4.0F, -6.0F, -0.6F, 0.0F, 0.35F));
        head.addOrReplaceChild("right_horn",
            CubeListBuilder.create().texOffs(60, 0).addBox(-1.0F, -6.0F, 0.0F, 1.0F, 6.0F, 2.0F),
            PartPose.offsetAndRotation(-2.5F, -4.0F, -6.0F, -0.6F, 0.0F, -0.35F));
        head.addOrReplaceChild("left_frill",
            CubeListBuilder.create().texOffs(66, 0).mirror().addBox(0.0F, -4.0F, 0.0F, 1.0F, 8.0F, 6.0F),
            PartPose.offsetAndRotation(4.0F, -0.5F, -9.0F, 0.0F, -0.5F, 0.0F));
        head.addOrReplaceChild("right_frill",
            CubeListBuilder.create().texOffs(66, 0).addBox(-1.0F, -4.0F, 0.0F, 1.0F, 8.0F, 6.0F),
            PartPose.offsetAndRotation(-4.0F, -0.5F, -9.0F, 0.0F, 0.5F, 0.0F));

        return LayerDefinition.create(mesh, 128, 128);
    }

    @Override
    public void setupAnim(SeaDragonRenderState state) {
        super.setupAnim(state);

        // state.yRot is ALREADY the head turned relative to the body - the
        // renderer computes it as wrapDegrees(headRot - bodyRot) and has
        // rotated the whole model by bodyRot before this runs. Subtracting
        // bodyRot again, which is an absolute yaw anywhere in -180..180, sends
        // the model spinning as the animal turns: it reads as the thing
        // swimming sideways at whatever it is chasing.

        // The whole animal points where it is looking; a serpent turns with its
        // body, so this goes on the root of the chain rather than only the head.
        this.spine[0].yRot = state.yRot * (float) (Math.PI / 180.0) * 0.25F;
        this.spine[0].xRot = state.xRot * (float) (Math.PI / 180.0) * 0.5F;
        this.head.yRot = state.yRot * (float) (Math.PI / 180.0) * 0.5F;
        this.head.xRot = state.xRot * (float) (Math.PI / 180.0) * 0.3F;

        // One wave, travelling from the shoulders to the tip. Each joint is the
        // same sine a fixed phase behind the one in front, and the swing grows
        // towards the tail because that is the end doing the work.
        float swing = state.isMoving ? 1.0F : 0.45F;
        for (int i = 0; i < this.spine.length; i++) {
            float phase = state.ageInTicks * WAVE_SPEED - i * SEGMENT_PHASE;
            float reach = WAVE_SWING * swing * (0.5F + 0.5F * i / (this.spine.length - 1));
            this.spine[i].yRot += Mth.sin(phase) * reach;
        }
        // a slow roll, so it never looks like it is on rails
        this.spine[0].zRot = Mth.cos(state.ageInTicks * 0.05F) * 0.06F;

        // The jaw hangs open while it is coming for you and shut otherwise.
        this.jaw.xRot = 0.08F + state.jawOpen * 0.5F;
    }
}
