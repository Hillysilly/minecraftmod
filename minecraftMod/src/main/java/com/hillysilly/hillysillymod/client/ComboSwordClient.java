package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.client.SwordCombo.Move;
import com.hillysilly.hillysillymod.client.SwordCombo.Swing;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import org.jspecify.annotations.Nullable;

/**
 * How a combo weapon's four moves look, in first person and in third.
 *
 * <p>Each move is two poses: the wind-up and the end of the strike. A swing
 * runs from rest, or from wherever the move it cut short had got to, into the
 * wind-up. It snaps through to the strike, holds there a moment, and settles
 * back to rest.
 * See {@link #blend} for the timing.
 *
 * <p>Holding use to charge has a pose of its own, which the weapon rises
 * into over {@link #CHARGE_RAISE} ticks and holds for as long as the charge
 * lasts.
 *
 * <p>First person moves the item itself: an offset, then a turn about the
 * hand. Third person can only move the arm, since the game gives the wrist no
 * hook, so the sword keeps its angle to the arm there. The poses are written
 * for a right hand and mirrored for a left.
 */
public final class ComboSwordClient implements IClientItemExtensions {

    // -- first person: {x, y, z offset in blocks, yaw, pitch, roll in degrees}
    // x is right, y up, z towards the camera. Positive yaw swings the blade
    // left, negative pitch tips it forward and down, positive roll leans it
    // left - the same turns vanilla's own chop is made of.

    private static final float[][] FIRST_WINDUP = {
        { 0.02F, -0.06F,  0.14F,   0.0F,  12.0F,    0.0F},   // jab: draw back
        { 0.22F,  0.10F,  0.00F, -55.0F, -45.0F,  -20.0F},   // slash left: cocked to the right
        {-0.32F, -0.30F, -0.05F,   0.0F, -20.0F,  110.0F},   // slash up-right: low on the left
        { 0.02F,  0.34F,  0.16F, -12.0F,  50.0F,  -22.0F},   // from above: raised over the right shoulder
    };
    private static final float[][] FIRST_STRIKE = {
        {-0.18F,  0.08F, -0.45F,  12.0F, -58.0F,    0.0F},   // jab: thrust at the crosshair
        {-0.55F,  0.00F, -0.15F,  70.0F, -50.0F,   10.0F},   // slash left: swept across
        { 0.20F,  0.25F, -0.20F, -10.0F, -25.0F,  -45.0F},   // slash up-right: up past the right
        {-0.28F, -0.25F, -0.35F,  18.0F, -95.0F,   18.0F},   // from above: down and across to the left
    };
    private static final float[] FIRST_REST = new float[6];
    /** Charging: levelled at the crosshair, like the end of the jab but held further out. */
    private static final float[] FIRST_CHARGE = {-0.12F, 0.0F, -0.22F, 10.0F, -62.0F, 0.0F};

    // -- third person: the arm's {xRot, yRot, zRot} in radians, absolute.
    // xRot swings the arm forward and up as it goes negative (-pi is straight
    // up), yRot turns a raised arm towards the body's right, and zRot swings
    // it out to the right.

    private static final float[][] THIRD_WINDUP = {
        { 0.55F,  0.25F,  0.15F},   // jab: arm drawn back
        {-1.00F,  1.10F,  0.00F},   // slash left: raised out to the right
        {-0.30F, -0.60F, -0.50F},   // slash up-right: low across the body
        {-2.90F,  0.25F,  0.30F},   // from above: up, leaning out to the right
    };
    private static final float[][] THIRD_STRIKE = {
        {-0.45F, -0.30F,  0.00F},   // jab: thrust forward
        {-0.90F, -1.00F,  0.00F},   // slash left: swept across to the left
        {-2.50F,  0.50F,  0.60F},   // slash up-right: high on the right
        { 0.00F, -0.35F, -0.15F},   // from above: down and across to the left
    };
    /**
     * Charging: the arm drawn back to the hip, which is what brings the blade
     * level - it sits some 45 degrees up from a hanging arm - like a couched
     * lance.
     */
    private static final float[] THIRD_CHARGE = {0.45F, -0.10F, 0.00F};

    /** Ticks a charge takes to come up into its pose. */
    private static final float CHARGE_RAISE = 3.0F;

    /** The one arm pose the weapon is held in, made the first time it is asked for. */
    private static final class Pose {
        static final HumanoidModel.ArmPose COMBO = HumanoidModel.ArmPose.create(
            "HILLYSILLYMOD_COMBO", false, false, ComboSwordClient::poseArm);
    }

    @Override
    public HumanoidModel.@Nullable ArmPose getArmPose(LivingEntity entity, InteractionHand hand,
                                                      ItemStack stack) {
        return Pose.COMBO;
    }

