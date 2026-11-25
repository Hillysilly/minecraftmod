"""Tungsten-titanium plate: a worn armour set with a shape of its own.

Vanilla armour is the player's own boxes blown up by half a pixel or a pixel,
so every set is the same silhouette in a different paint. This one is built
out of extra boxes as well: a helmet with a crest, a brow and cheek guards;
a breastplate standing proud of a bigger chest, with a collar; pauldrons much
wider than the arm, tilted down over it, with a ridge along the top; knee cops,
thigh plates and toe caps.

The shape and the paint are written here together, because they have to agree
to the pixel. A box's faces are laid out on the sheet by where the box sits on
it, and the painter needs to know which face is which. So this module owns
both halves. The generator writes the shape out as JSON, which the mod builds
the model from (PlateArmorModel), and the sheet as the texture. The two cannot
drift apart, because there is only one of each.

The metals: tungsten, dark and a little warm, is the body of the suit;
titanium, bright and cool, is the plate laid over it. Titanium heated in air
turns blue - anodised - which is where the crest and the ridges get theirs.

Coordinates are a humanoid model's: pixels, y pointing *down*, the front of
the body facing -z. Each part's boxes are in that part's own space, around the
pivot vanilla gives it (see PIVOTS).
"""

import math

from . import recolor


class PlateArmorError(Exception):
    pass


SET = "tungsten_titanium"
# What the pieces are called in game. The ids stay tungsten_titanium_*, so
# nothing already made goes missing when the name changes.
DISPLAY = "Mechanical"
# the two ingots, either of which mends it
METALS = ("tungsten", "titanium")

# Where vanilla hangs each part of a humanoid, and so where ours hang too - the
# game animates the parts by these pivots, so the armour has to share them.
PIVOTS = {
    "head": (0.0, 0.0, 0.0),
    "body": (0.0, 0.0, 0.0),
    "right_arm": (-5.0, 2.0, 0.0),
    "left_arm": (5.0, 2.0, 0.0),
    "right_leg": (-1.9, 12.0, 0.0),
    "left_leg": (1.9, 12.0, 0.0),
}

# Vanilla's two armour thicknesses: the outer suit, and the leggings under it.
OUTER = 1.0
INNER = 0.5

TUNGSTEN = {"shadow": (15, 16, 19), "base": (44, 47, 52), "highlight": (98, 103, 112)}
TITANIUM = {"shadow": (46, 51, 58), "base": (94, 101, 110), "highlight": (156, 164, 175)}
ANODISED = {"shadow": (34, 30, 86), "base": (72, 88, 176), "highlight": (156, 176, 255)}
# The two lights. They are painted onto the sheet, and painted again onto a
# glow sheet that is blank everywhere else, which the mod draws a second time
# at full brightness - see PlateArmorGlow. The helmet's slits burn neon blue;
# the disc in the chest is violet, ringed, with a white-hot core.
NEON = (48, 196, 255)
DISC_RIM = (40, 20, 92)
DISC_RING = (160, 84, 255)
DISC_INNER = (96, 36, 210)
DISC_CORE = (240, 214, 255)

# How bright each face of a box starts, before its edges and detail.
FACE_TONE = {"top": 0.66, "front": 0.54, "side": 0.47, "back": 0.42, "bottom": 0.24}


# ---------------------------------------------------------------------------
# Shape
# ---------------------------------------------------------------------------

class Box(object):
    """One cube: position and size in its part's space, and how to paint it."""

    def __init__(self, origin, size, metal, inflate=0.0, detail=()):
        if any(int(s) != s or s <= 0 for s in size):
            # The sheet gives a face one texel per pixel of the box's size, so
            # a fractional size would smear the paint across a texel boundary.
            raise PlateArmorError("box sizes must be whole pixels: %r" % (size,))
        self.origin = tuple(float(o) for o in origin)
        self.size = tuple(int(s) for s in size)
        self.metal = metal
        self.inflate = inflate
        self.detail = tuple(detail)
        self.uv = None
        # Lit from inside, in an item model - where there is no glow sheet,
        # an element can simply be told to ignore the light around it.
        self.glow = False

    def mirrored(self):
        """This box reflected across the body's middle, sharing its paint."""
        x, y, z = self.origin
        twin = Box((-(x + self.size[0]), y, z), self.size, self.metal,
                   self.inflate, self.detail)
        twin.source = self
        return twin


