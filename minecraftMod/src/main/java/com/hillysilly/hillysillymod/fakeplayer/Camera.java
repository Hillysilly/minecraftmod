package com.hillysilly.hillysillymod.fakeplayer;

import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

/**
 * A head that turns the way a hand on a mouse moves it: it speeds up, slows
 * down, goes a touch too far and comes back, and is never perfectly still.
 */
final class Camera {
    /** Most it turns in a tick, in degrees. */
    private static final float FASTEST = 50.0F;
    /** With a steady hand, nearer than this is simply on it. */
    private static final float ON_IT = 3.0F;

    private final FakePlayer player;
    private float yawSpeed;
    private float pitchSpeed;
    private float yawDrift;
    private float pitchDrift;
    private float yawDriftGoal;
    private float pitchDriftGoal;
    private float left;
    private int turnedAt = -1;

    Camera(FakePlayer player) {
        this.player = player;
    }

    /** One tick of turning toward this. Returns the yaw and pitch to have now; asking again in the same tick changes nothing. */
    float[] toward(float yaw, float pitch, ActionPack.Turn turn) {
        float nowYaw = this.player.getYRot();
        float nowPitch = this.player.getXRot();
        if (this.turnedAt == this.player.tickCount) {
            this.left = Math.max(Math.abs(Mth.wrapDegrees(yaw - nowYaw)), Math.abs(pitch - nowPitch));
            return new float[] {nowYaw, nowPitch};
        }
        if (this.player.tickCount - this.turnedAt > 2) {
            this.rest(); // something else has been turning it, or nothing has
        }
        this.turnedAt = this.player.tickCount;
        RandomSource random = this.player.getRandom();
        if (random.nextInt(12) == 0) {
            this.yawDriftGoal = (float) random.nextGaussian() * 1.6F;
            this.pitchDriftGoal = (float) random.nextGaussian() * 1.1F;
        }
        this.yawDrift += (this.yawDriftGoal - this.yawDrift) * 0.12F;
        this.pitchDrift += (this.pitchDriftGoal - this.pitchDrift) * 0.12F;

        float drift = turn == ActionPack.Turn.EASY ? 1.0F : turn == ActionPack.Turn.QUICK ? 0.4F : 0.0F;
        float yawLeft = Mth.wrapDegrees(yaw + this.yawDrift * drift - nowYaw);
        float pitchLeft = Mth.clamp(pitch + this.pitchDrift * drift, -90.0F, 90.0F) - nowPitch;
        this.left = Math.max(Math.abs(yawLeft), Math.abs(pitchLeft));
        if (turn == ActionPack.Turn.STEADY && this.left < ON_IT) {
            this.rest();
            this.left = 0.0F;
            return new float[] {yaw, pitch};
        }
        float carry = turn == ActionPack.Turn.EASY ? 0.4F : 0.25F;
        float pull = turn == ActionPack.Turn.EASY ? 0.25F : 0.5F;
        this.yawSpeed = Mth.clamp(this.yawSpeed * carry + yawLeft * pull, -FASTEST, FASTEST);
        this.pitchSpeed = Mth.clamp(this.pitchSpeed * carry + pitchLeft * pull, -FASTEST, FASTEST);
        return new float[] {nowYaw + this.yawSpeed, nowPitch + this.pitchSpeed};
    }

    /** How far off it still was, in degrees, when it last turned. */
    float left() {
        return this.left;
    }

    private void rest() {
        this.yawSpeed = 0.0F;
        this.pitchSpeed = 0.0F;
    }
}
