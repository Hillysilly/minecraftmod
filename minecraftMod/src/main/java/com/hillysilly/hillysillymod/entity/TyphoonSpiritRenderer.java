package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

/** Draws the typhoon spirit. */
public class TyphoonSpiritRenderer
        extends MobRenderer<TyphoonSpirit, TyphoonSpiritRenderState, TyphoonSpiritModel> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "typhoon_spirit"), "main");

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/typhoon_spirit.png");

    public TyphoonSpiritRenderer(EntityRendererProvider.Context context) {
        super(context, new TyphoonSpiritModel(context.bakeLayer(LAYER)), 0.5F);
    }

    @Override
    public Identifier getTextureLocation(TyphoonSpiritRenderState state) {
        return TEXTURE;
    }

    @Override
    public TyphoonSpiritRenderState createRenderState() {
        return new TyphoonSpiritRenderState();
    }

    @Override
    public void extractRenderState(TyphoonSpirit entity, TyphoonSpiritRenderState state,
                                   float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.spin = entity.spin(partialTicks);
    }
}
