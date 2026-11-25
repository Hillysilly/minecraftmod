package com.hillysilly.hillysillymod.entity;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * What the renderer copies off a typhoon spirit each frame.
 *
 * <p>Just a clock. Everything the model does is driven by how long the thing
 * has existed, because a vortex turns whether or not it is going anywhere -
 * which is the difference between this and a walk cycle.
 */
public class TyphoonSpiritRenderState extends LivingEntityRenderState {
    public float spin;
}
