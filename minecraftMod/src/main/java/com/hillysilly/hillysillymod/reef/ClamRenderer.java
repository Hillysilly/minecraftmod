package com.hillysilly.hillysillymod.reef;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

/** Draws the clam. */
public class ClamRenderer extends MobRenderer<Clam, ReefRenderState, ClamModel> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "clam"), "main");

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/clam.png");

    public ClamRenderer(EntityRendererProvider.Context context) {
        super(context, new ClamModel(context.bakeLayer(LAYER)), 0.3F);
    }

    @Override
    public Identifier getTextureLocation(ReefRenderState state) {
        return TEXTURE;
    }

    @Override
    public ReefRenderState createRenderState() {
        return new ReefRenderState();
    }
}
