package com.hillysilly.hillysillymod.entity;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * Nothing a skeleton does is worth sending to the client beyond what every
 * living entity already sends. There is no tell to draw - see
 * {@link BoneSwimmer} on why these have no state to tell - so this exists only
 * to give the renderer a type of its own.
 */
public class BoneSwimmerRenderState extends LivingEntityRenderState {
}
