package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

/** Draws the shark. */
public class SharkRenderer extends MobRenderer<Shark, SharkRenderState, SharkModel> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "shark"), "main");

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/shark.png");

    public SharkRenderer(EntityRendererProvider.Context context) {
        super(context, new SharkModel(context.bakeLayer(LAYER)), 0.6F);
    }

    @Override
    public Identifier getTextureLocation(SharkRenderState state) {
        return TEXTURE;
    }

    @Override
    public SharkRenderState createRenderState() {
        return new SharkRenderState();
    }

    @Override
    public void extractRenderState(Shark entity, SharkRenderState state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.isMoving = entity.isMoving();
        state.isFrenzied = entity.isFrenzied();
    }
}