    /** Held like any sword between swings; the combo's moves during them. */
    private static void poseArm(HumanoidModel<? extends HumanoidRenderState> model,
                                HumanoidRenderState state, HumanoidArm arm) {
        ModelPart part = model.getArm(arm);
        // vanilla's pose for a held item, which is what the arm does at rest
        part.xRot = part.xRot * 0.5F - (float) (Math.PI / 10);
        part.yRot = 0.0F;
        float charging = state.ticksUsingItem(arm);
        if (charging > 0.0F) {
            float mirror = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
            float[] rest = {part.xRot, part.yRot * mirror, part.zRot * mirror};
            float[] pose = lerp(rest, THIRD_CHARGE, smooth(charging / CHARGE_RAISE));
            part.xRot = pose[0];
            part.yRot = pose[1] * mirror;
            part.zRot = pose[2] * mirror;
            return;
        }
        if (!(state instanceof AvatarRenderState avatar)) {
            return;
        }
        Swing swing = SwordCombo.current(avatar.id, state.ageInTicks);
        if (swing == null || !swing.isIn(arm, state.mainArm)) {
            return;
        }
        float mirror = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        float[] rest = {part.xRot, part.yRot * mirror, part.zRot * mirror};
        float[] pose = blend(swing, rest, THIRD_WINDUP, THIRD_STRIKE);
        part.xRot = pose[0];
        part.yRot = pose[1] * mirror;
        part.zRot = pose[2] * mirror;
    }

    @Override
    public boolean applyForgeHandTransform(PoseStack poseStack, LocalPlayer player, HumanoidArm arm,
                                           ItemStack itemInHand, float partialTick,
                                           float equipProcess, float swingProcess) {
        int invert = arm == HumanoidArm.RIGHT ? 1 : -1;
        // where vanilla holds an item, lowered while it is being swapped in
        poseStack.translate(invert * 0.56F, -0.52F + equipProcess * -0.6F, -0.72F);
        float[] pose = null;
        boolean thisHand = (player.getUsedItemHand() == InteractionHand.MAIN_HAND)
            == (arm == player.getMainArm());
        if (player.isUsingItem() && thisHand) {
            float charging = player.getTicksUsingItem() + partialTick;
            pose = lerp(FIRST_REST, FIRST_CHARGE, smooth(charging / CHARGE_RAISE));
        } else {
            Swing swing = SwordCombo.current(player.getId(), player.tickCount + partialTick);
            if (swing != null && swing.isIn(arm, player.getMainArm())) {
                pose = blend(swing, FIRST_REST, FIRST_WINDUP, FIRST_STRIKE);
            }
        }
        if (pose != null) {
            poseStack.translate(invert * pose[0], pose[1], pose[2]);
            poseStack.mulPose(Axis.YP.rotationDegrees(invert * pose[3]));
            poseStack.mulPose(Axis.XP.rotationDegrees(pose[4]));
            poseStack.mulPose(Axis.ZP.rotationDegrees(invert * pose[5]));
        }
        // the move replaces vanilla's chop rather than adding to it
        return true;
    }

    // -- timing, as fractions of the swing

    private static final float WINDUP_END = 0.25F;
    private static final float STRIKE_END = 0.5F;
    private static final float HOLD_END = 0.65F;

    /**
     * The pose partway through a swing: into the wind-up, snapped through to
     * the strike (fast off the mark, slowing as it lands), held, then eased
     * back to rest.
     */
    private static float[] blend(Swing swing, float[] rest, float[][] windups, float[][] strikes) {
        float[] windup = windups[swing.move().ordinal()];
        float[] strike = strikes[swing.move().ordinal()];
        float p = swing.progress();
        if (p < WINDUP_END) {
            // A move that cut another short winds up from where that one was.
            float[] from = swing.from() == null ? rest
                : blend(new Swing(swing.from(), swing.fromProgress(), swing.hand(), null, 0.0F),
                        rest, windups, strikes);
            return lerp(from, windup, smooth(p / WINDUP_END));
        }
        if (p < STRIKE_END) {
            float t = (p - WINDUP_END) / (STRIKE_END - WINDUP_END);
            return lerp(windup, strike, 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t));
        }
        if (p < HOLD_END) {
            return strike;
        }
        return lerp(strike, rest, smooth((p - HOLD_END) / (1.0F - HOLD_END)));
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }

    private static float[] lerp(float[] a, float[] b, float t) {
        float[] out = new float[a.length];
        for (int i = 0; i < a.length; i++) {
            out[i] = a[i] + (b[i] - a[i]) * t;
        }
        return out;
    }
}
