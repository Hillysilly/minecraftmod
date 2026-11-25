"""Paint the transformation aura: 8 frames of a flame silhouette, white on clear.

Usage: python paint_transformation_aura.py [preview.png]

Writes minecraftMod/.../textures/entity/transformation_aura.png, drawn by
client/TransformationClient, the four forms' effect icons in
textures/mob_effect/, and the Enhanced Glowstone item (vanilla's glowstone
dust, brightened, with a diamond on each side as in its recipe). The preview,
if asked for, is the sheet in gold over a dark sky with a player-sized block
where the player stands.

Brightness is the colour (the aura is drawn additively, so rgb is how much
light it adds); alpha only marks where there is flame at all, for the
pipeline's 0.1 cutout. Each frame is 32x64, the sheet 256x64. The frames
loop: every moving term turns a whole number of times over the 8 frames.
"""
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
OUT = os.path.join(HERE, "..", "minecraftMod", "src", "main", "resources", "assets",
                   "hillysillymod", "textures", "entity", "transformation_aura.png")
from orekit.png import encode_png, upscale  # noqa: E402
from orekit.vanilla import VanillaAssets  # noqa: E402

ITEM_OUT = os.path.join(os.path.dirname(OUT), "..", "item", "enhanced_glowstone.png")

W, H, N = 32, 64, 8
TAU = math.tau


def envelope(y):
    """Half-width of the body of the flame at height y (0 feet, 1 top).
    The body ends at 0.6; everything above that is tongues."""
    if y < 0.28:
        return 0.42 + 0.53 * math.sin(y / 0.28 * math.pi / 2) ** 0.7
    t = min(1.0, (y - 0.28) / 0.32)
    return 0.95 * max(0.0, 1.0 - t * t) ** 0.45


# centre, sway, reach, how many sways per loop
TONGUES = ((-0.6, 0.06, 0.9, 1), (-0.3, 0.08, 1.3, 2), (0.02, 0.07, 1.65, 1),
           (0.32, 0.08, 1.35, 2), (0.62, 0.06, 0.95, 1))


def tongues(x, k):
    """How far up the flame licks at x on frame k, as a stretch of the upper body."""
    p = k / N
    total = 0.0
    for centre, sway, reach, turns in TONGUES:
        c = centre + sway * math.sin(TAU * (p * turns + centre))
        h = reach * (0.7 + 0.3 * math.sin(TAU * (p * 2 + centre * 1.7)))
        total = max(total, h * math.exp(-((x - c) / 0.17) ** 2))
    return total


def inside(x, y, k):
    """Positive inside the flame, roughly in units of half-widths."""
    p = k / N
    if y > 0.3:
        y = 0.3 + (y - 0.3) / (1.0 + tongues(x, k))
    wobble = 1.0 + 0.07 * math.sin(TAU * (y * 2.5 - p * 2) + x * 2)         + 0.04 * math.sin(TAU * (y * 4.0 - p * 3) - x * 3)
    w = envelope(y) * wobble
    if w <= 0.0:
        return -1.0
    return 1.0 - abs(x) / w


def streaks(x, y, k):
    """Bright flames running up the inside, 0..1: vertical, rising with time."""
    p = k / N
    bend = 0.35 * math.sin(TAU * (y * 1.5 - p))
    lines = 0.5 + 0.5 * math.sin((x + bend) * 13.0)
    pulse = 0.6 + 0.4 * math.sin(TAU * (y * 2.0 - p * 2) + x * 4)
    return (lines ** 3) * pulse


def frame(k):
    rows = []
    for j in range(H):
        y = 1.0 - (j + 0.5) / H
        row = []
        for i in range(W):
            x = ((i + 0.5) / W) * 2.0 - 1.0
            d = inside(x, y, k)
            if d < 0.0:
                # a thin glow just outside the edge
                b = max(0.0, 1.0 + d / 0.12) * 0.35
            else:
                rim = math.exp(-d / 0.16)                 # bright edge
                body = 0.18 + 0.32 * streaks(x, y, k)      # dim, moving inside
                b = max(rim, body)
                # the flame fades out towards the feet
                b *= min(1.0, 0.35 + y * 2.0)
            v = max(0, min(255, int(b * 255)))
            row.append((v, v, v, 255 if v > 30 else 0))
        rows.append(row)
    return rows


# Each form's effect icon: the same flame, small, in its colours (edge, centre)
# - as in Transformation.Form - with a dark outline. Super Saiyan 2 is nearly
# Super Saiyan's gold, so it carries an electric-blue bolt to tell the two apart.
ICONS = (("super_saiyan", 0xFFB300, 0xFFE680), ("super_saiyan_2", 0xFFC81E, 0xFFF2A0),
         ("super_saiyan_blue", 0x1E90FF, 0x8FE3FF), ("ultra_instinct", 0x8FA0E8, 0xFFFFFF))
BOLT = ((10, 4), (9, 5), (9, 6), (8, 7), (9, 7), (10, 7), (9, 8), (8, 9), (8, 10), (7, 11))


def rgb(c):
    return ((c >> 16) & 255, (c >> 8) & 255, c & 255)