class Part(object):
    def __init__(self, name, boxes=(), children=(), offset=None, rotation=(0.0, 0.0, 0.0)):
        self.name = name
        self.boxes = list(boxes)
        self.children = list(children)
        self.offset = offset if offset is not None else PIVOTS.get(name, (0.0, 0.0, 0.0))
        self.rotation = rotation

    def mirrored(self, name):
        x, y, z = self.offset
        rx, ry, rz = self.rotation
        return Part(name,
                    [b.mirrored() for b in self.boxes],
                    [c.mirrored(c.name.replace("right", "left")) for c in self.children],
                    (-x, y, z), (rx, -ry, -rz))


def _helmet():
    shell = Box((-4, -8, -4), (8, 8, 8), TUNGSTEN, OUTER, ("visor", "rivets_sides"))
    crest = Box((-0.5, -10.6, -5), (1, 2, 10), ANODISED, 0.0, ("bevel",))
    brow = Box((-4.5, -6.3, -5.6), (9, 1, 1), TITANIUM, 0.25)
    cheek = Box((-5.4, -4.6, -5.3), (1, 4, 4), TITANIUM, 0.2, ("bevel",))
    return {"head": Part("head", [shell, crest, brow, cheek, cheek.mirrored()])}


def _chest():
    torso = Box((-4, 0, -2), (8, 12, 4), TUNGSTEN, OUTER, ("lames",))
    # The bigger chest: a breastplate three pixels wider than the torso and
    # standing a pixel and a half proud of it, and a back plate behind. It is
    # built as a frame - a band across the top, a band across the bottom and a
    # piece either side - around a square opening that the disc fills, so the
    # disc is flush with the plate: neither sunk into it nor standing out.
    front = -4.4
    breast = [
        Box((-5.5, 0, front), (11, 2, 2), TITANIUM, 0.0, ("bevel",)),
        Box((-5.5, 7, front), (11, 1, 2), ANODISED, 0.0, ("bevel",)),
        Box((-5.5, 2, front), (3, 5, 2), TITANIUM, 0.0, ("bevel",)),
        Box((2.5, 2, front), (3, 5, 2), TITANIUM, 0.0, ("bevel",)),
    ]
    # The glowing disc, filling the opening, its face level with the frame's.
    disc = Box((-2.5, 2, front), (5, 5, 2), TUNGSTEN, 0.0, ("disc",))
    back = Box((-4.5, 0.6, 2.6), (9, 7, 1), TITANIUM, 0.2, ("rivets",))
    collar = Box((-4.5, -1.6, -3.6), (9, 2, 7), TITANIUM, 0.2, ("bevel",))
    body = Part("body", [torso] + breast + [disc, back, collar])

    arm = Box((-3, -2, -2), (4, 12, 4), TUNGSTEN, OUTER, ("elbow",))
    vambrace = Box((-3.5, 6.5, -2.5), (5, 3, 5), TITANIUM, 0.55, ("bevel",))
    # The bigger shoulders: a pauldron seven pixels across over a four-pixel
    # arm, a second lame under it, and an anodised ridge along the top - all
    # on a child part, so the whole shoulder can tilt down off the arm.
    pauldron = Box((-5, -2.4, -4), (8, 4, 8), TITANIUM, 0.4, ("rivets", "trim"))
    lame = Box((-4.5, 1.4, -3.5), (7, 2, 7), TITANIUM, 0.35, ("bevel",))
    ridge = Box((-1.5, -3.8, -3.5), (1, 2, 7), ANODISED, 0.0, ("bevel",))
    shoulder = Part("right_pauldron", [pauldron, lame, ridge],
                    offset=(-1.0, -1.6, 0.0), rotation=(0.0, 0.0, -0.22))
    right = Part("right_arm", [arm, vambrace], [shoulder])
    return {"body": body, "right_arm": right, "left_arm": right.mirrored("left_arm")}


