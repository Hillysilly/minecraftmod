package com.hillysilly.hillysillymod.client;

import com.hillysilly.hillysillymod.HillysillyMod;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * The nanotech suit as a second skin, and the flood-fill that lays it down.
 *
 * <p>The suit is {@code textures/entity/nanotech_suit.png}, a 64x64 player skin
 * in the standard wide-arm layout, drawn the way vanilla draws a skin: one
 * tile per pixel, on the player's own boxes, with the overlay layer (hat,
 * jacket, sleeves, trousers) half a pixel out on the head and a quarter
 * everywhere else. Fully deployed it simply is the wearer's skin, swapped. The
 * tiles sit exactly on the real skin, so they are drawn with a small depth
 * bias (vanilla's {@code entityCutoutZOffset}), which is what stops the two
 * from flickering through each other. The wearer's own overlay
 * layer is hidden part by part as the fill reaches it (see
 * {@link #reached}), since it would otherwise sit on top of the suit.
 *
 * <p>Each base-layer tile knows how far it is from the arc reactor, measured
 * across the surface of the body at rest: a shortest path from tile to
 * touching tile, including across the seams where an arm meets the shoulder or
 * the head meets the neck. An overlay tile goes with the base tile beneath it.
 * That distance is the order the suit fills in. A front runs outward from the
 * reactor at a steady pace, and each tile it passes grows in from nothing,
 * glowing, and cools to its own colour; stowing runs the same front backwards.
 * Distances are worked out once, in the rest pose, so a raised arm still fills
 * from the shoulder down.
 *
 * <p>Tiles over an opaque pixel of {@code nanotech_suit_glow.png} are drawn at
 * full light, as is the front itself. Both images are painted by
 * {@code python_scripts/paint_nanotech_suit.py}; any wide 64x64 skin (or a
 * square multiple of it) can replace the first. The arms are always drawn wide,
 * as the layout is, even on a slim wearer, whose own arms they cover.
 */
final class NanotechShell {
    static final int HEAD = 0, BODY = 1, RIGHT_ARM = 2, LEFT_ARM = 3, RIGHT_LEG = 4, LEFT_LEG = 5;

    private static final Identifier WHITE = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/nanotech_white.png");
    private static final RenderType RENDER_TYPE = RenderTypes.entityCutoutZOffset(WHITE);
    private static final Identifier SKIN = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/nanotech_suit.png");
    private static final Identifier GLOW = Identifier.fromNamespaceAndPath(
        HillysillyMod.MODID, "textures/entity/nanotech_suit_glow.png");

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Pixels behind the front over which a tile grows in and cools down. */
    private static final float RAMP = 3.5F;
    /** How far out a tile starts, in pixels, before it settles onto the body. */
    private static final float LIFT = 0.8F;
    /** The reactor and the ring round it: always there while the suit is worn. */
    private static final float CORE = 1.6F;
    /** Tiles closer than this, centre to centre, touch. Diagonals included. */
    private static final float REACH = 1.5F;
    /** The colour at the front, before a tile has cooled. */
    private static final int HOT = 0xFFD8FBFF;

    private static @Nullable NanotechShell shell;

    /** One tile, in its part's own space, in pixels. */
    private record Tile(float[] corners, float nx, float ny, float nz,
                        float cx, float cy, float cz, int colour, boolean glow, float distance) {}

    /**
     * One part: the player's own box, the pivot it hangs from at rest, where
     * its base and overlay layers sit on a skin, and how far out vanilla draws
     * its overlay.
     */
    private record Box(int part, float[] min, float[] max, float[] pivot,
                       int[] base, int[] overlay, float overlayOut) {}

    /**
     * A tile before its distance is known. {@code rest} is a base tile's
     * centre in the rest pose; an overlay tile has none, and takes the
     * distance of the base tile it lies over, {@code under}.
     */
    private record Cut(int part, float[] corners, float[] normal, float[] centre,
                       float @Nullable [] rest, int under, int colour, boolean glow) {}

    /** A skin's pixels as ARGB, {@code scale} pixels to each of a 64x64 skin's. */
    private record Sheet(int[] pixels, int size, int scale) {
        int at(int u, int v) {
            int x = u * this.scale + this.scale / 2, y = v * this.scale + this.scale / 2;
            return this.pixels[y * this.size + x];
        }
    }

    private final List<List<Tile>> parts = new ArrayList<>();
    /** The nearest each part comes to the reactor; the fill has reached it once the front passes this. */
    private final float[] nearest = new float[6];
    private final float reach;

    private NanotechShell() {
        List<Cut> base = new ArrayList<>();
        List<Cut> overlay = new ArrayList<>();
        Sheet skin = read(SKIN);
        Sheet glow = read(GLOW);
        for (Box box : boxes()) {
            this.parts.add(new ArrayList<>());
            cut(box, skin, glow, base, overlay);
        }
        float[] distance = distances(base);
        float furthest = 0.0F;
        for (float d : distance) {
            if (d != Float.MAX_VALUE) {
                furthest = Math.max(furthest, d);
            }
        }
        // Nothing should be cut off from the reactor, but if a tile were, it
        // arrives last rather than never.
        for (int i = 0; i < distance.length; i++) {
            if (distance[i] == Float.MAX_VALUE) {
                distance[i] = furthest;
            }
        }
        Arrays.fill(this.nearest, Float.MAX_VALUE);
        for (int i = 0; i < base.size(); i++) {
            this.add(base.get(i), distance[i]);
            int part = base.get(i).part();
            this.nearest[part] = Math.min(this.nearest[part], distance[i]);
        }
        for (Cut cut : overlay) {
            this.add(cut, distance[cut.under()]);
        }
        this.reach = furthest + RAMP;
    }

    private void add(Cut cut, float distance) {
        float[] n = cut.normal(), c = cut.centre();
        this.parts.get(cut.part()).add(new Tile(cut.corners(), n[0], n[1], n[2],
            c[0], c[1], c[2], cut.colour(), cut.glow(), distance));
    }

    static NanotechShell get() {
        if (shell == null) {
            shell = new NanotechShell();
        }
        return shell;
    }

    /** Vanilla's wide player model, part by part, and where each part sits on a skin. */
    private static List<Box> boxes() {
        return List.of(
            new Box(HEAD, v(-4, -8, -4), v(4, 0, 4), v(0, 0, 0), uv(0, 0), uv(32, 0), 0.5F),
            new Box(BODY, v(-4, 0, -2), v(4, 12, 2), v(0, 0, 0), uv(16, 16), uv(16, 32), 0.25F),
            new Box(RIGHT_ARM, v(-3, -2, -2), v(1, 10, 2), v(-5, 2, 0), uv(40, 16), uv(40, 32), 0.25F),
            new Box(LEFT_ARM, v(-1, -2, -2), v(3, 10, 2), v(5, 2, 0), uv(32, 48), uv(48, 48), 0.25F),
            new Box(RIGHT_LEG, v(-2, 0, -2), v(2, 12, 2), v(-1.9F, 12, 0), uv(0, 16), uv(0, 32), 0.25F),
            new Box(LEFT_LEG, v(-2, 0, -2), v(2, 12, 2), v(1.9F, 12, 0), uv(16, 48), uv(0, 48), 0.25F));
    }

    private static float[] v(float x, float y, float z) {
        return new float[]{x, y, z};
    }

    private static int[] uv(int u, int v) {
        return new int[]{u, v};
    }

    /** Cut each face of a box into one tile per skin pixel, on both layers. */
    private static void cut(Box box, @Nullable Sheet skin, @Nullable Sheet glow,
                            List<Cut> base, List<Cut> overlay) {
        int[] dims = new int[3];
        for (int k = 0; k < 3; k++) {
            dims[k] = Math.round(box.max()[k] - box.min()[k]);
        }
        for (int axis = 0; axis < 3; axis++) {
            int u = (axis + 1) % 3, w = (axis + 2) % 3;
            for (int sign = -1; sign <= 1; sign += 2) {
                float[] normal = new float[3];
                normal[axis] = sign;
                for (int i = 0; i < dims[u]; i++) {
                    for (int j = 0; j < dims[w]; j++) {
                        // The pixel under the centre of this cell of the face.
                        float[] f = new float[3];
                        f[axis] = sign < 0 ? 0.0F : 1.0F;
                        f[u] = (i + 0.5F) / dims[u];
                        f[w] = (j + 0.5F) / dims[w];
                        int[] pixel = facePixel(dims, axis, sign, f);

                        int under = -1;
                        int colour = sample(skin, box.base(), pixel);
                        if (ARGB.alpha(colour) != 0) {
                            under = base.size();
                            float[] centre = new float[3];
                            float[] corners = quad(box, 0.0F, axis, sign, u, w, i, j, dims, centre);
                            float[] rest = {centre[0] + box.pivot()[0], centre[1] + box.pivot()[1],
                                centre[2] + box.pivot()[2]};
                            base.add(new Cut(box.part(), corners, normal, centre, rest, -1,
                                colour | 0xFF000000, glows(glow, box.base(), pixel)));
                        }
                        int over = sample(skin, box.overlay(), pixel);
                        // An overlay pixel over a hole in the base has nothing
                        // to take its timing from, and is dropped with it.
                        if (ARGB.alpha(over) >= 128 && under >= 0) {
                            float[] centre = new float[3];
                            float[] corners = quad(box, box.overlayOut(), axis, sign, u, w, i, j, dims, centre);
                            overlay.add(new Cut(box.part(), corners, normal, centre, null, under,
                                over | 0xFF000000, glows(glow, box.overlay(), pixel)));
                        }
                    }
                }
            }
        }
    }

    /**
     * The corners of cell (i, j) of one face, on the box grown by {@code out}
     * pixels each way, as vanilla grows a skin's overlay layer: the same
     * pixels, spread over the bigger face. Fills in {@code centre}.
     */
    private static float[] quad(Box box, float out, int axis, int sign, int u, int w,
                                int i, int j, int[] dims, float[] centre) {
        float[] lo = new float[3], hi = new float[3];
        for (int k = 0; k < 3; k++) {
            lo[k] = box.min()[k] - out;
            hi[k] = box.max()[k] + out;
        }
        float plane = sign < 0 ? lo[axis] : hi[axis];
        float u0 = Mth.lerp((float) i / dims[u], lo[u], hi[u]);
        float u1 = Mth.lerp((float) (i + 1) / dims[u], lo[u], hi[u]);
        float w0 = Mth.lerp((float) j / dims[w], lo[w], hi[w]);
        float w1 = Mth.lerp((float) (j + 1) / dims[w], lo[w], hi[w]);
        float[] corners = new float[12];
        float[][] uw = {{u0, w0}, {u1, w0}, {u1, w1}, {u0, w1}};
        for (int c = 0; c < 4; c++) {
            corners[c * 3 + axis] = plane;
            corners[c * 3 + u] = uw[c][0];
            corners[c * 3 + w] = uw[c][1];
        }
        centre[axis] = plane;
        centre[u] = (u0 + u1) / 2.0F;
        centre[w] = (w0 + w1) / 2.0F;
        return corners;
    }

    /**
     * Shortest distance across the surface from the reactor to every base
     * tile: Dijkstra over tiles that touch, in the rest pose.
     */
    private static float[] distances(List<Cut> cuts) {
        int n = cuts.size();
        Map<Long, List<Integer>> buckets = new HashMap<>();
        for (int i = 0; i < n; i++) {
            buckets.computeIfAbsent(bucket(cuts.get(i).rest(), 0, 0, 0), key -> new ArrayList<>()).add(i);
        }
        float[] distance = new float[n];
        Arrays.fill(distance, Float.MAX_VALUE);
        PriorityQueue<float[]> queue = new PriorityQueue<>((a, b) -> Float.compare(a[0], b[0]));
        for (int i = 0; i < n; i++) {
            Cut cut = cuts.get(i);
            float[] p = cut.rest();
            // the reactor: four pixels in the middle of the chest
            if (cut.part() == BODY && cut.normal()[2] < 0
                && Math.abs(p[0]) < 1.0F && p[1] > 3.0F && p[1] < 5.0F) {
                distance[i] = 0.0F;
                queue.add(new float[]{0.0F, i});
            }
        }
        float reach2 = REACH * REACH;
        while (!queue.isEmpty()) {
            float[] head = queue.poll();
            int i = (int) head[1];
            if (head[0] > distance[i]) {
                continue;
            }
            float[] p = cuts.get(i).rest();
            for (int dx = -1; dx <= 1; dx++) {
                for (int dy = -1; dy <= 1; dy++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        List<Integer> near = buckets.get(bucket(p, dx, dy, dz));
                        if (near == null) {
                            continue;
                        }
                        for (int j : near) {
                            float[] q = cuts.get(j).rest();
                            float ex = q[0] - p[0], ey = q[1] - p[1], ez = q[2] - p[2];
                            float d2 = ex * ex + ey * ey + ez * ez;
                            if (d2 > reach2) {
                                continue;
                            }
                            float next = distance[i] + (float) Math.sqrt(d2);
                            if (next < distance[j]) {
                                distance[j] = next;
                                queue.add(new float[]{next, j});
                            }
                        }
                    }
                }
            }
        }
        return distance;
    }

    /** Two-pixel buckets: wider than {@link #REACH}, so neighbours are never more than one bucket apart. */
    private static long bucket(float[] p, int dx, int dy, int dz) {
        long x = Mth.floor(p[0] / 2.0F) + dx + 1000;
        long y = Mth.floor(p[1] / 2.0F) + dy + 1000;
        long z = Mth.floor(p[2] / 2.0F) + dz + 1000;
        return (x << 40) | (y << 20) | z;
    }

    /**
     * Where on a part's region of a skin the face point at these fractions of
     * the box lands, as vanilla lays a box out: top and underside above, then
     * the wearer's right side, front, left side and back in a row.
     */
    private static int[] facePixel(int[] dims, int axis, int sign, float[] f) {
        int w = dims[0], h = dims[1], d = dims[2];
        int x = cell(f[0], w), y = cell(f[1], h), z = cell(f[2], d);
        return switch (axis * 2 + (sign > 0 ? 1 : 0)) {
            case 0 -> new int[]{d - 1 - z, d + y};                  // -x, the wearer's right
            case 1 -> new int[]{d + w + z, d + y};                  // +x, the wearer's left
            case 2 -> new int[]{d + x, d - 1 - z};                  // -y, the top
            case 3 -> new int[]{d + w + x, d - 1 - z};              // +y, the underside
            case 4 -> new int[]{d + x, d + y};                      // -z, the front
            default -> new int[]{d + w + d + (w - 1 - x), d + y};   // +z, the back
        };
    }

    private static int cell(float fraction, int size) {
        return Mth.clamp((int) (fraction * size), 0, size - 1);
    }

    /** The pixel at a layer's offset; white with no sheet, so the shape still shows. */
    private static int sample(@Nullable Sheet sheet, int[] layer, int[] pixel) {
        return sheet == null ? 0xFFFFFFFF : sheet.at(layer[0] + pixel[0], layer[1] + pixel[1]);
    }

    private static boolean glows(@Nullable Sheet glow, int[] layer, int[] pixel) {
        return glow != null && ARGB.alpha(glow.at(layer[0] + pixel[0], layer[1] + pixel[1])) != 0;
    }

    private static @Nullable Sheet read(Identifier id) {
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(id);
             NativeImage image = NativeImage.read(in)) {
            int size = image.getWidth();
            if (size != image.getHeight() || size % 64 != 0) {
                LOGGER.error("{} is {}x{}; the nanotech suit needs a square skin, 64x64 or a multiple",
                    id, size, image.getHeight());
                return null;
            }
            int[] pixels = new int[size * size];
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    pixels[y * size + x] = image.getPixel(x, y);
                }
            }
            return new Sheet(pixels, size, size / 64);
        } catch (IOException e) {
            LOGGER.error("Could not read {}; the nanotech suit will be plain white there", id, e);
            return null;
        }
    }

    /**
     * Whether the fill has reached any of this part. Until it has, the
     * wearer's own skin there is untouched; after, the suit's overlay layer
     * replaces theirs. The chest always counts, for the reactor.
     */
    boolean reached(int part, float progress) {
        return part == BODY || progress * this.reach > this.nearest[part];
    }

    /**
     * Queue one part's tiles for drawing. The pose stack must already be in
     * the part's own space - its pivot and rotation applied.
     */
    void submit(int part, PoseStack poseStack, SubmitNodeCollector collector, float progress, int light) {
        List<Tile> tiles = this.parts.get(part);
        float front = progress * this.reach;
        collector.submitCustomGeometry(poseStack, RENDER_TYPE,
            (pose, buffer) -> draw(tiles, pose, buffer, front, light));
    }

    private static void draw(List<Tile> tiles, PoseStack.Pose pose, VertexConsumer buffer,
                             float front, int light) {
        for (Tile tile : tiles) {
            float arrival = tile.distance() <= CORE ? 1.0F
                : Mth.clamp((front - tile.distance()) / RAMP, 0.0F, 1.0F);
            if (arrival <= 0.0F) {
                continue;
            }
            float heat = 1.0F - arrival;
            float size = arrival >= 1.0F ? 1.0F : 0.15F + 0.85F * arrival * arrival * (3.0F - 2.0F * arrival);
            float lift = heat * LIFT;
            int colour = heat > 0.0F ? lerpColour(tile.colour(), HOT, heat) : tile.colour();
            int lit = tile.glow() || heat > 0.25F ? LightCoordsUtil.FULL_BRIGHT : light;
            float[] c = tile.corners();
            for (int k = 0; k < 4; k++) {
                float x = tile.cx() + (c[k * 3] - tile.cx()) * size + tile.nx() * lift;
                float y = tile.cy() + (c[k * 3 + 1] - tile.cy()) * size + tile.ny() * lift;
                float z = tile.cz() + (c[k * 3 + 2] - tile.cz()) * size + tile.nz() * lift;
                buffer.addVertex(pose, x / 16.0F, y / 16.0F, z / 16.0F)
                    .setColor(colour)
                    .setUv(0.5F, 0.5F)
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(lit)
                    .setNormal(pose, tile.nx(), tile.ny(), tile.nz());
            }
        }
    }

    private static int lerpColour(int from, int to, float t) {
        int r = Math.round(Mth.lerp(t, (from >> 16) & 0xFF, (to >> 16) & 0xFF));
        int g = Math.round(Mth.lerp(t, (from >> 8) & 0xFF, (to >> 8) & 0xFF));
        int b = Math.round(Mth.lerp(t, from & 0xFF, to & 0xFF));
        return 0xFF000000 | r << 16 | g << 8 | b;
    }
}
