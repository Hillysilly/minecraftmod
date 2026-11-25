package com.hillysilly.hillysillymod.entity;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/** What the renderer copies off a shark: whether it is moving, and whether it has blood. */
public class SharkRenderState extends LivingEntityRenderState {
    public boolean isMoving;
    public boolean isFrenzied;
}
