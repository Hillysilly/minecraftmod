package com.hillysilly.hillysillymod.entity;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/** Whether the anglerfish is still waiting. Everything else follows from it. */
public class AnglerfishRenderState extends LivingEntityRenderState {
    public boolean isLurking;
}
