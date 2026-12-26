"""Rasterise BoneSwimmerModel to a PNG so the shape can be looked at.

The model only exists inside a running client, and a client screenshot is not
something this session can take. Everything about this change is visual - is
the cage actually see-through, does the skull read as a skull - so the geometry
is rebuilt here from the same numbers and drawn directly.

This duplicates the Java, which is the cost of being able to see it at all. It
is a preview, not a test: it proves the boxes are where the arithmetic puts
them, not that Minecraft agrees.
"""
import io
import math
import sys

sys.path.insert(0, "C:/Users/AlbertHan/oneDriveCopy/Documents/Projects/python_scripts")
from orekit.png import encode_png

W, H = 380, 340
BG = (24, 30, 38, 255)
BONE = (214, 207, 186)
DARKB = (46, 44, 38)


def rot(rx, ry, rz):
    """MC composes Z, then Y, then X - ModelPart.translateAndRotate."""
    cx, sx = math.cos(rx), math.sin(rx)
    cy, sy = math.cos(ry), math.sin(ry)
    cz, sz = math.cos(rz), math.sin(rz)
    rxm = [[1, 0, 0], [0, cx, -sx], [0, sx, cx]]
    rym = [[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]]
    rzm = [[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]]
    return mul(rzm, mul(rym, rxm))


def mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)]
            for i in range(3)]


def apply(m, v):
    return tuple(sum(m[i][k] * v[k] for k in range(3)) for i in range(3))


class Part(object):
    def __init__(self, parent, pivot, rotation=(0, 0, 0)):
        self.cubes = []
        r = rot(*rotation)
        if parent is None:
            self.m, self.o = r, list(pivot)
        else:
            self.m = mul(parent.m, r)
            self.o = [parent.o[i] + apply(parent.m, pivot)[i] for i in range(3)]

    def box(self, x, y, z, w, h, d, colour=BONE):
        self.cubes.append((x, y, z, w, h, d, colour))
        return self

    def faces(self, out):
        for (x, y, z, w, h, d, colour) in self.cubes:
            c = [(x, y, z), (x + w, y, z), (x + w, y + h, z), (x, y + h, z),
                 (x, y, z + d), (x + w, y, z + d), (x + w, y + h, z + d),
                 (x, y + h, z + d)]
            c = [tuple(self.o[i] + apply(self.m, p)[i] for i in range(3))
                 for p in c]
            for quad in ((0, 1, 2, 3), (5, 4, 7, 6), (4, 0, 3, 7),
                         (1, 5, 6, 2), (4, 5, 1, 0), (3, 2, 6, 7)):
                out.append(([c[i] for i in quad], colour))


def build(ribs, spacing, g, spine, head, jaw_open=0.24, tail_swing=0.28):
    g, spine, head = float(g), float(spine), float(head)
    bone = max(1.0, g * 0.09)
    rail = max(0.6, bone * 0.42)
    hh = head / 2.0
    CAGE, REACH = 0.85, 1.85
    sweep = math.radians(160.0)
    segs = 4
    b = CAGE * g / (1.0 - math.cos(sweep))
    parts = []

    body = Part(None, (0.0, 23.0 - CAGE * g,
                       (REACH * head - spine * 1.6) / 2.0))
    body.box(-bone / 2, -bone / 2, 0, bone, bone, spine)
    parts.append(body)

    skull = Part(body, (0.0, CAGE * g * 0.45, 0.0))
    skull.box(-hh, -hh, -head * 0.85, head, head, head * 0.85)
    skull.box(-head * 0.225, -head * 0.28, -head * REACH,
              head * 0.45, head * 0.45, head)
    parts.append(skull)

    for side in (-1, 1):
        horn = Part(skull, (side * hh * 0.6, -hh * 0.85, -head * 0.55),
                    (0.55, side * 0.35, 0.0))
        horn.box(-bone / 4, -bone / 4, 0, bone / 2, bone / 2, head * 0.9)
        parts.append(horn)

        sock = Part(skull, (side * (hh - bone * 0.35), -hh * 0.35, -head * 0.62))
        sock.box(-bone / 2, -bone / 2, -bone / 2, bone, bone, bone / 2, DARKB)
        parts.append(sock)

    jaw = Part(skull, (0.0, hh * 0.5, 0.0), (jaw_open, 0.0, 0.0))
    jaw.box(-head * 0.225, 0.0, -head * 1.7, head * 0.45, head * 0.12, head * 1.7)
    parts.append(jaw)

    for i in range(ribs):
        rib = Part(body, (0.0, 0.0, spacing * (i + 1)))
        for side in (-1, 1):
            px = py = 0.0
            for sgm in range(segs):
                t = sweep * (sgm + 1) / segs
                nx = side * (g / 2.0) * math.sin(t)
                ny = b * (1.0 - math.cos(t))
                dx, dy = nx - px, ny - py
                ln = math.hypot(dx, dy)
                seg = Part(rib, (px, py, 0.0), (0.0, 0.0, math.atan2(-dx, dy)))
                seg.box(-rail / 2, 0.0, -rail / 2, rail, ln, rail)
                parts.append(seg)
                px, py = nx, ny
        rib.box(-rail / 2, -bone / 2 - g * 0.12, -rail / 2, rail, g * 0.12, rail)
        parts.append(rib)

    tail = Part(body, (0.0, 0.0, spine), (0.0, tail_swing, 0.0))
    tail.box(-bone / 2, -bone / 2, 0, bone, bone, spine * 0.38)
    parts.append(tail)

    fluke = Part(tail, (0.0, 0.0, spine * 0.38), (0.0, tail_swing * 1.4, 0.0))
    fluke.box(-rail / 2, -g * 0.08, 0, rail, g * 0.5, spine * 0.22)
    parts.append(fluke)

    out = []
    for prt in parts:
        prt.faces(out)
    return out


