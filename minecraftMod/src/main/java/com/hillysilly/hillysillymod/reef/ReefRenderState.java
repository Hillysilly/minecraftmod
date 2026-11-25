package com.hillysilly.hillysillymod.reef;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * What both reef animals hand their renderer. Nothing of their own: the
 * animation is a function of {@code ageInTicks}, which the base state already
 * carries, and neither of them has a second thing it can be doing.
 */
public class ReefRenderState extends LivingEntityRenderState {
}
