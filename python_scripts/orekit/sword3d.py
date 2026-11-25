"""Hand-built 3D weapon models: geometry, the sheet their faces read, and an icon.

A weapon definition names one of these with `"texture": {"model": "<name>"}`.
The generator then writes three things for it: the 3D model the hands hold, the
texture sheet that model's faces map onto, and a flat 16x16 icon for the
inventory, the ground and item frames - the same split the Jingu Bang uses,
because a sword two and a half blocks long drawn in a slot is not an icon.

Everything is built along +x - the tip at +x, the pommel at -x - and every box
is then turned 45 degrees about z round the model's centre, which lays the
sword on the diagonal a sword sprite is drawn on. That is what lets vanilla's
own handheld transforms hold it: they were written for a blade drawn corner to
corner.

The curve in the guard is a stair of small boxes, turned with everything else.

The blade is not boxes at all. It is thin plates - elements with no depth - set
at angles: four long ones with a diamond section, meeting at a ridge down each
face and at a cutting edge down each side, and four triangular facets that
close all of that to a single point. A plate can be tilted any way at all
because 26.2 lets an element carry a full x/y/z rotation rather than one turn
about one axis, which is what makes a real edge and a real point possible
instead of a stair that stops at a blunt end. A triangle is a rectangular
plate whose texture is transparent outside it - the way any cut-out shape in
a Minecraft model is drawn.
"""

import math

TURN = {"origin": [8, 8, 8], "axis": "z", "angle": 45}

# The texture sheet: 128 pixels square, so each UV unit is eight pixels. The
# point's facets are triangles cut out of their plates by this texture, and at
# four pixels a unit their slanted sides came out as a visible saw-tooth.
SHEET = 128
PX = SHEET // 16

# --- colours ---------------------------------------------------------------
BLADE_EDGE = (232, 246, 255)
BLADE_HI = (170, 214, 255)
BLADE_MID = (108, 166, 232)
BLADE_LO = (58, 108, 190)
GUARD_HI = (86, 140, 245)
GUARD_MID = (42, 95, 224)
GUARD_LO = (20, 49, 138)
GRIP = (34, 52, 98)
GRIP_WRAP = (84, 124, 204)
GEM_HI = (210, 255, 255)
GEM = (127, 243, 255)
GEM_LO = (32, 150, 190)
OUTLINE = (10, 20, 48)


def _box(frm, to, faces):
    return {"from": [round(v, 3) for v in frm], "to": [round(v, 3) for v in to],
            "rotation": dict(TURN), "faces": faces}


def _faces(uv_long, uv_top, uv_end, flip_north=True):
    """Faces for a box lying along x.

    `uv_long` maps onto the two broad sides (north and south), `uv_top` onto
    up and down, `uv_end` onto the two ends. The north side is given the long
    region flipped, so anything painted on it sits at the same end on both
    faces rather than at opposite ends.
    """
    u0, v0, u1, v1 = uv_long
    north = [u1, v0, u0, v1] if flip_north else [u0, v0, u1, v1]
    return {
        "south": {"uv": [u0, v0, u1, v1], "texture": "#sheet"},
        "north": {"uv": north, "texture": "#sheet"},
        "up": {"uv": list(uv_top), "texture": "#sheet"},
        "down": {"uv": list(uv_top), "texture": "#sheet"},
        "east": {"uv": list(uv_end), "texture": "#sheet"},
        "west": {"uv": list(uv_end), "texture": "#sheet"},
    }


def _region(x, y, w, h):
    return [round(x, 3), round(y, 3), round(x + w, 3), round(y + h, 3)]


# ---- the wave sword ---------------------------------------------------------
#
# Laid out so the middle of the grip falls where a sword sprite's hand is -
# a third of the way up its diagonal - and the whole of it fits the -16..32 a
# model's boxes are confined to.

GRIP_X = (-2.4, 5.6)
POMMEL_X = (-5.4, -2.4)
CAP_X = (-6.4, -5.4)
COLLAR_X = (5.6, 7.6)

# Where the gem's faces read from: a free corner of the sheet with room for its
# widest face. It used to sit against the right edge, where that face ran off
# the sheet and the whole model failed to load.
GEM_AT = (13.6, 4.0)
# The blade, as the plates of a diamond section closing to a point.
BLADE_ROOT = 6.6        # inside the collar, so the join never shows
BLADE_SHOULDER = 25.0   # where the edges turn in towards the point
BLADE_APEX = 32.0       # the point, as far out as a model may reach
BLADE_HALF_WIDTH = 1.9  # centre line to cutting edge
BLADE_RIDGE = 0.6       # centre line to the ridge down each face

