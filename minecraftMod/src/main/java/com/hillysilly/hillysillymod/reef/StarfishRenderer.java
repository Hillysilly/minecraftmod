package com.hillysilly.hillysillymod.reef;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

/** Draws the starfish. */
public class StarfishRenderer extends MobRenderer<Starfish, ReefRenderState, StarfishModel> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "starfish"), "main");

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/starfish.png");

    public StarfishRenderer(EntityRendererProvider.Context context) {
        super(context, new StarfishModel(context.bakeLayer(LAYER)), 0.3F);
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
