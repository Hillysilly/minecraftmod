package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;

/**
 * The nanotech arm blade, drawn as part of the arm rather than held in the
 * hand: a red mount round the wrist with a silver band, and out of it, along
 * the line of the forearm and on past the fist, a long thin blade - red down
 * the middle, silver along both edges, coming to a silver point. Because it
 * is drawn in the arm's own space it goes wherever the arm goes, every swing
 * included.
 *
 * <p>Plain coloured boxes over the suit's white texture, as the suit's tiles
 * are. Forming, it grows from the wrist to its full length; the last couple of
 * pixels of a blade still growing or shrinking are the suit's hot nanite
 * colour, drawn at full light.
 *
 * <p>Coordinates are in the arm's pixels, as vanilla's wide arm: y runs down
 * the arm from the shoulder pivot (-2) to the fist (10), the front is -z.
 */
final class NanotechBlade {
    private static final Identifier WHITE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/nanotech_white.png");
    static final RenderType RENDER_TYPE = RenderTypes.entityCutout(WHITE);

    private static final int RED = 0xFFB01E23;
    private static final int RED_DARK = 0xFF7D1418;
    private static final int SILVER = 0xFFC9D1DA;
    private static final int SILVER_DARK = 0xFF8E98A4;
    private static final int HOT = 0xFFD8FBFF;

    /** Where the blade leaves the mount, inside the fist. */
    private static final float ROOT = 9.5F;
    /** Full length past the root, in pixels: about a block and a quarter. */
    private static final float LENGTH = 20.0F;
    /** The last stretch, where the blade narrows to a silver point. */
    private static final float TIP = 6.0F;
    /** Half the blade's width, front edge to back, and half its thickness. */
    private static final float HALF_WIDTH = 1.5F;
    private static final float HALF_THICK = 0.5F;
    /** How much of the width each silver edge takes. */
    private static final float EDGE = 0.6F;

    private NanotechBlade() {}

    /** How much bigger the blade is drawn in first person, where the full-size one read as small. */
    static final float FIRST_PERSON = 1.5F;

    /**
     * Queue the blade on one arm. The pose stack must be in that arm's own
     * space - its pivot and rotation applied. {@code size} scales the blade -
     * length, width and thickness - but not the mount, which has to fit the
     * arm.
     */
    static void submit(PoseStack poseStack, SubmitNodeCollector collector, float progress,
                       boolean rightArm, int light, float size) {
        if (progress <= 0.0F) {
            return;
        }
        float centre = rightArm ? -1.0F : 1.0F;
        collector.submitCustomGeometry(poseStack, RENDER_TYPE,
            (pose, buffer) -> draw(pose, buffer, progress, centre, light, size));
    }

    private static void draw(PoseStack.Pose pose, VertexConsumer buffer, float progress,
                             float cx, int light, float size) {
        boolean forming = progress < 1.0F;
        // The mount closes round the wrist over the first third of the time.
        float mount = Mth.clamp(progress * 3.0F, 0.0F, 1.0F);
        float half = 2.0F + 0.6F * mount;
        box(pose, buffer, cx - half, 5.5F, -half, cx + half, 8.6F, half,
            mount < 1.0F ? HOT : RED_DARK, mount < 1.0F ? LightCoordsUtil.FULL_BRIGHT : light);
        box(pose, buffer, cx - half - 0.1F, 8.6F, -half - 0.1F, cx + half + 0.1F, 9.6F, half + 0.1F,
            mount < 1.0F ? HOT : SILVER, mount < 1.0F ? LightCoordsUtil.FULL_BRIGHT : light);

        float full = LENGTH * size, tip = TIP * size;
        float halfWidth = HALF_WIDTH * size, halfThick = HALF_THICK * size, edge = EDGE * size;
        float length = full * progress;
        float body = Math.min(length, full - tip);
        float x0 = cx - halfThick, x1 = cx + halfThick;
        if (body > 0.0F) {
            float end = ROOT + body;
            // red down the middle, a silver edge front and back
            box(pose, buffer, x0, ROOT, -halfWidth + edge, x1, end, halfWidth - edge, RED, light);
            box(pose, buffer, x0 + 0.1F, ROOT, -halfWidth, x1 - 0.1F, end, -halfWidth + edge, SILVER, light);
            box(pose, buffer, x0 + 0.1F, ROOT, halfWidth - edge, x1 - 0.1F, end, halfWidth, SILVER_DARK, light);
        }
        // The point: steps of a pixel (scaled), each narrower than the last.
        int steps = Math.round(TIP);
        for (int k = 0; k < steps; k++) {
            float at = full - tip + k * size;
            if (at >= length) {
                break;
            }
            float step = Math.min(size, length - at);
            float narrow = halfWidth * (1.0F - (k + 1.0F) / (steps + 1.0F));
            box(pose, buffer, x0 + 0.1F, ROOT + at, -narrow, x1 - 0.1F, ROOT + at + step, narrow, SILVER, light);
        }
        // Still growing or shrinking: the leading edge is nanites, not metal yet.
        if (forming && length > 0.0F) {
            float from = Math.max(0.0F, length - 2.0F * size);
            box(pose, buffer, x0 - 0.05F, ROOT + from, -halfWidth - 0.05F, x1 + 0.05F, ROOT + length,
                halfWidth + 0.05F, HOT, LightCoordsUtil.FULL_BRIGHT);
        }
    }

    /** An axis-aligned box, in pixels, all six faces. Shared with the missile's renderer. */
    static void box(PoseStack.Pose pose, VertexConsumer buffer,
                            float x0, float y0, float z0, float x1, float y1, float z1,
                            int colour, int light) {
        // -x, +x
        quad(pose, buffer, colour, light, -1, 0, 0, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        quad(pose, buffer, colour, light, 1, 0, 0, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
        // -y, +y
        quad(pose, buffer, colour, light, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(pose, buffer, colour, light, 0, 1, 0, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        // -z, +z
        quad(pose, buffer, colour, light, 0, 0, -1, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
        quad(pose, buffer, colour, light, 0, 0, 1, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
    }

    private static void quad(PoseStack.Pose pose, VertexConsumer buffer, int colour, int light,
                             float nx, float ny, float nz, float... corners) {
        for (int k = 0; k < 4; k++) {
            buffer.addVertex(pose, corners[k * 3] / 16.0F, corners[k * 3 + 1] / 16.0F, corners[k * 3 + 2] / 16.0F)
                .setColor(colour)
                .setUv(0.5F, 0.5F)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(light)
                .setNormal(pose, nx, ny, nz);
        }
    }
}
