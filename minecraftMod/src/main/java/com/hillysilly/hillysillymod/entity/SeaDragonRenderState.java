package com.hillysilly.hillysillymod.entity;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * What the renderer copies off the dragon each frame for the model to read.
 *
 * <p>The model never sees the entity: rendering runs off this snapshot, so
 * anything the animation needs has to be extracted here first. For this one
 * that is only whether it is swimming and how wide its mouth is.
 */
public class SeaDragonRenderState extends LivingEntityRenderState {
    /** Swimming, or hanging in the water. Decides how far the body waves. */
    public boolean isMoving;

    /** 0 shut, 1 wide open. */
    public float jawOpen;
}
