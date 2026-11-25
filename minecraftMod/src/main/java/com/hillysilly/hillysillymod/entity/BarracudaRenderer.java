package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

/** Draws the barracuda. */
public class BarracudaRenderer
        extends MobRenderer<Barracuda, BarracudaRenderState, BarracudaModel> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "barracuda"), "main");

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/barracuda.png");

    public BarracudaRenderer(EntityRendererProvider.Context context) {
        super(context, new BarracudaModel(context.bakeLayer(LAYER)), 0.3F);
    }

    @Override
    public Identifier getTextureLocation(BarracudaRenderState state) {
        return TEXTURE;
    }

    @Override
    public BarracudaRenderState createRenderState() {
        return new BarracudaRenderState();
    }

    @Override
    public void extractRenderState(Barracuda entity, BarracudaRenderState state,
                                   float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.isBold = entity.isBold();
    }
}
