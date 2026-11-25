package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

/** Draws the tortoise. The shadow is wide because so is it. */
public class TortoiseRenderer extends MobRenderer<Tortoise, TortoiseRenderState, TortoiseModel> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "tortoise"), "main");

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/tortoise.png");

    public TortoiseRenderer(EntityRendererProvider.Context context) {
        super(context, new TortoiseModel(context.bakeLayer(LAYER)), 1.8F);
    }

    @Override
    public Identifier getTextureLocation(TortoiseRenderState state) {
        return TEXTURE;
    }

    @Override
    public TortoiseRenderState createRenderState() {
        return new TortoiseRenderState();
    }
}