def icon(edge, centre, bolt):
    size = 18
    depth = [[-1.0] * size for _ in range(size)]
    for j in range(1, size - 1):
        for i in range(1, size - 1):
            x = ((i + 0.5) / size) * 2.7 - 1.35
            y = 1.0 - (j - 0.5) / (size - 2)
            depth[j][i] = inside(x, y, 0)
    edge, centre = rgb(edge), rgb(centre)
    rows = []
    for j in range(size):
        row = []
        for i in range(size):
            d = depth[j][i]
            if d >= 0.0:
                t = min(1.0, d * 1.6)
                row.append(tuple(int(edge[c] + (centre[c] - edge[c]) * t) for c in range(3)) + (255,))
            elif any(0 <= j + dj < size and 0 <= i + di < size and depth[j + dj][i + di] >= 0.0
                     for dj, di in ((0, 1), (0, -1), (1, 0), (-1, 0))):
                row.append(tuple(int(edge[c] * 0.3) for c in range(3)) + (255,))
            else:
                row.append((0, 0, 0, 0))
        rows.append(row)
    if bolt:
        for i, j in BOLT:
            rows[j][i] = (90, 200, 255, 255)
    return rows


# Enhanced Glowstone: a small plus-shaped gem on each side, centre light and
# arms mid, and a few glints inside the mound. (column, row) of each gem's centre.
GEMS = ((7, 1), (8, 14), (1, 9), (14, 9))
GLINTS = ((6, 6), (9, 8), (5, 10), (10, 11))


def enhanced_glowstone():
    assets = VanillaAssets.locate(os.path.join(HERE, "..", "minecraftMod"))
    _, _, dust = assets.item("glowstone_dust")
    _, _, diamond = assets.item("diamond")
    # the diamond's own palette, darkest to lightest, from its opaque pixels
    shades = sorted({p[:3] for row in diamond for p in row if p[3]}, key=sum)
    mid, light = shades[len(shades) * 2 // 3], shades[-1]
    rows = []
    for row in dust:
        out = []
        for r, g, b, a in row:
            if a:
                # a little brighter and whiter: charged
                r, g, b = (min(255, int(c + (255 - c) * 0.2)) for c in (r, g, b))
            out.append((r, g, b, a))
        rows.append(out)
    for x, y in GLINTS:
        if rows[y][x][3]:
            rows[y][x] = light + (255,)
    for x, y in GEMS:
        for dx, dy in ((0, -1), (-1, 0), (1, 0), (0, 1)):
            rows[y + dy][x + dx] = mid + (255,)
        rows[y][x] = light + (255,)
    return rows


def main():
    with open(ITEM_OUT, "wb") as f:
        f.write(encode_png(enhanced_glowstone()))
    print("wrote", os.path.normpath(ITEM_OUT))
    frames = [frame(k) for k in range(N)]
    sheet = [sum((frames[k][j] for k in range(N)), []) for j in range(H)]
    with open(OUT, "wb") as f:
        f.write(encode_png(sheet))
    print("wrote", os.path.normpath(OUT))
    icons = os.path.join(os.path.dirname(OUT), "..", "mob_effect")
    for name, edge, centre in ICONS:
        path = os.path.normpath(os.path.join(icons, name + ".png"))
        with open(path, "wb") as f:
            f.write(encode_png(icon(edge, centre, name == "super_saiyan_2")))
        print("wrote", path)
    if len(sys.argv) < 2:
        return
    # preview: gold over a dark sky, a player-sized grey block in the middle
    tint = (255, 190, 40)
    prev = []
    for j in range(H):
        row = []
        for i in range(W * N):
            px = sheet[j][i]
            fx = (i % W)
            body = 13 <= fx <= 18 and 26 <= j <= 61  # a player, at the in-game scale
            base = (70, 70, 80) if body else (15, 18, 30)
            a = px[0] / 255 if px[3] else 0.0
            row.append(tuple(min(255, int(base[c] + tint[c] * a)) for c in range(3)) + (255,))
        prev.append(row)
    with open(sys.argv[1], "wb") as f:
        f.write(encode_png(upscale(prev, 4)))
    # the icons side by side, on the inventory's grey
    strip = [sum(([px if px[3] else (198, 198, 198, 255) for px in row]
                  for row in rows), []) for rows in zip(*[icon(e, c, n == "super_saiyan_2")
                                                          for n, e, c in ICONS])]
    with open(os.path.splitext(sys.argv[1])[0] + "_icons.png", "wb") as f:
        f.write(encode_png(upscale(strip, 8)))
    # the item beside vanilla's glowstone dust, on the inventory's grey
    _, _, dust = VanillaAssets.locate(os.path.join(HERE, "..", "minecraftMod")).item("glowstone_dust")
    pair = [[px if px[3] else (139, 139, 139, 255) for px in a + b]
            for a, b in zip(dust, enhanced_glowstone())]
    with open(os.path.splitext(sys.argv[1])[0] + "_item.png", "wb") as f:
        f.write(encode_png(upscale(pair, 12)))


main()
