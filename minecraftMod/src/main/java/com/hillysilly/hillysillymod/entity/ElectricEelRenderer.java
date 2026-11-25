package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

/** Draws the electric eel. */
public class ElectricEelRenderer
        extends MobRenderer<ElectricEel, ElectricEelRenderState, ElectricEelModel> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "electric_eel"), "main");

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/electric_eel.png");

    public ElectricEelRenderer(EntityRendererProvider.Context context) {
        super(context, new ElectricEelModel(context.bakeLayer(LAYER)), 0.3F);
    }

    @Override
    public Identifier getTextureLocation(ElectricEelRenderState state) {
        return TEXTURE;
    }

    @Override
    public ElectricEelRenderState createRenderState() {
        return new ElectricEelRenderState();
    }

    @Override
    public void extractRenderState(ElectricEel entity, ElectricEelRenderState state,
                                   float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.isMoving = entity.isMoving();
    }
}
