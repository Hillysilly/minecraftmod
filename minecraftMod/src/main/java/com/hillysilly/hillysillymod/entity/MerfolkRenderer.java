package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

/** Draws a merfolk. See {@link SeaDragonRenderer} - this is the same shape of thing. */
public class MerfolkRenderer extends MobRenderer<Merfolk, MerfolkRenderState, MerfolkModel> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "merfolk"), "main");

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/merfolk.png");

    public MerfolkRenderer(EntityRendererProvider.Context context) {
        super(context, new MerfolkModel(context.bakeLayer(LAYER)), 0.5F);
    }

    @Override
    public Identifier getTextureLocation(MerfolkRenderState state) {
        return TEXTURE;
    }

    @Override
    public MerfolkRenderState createRenderState() {
        return new MerfolkRenderState();
    }

    @Override
    public void extractRenderState(Merfolk entity, MerfolkRenderState state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.isMoving = entity.isMoving();
    }
}
