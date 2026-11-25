package com.hillysilly.hillysillymod.hub;

import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.phys.Vec3;

/** The blades' angle, and the beam of the last shot while it is still drawn. */
public class CombatDroneRenderState extends LivingEntityRenderState {
    public float spin;
    /** Zero when no beam is drawn. */
    public float beamLength;
    /** From the drone's position to where the beam leaves the lens. */
    public Vec3 beamOffset = Vec3.ZERO;
    public Vec3 beamDirection = new Vec3(0.0, -1.0, 0.0);
    public float beamTime;
}
