package com.hillysilly.hillysillymod.entity;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * What the renderer copies off a tortoise each frame.
 *
 * <p>Nothing of its own: the walk cycle runs off {@code walkAnimationPos} and
 * {@code walkAnimationSpeed}, which every living render state already carries.
 */
public class TortoiseRenderState extends LivingEntityRenderState {
}
