package com.hillysilly.hillysillymod.entity;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/** What the renderer copies off a crab: whether it is fleeing, and whether it is angry. */
public class CrabRenderState extends LivingEntityRenderState {
    public boolean isFleeing;
    public boolean hasTarget;
}
