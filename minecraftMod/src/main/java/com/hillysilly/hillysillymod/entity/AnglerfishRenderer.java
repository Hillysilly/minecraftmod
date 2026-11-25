package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

/** Draws the anglerfish. */
public class AnglerfishRenderer
        extends MobRenderer<Anglerfish, AnglerfishRenderState, AnglerfishModel> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "anglerfish"), "main");

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/anglerfish.png");

    public AnglerfishRenderer(EntityRendererProvider.Context context) {
        super(context, new AnglerfishModel(context.bakeLayer(LAYER)), 0.5F);
    }

    @Override
    public Identifier getTextureLocation(AnglerfishRenderState state) {
        return TEXTURE;
    }

    @Override
    public AnglerfishRenderState createRenderState() {
        return new AnglerfishRenderState();
    }

    @Override
    public void extractRenderState(Anglerfish entity, AnglerfishRenderState state,
                                   float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        // Read off synched data rather than getTarget(): a target lives only on
        // the server, so asking the client entity for one always says no.
        state.isLurking = entity.isLurking();
    }
}
