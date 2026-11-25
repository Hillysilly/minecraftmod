package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

/** Draws the hermit crab. */
public class HermitCrabRenderer
        extends MobRenderer<HermitCrab, HermitCrabRenderState, HermitCrabModel> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "hermit_crab"), "main");

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/hermit_crab.png");

    public HermitCrabRenderer(EntityRendererProvider.Context context) {
        super(context, new HermitCrabModel(context.bakeLayer(LAYER)), 0.4F);
    }

    @Override
    public Identifier getTextureLocation(HermitCrabRenderState state) {
        return TEXTURE;
    }

    @Override
    public HermitCrabRenderState createRenderState() {
        return new HermitCrabRenderState();
    }

    @Override
    public void extractRenderState(HermitCrab entity, HermitCrabRenderState state,
                                   float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.isWithdrawn = entity.isWithdrawn();
    }
}
