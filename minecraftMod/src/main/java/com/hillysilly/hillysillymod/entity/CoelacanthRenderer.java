package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

/** Draws the coelacanth. */
public class CoelacanthRenderer
        extends MobRenderer<Coelacanth, CoelacanthRenderState, CoelacanthModel> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "coelacanth"), "main");

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/coelacanth.png");

    public CoelacanthRenderer(EntityRendererProvider.Context context) {
        super(context, new CoelacanthModel(context.bakeLayer(LAYER)), 0.4F);
    }

    @Override
    public Identifier getTextureLocation(CoelacanthRenderState state) {
        return TEXTURE;
    }

    @Override
    public CoelacanthRenderState createRenderState() {
        return new CoelacanthRenderState();
    }

    @Override
    public void extractRenderState(Coelacanth entity, CoelacanthRenderState state,
                                   float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.isMoving = entity.isMoving();
    }
}
