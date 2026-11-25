package com.hillysilly.hillysillymod.entity;

import com.hillysilly.hillysillymod.HillysillyMod;
import net.minecraft.client.renderer.entity.DrownedRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.ZombieRenderState;
import net.minecraft.resources.Identifier;

/**
 * Draws a lost soul as a drowned wearing a different skin.
 *
 * <p>The entire renderer is one overridden method, and that is the whole
 * argument for {@link LostSoul} extending {@code Drowned} rather than being
 * written out: the humanoid model, the outer layer, the armour models and the
 * trident pose all arrive free and correct. What had to change is the one
 * thing the plan actually asks to be different, which is what it looks like.
 */
public class LostSoulRenderer extends DrownedRenderer {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/lost_soul.png");

    public LostSoulRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public Identifier getTextureLocation(ZombieRenderState state) {
        return TEXTURE;
    }
}
