package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.Identifier;

/**
 * Draws all three skeletons.
 *
 * <p>One renderer rather than three, because the three differ in nothing a
 * renderer cares about: the geometry difference lives in the layer definition
 * and the colour difference lives in the texture, and both are handed in. The
 * other mobs in this package each have their own renderer because each has its
 * own tell to extract - a raised fin, a lit lure, a shell to hide in. A
 * skeleton has none.
 */
public class BoneSwimmerRenderer
        extends MobRenderer<BoneSwimmer, BoneSwimmerRenderState, BoneSwimmerModel> {
    public static final ModelLayerLocation FISH_LAYER = layer("skeleton_fish");
    public static final ModelLayerLocation SHARK_LAYER = layer("skeleton_shark");
    public static final ModelLayerLocation WHALE_LAYER = layer("skeleton_whale");

    public static final Identifier FISH_TEXTURE = texture("skeleton_fish");
    public static final Identifier SHARK_TEXTURE = texture("skeleton_shark");
    public static final Identifier WHALE_TEXTURE = texture("skeleton_whale");

    private final Identifier skin;

    public BoneSwimmerRenderer(EntityRendererProvider.Context context,
                               ModelLayerLocation layer, Identifier skin,
                               float shadowRadius) {
        super(context, new BoneSwimmerModel(context.bakeLayer(layer)), shadowRadius);
        this.skin = skin;
    }

    @Override
    public Identifier getTextureLocation(BoneSwimmerRenderState state) {
        return this.skin;
    }

    @Override
    public BoneSwimmerRenderState createRenderState() {
        return new BoneSwimmerRenderState();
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
