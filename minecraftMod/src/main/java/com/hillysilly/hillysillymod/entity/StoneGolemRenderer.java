package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

/**
 * Draws both golems.
 *
 * <p>Size lives here rather than in the mesh - see {@link StoneGolemModel} for
 * why - so a lava golem is a rock golem with a bigger number passed in, a
 * different hunch baked into its layer, and its own skin.
 */
public class StoneGolemRenderer
        extends MobRenderer<StoneGolem, StoneGolemRenderState, StoneGolemModel> {
    public static final ModelLayerLocation ROCK_LAYER = layer("rock_golem");
    public static final ModelLayerLocation LAVA_LAYER = layer("lava_golem");

    public static final Identifier ROCK_TEXTURE = texture("rock_golem");
    public static final Identifier LAVA_TEXTURE = texture("lava_golem");

    private final Identifier skin;
    private final float size;

    public StoneGolemRenderer(EntityRendererProvider.Context context,
                              ModelLayerLocation layer, StoneGolemModel.Shape shape,
                              Identifier skin, float size, float shadowRadius) {
        super(context, new StoneGolemModel(context.bakeLayer(layer), shape), shadowRadius);
        this.skin = skin;
        this.size = size;
    }

    @Override
    protected void scale(StoneGolemRenderState state, PoseStack poseStack) {
        poseStack.scale(this.size, this.size, this.size);
    }

    @Override
    public Identifier getTextureLocation(StoneGolemRenderState state) {
        return this.skin;
    }

    @Override
    public StoneGolemRenderState createRenderState() {
        return new StoneGolemRenderState();
    }

    @Override
    public void extractRenderState(StoneGolem entity, StoneGolemRenderState state,
                                   float partialTicks) {
        super.extractRenderState(entity, state, partialTicks);
        state.attackTicks = entity.attackAnimationTick();
    }

    private static ModelLayerLocation layer(String name) {
        return new ModelLayerLocation(
            Identifier.fromNamespaceAndPath(HillysillyMod.MODID, name), "main");
    }

    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath(
            HillysillyMod.MODID, "textures/entity/" + name + ".png");
    }
}