def _legs():
    belt = Box((-4, 9, -2), (8, 3, 4), TUNGSTEN, INNER + 0.1, ("belt",))
    buckle = Box((-1.5, 9.3, -3.4), (3, 2, 1), ANODISED, 0.1, ("bevel",))
    leg = Box((-2, 0, -2), (4, 12, 4), TUNGSTEN, INNER, ("knee_seam",))
    tasset = Box((-2.5, -0.4, -3.1), (5, 4, 1), TITANIUM, 0.1, ("trim",))
    knee = Box((-1.5, 4.8, -3.2), (3, 2, 1), TITANIUM, 0.2, ("bevel",))
    right = Part("right_leg", [leg, tasset, knee])
    return {"body": Part("body", [belt, buckle]),
            "right_leg": right, "left_leg": right.mirrored("left_leg")}


def _boots():
    boot = Box((-2, 6, -2), (4, 6, 4), TUNGSTEN, OUTER, ("bevel",))
    cuff = Box((-2.5, 5.2, -2.5), (5, 1, 5), TITANIUM, OUTER, ())
    toe = Box((-2, 10.8, -3.8), (4, 2, 2), TITANIUM, 0.2, ("bevel",))
    right = Part("right_leg", [boot, cuff, toe])
    return {"right_leg": right, "left_leg": right.mirrored("left_leg")}


# Which parts each slot wears, as vanilla's armour does: the helmet is the
# head, the chestplate the body and both arms, the leggings the body's waist
# and both legs, the boots the feet.
SLOTS = {"head": _helmet, "chest": _chest, "legs": _legs, "feet": _boots}


def build():
    """Every slot's parts, with each box given its place on the sheet."""
    slots = dict((slot, make()) for slot, make in SLOTS.items())
    width, height = _pack(slots)
    return slots, width, height


def _all_boxes(slots):
    def walk(part):
        for box in part.boxes:
            yield box
        for child in part.children:
            for box in walk(child):
                yield box
    for slot in sorted(slots):
        for name in sorted(slots[slot]):
            for box in walk(slots[slot][name]):
                yield box


def _net(box):
    """The size of the unfolded box on the sheet, vanilla's cube layout."""
    w, h, d = box.size
    return 2 * (w + d), d + h


SHEET_WIDTH = 128


def _pack(slots):
    """Shelves, tallest first. A mirrored box borrows its twin's place."""
    owners = [b for b in _all_boxes(slots) if not hasattr(b, "source")]
    order = sorted(owners, key=lambda b: (-_net(b)[1], -_net(b)[0]))
    x = y = shelf = 0
    for box in order:
        w, h = _net(box)
        if w > SHEET_WIDTH:
            raise PlateArmorError("box %r is too wide for the sheet" % (box.size,))
        if x + w > SHEET_WIDTH:
            x, y, shelf = 0, y + shelf, 0
        box.uv = (x, y)
        x += w
        shelf = max(shelf, h)
    used = y + shelf
    height = 32
    while height < used:
        height *= 2
    for box in _all_boxes(slots):
        if hasattr(box, "source"):
            box.uv = box.source.uv
    return SHEET_WIDTH, height


def to_json(slots, width, height):
    """What the mod reads to build the model - see PlateArmorModel."""
    def part(p):
        return {
            "offset": list(p.offset),
            "rotation": list(p.rotation),
            "cubes": [{
                "origin": list(b.origin),
                "size": list(b.size),
                "uv": list(b.uv),
                "inflate": b.inflate,
                "mirror": hasattr(b, "source"),
            } for b in p.boxes],
            "children": dict((c.name, part(c)) for c in p.children),
        }
    return {
        "texture_size": [width, height],
        "slots": dict((slot, dict((name, part(p)) for name, p in parts.items()))
                      for slot, parts in slots.items()),
    }


# ---------------------------------------------------------------------------
# Paint
# ---------------------------------------------------------------------------

def _noise(x, y):
    """A fixed speckle, -1 to 1, with no direction to it - grain, not stripes."""
    n = math.sin(x * 12.9898 + y * 78.233) * 43758.5453
    return (n - math.floor(n)) * 2.0 - 1.0


def _faces(box):
    """(kind, left, top, width, height) for each face's rectangle on the sheet.

    Vanilla's cube: the top of the box and its bottom side by side on the first
    row, then its right side, front, left side and back along the second, each
    drawn the right way up and as seen from outside.
    """
    u, v = box.uv
    w, h, d = box.size
    return [
        ("top", u + d, v, w, d),
        ("bottom", u + d + w, v, w, d),
        ("side", u, v + d, d, h),
        ("front", u + d, v + d, w, h),
        ("side", u + d + w, v + d, d, h),
        ("back", u + 2 * d + w, v + d, w, h),
    ]


