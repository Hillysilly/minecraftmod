package com.hillysilly.hillysillymod.entity;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * What the renderer copies off a merfolk each frame.
 *
 * <p>Only whether it is swimming, which decides how wide the tail strokes.
 * Anger is deliberately not here: a merfolk that has taken offence looks the
 * same as one that has not, and you find out by being followed.
 */
public class MerfolkRenderState extends LivingEntityRenderState {
    public boolean isMoving;
}