# Where the plates read the sheet from: the four long faces share one patch,
# and the four point facets another.
BODY_PATCH = (0.0, 0.0, 15.0, 2.0)
TIP_AT = (0.0, 2.5)

# One arm of the guard, from the collar outward: y from the centre line, and
# how far towards the tip each step has come. The other arm is its mirror.
GUARD_STEPS = (   # y from, y to, x from, x to, half thickness
    (2.5, 4.0, 5.8, 7.6, 1.1),
    (4.0, 5.3, 6.3, 8.1, 1.0),
    (5.3, 6.4, 7.0, 8.8, 0.9),
    (6.4, 7.3, 7.9, 9.6, 0.8),
    (7.0, 7.9, 8.9, 10.3, 0.7),            # the curl at the tip
)


def wave_sword_elements():
    els = []
    # pommel cap - the gem - and the pommel
    els.append(_box((CAP_X[0], 7.2, 7.2), (CAP_X[1], 8.8, 8.8),
                    _faces(_region(*GEM_AT, 1.0, 1.6), _region(*GEM_AT, 1.0, 1.6),
                           _region(*GEM_AT, 1.6, 1.6), flip_north=False)))
    els.append(_box((POMMEL_X[0], 6.5, 6.5), (POMMEL_X[1], 9.5, 9.5),
                    _faces(_region(12.0, 12.0, 3.0, 3.0), _region(12.0, 12.0, 3.0, 3.0),
                           _region(12.0, 12.0, 3.0, 3.0), flip_north=False)))
    # the grip
    L = GRIP_X[1] - GRIP_X[0]
    els.append(_box((GRIP_X[0], 7.1, 7.1), (GRIP_X[1], 8.9, 8.9),
                    _faces(_region(6.0, 10.0, L, 1.8), _region(6.0, 10.0, L, 1.8),
                           _region(6.0, 10.0, 1.8, 1.8), flip_north=False)))
    # the collar at the heart of the guard
    els.append(_box((COLLAR_X[0], 5.5, 6.6), (COLLAR_X[1], 10.5, 9.4),
                    _faces(_region(0.0, 10.0, 2.0, 5.0), _region(0.0, 15.0, 2.0, 1.0),
                           _region(2.5, 10.0, 2.8, 5.0))))
    # the guard's two arms, stepping forward as they go out
    for y0, y1, x0, x1, t in GUARD_STEPS:
        for sign in (1, -1):
            lo, hi = sorted((8 + sign * y0, 8 + sign * y1))
            # a plain patch of guard blue
            els.append(_box((x0, lo, 8 - t), (x1, hi, 8 + t),
                            _faces(_region(2.5, 10.0, x1 - x0, hi - lo),
                                   _region(2.5, 10.0, x1 - x0, 2 * t),
                                   _region(2.5, 10.0, 2 * t, hi - lo))))
    # the blade: four long plates and four point facets
    L, h, cu = _tip_triangle()
    tip_uv = _region(TIP_AT[0], TIP_AT[1], L, h)
    for side in (1, -1):              # the edge on +y, then on -y
        for face in (1, -1):          # the front of the blade, then the back
            ridge_root = (BLADE_ROOT, 8.0, 8.0 + face * BLADE_RIDGE)
            to_edge = (0.0, side * BLADE_HALF_WIDTH, -face * BLADE_RIDGE)
            els.append(_sheet(ridge_root, (BLADE_SHOULDER - BLADE_ROOT, 0.0, 0.0),
                              to_edge, list(BODY_PATCH)))
            a, b, c = _tip_points(side, face)
            u = _unit(_sub(b, a))
            towards = _sub(c, a)
            perp = _sub(towards, _scale(u, _dot(towards, u)))
            els.append(_sheet(a, _sub(b, a), perp, tip_uv))
    return els


# ---- plates at any angle ---------------------------------------------------------

def _sub(a, b):
    return (a[0] - b[0], a[1] - b[1], a[2] - b[2])


def _scale(a, k):
    return (a[0] * k, a[1] * k, a[2] * k)


def _dot(a, b):
    return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]


def _cross(a, b):
    return (a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2],
            a[0] * b[1] - a[1] * b[0])


def _length(a):
    return math.sqrt(_dot(a, a))


def _unit(a):
    return _scale(a, 1.0 / _length(a))


def _mat_mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)]
            for i in range(3)]


def _tip_points(side, face):
    """One point facet's corners: where the ridge reaches the shoulder, where
    the edge does, and the point itself."""
    return ((BLADE_SHOULDER, 8.0, 8.0 + face * BLADE_RIDGE),
            (BLADE_SHOULDER, 8.0 + side * BLADE_HALF_WIDTH, 8.0),
            (BLADE_APEX, 8.0, 8.0))