def paint(slots, width, height):
    """The sheet, and the glow sheet: the lit pixels alone, the rest clear."""
    sheet = [[(0, 0, 0, 0)] * width for _ in range(height)]
    glow = [[(0, 0, 0, 0)] * width for _ in range(height)]
    painted = set()
    for box in _all_boxes(slots):
        if hasattr(box, "source") or id(box) in painted:
            continue
        painted.add(id(box))
        for kind, left, top, fw, fh in _faces(box):
            _paint_face(sheet, glow, box, kind, left, top, fw, fh)
    return sheet, glow


def _disc(fw, fh):
    """A round light in a square face: rim in the corners, ring, core."""
    lit = {}
    cx, cy = (fw - 1) / 2.0, (fh - 1) / 2.0
    radius = min(fw, fh) / 2.0
    for j in range(fh):
        for i in range(fw):
            r = ((i - cx) ** 2 + (j - cy) ** 2) ** 0.5 / radius
            if r > 0.95:
                continue                  # the corners: the metal rim shows
            if r < 0.3:
                lit[(i, j)] = DISC_CORE
            elif r < 0.6:
                lit[(i, j)] = DISC_INNER
            else:
                lit[(i, j)] = DISC_RING
    return lit


def _paint_face(sheet, glow, box, kind, left, top, fw, fh):
    tones = [[FACE_TONE[kind]] * fw for _ in range(fh)]

    # A bevelled plate: lit along its top and left edges, shadowed along its
    # bottom and right. Only where there is room for an edge and a middle.
    if fw >= 3 and fh >= 3:
        for i in range(fw):
            tones[0][i] += 0.2
            tones[fh - 1][i] -= 0.18
        for j in range(fh):
            tones[j][0] += 0.1
            tones[j][fw - 1] -= 0.1
    elif fh >= 2:
        for i in range(fw):
            tones[0][i] += 0.12
            tones[fh - 1][i] -= 0.1

    special = {}
    lit = {}
    detail = box.detail
    upright = kind in ("front", "back", "side")

    if "visor" in detail and kind == "front":
        # A T-visor: the eye slit across, the breathing slit down the middle,
        # and the edge of the slit catching the light above it.
        for i in range(1, fw - 1):
            lit[(i, 3)] = NEON
            tones[2][i] += 0.14
        for j in range(4, 6):
            lit[(fw // 2 - 1, j)] = NEON
            lit[(fw // 2, j)] = NEON
    if (("disc" in detail and kind == "front")
            or ("disc_faces" in detail and kind in ("front", "back"))):
        lit.update(_disc(fw, fh))
        for (i, j) in ((0, 0), (fw - 1, 0), (0, fh - 1), (fw - 1, fh - 1)):
            special[(i, j)] = DISC_RIM
    if "rivets_sides" in detail and kind == "side":
        _rivets(special, tones, fw, fh, box.metal)

    if "ridge" in detail and kind == "front":
        # The breastplate's keel, a raised line down the middle of the chest.
        mid = fw // 2
        for j in range(1, fh - 1):
            tones[j][mid - 1] += 0.24
            tones[j][mid] -= 0.16
    if "rivets" in detail and upright and fw >= 6 and fh >= 5:
        _rivets(special, tones, fw, fh, box.metal)
    if "rivets" in detail and kind == "top" and fw >= 6 and fh >= 6:
        _rivets(special, tones, fw, fh, box.metal)
    if "trim" in detail and upright and fh >= 3:
        # an anodised band along the lower edge
        for i in range(fw):
            t = 0.55 + (0.2 if i == 0 else 0.0) - (0.15 if i == fw - 1 else 0.0)
            special[(i, fh - 1)] = recolor.ramp(ANODISED, t)

    if "lames" in detail and upright and fh >= 10:
        # The torso below the breastplate: overlapping plates, each seam a
        # shadow with the next plate's lit lip under it.
        for row in (8, 10):
            if row + 1 < fh:
                for i in range(fw):
                    tones[row][i] -= 0.22
                    tones[row + 1][i] += 0.12
    if "elbow" in detail and upright and fh >= 10:
        for i in range(fw):
            tones[5][i] -= 0.2
            tones[6][i] += 0.1
    if "knee_seam" in detail and upright and fh >= 10:
        for i in range(fw):
            tones[4][i] -= 0.18
    if "belt" in detail and upright:
        for i in range(fw):
            tones[0][i] -= 0.1

    for j in range(fh):
        for i in range(fw):
            colour = lit.get((i, j)) or special.get((i, j))
            if colour is None:
                t = tones[j][i] + 0.035 * _noise(left + i, top + j)
                colour = recolor.ramp(box.metal, min(1.0, max(0.0, t)))
            sheet[top + j][left + i] = tuple(colour[:3]) + (255,)
            if (i, j) in lit:
                glow[top + j][left + i] = tuple(lit[(i, j)][:3]) + (255,)


def _rivets(special, tones, fw, fh, metal):
    """A rivet a pixel in from each corner: a lit head with its shadow."""
    for (i, j) in ((1, 1), (fw - 2, 1), (1, fh - 2), (fw - 2, fh - 2)):
        special[(i, j)] = recolor.ramp(metal, 0.98)
        if i + 1 < fw - 1 and j + 1 < fh:
            tones[j + 1][i + 1] -= 0.2


# ---------------------------------------------------------------------------
# The inventory model
# ---------------------------------------------------------------------------

# The item in a slot is the worn piece itself, as an item model: the same
# boxes, the same sheet. An entity model and an item model disagree on nearly
# everything - y runs down in one and up in the other, a cube's faces are
# unfolded onto the sheet in one fixed layout in one and given a rectangle
# each in the other - so each face is carried across by its corners.

# A humanoid is drawn turned half a turn about z (x and y both flipped), which
# keeps the front facing north and does not mirror anything. The item model
# gets the same turn, so it reads the right way round.
def _to_item(p):
    return (-p[0], -p[1], p[2])


# Which corner of each face an item model puts the top left and the bottom
# right of its uv rectangle on, as (x, y, z) picks of min (0) or max (1).
ITEM_FACE_CORNERS = {
    "north": ((1, 1, 0), (0, 0, 0)),
    "south": ((0, 1, 1), (1, 0, 1)),
    "east": ((1, 1, 1), (1, 0, 0)),
    "west": ((0, 1, 0), (0, 0, 1)),
    "up": ((0, 1, 0), (1, 1, 1)),
    "down": ((0, 0, 1), (1, 0, 0)),
}


def _entity_faces(box):
    """The box's six faces as the game builds them: corners, with uv at each.

    Straight from ModelPart.Cube, in the box's own part space. Mirroring swaps
    the box's two x ends before anything else, which is all it does.
    """
    x0, y0, z0 = box.origin
    w, h, d = box.size
    g = box.inflate
    x1, y1, z1 = x0 + w + g, y0 + h + g, z0 + d + g
    x0, y0, z0 = x0 - g, y0 - g, z0 - g
    if hasattr(box, "source"):
        x0, x1 = x1, x0
    t0, t1, t2, t3 = (x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0)
    l0, l1, l2, l3 = (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)
    u, v = box.uv
    U0, U1, U2 = u, u + d, u + d + w
    U22, U3, U4 = u + d + w + w, u + d + w + d, u + d + w + d + w
    V0, V1, V2 = v, v + d, v + d + h
    faces = (
        ((l1, l0, t0, t1), (U1, V0, U2, V1)),
        ((t2, t3, l3, l2), (U2, V1, U22, V0)),
        ((t0, l0, l3, t3), (U0, V1, U1, V2)),
        ((t1, t0, t3, t2), (U1, V1, U2, V2)),
        ((l1, t1, t2, l2), (U2, V1, U3, V2)),
        ((l0, l1, l2, l3), (U3, V1, U4, V2)),
    )
    out = []
    for corners, (a, b, c, e) in faces:
        # Polygon's remap: first corner (u1, v0), then (u0, v0), (u0, v1), (u1, v1)
        out.append(list(zip(corners, ((c, b), (a, b), (a, e), (c, e)))))
    return out


def item_elements(parts, width, height):
    """One slot's parts as item model elements, and their bounds.

    Elements are placed in the model's own coordinates, centred later by the
    caller. A part may turn (a pauldron does), but only one level down: an
    item model element takes one rotation, about one origin.
    """
    elements = []

    def walk(part, at, turn):
        pivot = (at[0] + part.offset[0], at[1] + part.offset[1], at[2] + part.offset[2])
        spin = turn
        if any(abs(r) > 1e-9 for r in part.rotation):
            if turn is not None:
                raise PlateArmorError("%s: nested turns cannot be an item model" % part.name)
            spin = (pivot, part.rotation)
        for box in part.boxes:
            elements.append(_element(box, pivot, spin, width, height))
        for child in part.children:
            walk(child, pivot, spin)

    for name in sorted(parts):
        walk(parts[name], (0.0, 0.0, 0.0), None)
    return elements


def _element(box, pivot, spin, width, height):
    faces = [[(_to_item((p[0] + pivot[0], p[1] + pivot[1], p[2] + pivot[2])), uv)
              for p, uv in face]
             for face in _entity_faces(box)]
    points = [p for face in faces for p, _ in face]
    lo = [min(p[k] for p in points) for k in range(3)]
    hi = [max(p[k] for p in points) for k in range(3)]
    out_faces = {}
    for face in faces:
        name = _which_face(face, lo, hi)
        tl, br = ITEM_FACE_CORNERS[name]
        corner = lambda pick: tuple(hi[k] if pick[k] else lo[k] for k in range(3))
        uv_tl = _uv_at(face, corner(tl))
        uv_br = _uv_at(face, corner(br))
        out_faces[name] = {
            "uv": [round(uv_tl[0] * 16.0 / width, 4), round(uv_tl[1] * 16.0 / height, 4),
                   round(uv_br[0] * 16.0 / width, 4), round(uv_br[1] * 16.0 / height, 4)],
            "texture": "#sheet",
        }
    element = {"from": [round(c, 4) for c in lo], "to": [round(c, 4) for c in hi],
               "faces": out_faces}
    if box.glow:
        element["light_emission"] = 15
    if spin is not None:
        origin, (rx, ry, rz) = spin
        # the half turn about z flips x and y turns, and leaves z's alone
        element["rotation"] = {"origin": [round(c, 4) for c in _to_item(origin)],
                               "x": round(-math.degrees(rx), 4),
                               "y": round(-math.degrees(ry), 4),
                               "z": round(math.degrees(rz), 4)}
    return element


def _which_face(face, lo, hi):
    pts = [p for p, _ in face]
    for k, (low, high) in enumerate((("west", "east"), ("down", "up"), ("north", "south"))):
        if all(abs(p[k] - lo[k]) < 1e-6 for p in pts):
            return low
        if all(abs(p[k] - hi[k]) < 1e-6 for p in pts):
            return high
    raise PlateArmorError("a face that is on no side of its box")


def _uv_at(face, corner):
    for p, uv in face:
        if all(abs(p[k] - corner[k]) < 1e-6 for k in range(3)):
            return uv
    raise PlateArmorError("no corner at %r" % (corner,))


def offset_elements(elements, shift):
    """Move elements (and their turning points) by `shift`."""
    for e in elements:
        e["from"] = [round(e["from"][k] + shift[k], 4) for k in range(3)]
        e["to"] = [round(e["to"][k] + shift[k], 4) for k in range(3)]
        if "rotation" in e:
            e["rotation"]["origin"] = [round(e["rotation"]["origin"][k] + shift[k], 4)
                                       for k in range(3)]
    return elements


def check(slots, width, height):
    """Every face on the sheet, and no two boxes painting the same texel."""
    claimed = {}
    for box in _all_boxes(slots):
        if hasattr(box, "source"):
            continue
        for kind, left, top, fw, fh in _faces(box):
            if left < 0 or top < 0 or left + fw > width or top + fh > height:
                raise PlateArmorError("a %s face of box %r runs off the %dx%d sheet"
                                      % (kind, box.size, width, height))
            for j in range(fh):
                for i in range(fw):
                    key = (left + i, top + j)
                    if key in claimed and claimed[key] is not box:
                        raise PlateArmorError("two boxes share texel %r" % (key,))
                    claimed[key] = box
