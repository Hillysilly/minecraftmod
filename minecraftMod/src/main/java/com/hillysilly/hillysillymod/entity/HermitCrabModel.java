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
 * A shell, and a crab that may or may not currently be visible underneath it.
 *
 * <p>The hierarchy carries the whole trick. Everything soft - body, legs,
 * claws, eye stalks - hangs off one part, so withdrawing is a single
 * {@code visible = false} on that part rather than four; and the shell is a
 * sibling rather than a child, so it can drop to the floor on its own while the
 * rest of the animal is gone. Hanging the shell off the body would have meant
 * hiding the body took the shell with it, which is the one thing that must not
 * happen.
 *
 * <p>Withdrawn, what is left on the sea floor is a shell sitting on the sand.
 * That is meant to be genuinely ambiguous at a glance, and it is the reason
 * this is the mob closest to the block-that-is-really-a-mob idea.
 */
public class HermitCrabModel extends EntityModel<HermitCrabRenderState> {
    private static final int LEGS = 6;

    /** Where the shell rides on its back, and where it sits when abandoned. */
    private static final float SHELL_CARRIED = -6.0F;
    private static final float SHELL_GROUNDED = 0.0F;

    private static final float STRIDE_SPEED = 1.0F;

    private final ModelPart shell;
    private final ModelPart body;
    private final ModelPart leftClaw;
    private final ModelPart rightClaw;
    private final ModelPart[] legs;

    public HermitCrabModel(ModelPart root) {
        super(root);
        ModelPart base = root.getChild("base");
        this.shell = base.getChild("shell");
        this.body = base.getChild("body");
        this.leftClaw = this.body.getChild("left_claw");
        this.rightClaw = this.body.getChild("right_claw");
        this.legs = new ModelPart[LEGS];
        for (int i = 0; i < LEGS; i++) {
            this.legs[i] = this.body.getChild("leg" + i);
        }
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // An empty pivot on the floor. Model y grows downward, so 24 is ground
        // level and everything below is written as a negative offset from it.
        PartDefinition base = root.addOrReplaceChild("base",
            CubeListBuilder.create(), PartPose.offset(0.0F, 24.0F, 0.0F));

        // Big enough to hide all of it, and set back so it rides over the tail
        // rather than over the face.
        base.addOrReplaceChild("shell",
            CubeListBuilder.create().texOffs(0, 0).addBox(-5.0F, -8.0F, -5.0F, 10.0F, 8.0F, 10.0F),
            PartPose.offset(0.0F, -6.0F, 2.0F));   // == SHELL_CARRIED

        PartDefinition body = base.addOrReplaceChild("body",
            CubeListBuilder.create().texOffs(0, 20).addBox(-3.0F, -3.0F, -3.0F, 6.0F, 3.0F, 6.0F),
            PartPose.offset(0.0F, -5.0F, 0.0F));

        body.addOrReplaceChild("left_claw",
            CubeListBuilder.create().texOffs(26, 20).mirror()
                .addBox(0.0F, -1.5F, -4.0F, 3.0F, 3.0F, 4.0F),
            PartPose.offsetAndRotation(3.0F, -1.0F, -3.0F, 0.0F, -0.35F, 0.0F));
        body.addOrReplaceChild("right_claw",
            CubeListBuilder.create().texOffs(26, 20)
                .addBox(-3.0F, -1.5F, -4.0F, 3.0F, 3.0F, 4.0F),
            PartPose.offsetAndRotation(-3.0F, -1.0F, -3.0F, 0.0F, 0.35F, 0.0F));

        body.addOrReplaceChild("left_eye",
            CubeListBuilder.create().texOffs(42, 4).addBox(-0.5F, -2.0F, -0.5F, 1.0F, 2.0F, 1.0F),
            PartPose.offset(1.5F, -3.0F, -2.5F));
        body.addOrReplaceChild("right_eye",
            CubeListBuilder.create().texOffs(42, 4).addBox(-0.5F, -2.0F, -0.5F, 1.0F, 2.0F, 1.0F),
            PartPose.offset(-1.5F, -3.0F, -2.5F));

        // Three a side, splayed steeply enough that the tips reach the floor.
        for (int i = 0; i < LEGS; i++) {
            boolean left = i < 3;
            float z = -1.5F + (i % 3) * 1.8F;
            leg(body, "leg" + i, left ? 2.5F : -2.5F, z, left);
        }

        return LayerDefinition.create(mesh, 64, 32);
    }

    private static void leg(PartDefinition body, String name, float x, float z, boolean mirror) {
        CubeListBuilder cube = CubeListBuilder.create().texOffs(42, 0);
        if (mirror) {
            cube = cube.mirror();
        }
        body.addOrReplaceChild(name,
            cube.addBox(mirror ? 0.0F : -5.0F, -0.5F, -0.5F, 5.0F, 1.0F, 1.0F),
            PartPose.offsetAndRotation(x, 0.0F, z, 0.0F, 0.0F, mirror ? -0.9F : 0.9F));
    }

    @Override
    public void setupAnim(HermitCrabRenderState state) {
        super.setupAnim(state);

        // One flag, two consequences: the crab goes away and the shell settles.
        this.body.visible = !state.isWithdrawn;
        this.shell.y = state.isWithdrawn ? SHELL_GROUNDED : SHELL_CARRIED;

        if (state.isWithdrawn) {
            // A shell on the sand does nothing at all. Rocking it, even a
            // little, would give the game away.
            this.shell.xRot = 0.0F;
            this.shell.zRot = 0.0F;
            return;
        }

        // Carried, it sways a bit with the walk, which is what makes it read as
        // luggage rather than as part of the animal.
        float phase = state.walkAnimationPos * STRIDE_SPEED;
        float reach = 0.5F * Math.min(1.0F, state.walkAnimationSpeed * 4.0F);
        this.shell.zRot = Mth.cos(phase) * reach * 0.12F;
        this.shell.xRot = Mth.sin(phase * 0.5F) * reach * 0.08F;

        // Alternating tripods, the same gait the ordinary crab walks.
        for (int i = 0; i < this.legs.length; i++) {
            float beat = (i % 2 == 0) ? phase : phase + (float) Math.PI;
            this.legs[i].xRot = Mth.cos(beat) * reach;
        }

        this.leftClaw.xRot = -Mth.cos(phase) * reach * 0.4F;
        this.rightClaw.xRot = Mth.cos(phase) * reach * 0.4F;
    }
}