def _tip_triangle():
    """The facet in its own plate's axes, the same for all four by symmetry:
    the base along x, and where the point sits over it."""
    a, b, c = _tip_points(1, 1)
    u = _unit(_sub(b, a))
    towards = _sub(c, a)
    cu = _dot(towards, u)
    h = _length(_sub(towards, _scale(u, cu)))
    return _length(_sub(b, a)), h, cu


def _sheet(corner, along, across, uv):
    """A plate with no depth: the rectangle at `corner` spanned by the two
    edges `along` and `across`, which must be square to each other.

    The element is built flat in its own axes and handed one rotation - the
    plate's own tilt with the sword's 45 degree turn laid over it, as a single
    x/y/z rotation about the model's centre - and its box is placed where that
    rotation will carry it onto the rectangle. Both broad faces are drawn, so
    it can be seen from either side.
    """
    lu, lv = _length(along), _length(across)
    U, V = _unit(along), _unit(across)
    if abs(_dot(U, V)) > 1e-6:
        raise ValueError("a plate's two edges must be square to each other")
    N = _cross(U, V)
    local = [[U[0], V[0], N[0]], [U[1], V[1], N[1]], [U[2], V[2], N[2]]]
    c45 = math.cos(math.radians(45)), math.sin(math.radians(45))
    turn = [[c45[0], -c45[1], 0.0], [c45[1], c45[0], 0.0], [0.0, 0.0, 1.0]]
    total = _mat_mul(turn, local)
    # total = Rz(z) Ry(y) Rx(x), which is how the game builds an x/y/z rotation
    ry = math.asin(max(-1.0, min(1.0, -total[2][0])))
    rx = math.atan2(total[2][1], total[2][2])
    rz = math.atan2(total[1][0], total[0][0])
    offset = _sub(corner, (8.0, 8.0, 8.0))
    frm = tuple(8.0 + sum(local[k][i] * offset[k] for k in range(3)) for i in range(3))
    to = (frm[0] + lu, frm[1] + lv, frm[2])
    for v in frm + to:
        if not -16.0 <= v <= 32.0:
            raise ValueError("a plate's box falls outside -16..32: %r %r" % (frm, to))
    u0, v0, u1, v1 = uv
    return {
        "from": [round(v, 4) for v in frm], "to": [round(v, 4) for v in to],
        "rotation": {"origin": [8, 8, 8], "x": round(math.degrees(rx), 4),
                     "y": round(math.degrees(ry), 4), "z": round(math.degrees(rz), 4)},
        "faces": {
            "south": {"uv": [u0, v0, u1, v1], "texture": "#sheet"},
            # flipped, so a texel sits at the same corner of the plate from
            # either side - which is what keeps the point's cut-out a point
            "north": {"uv": [u1, v0, u0, v1], "texture": "#sheet"},
        },
    }


# ---- the sheet ----------------------------------------------------------------

def _blend(a, b, t):
    t = max(0.0, min(1.0, t))
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(3))


def _blade_fade(to_ridge):
    """The blade's one colour ramp: white at the cutting edge (0), blue at
    the ridge (1), eased so the white holds a little along the edge before it
    gives way. The long faces and the point's facets both read it, so the fade
    runs unbroken from the root of the blade into the point."""
    t = max(0.0, min(1.0, to_ridge))
    t = t * t * (3.0 - 2.0 * t)
    return _blend(BLADE_EDGE, BLADE_MID, t)


