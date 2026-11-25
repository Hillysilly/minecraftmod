package com.hillysilly.hillysillymod.entity;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * How far through its stroke the jellyfish is.
 *
 * <p>Just the one number, and it is derived rather than synced: the pulse is a
 * pure function of the tick count, so the client can work it out for itself and
 * the server never has to say anything about it.
 */
public class JellyfishRenderState extends LivingEntityRenderState {
    public float pulse;
}
