package com.hillysilly.hillysillymod.entity;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/** What the renderer copies off an eel each frame: only whether it is swimming. */
public class ElectricEelRenderState extends LivingEntityRenderState {
    public boolean isMoving;
}
