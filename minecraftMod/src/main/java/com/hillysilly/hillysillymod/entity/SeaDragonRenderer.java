package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

/**
 * Draws the sea dragon.
 *
 * <p>The texture is generated, like every other texture in this mod - scales
 * painted from the same three colours an ore is - and lives where the model
 * expects it rather than being pointed at from a definition, because a mob's
 * texture is chosen in code and not in data.
 */
public class SeaDragonRenderer extends MobRenderer<SeaDragon, SeaDragonRenderState, SeaDragonModel> {
    /** Named here and registered by the client setup; the model bakes against it. */
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
        Identifier.fromNamespaceAndPath(HillysillyMod.MODID, "sea_dragon"), "main");

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/sea_dragon.png");

    public SeaDragonRenderer(EntityRendererProvider.Context context) {
        super(context, new SeaDragonModel(context.bakeLayer(LAYER)), 0.9F);
    }

    @Override
    public Identifier getTextureLocation(SeaDragonRenderState state) {
        return TEXTURE;
    }

    @Override
    public SeaDragonRenderState createRenderState() {
        return new SeaDragonRenderState();
    }

    @Override
    public void extractRenderState(SeaDragon entity, SeaDragonRenderState state, float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.isMoving = entity.isMoving();
        // open when it has something in mind, shut when it does not
        state.jawOpen = entity.isHunting() ? 1.0F : 0.0F;
    }
}
