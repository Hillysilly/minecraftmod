package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

/** Draws the crab. */
public class CrabRenderer extends MobRenderer<Crab, CrabRenderState, CrabModel> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "crab"), "main");

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/crab.png");

    public CrabRenderer(EntityRendererProvider.Context context) {
        super(context, new CrabModel(context.bakeLayer(LAYER)), 0.4F);
    }

    @Override
    public Identifier getTextureLocation(CrabRenderState state) {
        return TEXTURE;
    }

    @Override
    public CrabRenderState createRenderState() {
        return new CrabRenderState();
    }

    @Override
    public void extractRenderState(Crab entity, CrabRenderState state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.isFleeing = entity.isFleeing();
        state.hasTarget = entity.isAngry();
    }
}
