"""Item sprites painted from scratch, for things vanilla has no art for.

Everything else in this generator recolours a vanilla texture, because vanilla
has a sword, a pickaxe and a lead to borrow. It has no anchor. So a special
weapon may name a shape here instead, and this module paints one.

A shape is a function from nothing to a 16x16 mask: a set of the pixels that are
solid. Shading is not the shape's business - {@link paint} works it out from the
mask itself, lifting the pixels whose neighbour above is empty and dropping the
ones whose neighbour below is, which is what gives a flat silhouette its edge
without anyone drawing a highlight by hand. The result goes through the same
shadow -> base -> highlight ramp as every other texture in the mod.

**Relief.** An outline is enough for a thing whose shape is all it has - an
anchor, a claw, a tooth. It is not enough for a thing whose *surface* is the
point: a scale has a ridge down it, a fossil has growth rings, a spiral shell
is a spiral and nothing else, and none of that touches the silhouette. So a
shape may return a dict of pixel -> tone adjustment instead of a bare set. The
keys are still the solid pixels, so `set(shape)` reads either kind; the values
are added to the rim light rather than replacing it, which means a shape gets
the free edge and only has to describe what makes its own surface different.

**Handles.** A shape that has to sit in a hotbar beside vanilla's own tools
needs the wooden grip they all share, and that is a second material rather than
a second tone - no point on a shadow -> highlight ramp of one ore's colours is
wood. So a shape may return `(drawn, handle)`, where `handle` is a further set
of solid pixels painted from a palette of their own. The handle is part of the
silhouette either way, so the rim light still sees one object.

Adding a shape is one function and one line in SHAPES.
"""

import math

from . import recolor

SIZE = 16


def names():
    return sorted(SHAPES)


# ---------------------------------------------------------------------------
# the shapes
# ---------------------------------------------------------------------------

def _anchor(seed=0):
    """A ship's anchor: ring, stock, shank and two flukes.

    Drawn from primitives rather than pixel by pixel, so the proportions can be
    argued with in one place - the ring is a circle, the arms are an arc, and
    the numbers below are all in sprite pixels.
    """
    solid = set()

    def disc(cx, cy, outer, inner=0.0):
        for y in range(SIZE):
            for x in range(SIZE):
                d = math.hypot(x - cx, y - cy)
                if inner <= d <= outer:
                    solid.add((x, y))

    def bar(x0, x1, y0, y1):
        for y in range(int(y0), int(y1) + 1):
            for x in range(int(x0), int(x1) + 1):
                if 0 <= x < SIZE and 0 <= y < SIZE:
                    solid.add((x, y))

    # the ring you shackle the chain to
    disc(7.5, 2.0, 2.4, 1.2)
    # the shank, from under the ring down to where the arms meet it
    bar(7, 8, 3, 13)
    # the stock, the crossbar near the top
    bar(3, 12, 5, 6)
    # The arms: the lower half of a ring, so they sweep out and back up, with
    # the inside cut away to leave two curved limbs rather than a bowl.
    for y in range(SIZE):
        for x in range(SIZE):
            d = math.hypot((x - 7.5) * 0.92, y - 8.5)
            if 5.0 <= d <= 6.2 and y >= 10:
                solid.add((x, y))
    # the flukes, the triangular blades on the ends of the arms
    for i in range(3):
        bar(1 + i, 3 - i, 10 + i, 12)
        bar(12 + i, 14 - i, 10 + i, 12)
    return solid


def _orb(seed=0):
    """A ball, for a thrown thing that is not any vanilla item."""
    solid = set()
    for y in range(SIZE):
        for x in range(SIZE):
            if math.hypot(x - 7.5, y - 7.5) <= 5.6:
                solid.add((x, y))
    return solid


# Helpers shared by the shapes below. `_anchor` predates them and keeps its own
# local copies; these exist because the mob trophies are all curved things, and
# a curve swept by a shrinking brush is the one primitive they all need.

