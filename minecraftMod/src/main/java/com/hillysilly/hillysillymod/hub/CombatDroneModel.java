package com.hillysilly.hillysillymod.hub;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * A quadcopter: a flat body with a dome on top and a lens underneath, four
 * arms in a plus, and a blade spinning at the end of each.
 *
 * <p>Laid out on a 64x32 sheet (see {@code textures/entity/combat_drone.png}):
 * body at 0,0; lens at 0,11; dome at 12,11; the x arms at 32,0, the z arms at
 * 32,2; the blades at 40,0.
 */
public class CombatDroneModel extends EntityModel<CombatDroneRenderState> {
    private static final String[] ROTORS = {"rotor_east", "rotor_west", "rotor_south", "rotor_north"};

    private final ModelPart[] rotors = new ModelPart[ROTORS.length];

    public CombatDroneModel(ModelPart root) {
        super(root);
        ModelPart body = root.getChild("body");
        for (int i = 0; i < ROTORS.length; i++) {
            this.rotors[i] = body.getChild(ROTORS[i]);
        }
    }

    public static LayerDefinition createBodyLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();

        // Model space has y down from 24 at the feet; the hitbox is 8 px tall.
        PartDefinition body = root.addOrReplaceChild("body",
            CubeListBuilder.create().texOffs(0, 0).addBox(-4.0F, -1.5F, -4.0F, 8.0F, 3.0F, 8.0F)
                .texOffs(12, 11).addBox(-2.5F, -2.5F, -2.5F, 5.0F, 1.0F, 5.0F)
                .texOffs(0, 11).addBox(-1.5F, 1.5F, -1.5F, 3.0F, 1.0F, 3.0F)
                .texOffs(32, 0).addBox(4.0F, -1.0F, -0.5F, 3.0F, 1.0F, 1.0F)
                .texOffs(32, 0).addBox(-7.0F, -1.0F, -0.5F, 3.0F, 1.0F, 1.0F)
                .texOffs(32, 2).addBox(-0.5F, -1.0F, 4.0F, 1.0F, 1.0F, 3.0F)
                .texOffs(32, 2).addBox(-0.5F, -1.0F, -7.0F, 1.0F, 1.0F, 3.0F),
            PartPose.offset(0.0F, 20.0F, 0.0F));

        float[][] tips = {{7.5F, 0.0F}, {-7.5F, 0.0F}, {0.0F, 7.5F}, {0.0F, -7.5F}};
        for (int i = 0; i < ROTORS.length; i++) {
            body.addOrReplaceChild(ROTORS[i],
                CubeListBuilder.create().texOffs(40, 0).addBox(-2.5F, -0.25F, -0.5F, 5.0F, 0.5F, 1.0F),
                PartPose.offset(tips[i][0], -1.5F, tips[i][1]));
        }
        return LayerDefinition.create(mesh, 64, 32);
    }

    @Override
    public void setupAnim(CombatDroneRenderState state) {
        super.setupAnim(state);
        for (int i = 0; i < this.rotors.length; i++) {
            // opposite pairs turn opposite ways, as a real quadcopter's do
            this.rotors[i].yRot = (i % 2 == 0 ? 1.0F : -1.0F) * state.spin + i;
        }
    }
}
