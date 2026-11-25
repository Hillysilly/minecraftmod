package com.hillysilly.hillysillymod.entity;

import net.minecraft.client.renderer.entity.state.ThrownItemRenderState;

/**
 * How far round the boomerang has turned.
 *
 * <p>Derived, not synced: the spin is a pure function of the tick count, which
 * the client has for itself. That is the safe half of the rule three mobs in
 * this mod broke before it was written down - a render state may read anything
 * already replicated, and must never read AI state.
 */
public class BoomerangRenderState extends ThrownItemRenderState {
    public float spin;
}