def wave_sword_sheet():
    px = [[(0, 0, 0, 0) for _ in range(SHEET)] for _ in range(SHEET)]

    def put(x, y, c):
        if 0 <= x < SHEET and 0 <= y < SHEET:
            px[y][x] = (c[0], c[1], c[2], 255)

    # The long faces: one smooth fade, white at the cutting edge (the top row
    # of the patch) to blue at the ridge (the bottom), and nothing else - no
    # grain along the blade, which read as stripes.
    bu, bv, bu1, bv1 = BODY_PATCH
    W, H = int(round((bu1 - bu) * PX)), int(round((bv1 - bv) * PX))
    for j in range(H):
        c = _blade_fade((j + 0.5) / H)                         # 0 edge, 1 ridge
        for i in range(W):
            put(int(bu * PX) + i, int(bv * PX) + j, c)

    # The point's facets: the triangle drawn, everything else left clear so
    # the plate is cut to it. The edge side runs bright into the point.
    L, h, cu = _tip_triangle()
    tu, tv = int(TIP_AT[0] * PX), int(TIP_AT[1] * PX)
    TW, TH = int(math.ceil(L * PX)), int(math.ceil(h * PX))
    for j in range(TH):
        y = h - (j + 0.5) / PX                 # the plate's own axes: y up from the base
        for i in range(TW):
            x = (i + 0.5) / PX
            # inside the triangle base (0,0)-(L,0), point (cu,h)?
            if y < 0 or y > h:
                continue
            left = cu * y / h                  # the ridge side, from (0,0) to the point
            right = L + (cu - L) * y / h       # the edge side, from (L,0) to the point
            if not left <= x <= right:
                continue
            # how far across the facet from its edge side to its ridge side
            across = (right - x) / max(1e-6, right - left)
            put(tu + i, tv + j, _blade_fade(across))
    # the guard: deep blue, bevelled light along its upper edge
    for j in range(int(10 * PX), int(16 * PX)):
        for i in range(0, int(5.5 * PX)):
            t = (j - 10 * PX) / (6.0 * PX)
            c = _blend(GUARD_HI, GUARD_LO, t)
            if (j - 10 * PX) % 5 == 0:
                c = _blend(c, GUARD_HI, 0.6)
            put(i, j, c)
    # the grip: navy, wrapped on the diagonal
    for j in range(int(10 * PX), int(11.8 * PX)):
        for i in range(int(6 * PX), int(14 * PX)):
            put(i, j, GRIP_WRAP if (i + j) % 6 < 2 else GRIP)
    # the pommel: guard blue; the cap: a faceted gem
    for j in range(int(12 * PX), int(15 * PX)):
        for i in range(int(12 * PX), int(15 * PX)):
            put(i, j, _blend(GUARD_HI, GUARD_LO, (j - 12 * PX) / (3.0 * PX)))
    gu, gv = int(GEM_AT[0] * PX), int(GEM_AT[1] * PX)
    for j in range(gv, gv + int(1.6 * PX) + 1):
        for i in range(gu, gu + int(1.6 * PX) + 1):
            d = abs(i - (gu + 0.8 * PX)) + abs(j - (gv + 0.8 * PX))
            put(i, j, GEM_HI if d < 1.5 else (GEM if d < 3.5 else GEM_LO))
    return [[tuple(p) for p in row] for row in px]


# ---- the icon -------------------------------------------------------------------

def wave_sword_icon():
    """16x16, the sword on the diagonal: blade, crescent guard, grip, gem."""
    img = [[None] * 16 for _ in range(16)]

    def put(x, y, c):
        img[y][x] = c

    put(14, 1, BLADE_EDGE)
    for i in range(8):                     # the blade, tip to guard
        x, y = 13 - i, 2 + i
        put(x, y, BLADE_HI)
        put(x + 1, y, BLADE_EDGE)
        put(x, y + 1, BLADE_LO)
    for x, y in ((5, 10), (6, 10), (5, 9)):
        put(x, y, GUARD_MID)               # the collar
    for x, y in ((5, 11), (6, 12), (7, 12), (8, 11)):
        put(x, y, GUARD_MID)               # one arm, curling towards the tip
    for x, y in ((4, 10), (3, 9), (3, 8), (4, 7)):
        put(x, y, GUARD_MID)               # the other, its mirror across the blade
    put(8, 11, GUARD_HI)
    put(4, 7, GUARD_HI)
    put(4, 11, GRIP)
    put(3, 12, GRIP_WRAP)
    put(2, 13, GUARD_LO)                   # pommel
    put(1, 14, GEM)                        # and its gem
    # a dark outline, so the shape holds against any slot background
    out = [[None] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            if img[y][x] is not None:
                out[y][x] = img[y][x]
                continue
            if any(0 <= x + dx < 16 and 0 <= y + dy < 16 and img[y + dy][x + dx] is not None
                   for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1))):
                out[y][x] = OUTLINE
    return [[(c[0], c[1], c[2], 255) if c is not None else (0, 0, 0, 0) for c in row]
            for row in out]


def check_uvs(elements, where):
    """Every face must read from inside the sheet.

    A face whose window runs past 0..16 does not draw oddly - the game refuses
    to load the whole model ("Cannot compute translucency out of bounds") and
    the item shows as the missing-model cube in every hand. Caught here, it is
    a failed build instead.
    """
    for n, el in enumerate(elements):
        for side, face in el["faces"].items():
            if any(v < 0 or v > 16 for v in face["uv"]):
                raise ValueError("%s: element %d's %s face reads %s, outside the "
                                 "sheet's 0..16" % (where, n, side, face["uv"]))


MODELS = {
    "wave_sword": {
        "elements": wave_sword_elements,
        "sheet": wave_sword_sheet,
        "icon": wave_sword_icon,
    },
}


def names():
    return sorted(MODELS)