def _hash01(x, y, seed):
    """A deterministic pseudo-random number in [0, 1] from a lattice point.

    Not random: the same sprite has to come out of the generator identically on
    every run, or every run rewrites every texture and the manifest churns.
    """
    h = (int(x) * 374761393 + int(y) * 668265263 + int(seed) * 1013904223) & 0xFFFFFFFF
    h = ((h ^ (h >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((h ^ (h >> 16)) & 0xFFFF) / 65535.0


def mottle(x, y, scale, seed):
    """Smooth value noise in [-1, 1] - the primitive every meat surface needs.

    Meat is mottled, marbled, flaked and speckled. None of that is periodic, and
    a sine of x and y - which is what these shapes used at first - gives regular
    diagonal stripes that read as corduroy on every one of them at once. Noise
    is what makes a surface look like a material rather than a pattern.

    Bilinear between lattice points with a smoothstep, so it is soft at large
    `scale` and grainy at small.

    `seed` is run through {@link _seed_of} like {@link paint}'s is, so a caller
    may name its field rather than number it. An int passes through unchanged,
    so every earlier caller is unaffected.
    """
    seed = _seed_of(seed)
    fx, fy = x / float(scale), y / float(scale)
    x0, y0 = math.floor(fx), math.floor(fy)
    tx, ty = fx - x0, fy - y0
    tx = tx * tx * (3.0 - 2.0 * tx)
    ty = ty * ty * (3.0 - 2.0 * ty)
    v00 = _hash01(x0, y0, seed)
    v10 = _hash01(x0 + 1, y0, seed)
    v01 = _hash01(x0, y0 + 1, seed)
    v11 = _hash01(x0 + 1, y0 + 1, seed)
    a = v00 + (v10 - v00) * tx
    b = v01 + (v11 - v01) * tx
    return (a + (b - a) * ty) * 2.0 - 1.0


def _seed_of(value):
    """Turn a seed of any sort - an id, a number, nothing - into an int."""
    if value is None:
        return 0
    if isinstance(value, int):
        return value
    total = 0
    for ch in str(value):
        total = (total * 131 + ord(ch)) & 0xFFFFFFFF
    return total


def _disc(solid, cx, cy, r):
    for y in range(SIZE):
        for x in range(SIZE):
            if math.hypot(x - cx, y - cy) <= r:
                solid.add((x, y))


def _ellipse(solid, cx, cy, rx, ry):
    for y in range(SIZE):
        for x in range(SIZE):
            if ((x - cx) / rx) ** 2 + ((y - cy) / ry) ** 2 <= 1.0:
                solid.add((x, y))


def _sweep(solid, p0, p1, p2, w0, w1, steps=48):
    """A quadratic curve from p0 to p2, bending towards p1.

    Swept by a disc that shrinks from `w0` to `w1`, so one call draws a limb
    that tapers to a point - which is what a claw's finger, a beak's hook and a
    lure's stalk all are.
    """
    for i in range(steps + 1):
        t = i / float(steps)
        u = 1.0 - t
        cx = u * u * p0[0] + 2 * u * t * p1[0] + t * t * p2[0]
        cy = u * u * p0[1] + 2 * u * t * p1[1] + t * t * p2[1]
        _disc(solid, cx, cy, w0 + (w1 - w0) * t)


def _blade(cx, cy, inner, outer, a0, a1, taper):
    """The region between two arcs about one centre, converging to a point.

    A swept disc cannot draw a blade. `_sweep` narrows evenly along its length
    and puts the same width either side of its spine, so what comes out is a
    tapering rod - fine for a claw's finger, and a bent pipe when it is meant
    to be something with an edge. A blade is two curves that meet: a back and a
    cutting edge, far apart at the heel and touching at the point.

    So the back is the circle of radius `outer` and the edge starts at `inner`
    and closes on the back as the angle runs from `a0` to `a1`. `taper` decides
    how late that happens - above 2 it keeps its width most of the way and then
    comes to a point, which is what makes the object read as heavy at the heel.

    Angles are degrees, measured the way `atan2(dy, dx)` measures them, so -90
    is straight up out of the centre.
    """
    span = float(a1 - a0)
    solid = set()
    for y in range(SIZE):
        for x in range(SIZE):
            dx, dy = x - cx, y - cy
            radius = math.hypot(dx, dy)
            if radius > outer + 0.5:
                continue
            angle = math.degrees(math.atan2(dy, dx))
            # A little slack at the heel so the blade meets the snath solidly
            # rather than leaving a seam of background between the two.
            if not (a0 - 3.0 <= angle <= a1 + 1.0):
                continue
            along = min(1.0, max(0.0, (angle - a0) / span))
            edge = inner + (outer - inner) * along ** taper
            if edge - 0.5 <= radius <= outer + 0.5:
                solid.add((x, y))
    return solid


def _claw(seed=0):
    """A crab's pincer: a heavy palm and two fingers opening to the upper right.

    The gap between the fingers is the whole shape - close it and this reads as
    a mitten - so the two are swept along different curves and nothing is
    allowed to fill the wedge between them.
    """
    solid = set()
    _ellipse(solid, 5.0, 10.5, 4.4, 4.2)                       # the palm
    _sweep(solid, (6.5, 8.0), (11.0, 7.0), (14.5, 2.5), 2.1, 0.5)   # fixed finger
    _sweep(solid, (5.5, 6.8), (8.0, 3.0), (11.5, 0.8), 1.8, 0.5)    # the dactyl
    return solid
def _lure(seed=0):
    """An anglerfish's esca: a bulb on a stalk that bends away beneath it.

    The bulb is at the top because that is how the fish carries it, and the
    stalk leans twice rather than once - a straight stem centred in a 16x16
    sprite reads as a matchstick, and a single bend reads as a key.
    """
    solid = set()
    _disc(solid, 9.0, 3.6, 3.5)                                    # the bulb
    _sweep(solid, (8.8, 6.6), (9.6, 10.0), (5.0, 12.0), 1.1, 0.7)  # upper stalk
    _sweep(solid, (5.0, 12.0), (3.4, 13.2), (3.6, 15.2), 0.7, 0.5) # its tail
    return solid


def _tooth(seed=0):
    """A single curved fang, wide at the root and hooked towards the tip.

    Vanilla's nearest sprite is `quartz`, which is a cluster of shards - fine
    as a mineral and wrong as a tooth, because the thing that makes a tooth
    read is that there is exactly one of it.
    """
    solid = set()
    _sweep(solid, (6.0, 1.5), (8.0, 7.5), (11.5, 14.5), 3.1, 0.4)
    return solid



# ---------------------------------------------------------------------------
# the mob trophies
#
# These are the shapes whose *surface* carries the meaning, so most of them
# return relief as well as an outline. A scale without a ridge is a pebble; a
# shell without a spiral is a rock.
# ---------------------------------------------------------------------------

def _rows(halfwidths, cx=7.5):
    """A silhouette given as a half-width per row.

    Readable where a formula is not: a scale is "widest a third of the way
    down, tapering to a point", and sixteen numbers say that plainly enough to
    be argued with.
    """
    solid = set()
    for y, half in enumerate(halfwidths):
        if half <= 0:
            continue
        for x in range(SIZE):
            if abs(x - cx) <= half:
                solid.add((x, y))
    return solid


def _scale(seed=0):
    """A dragon's scale: rounded at the top, tapering to a point, ridged."""
    solid = _rows([0, 3.0, 4.6, 5.4, 5.7, 5.6, 5.2, 4.7,
                   4.1, 3.5, 2.9, 2.3, 1.7, 1.1, 0.5, 0])
    relief = {}
    for (x, y) in solid:
        # the keel running down the middle, brightest at the top
        ridge = 0.26 * math.exp(-((x - 7.5) / 1.7) ** 2)
        relief[(x, y)] = ridge - 0.012 * y
    return relief


def _fossil(seed=0):
    """A coelacanth's scale: a flat oval plate marked with growth rings.

    Wider than it is tall, because a round one reads as a marble however it is
    shaded, and the rings are struck from a point just inside the top edge -
    where a real scale grows from - so they curve round the plate instead of
    banding across it.
    """
    solid = set()
    for y in range(SIZE):
        for x in range(SIZE):
            if ((x - 7.5) / 6.6) ** 2 + ((y - 8.0) / 5.3) ** 2 <= 1.0:
                solid.add((x, y))
    relief = {}
    for (x, y) in solid:
        d = math.hypot((x - 7.5) / 1.15, (y - 3.2) / 1.0)
        relief[(x, y)] = 0.20 * math.sin(d * 1.9)
    return relief


def _pearl(seed=0):
    """A pearl: a sphere with one hard specular spot and a shaded underside.

    The spot is the whole difference between a pearl and `orb`. A sphere lit
    only by the rim light reads as a ball of clay, so this one is tight and
    bright and the far side is dropped as far as the glint is lifted.
    """
    solid = set()
    for y in range(SIZE):
        for x in range(SIZE):
            if math.hypot(x - 7.5, y - 8.0) <= 5.9:
                solid.add((x, y))
    relief = {}
    for (x, y) in solid:
        glint = 0.52 * math.exp(-(math.hypot(x - 5.0, y - 5.2) / 1.7) ** 2)
        away = -0.30 * math.exp(-(math.hypot(x - 11.0, y - 11.5) / 3.8) ** 2)
        relief[(x, y)] = glint + away
    return relief


def _scute(seed=0):
    """A turtle's scute: a blunt plate, bevelled at the rim and ringed inside.

    A plate with nothing on it is a tile. Real scutes carry growth rings the
    same way the coelacanth's scale does, so this has them too - fainter, and
    struck from the middle rather than the edge, which is the difference
    between a plate that grew evenly and one that grew from a corner.
    """
    solid = _rows([0, 0, 3.6, 5.1, 6.0, 6.4, 6.5, 6.5,
                   6.4, 6.1, 5.6, 4.9, 3.9, 2.4, 0, 0])
    relief = {}
    for (x, y) in solid:
        # how far out this pixel sits, 0 in the middle and 1 at the rim
        d = math.hypot((x - 7.5) / 6.5, (y - 7.5) / 6.0)
        bevel = 0.20 * (1.0 - d) - 0.55 * max(0.0, d - 0.74)
        relief[(x, y)] = bevel + 0.09 * math.sin(d * 9.0)
    return relief


def _spine(seed=0):
    """An eel's spine: vertebrae with the neural arches attached to them.

    The bumps are the outline, not the relief - a straight bar with light and
    dark bands on it reads as a rope, and this has to read as bone. The arches
    are drawn as part of their own vertebra's row rather than as pixels off to
    the side, because a pixel that touches nothing reads as dirt on the sprite.
    """
    solid = set()
    relief = {}
    for y in range(1, 15):
        vertebra = (y % 2) == 1
        # every third vertebra carries the wider arches
        half = (4.6 if (y % 6) == 1 else 2.9) if vertebra else 1.2
        for x in range(SIZE):
            if abs(x - 7.5) <= half:
                solid.add((x, y))
                relief[(x, y)] = 0.16 if vertebra else -0.20
    return relief


def _sac(seed=0):
    """A venom sac: a heavy bulb under a puckered neck, lit from within."""
    solid = set()
    for y in range(SIZE):
        for x in range(SIZE):
            if ((x - 7.5) / 5.2) ** 2 + ((y - 10.0) / 5.4) ** 2 <= 1.0:
                solid.add((x, y))
    _sweep(solid, (7.5, 5.5), (7.8, 3.0), (6.8, 1.0), 2.0, 1.0)   # the neck
    relief = {}
    for (x, y) in solid:
        # a bloom rather than a glint: the thing is translucent, so the light
        # comes from inside it and falls off slowly
        relief[(x, y)] = 0.30 * math.exp(-(math.hypot(x - 7.0, y - 9.5) / 4.2) ** 2)
    return relief


def _shell(seed=0):
    """A hermit crab's shell: a round body with the coil cut into it.

    Traced as a real Archimedean spiral rather than drawn by eye, and cut two
    pixels wide so it survives being one sixteenth of a sprite. An earlier
    version struck the coil about a point outside the shell, which put almost
    every groove pixel off the edge and left a plain brown lump.

    The notch at the bottom left is the aperture - the hole the crab lives in -
    and is what stops the thing reading as a cinnamon bun.
    """
    solid = set()
    for y in range(SIZE):
        for x in range(SIZE):
            if ((x - 7.6) / 6.3) ** 2 + ((y - 8.0) / 6.1) ** 2 <= 1.0:
                solid.add((x, y))
    # the aperture, bitten out of the lower left
    for y in range(SIZE):
        for x in range(SIZE):
            if math.hypot((x - 2.6) / 1.0, (y - 13.0) / 1.15) <= 3.4:
                solid.discard((x, y))

    relief = dict((p, 0.0) for p in solid)

    # the coil: r grows linearly with the angle, about a centre set a little
    # up and right of the middle so the whorls crowd towards the apex
    cx, cy = 8.6, 6.6
    theta = 0.0
    while theta < 12.4:
        r = 0.54 * theta
        x = cx + r * math.cos(theta)
        y = cy + r * math.sin(theta)
        for dx, dy in ((0, 0), (1, 0), (0, 1)):
            key = (int(round(x)) + dx, int(round(y)) + dy)
            if key in relief:
                relief[key] = -0.34
        theta += 0.05
    return relief


# ---------------------------------------------------------------------------
# the meat
#
# One shape serves both the raw and the cooked form of a cut, with only the
# palette changing - which is how vanilla draws its own: cooked cod is the same
# fish as raw cod, browner. A separate silhouette per state would say the
# cooking changed its shape, which it does not.
# ---------------------------------------------------------------------------

def _fillet(seed=0):
    """A cut of fish: a slab with a seam down it and the grain showing.

    Two earlier versions were wrong in the same way. Diagonal stripes read as
    corduroy; chevron flakes, which is what a real fillet actually does, broke
    into a mass of rounded cells. Sixteen pixels is too few for any pattern with
    a period in it - the modulo wraps two or three times across the sprite and
    what survives is texture noise, not structure.

    What does survive is a handful of *large* patches and one deliberate line,
    which is how vanilla draws its own meat. So: soft noise at a scale of four
    pixels, one pale seam along the length, and the belly lighter than the back.

    The outline wobbles with the seed too. Four cuts share this shape, and four
    identical silhouettes read as one item in four colours whatever is drawn on
    them.
    """
    n = _seed_of(seed)
    rx = 5.6 + 1.6 * _hash01(n, 1, 7)
    ry = 3.0 + 1.8 * _hash01(n, 2, 7)
    amp = 0.6 + 1.2 * _hash01(n, 3, 7)
    # which end of the cut is the thick one, and by how much. Without this the
    # outlines differ only in a few tenths and three cuts in a row still read
    # as one item in three colours.
    taper = 0.55 * (_hash01(n, 4, 7) - 0.5)

    solid = set()
    middle = {}
    for x in range(SIZE):
        cy = 8.0 + amp * math.sin((x - 2) * 0.22)
        middle[x] = cy
        # 1 + taper at one end, 1 - taper at the other
        width = ry * (1.0 + taper * ((x - 7.5) / 7.5))
        for y in range(SIZE):
            if ((x - 7.5) / rx) ** 2 + ((y - cy) / max(width, 1.2)) ** 2 <= 1.0:
                solid.add((x, y))

    relief = {}
    for (x, y) in solid:
        cy = middle[x]
        r = 0.24 * mottle(x, y, 4.0, n)
        if abs(y - (cy - 1.0)) < 0.7:
            r += 0.24                       # the seam along the cut
        r += -0.14 * ((y - cy) / ry)        # belly lighter, back darker

        relief[(x, y)] = r
    return relief


def _steak(seed=0):
    """A cross-cut steak: a round slice with the spine in the middle.

    Shark is sold in steaks rather than fillets, and one round slice among four
    slabs is worth more than a fifth palette. The centre is the vertebra, dark
    with a lighter collar of meat round it, and the rim is the skin.
    """
    n = _seed_of(seed)
    rx = 5.8 + 0.6 * _hash01(n, 1, 3)
    ry = 5.2 + 0.6 * _hash01(n, 2, 3)

    solid = set()
    for y in range(SIZE):
        for x in range(SIZE):
            if ((x - 7.8) / rx) ** 2 + ((y - 8.2) / ry) ** 2 <= 1.0:
                solid.add((x, y))

    relief = {}
    for (x, y) in solid:
        out = math.hypot((x - 7.8) / rx, (y - 8.2) / ry)   # 0 middle, 1 rim
        core = math.hypot(x - 7.8, y - 8.2)
        r = 0.20 * mottle(x, y, 3.6, n)
        if core <= 1.4:
            r = -0.28                      # the vertebra
        elif core <= 2.4:
            r += 0.20                      # the collar of meat around it
        if out > 0.84:
            r -= 0.22                      # the skin at the edge
        relief[(x, y)] = r
    return relief


def _flank(seed=0):
    """A heavy cut off a big animal: a marbled slab with a bone at one end.

    Marbling is the whole difference between this and the fillet. Fat runs
    through muscle in seams that go nowhere in particular, so it is two octaves
    of noise with the bright half pushed brighter - a threshold, not a wave.
    """
    n = _seed_of(seed)
    solid = set()
    for y in range(SIZE):
        for x in range(SIZE):
            if ((x - 8.2) / 5.9) ** 2 + ((y - 9.0) / 5.2) ** 2 <= 1.0:
                solid.add((x, y))
    # the bone: a short shank out of the top left, with a knuckle on the end
    _sweep(solid, (6.0, 6.0), (4.2, 3.6), (3.4, 1.8), 1.7, 1.3)
    _disc(solid, 3.2, 1.6, 2.0)

    relief = {}
    for (x, y) in solid:
        m = mottle(x, y, 3.4, n) * 0.62 + mottle(x, y, 1.6, n + 5) * 0.38
        # the seams of fat, which are brighter than the meat rather than just
        # lighter - below the threshold this is only gentle unevenness
        relief[(x, y)] = 0.20 * m + (0.26 if m > 0.34 else 0.0)
    # the bone reads as bone by being the brightest thing on the sprite
    for (x, y) in solid:
        if math.hypot(x - 3.6, y - 2.6) <= 3.0 and y < 6:
            relief[(x, y)] = 0.34
    return relief


def _crab_leg(seed=0):
    """A crab's leg: a tapering limb in hard shell segments, speckled.

    Segments, not bands. Shell is plates with edges, so the boundaries are
    stepped - a sine here gave something closer to a rolled towel. The speckle
    on top is what keeps each plate from being a flat fill.
    """
    n = _seed_of(seed)
    solid = set()
    _sweep(solid, (2.2, 14.0), (6.0, 11.2), (8.6, 7.6), 2.9, 2.3)   # lower
    _sweep(solid, (8.6, 7.6), (11.6, 5.0), (13.8, 1.8), 2.4, 1.2)   # upper
    _disc(solid, 8.6, 7.6, 3.0)                                      # the knuckle

    relief = {}
    for (x, y) in solid:
        # distance along the limb, which runs from lower left to upper right
        along = (x - y) + 16.0
        step = along % 4.1
        if step < 0.85:
            edge = -0.30                       # the groove between two plates
        elif step < 1.9:
            edge = 0.18                        # the plate's leading ridge
        else:
            edge = 0.0
        relief[(x, y)] = edge + 0.14 * mottle(x, y, 1.5, n)
    for (x, y) in solid:
        if math.hypot(x - 8.6, y - 7.6) <= 2.7:
            relief[(x, y)] = -0.24             # the joint sits in shadow
    return relief
def _staff(seed=0):
    """A banded staff, held on the diagonal - the Jingu Bang.

    The two gold bands are the whole silhouette's job, since a plain rod is a
    stick. They are drawn as relief rather than as a second colour: the ramp
    runs from a dark shaft at the bottom to gold at the top, so lifting a band
    to the very top of it turns that band gold while the shaft stays dark. One
    palette, two materials.
    """
    solid = set()
    _sweep(solid, (2.2, 13.8), (7.5, 8.0), (13.4, 2.2), 1.7, 1.7)

    relief = {}
    for (x, y) in solid:
        relief[(x, y)] = -0.10 + 0.06 * mottle(x, y, 3.0, 17)

    # the bands, a little in from each end, struck across the shaft
    for (bx, by) in ((4.2, 11.8), (11.4, 4.2)):
        for (x, y) in list(relief):
            if math.hypot(x - bx, y - by) <= 1.9:
                relief[(x, y)] = 0.52
    return relief


# ---------------------------------------------------------------------------
# the weapon classes
#
# These are the one group here that has to sit beside vanilla art rather than
# stand on its own. An anchor is the only anchor in the game and answers to
# nothing; a scythe hangs in a hotbar next to this ore's own sword and axe, so
# it has to be held on the same diagonal, be about the same weight of line, and
# have a wooden handle where those have one.
#
# The diagonal is vanilla's: a tool sprite runs from the grip at bottom-left to
# the head at top-right, which is what `minecraft:item/handheld` is built to
# hold. Draw one the other way round and the model turns it into the player's
# forearm.
#
# The boomerang is the one exception, and it is worth saying here rather than
# only in its own docstring: it has no grip end and no head end, so there is no
# way round for it to be drawn the wrong way, and the arc it is drawn from is
# too deep to turn the full 45 degrees without reading as a corner bracket.
#
# All three are painted rather than recoloured, because `TOOL_KINDS` names are
# also file names in the jar and there is no `diamond_scythe`.
# ---------------------------------------------------------------------------

def _scythe(seed=0):
    """A long snath with a hooked blade that has some weight to it.

    Third attempt, and the first two failed the same way from opposite
    directions. The original arced the blade back over the snath and down
    towards the grip, which is a breaking wave rather than a scythe. The
    correction sent it the right way - away from the hand, hooking down on the
    far side - and drew it with `_sweep`, which was the real mistake and took
    seeing it in a hand to notice: **a swept disc puts the same width all the
    way along, so the blade came out exactly as wide as the snath it sits on.**
    Nine rows of dead-straight two-pixel bar hanging off a small hook reads as
    a bent pipe. That is the same fault the very first draft had - "a blade the
    same width as its own handle is one bent rod and not two objects" - fixed
    once in the curve and then walked straight back into in the taper.

    What a blade actually is, is two curves that meet: a back and a cutting
    edge, far apart at the heel and touching at the point. {@link _blade} draws
    that, so the width is a consequence of the shape rather than something
    dialled in, and the heel comes out three or four pixels deep against the
    snath's two. The difference between them is what makes it two objects.

    The numbers were chosen by rendering a dozen of these and looking, flat and
    turned 45 degrees into the pose `minecraft:item/handheld` holds it in -
    which is the view the second attempt would have been caught by and was not.
    """
    handle = set()
    _sweep(handle, (1.8, 14.8), (4.0, 10.6), (7.0, 4.6), 1.35, 1.05)   # the snath
    # The peg. Two pixels of wood out of the shaft, and it is what says scythe
    # rather than sickle - a sickle is held at the blade, a scythe has a grip
    # half way up because it is swung with both hands.
    _sweep(handle, (4.6, 9.2), (3.4, 9.4), (2.4, 9.8), 1.0, 0.75)

    # Struck about a centre low and left of the snath's top, so the back of the
    # blade leaves the shaft heading right and comes down the far side. The arc
    # starts a little past vertical rather than well past it: further round and
    # the heel's own thickness reaches back over the snath and the whole thing
    # reads as an axe.
    solid = _blade(5.8, 12.4, 5.6, 9.5, -88.0, -12.0, 2.4)
    # Where the two overlap is wood, so the blade sits behind its own snath and
    # the join has no seam in it.
    solid -= handle

    # The hollow the snath and the blade enclose between them. Everything that
    # faces it is the sharpened edge and catches the light; everything that
    # cannot see it is the blade's back or its thickness. This is the one thing
    # the rim light cannot work out for itself - it only knows up from down,
    # and a hook's inner edge faces a different way along its length.
    hollow = (9.0, 10.4)
    relief = {}
    for (x, y) in solid:
        dx, dy = hollow[0] - x, hollow[1] - y
        d = math.hypot(dx, dy) or 1.0
        facing = (int(round(x + dx / d)), int(round(y + dy / d)))
        relief[(x, y)] = 0.16 if facing not in solid else -0.13
    return relief, handle


def _dagger(seed=0):
    """A short blade with a crossguard, about two thirds of a sword.

    Length is the only thing that says "dagger" at sixteen pixels, so the blade
    stops well short of the corner and the grip is left long enough to read.
    The guard is struck across the blade's own diagonal - perpendicular, not
    horizontal, or it reads as a signpost.
    """
    handle = set()
    _sweep(handle, (2.4, 13.8), (3.4, 12.8), (4.4, 11.8), 1.2, 1.1)
    _disc(handle, 2.2, 14.2, 1.4)                                  # the pommel

    solid = set()
    # Struck across the blade's own diagonal - perpendicular to it, not
    # horizontal, or it reads as a signpost. Short, because a long one at this
    # size is a sword's guard and the whole point is that this is not a sword.
    _sweep(solid, (3.2, 9.6), (4.9, 11.3), (6.6, 13.0), 1.0, 1.0)
    _sweep(solid, (5.2, 10.4), (8.4, 7.4), (13.0, 2.8), 1.6, 0.4)  # the blade

    relief = {}
    for (x, y) in solid:
        # A fuller down the middle of the blade. Without it a blade four pixels
        # across reads as a strip of metal rather than something with an edge.
        relief[(x, y)] = -0.18 if abs((x - 5.2) - (10.4 - y)) < 0.8 else 0.0
    return relief, handle


def _boomerang(seed=0):
    """One smooth crescent, bound at the bend with a cord wrap.

    Drawn from a reference sprite, which corrected two things and vetoed a
    third.

    **It is an arc, not an elbow.** The first version was two tapering arms
    meeting at a corner - a chevron, then a claw once the arms were bowed to
    stop it being a chevron. A boomerang is one piece bent through a single
    continuous curve, and drawing it as one is what stops the two halves
    reading as separate limbs. So this is a real circular arc rather than a
    pair of beziers: the radius never changes, so the curvature cannot break
    at the join, because there is no join.

    **The wrap is what tells it from a talon.** The earlier note here argued
    the opposite - that a boomerang is one piece of material, that gripping it
    anywhere is the point, and that a handle would be a lie. That is true of
    the object and wrong about the sprite: an even crescent of one colour has
    nothing in it to fix the eye, and drawn without a wrap this is a claw
    whatever its curvature. What the reference does about that is bind the
    bend, and it was worth rendering the two side by side to be sure it is the
    binding doing the work and not the curve. So the middle tenth takes the
    same grip palette vanilla's own tools give the scythe and the dagger, with
    a line across it every other pixel so it reads as cord rather than as a
    wooden lump.

    **It does not lie on the tool diagonal, and cannot.** Everything else in
    this group does, but this arc carries 161 degrees - a little short of a
    half circle - and an arc that deep has an extreme on every side of itself.
    Turned 45 degrees those extremes land on the sprite's own axes and the
    crescent reads as a corner bracket; the lean is what is left after
    rendering five of them and looking. 25 degrees is as far as it goes before
    the top arm flattens onto the top edge, and far enough that it does not sit
    in a hotbar looking like a bracket either. The diagonal rule exists because
    a tool drawn the other way round becomes the player's forearm, and a shape
    symmetric about its own axis cannot be the wrong way round.
    """
    # Taken off the reference rather than fitted by eye. Its body runs through
    # (7.5, 2), (2, 8.5) and (7.5, 15), which is a circle of radius 6.6
    # carrying 161 degrees - deeper than anything guessing produced. Kept as an
    # angle and a radius so that leaning it is one number.
    span, lean, radius = 161.0, 25.0, 6.7
    a0 = math.radians(180.0 + lean - span / 2.0)
    a1 = math.radians(180.0 + lean + span / 2.0)
    steps = 200

    def along(i):
        """A point on the arc about the origin, and the stroke radius there.

        `t` runs -1 .. 0 .. 1 so that 0 is the crown of the bend and the width
        profile can be written about the middle. Nearly constant, then a fast
        taper: a width falling away evenly from the middle is a leaf, and a
        boomerang holds its section almost to the ends and comes to a point
        only at the very tip.
        """
        t = 2.0 * i / steps - 1.0
        ang = a0 + (a1 - a0) * (i / float(steps))
        w = 0.6 + 0.95 * (1.0 - abs(t) ** 3)
        return t, math.cos(ang) * radius, math.sin(ang) * radius, w

    # Where the circle's centre has to sit for the *drawn* result to come out
    # centred, measured rather than worked out by hand. The stroke is widest at
    # the bend and thinnest at the tips, so the arc's own extremes are not the
    # sprite's, and leaning it moves all of them. Measuring means the lean above
    # is the only number to change.
    box = [along(i) for i in range(steps + 1)]
    xs = [x + d for (_, x, _, w) in box for d in (-w, w)]
    ys = [y + d for (_, _, y, w) in box for d in (-w, w)]
    cx = 7.5 - (min(xs) + max(xs)) / 2.0
    cy = 7.5 - (min(ys) + max(ys)) / 2.0

    solid, handle = set(), set()
    for (t, x, y, w) in box:
        _disc(solid, cx + x, cy + y, w)
        if abs(t) <= 0.10:
            _disc(handle, cx + x, cy + y, w)
    # The wrap is bound over the arc, so those pixels belong to it rather than
    # to the metal - left in both, the band would be drawn twice and the ore
    # would win.
    solid -= handle

    relief = {}
    for (x, y) in solid:
        # A crescent's outer edge is the one facing away from the centre of its
        # own circle, and along the bend that is a different direction at every
        # pixel. The rim light only knows up from down, so left to itself it
        # lights the top of each arm and leaves the bend between them flat.
        dx, dy = x - cx, y - cy
        d = math.hypot(dx, dy) or 1.0
        outward = (int(round(x + dx / d)), int(round(y + dy / d)))
        relief[(x, y)] = 0.15 if outward not in solid | handle else -0.11
    for (x, y) in handle:
        # A line across the wrap every other pixel of arc length. Without it the
        # band is a flat patch three pixels square, which is a knot of wood and
        # not a binding.
        turn = math.atan2(y - cy, x - cx) * radius
        relief[(x, y)] = 0.10 if int(math.floor(turn)) % 2 == 0 else -0.16
    return relief, handle


def _flamberge(seed=0):
    """A wave-bladed greatsword: swept quillons, undulating blade, ringed pommel.

    A straight blade at sixteen pixels is vanilla's sword and nothing else, so
    what has to carry this one is the *undulation* - and an undulation is about
    the only ornament a silhouette can hold at this size, because it moves both
    edges at once rather than adding a detail to one of them.

    Three things had to give way to make the waves read, and all three are the
    same lesson from different sides: at this size the wave has to be bigger
    than the thing it is waving. The first was the blade's own width - swept at
    four pixels across with a wave of one, there is no straight section left
    between crests and the blade comes out a string of beads, so the amplitude
    went up and the taper starts earlier. The second was the fuller, which is
    measured from the wavy centreline and not from the straight axis it waves
    about; run straight down a blade that does not go straight, the groove
    crosses the edge at every crest and reads as damage. The third was the
    guard, which began horizontal and had to be struck perpendicular to the
    blade like the dagger's, for the dagger's reason - horizontal reads as a
    signpost.

    The quillons then curve towards the point rather than standing square,
    which is doing real work and not decoration: once the blade above them is
    no longer straight, the sweep of the guard is the clearest thing in the
    sprite saying which end of it is the sharp one.
    """
    handle = set()
    _sweep(handle, (2.9, 13.3), (4.1, 12.1), (5.2, 11.0), 1.2, 1.05)  # the grip
    _disc(handle, 2.2, 14.0, 1.7)                                     # the pommel

    # The guard: two arms out of one point, not one curve through it. A single
    # quadratic bends both of its ends the same way round the compass, which is
    # a hook - the two halves of a swept guard have to mirror, so they are two
    # sweeps whose control points both sit towards the tip.
    solid = set()
    _sweep(solid, (5.9, 10.1), (4.7, 8.2), (2.6, 7.2), 0.9, 0.45)
    _sweep(solid, (5.9, 10.1), (8.3, 11.6), (9.4, 13.6), 0.9, 0.45)

    # The blade. `spine` keeps the centre of every disc, so the fuller can
    # follow the same wave the edges do.
    spine = []
    steps = 96
    for i in range(steps + 1):
        t = i / float(steps)
        # the axis the blade waves about, heel to point
        ax, ay = 6.5 + t * 7.8, 9.5 - t * 7.8
        # the wave across it: one and a half cycles, dying out towards the tip
        # so the last two pixels come to a straight point and not a hook
        wave = 1.35 * math.sin(t * math.pi * 3.0) * (1.0 - t) ** 0.55
        cx, cy = ax + wave * 0.7071, ay + wave * 0.7071
        _disc(solid, cx, cy, 1.55 - 1.23 * t ** 1.5)
        spine.append((cx, cy))

    relief = {}
    for (x, y) in solid:
        near = min(math.hypot(x - cx, y - cy) for (cx, cy) in spine)
        # Under a pixel, because anything wider swallows the blade whole where
        # it has already tapered and leaves two edges with no metal between.
        relief[(x, y)] = -0.15 if near < 0.7 else 0.0
    for (x, y) in handle:
        # A ring around a dark socket. Relief and not a second colour, the same
        # way the staff's bands are: the ramp has a bright end and a dark one
        # already, so a ring lifted to one and an eye dropped to the other is
        # a band of metal round a set stone, out of the one palette.
        distance = math.hypot(x - 2.2, y - 14.0)
        if distance <= 0.95:
            relief[(x, y)] = -0.40
        elif distance <= 1.75:
            relief[(x, y)] = 0.34
    return relief, handle


SHAPES = {
    "anchor": _anchor,
    "staff": _staff,
    "orb": _orb,
    # the mob trophies
    "tooth": _tooth,
    "claw": _claw,
    "lure": _lure,
    "scale": _scale,
    "fossil": _fossil,
    "pearl": _pearl,
    "scute": _scute,
    "spine": _spine,
    "sac": _sac,
    "shell": _shell,
    # the weapon classes
    "scythe": _scythe,
    "dagger": _dagger,
    "boomerang": _boomerang,
    "flamberge": _flamberge,
    # the meat
    "fillet": _fillet,
    "steak": _steak,
    "flank": _flank,
    "crab_leg": _crab_leg,
}


# ---------------------------------------------------------------------------
# painting one
# ---------------------------------------------------------------------------

def paint(shape, palette, seed=0, handle_palette=None):
    """Turn a shape's mask into a shaded, coloured 16x16 sprite.

    `seed` lets one shape produce more than one sprite. Five of the meat cuts
    share the `fillet` shape, and without it they are one item in five colours;
    with it each gets its own flaking and its own slightly different outline.
    Pass anything hashable - an item id reads best, and is stable across runs.

    `handle_palette` colours the pixels a shape declares as its grip. A shape
    with no handle ignores it, and a shape with one falls back to `palette` if
    none is given, which is a scythe made of one material rather than an error.
    """
    drawn = SHAPES[shape](_seed_of(seed))
    # A shape hands back a mask, or a mask and the pixels of its handle.
    handle = set()
    if isinstance(drawn, tuple):
        drawn, handle = drawn
    # The mask itself is either a set of solid pixels or a dict of pixel ->
    # tone adjustment. Iterating a dict yields its keys, so one line reads both.
    relief = drawn if isinstance(drawn, dict) else {}
    # The handle is solid too - it has to be, or the rim light would find open
    # air along the join and draw an edge through the middle of the object.
    solid = set(drawn) | handle
    if handle_palette is None:
        handle_palette = palette
    pixels = []
    for y in range(SIZE):
        row = []
        for x in range(SIZE):
            if (x, y) not in solid:
                row.append((0, 0, 0, 0))
                continue
            # Rim light: open sky above makes a pixel a highlight, open air
            # below makes it a shadow, and the left edge catches a little too.
            t = 0.52
            if (x, y - 1) not in solid:
                t += 0.34
            if (x, y + 1) not in solid:
                t -= 0.26
            if (x - 1, y) not in solid:
                t += 0.10
            if (x + 1, y) not in solid:
                t -= 0.08
            # a touch of variation so large flat areas are not dead
            t += 0.05 * math.sin(x * 1.7 + y * 0.9)
            # whatever the shape says about its own surface
            t += relief.get((x, y), 0.0)
            grip = (x, y) in handle
            if grip:
                # The rim light runs a narrow stroke bright: nearly every pixel
                # of a two-wide snath has open air above it, so it lands near
                # the top of the ramp. Measured against the art this grip is
                # taken from, vanilla's own sword handle averages 0.43 of its
                # ramp and a painted one came out at 0.53, which is a grip a
                # shade lighter than the one on the axe in the next slot. The
                # offset is the difference, applied to the wood and not to the
                # metal, because the metal has no vanilla version to disagree
                # with.
                t -= 0.10
            ramp = handle_palette if grip else palette
            row.append(recolor.ramp(ramp, min(1.0, max(0.0, t))) + (255,))
        pixels.append(row)
    return pixels
