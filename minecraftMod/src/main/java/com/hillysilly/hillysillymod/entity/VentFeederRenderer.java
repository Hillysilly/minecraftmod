package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

/** Draws a vent feeder. */
public class VentFeederRenderer
        extends MobRenderer<VentFeeder, LivingEntityRenderState, VentFeederModel> {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "vent_feeder"), "main");

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/vent_feeder.png");

    public VentFeederRenderer(EntityRendererProvider.Context context) {
        super(context, new VentFeederModel(context.bakeLayer(LAYER)), 0.2F);
    }

    @Override
    public Identifier getTextureLocation(LivingEntityRenderState state) {
        return TEXTURE;
    }

    /**
     * The plain living state, with nothing added.
     *
     * <p>Every other mob here has a subclass of its own because every other
     * mob has something to tell the renderer - a raised fin, a lit lure, a
     * swing in progress. A vent feeder beats its arms on a clock and has no
     * state at all, so a subclass would be a file that declares nothing.
     */
    @Override
    public LivingEntityRenderState createRenderState() {
        return new LivingEntityRenderState();
    }
}
