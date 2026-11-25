package com.hillysilly.hillysillymod.entity;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * How far through a swing the golem is.
 *
 * <p>The one thing about a golem worth sending to the client that vanilla does
 * not already send. Without it the arms would only ever move with the walk
 * cycle, and a two-block-wide hit that arrives with no wind-up is the kind of
 * thing players describe as the mob cheating.
 */
public class StoneGolemRenderState extends LivingEntityRenderState {
    /** Ticks left in the swing, counting down from ten. Zero means idle. */
    public int attackTicks;
}
