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
 * Nearly all head, with a rod over it and the body as an afterthought.
 *
 * <p>The proportions are the character. A real anglerfish is a mouth that grew
 * a fish behind it, so the head cube here is larger than the body cube in every
 * dimension - which looks wrong in a model editor and correct in the water.
 *
 * <p>The jaw hangs <em>below</em> the head rather than off the front of it.
 * That is the same mistake the sea dragon and the eel both shipped with once:
 * a box positioned against the front face of the head ends up floating in front
 * of the snout, because a box grows from its own corner outward. It is easier
 * to get right by thinking about where the hinge is than about where the face is.
 */
public class AnglerfishModel extends EntityModel<AnglerfishRenderState> {
    private static final float TAIL_SPEED = 0.18F;

    /** How far the jaw drops. Wide - the gape is the whole animal. */
    private static final float GAPE = 0.70F;

    private final ModelPart body;
    private final ModelPart jaw;
    private final ModelPart tail;
    private final ModelPart fin;
    private final ModelPart rod;

    public AnglerfishModel(ModelPart root) {
        super(root);
        this.body = root.getChild("body");
        ModelPart head = this.body.getChild("head");
        this.jaw = head.getChild("jaw");
        this.rod = head.getChild("rod");
        this.tail = this.body.getChild("tail");
        this.fin = this.tail.getChild("fin");
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        PartDefinition body = root.addOrReplaceChild("body",
            CubeListBuilder.create().texOffs(0, 0).addBox(-3.0F, -3.0F, -4.0F, 6.0F, 6.0F, 8.0F),
            PartPose.offset(0.0F, 19.0F, 0.0F));

        // Bigger than the body it is attached to, which is the joke.
        PartDefinition head = body.addOrReplaceChild("head",
            CubeListBuilder.create().texOffs(0, 16).addBox(-4.0F, -4.0F, -7.0F, 8.0F, 8.0F, 7.0F),
            PartPose.offset(0.0F, 0.0F, -4.0F));

        // Hinged at the back of the head and at the bottom of it, so opening it
        // swings the jaw down and away rather than pushing it through the face.
        head.addOrReplaceChild("jaw",
            CubeListBuilder.create().texOffs(0, 33).addBox(-4.0F, 0.0F, -7.0F, 8.0F, 3.0F, 7.0F),
            PartPose.offset(0.0F, 3.0F, 0.0F));

        // The rod: up off the top of the skull and raked forward over the mouth,
        // which is where the bulb has to sit for the trick to make any sense.
        PartDefinition rod = head.addOrReplaceChild("rod",
            CubeListBuilder.create().texOffs(52, 0).addBox(-0.5F, -10.0F, -0.5F, 1.0F, 10.0F, 1.0F),
            PartPose.offsetAndRotation(0.0F, -4.0F, -5.0F, 0.45F, 0.0F, 0.0F));

        rod.addOrReplaceChild("lure",
            CubeListBuilder.create().texOffs(52, 13).addBox(-1.0F, -2.0F, -1.0F, 2.0F, 2.0F, 2.0F),
            PartPose.offset(0.0F, -10.0F, 0.0F));

        PartDefinition tail = body.addOrReplaceChild("tail",
            CubeListBuilder.create().texOffs(32, 0).addBox(-1.5F, -2.5F, 0.0F, 3.0F, 5.0F, 6.0F),
            PartPose.offset(0.0F, 0.0F, 4.0F));

        tail.addOrReplaceChild("fin",
            CubeListBuilder.create().texOffs(32, 13).addBox(-0.5F, -4.0F, 0.0F, 1.0F, 8.0F, 5.0F),
            PartPose.offset(0.0F, 0.0F, 6.0F));

        return LayerDefinition.create(mesh, 64, 48);
    }

    @Override
    public void setupAnim(AnglerfishRenderState state) {
        super.setupAnim(state);

        // state.yRot is already the head turn relative to the body. Subtracting
        // bodyRot from it turns the whole animal sideways - four models in this
        // mod shipped with exactly that bug and it is the first thing to check.
        this.body.xRot = state.xRot * (float) (Math.PI / 180.0) * 0.5F;
        this.body.yRot = state.yRot * (float) (Math.PI / 180.0) * 0.3F;

        // Lurking: dead still, jaw shut, and only the rod moving. A lure that
        // twitches on a motionless fish is the entire read of the ambush - the
        // moving thing is bait and the still thing is teeth.
        if (state.isLurking) {
            float twitch = state.ageInTicks * 0.09F;
            this.rod.xRot = 0.45F + Mth.sin(twitch) * 0.14F;
            this.rod.zRot = Mth.cos(twitch * 0.7F) * 0.10F;
            this.jaw.xRot = 0.0F;
            this.tail.yRot = Mth.sin(state.ageInTicks * 0.04F) * 0.05F;
            this.fin.yRot = this.tail.yRot;
            return;
        }

        // Hunting: mouth open the whole way in, and the tail beating hard.
        this.rod.xRot = 0.45F;
        this.rod.zRot = 0.0F;
        this.jaw.xRot = GAPE;

        float phase = state.ageInTicks * TAIL_SPEED;
        this.tail.yRot = Mth.sin(phase) * 0.45F;
        this.fin.yRot = Mth.sin(phase - 0.6F) * 0.65F;
    }
}