def render(faces, yaw, pitch, label):
    """Painter's algorithm. Flat boxes, so per-face depth sorting is enough."""
    cy, sy = math.cos(yaw), math.sin(yaw)
    cp, sp = math.cos(pitch), math.sin(pitch)

    def project(p):
        x, y, z = p[0], -p[1], p[2]          # model space has +y down
        x1, z1 = x * cy + z * sy, -x * sy + z * cy
        y2, dep = y * cp - z1 * sp, y * sp + z1 * cp
        return x1, -y2, dep

    proj = [([project(v) for v in quad], colour) for quad, colour in faces]
    xs = [v[0] for q, _ in proj for v in q]
    ys = [v[1] for q, _ in proj for v in q]
    scale = min((W - 24) / (max(xs) - min(xs)), (H - 34) / (max(ys) - min(ys)))
    ox = (W - (max(xs) + min(xs)) * scale) / 2.0
    oy = (H - 10 - (max(ys) + min(ys)) * scale) / 2.0

    px = [[BG for _ in range(W)] for _ in range(H)]
    zbuf = [[1e9] * W for _ in range(H)]

    # A face's brightness is its normal against a fixed light. The first cut
    # at this multiplied by two expressions that were constant, so every face
    # came out the same colour and the render said nothing about the shape.
    light = (-0.42, -0.72, -0.55)
    ln = math.sqrt(sum(c * c for c in light))
    light = tuple(c / ln for c in light)

    for quad, colour in sorted(proj, key=lambda q: -sum(v[2] for v in q[0])):
        pts = [(v[0] * scale + ox, v[1] * scale + oy) for v in quad]
        depth = sum(v[2] for v in quad) / 4.0
        a = tuple(quad[1][i] - quad[0][i] for i in range(3))
        b = tuple(quad[2][i] - quad[0][i] for i in range(3))
        n = (a[1] * b[2] - a[2] * b[1],
             a[2] * b[0] - a[0] * b[2],
             a[0] * b[1] - a[1] * b[0])
        nl = math.sqrt(sum(c * c for c in n)) or 1.0
        n = tuple(c / nl for c in n)
        if n[2] > 0:                        # orient toward the camera
            n = tuple(-c for c in n)
        lit = 0.42 + 0.58 * max(0.0, sum(n[i] * light[i] for i in range(3)))
        col = tuple(min(255, int(c * lit)) for c in colour) + (255,)
        fill(px, zbuf, pts, depth, col)

    return px


def fill(px, zbuf, pts, depth, col):
    ymin = max(0, int(math.floor(min(p[1] for p in pts))))
    ymax = min(H - 1, int(math.ceil(max(p[1] for p in pts))))
    for y in range(ymin, ymax + 1):
        sy_ = y + 0.5
        xs = []
        for i in range(len(pts)):
            x0, y0 = pts[i]
            x1, y1 = pts[(i + 1) % len(pts)]
            if (y0 <= sy_ < y1) or (y1 <= sy_ < y0):
                xs.append(x0 + (sy_ - y0) * (x1 - x0) / (y1 - y0))
        if len(xs) < 2:
            continue
        xs.sort()
        for a, b in zip(xs[::2], xs[1::2]):
            for x in range(max(0, int(math.floor(a))),
                           min(W - 1, int(math.ceil(b))) + 1):
                if depth < zbuf[y][x]:
                    zbuf[y][x] = depth
                    px[y][x] = col


def join(panels):
    return [sum((p[y] for p in panels), []) for y in range(H)]


MOBS = [("fish", 4, 2.0, 3.0, 10.5, 3.0),
        ("shark", 7, 3.4, 24.0, 27.5, 10.8),
        ("whale", 8, 5.4, 48.0, 45.0, 21.6)]

for name, yaw, pitch in (("threequarter", 0.62, 0.42), ("side", 1.5708, 0.06)):
    panels = []
    for label, ribs, spacing, g, spine, head in MOBS:
        panels.append(render(build(ribs, spacing, g, spine, head),
                             yaw, pitch, label))
    out = "C:/Users/AlbertHan/.claude/jobs/6b0ab7f2/tmp/bones_%s.png" % name
    io.open(out, "wb").write(encode_png(join(panels)))
    print("wrote %s" % out)
