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
 * A golem built out of the floor it came off.
 *
 * <p>Shaped after Minecraft Dungeons' redstone golem rather than vanilla's
 * iron one, which the first version read as - a bent-over iron golem. The
 * mass is all up top: a chest far wider and deeper than the waist under it,
 * pauldrons on the shoulders that are the broadest thing in the silhouette, a
 * small head sunk low between them, thick arms ending in oversized fists that
 * hang to just above the floor, and short, stubby legs.
 *
 * <p>The torso still leans forward from the hips - the hunch is the read at
 * distance, and it brings the wind-up out in front where it can be seen - but
 * the arms are counter-rotated by the same amount, so they hang straight down
 * from the shoulders instead of swinging out with the lean. The legs hang off
 * the hips, not the torso, so they stay under the body however far it leans.
 *
 * <p>One class for both golems. The lava golem is the same skeleton bigger,
 * and bigger is applied in the renderer rather than in the mesh: scaling the
 * boxes here would scale their UV footprints with them and run them off the
 * sheet. {@link Shape} therefore carries the hunch and nothing else - see
 * {@code StoneGolemRenderer} for the size. The sheet is the generator's rock
 * noise, which has no layout of its own, so where each box's UVs sit is only
 * a matter of keeping them from overlapping.
 */
public class StoneGolemModel extends EntityModel<StoneGolemRenderState> {
    /** @param hunch how far the torso leans forward, in radians */
    public record Shape(float hunch) {}

    /** Hunched enough to read as wrong from a distance. */
    public static final Shape ROCK = new Shape(0.45F);

    /** Leaning further, under more of itself. */
    public static final Shape LAVA = new Shape(0.6F);

    /** Ticks in a full swing, matching {@code StoneGolem.SWING_TICKS}. */
    private static final float SWING_TICKS = 10.0F;

    private final ModelPart torso;
    private final ModelPart head;
    private final ModelPart leftArm;
    private final ModelPart rightArm;
    private final ModelPart leftLeg;
    private final ModelPart rightLeg;
    private final float hunch;

    public StoneGolemModel(ModelPart root, Shape shape) {
        super(root);
        this.torso = root.getChild("torso");
        this.head = this.torso.getChild("head");
        this.leftArm = this.torso.getChild("left_arm");
        this.rightArm = this.torso.getChild("right_arm");
        this.leftLeg = root.getChild("left_leg");
        this.rightLeg = root.getChild("right_leg");
        this.hunch = shape.hunch();
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // The hips are the pivot: a narrow waist, and above it a chest wider
        // and deeper than anything below, its back set behind the hips.
        PartDefinition torso = root.addOrReplaceChild("torso",
            CubeListBuilder.create()
                .texOffs(72, 0).addBox(-7.0F, -6.0F, -5.0F, 14.0F, 6.0F, 10.0F)
                .texOffs(0, 0).addBox(-10.0F, -18.0F, -7.0F, 20.0F, 12.0F, 14.0F),
            PartPose.offset(0.0F, 15.0F, 1.0F));

        // Small and low, sunk into the top front of the chest between the
        // pauldrons - the redstone golem's no-neck. Pushed further forward it
        // juts out ahead of the lean and reads as a separate block.
        torso.addOrReplaceChild("head",
            CubeListBuilder.create().texOffs(72, 16)
                .addBox(-4.0F, -6.0F, -4.0F, 8.0F, 7.0F, 8.0F),
            PartPose.offset(0.0F, -16.0F, -4.0F));

        // Each arm is a pauldron riding high over the shoulder - higher than
        // the head - a thick arm, and a fist bigger than the head, hanging to
        // just above the floor.
        torso.addOrReplaceChild("right_arm",
            CubeListBuilder.create()
                .texOffs(0, 26).addBox(-7.0F, -7.0F, -6.0F, 10.0F, 9.0F, 12.0F)
                .texOffs(48, 31).addBox(-6.0F, 2.0F, -4.0F, 8.0F, 11.0F, 8.0F)
                .texOffs(80, 31).addBox(-7.0F, 12.0F, -5.0F, 10.0F, 8.0F, 10.0F),
            PartPose.offset(-10.0F, -14.0F, 0.0F));

        torso.addOrReplaceChild("left_arm",
            CubeListBuilder.create().mirror()
                .texOffs(0, 26).addBox(-3.0F, -7.0F, -6.0F, 10.0F, 9.0F, 12.0F)
                .texOffs(48, 31).addBox(-2.0F, 2.0F, -4.0F, 8.0F, 11.0F, 8.0F)
                .texOffs(80, 31).addBox(-3.0F, 12.0F, -5.0F, 10.0F, 8.0F, 10.0F),
            PartPose.offset(10.0F, -14.0F, 0.0F));

        // Short and thick, from the hips to the floor.
        root.addOrReplaceChild("right_leg",
            CubeListBuilder.create().texOffs(0, 47)
                .addBox(-3.5F, 0.0F, -3.5F, 7.0F, 9.0F, 7.0F),
            PartPose.offset(-4.5F, 15.0F, 0.0F));

        root.addOrReplaceChild("left_leg",
            CubeListBuilder.create().texOffs(0, 47).mirror()
                .addBox(-3.5F, 0.0F, -3.5F, 7.0F, 9.0F, 7.0F),
            PartPose.offset(4.5F, 15.0F, 0.0F));

        return LayerDefinition.create(mesh, 128, 64);
    }

    @Override
    public void setupAnim(StoneGolemRenderState state) {
        super.setupAnim(state);

        this.torso.xRot = this.hunch;
        // Backed out of the hunch, so that a leaning golem still looks where
        // it is looking rather than at its own feet.
        this.head.xRot = state.xRot * (float) (Math.PI / 180.0) - this.hunch;
        this.head.yRot = state.yRot * (float) (Math.PI / 180.0);

        // A slow, short stride on short legs. The swing is capped rather than
        // taken straight from the speed, because a golem sprinting looks like
        // someone in a costume.
        float swing = Math.min(state.walkAnimationSpeed, 1.0F);
        float step = state.walkAnimationPos * 0.5F;
        this.rightLeg.xRot = Mth.cos(step) * 0.8F * swing;
        this.leftLeg.xRot = Mth.cos(step + (float) Math.PI) * 0.8F * swing;
        // Hanging straight down whatever the lean, swaying a little with the walk.
        float hang = -this.hunch;
        this.rightArm.xRot = hang + Mth.cos(step + (float) Math.PI) * 0.4F * swing;
        this.leftArm.xRot = hang + Mth.cos(step) * 0.4F * swing;

        // Both arms come up together and fall together. One arm at a time
        // would be a punch; this is something heavy being dropped on you.
        if (state.attackTicks > 0) {
            float lift = Mth.sin(state.attackTicks / SWING_TICKS * (float) Math.PI) * -2.0F;
            this.rightArm.xRot = hang + lift;
            this.leftArm.xRot = hang + lift;
        }
    }
}
