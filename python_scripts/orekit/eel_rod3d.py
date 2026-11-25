"""The tungsten-titanium eel rod: a fishing rod built as a 3D model.

The same two metals as the plate armour, painted by the same painter
(plate_armor), with the armour's two lights: a violet reactor disc on each
side of the reel, and neon blue at the line guides and the tip. Those are
elements that give off their own light, so they burn in a dark cave.

The rod lies where vanilla's sprite does - handle low on the left, tip high on
the right, across the middle of the model at z = 8 - so that vanilla's
handheld_rod transforms hold it the way they hold a fishing rod, and the line,
which the game draws from a fixed point by the hand and not from the model,
leaves from about where the tip is.

Built along a straight rod first, in item coordinates (y up, x along the rod
from butt to tip, centred on 0), and then turned 45 degrees about z onto the
diagonal as one part. The boxes are written as item-space extents and turned
into the armour's entity-space boxes (x and y flipped), which is what the
armour's conversion to an item model expects.
"""

import math

from . import plate_armor as armor
from .plate_armor import ANODISED, Box, Part, TITANIUM, TUNGSTEN

NAME = "tungsten_titanium_eel_rod"
DISPLAY = "Tungsten-Titanium Eel Rod"

# The neon of the helmet's visor, as a ramp, for the lit guides and tip.
NEON = {"shadow": (22, 96, 150), "base": (48, 196, 255), "highlight": (196, 242, 255)}

# vanilla's item/generated + item/handheld + item/handheld_rod, merged, since
# a model with elements of its own cannot take the generated sprite parent
DISPLAY_TRANSFORMS = {
    "thirdperson_righthand": {"rotation": [0, 90, 55], "translation": [0, 4.0, 2.5], "scale": [0.85] * 3},
    "thirdperson_lefthand": {"rotation": [0, -90, -55], "translation": [0, 4.0, 2.5], "scale": [0.85] * 3},
    "firstperson_righthand": {"rotation": [0, 90, 25], "translation": [0, 1.6, 0.8], "scale": [0.68] * 3},
    "firstperson_lefthand": {"rotation": [0, -90, -25], "translation": [0, 1.6, 0.8], "scale": [0.68] * 3},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.5] * 3},
    "head": {"rotation": [0, 180, 0], "translation": [0, 13, 7], "scale": [1] * 3},
    "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [1] * 3},
    # Turned a little off the flat so the reel and the rings read as solid.
    "gui": {"rotation": [18, -24, 0], "translation": [0, 0, 0], "scale": [0.95] * 3},
}


def _box(x, y, z, metal, detail=("bevel",), glow=False):
    """A box by its item-space extents: x, y and z are (low, high) pairs."""
    (x0, x1), (y0, y1), (z0, z1) = x, y, z
    box = Box((-x1, -y1, z0), (x1 - x0, y1 - y0, z1 - z0), metal, 0.0, detail)
    box.glow = glow
    return box


def _square(x0, x1, side, metal, **kwargs):
    """A length of rod, square in section and centred on its axis."""
    h = side / 2.0
    return _box((x0, x1), (-h, h), (-h, h), metal, **kwargs)


def _rod():
    boxes = [
        _square(-10.5, -9.5, 3, ANODISED),              # butt cap
        _square(-9.5, -4.5, 2, TUNGSTEN),               # the grip
        _square(-4.5, -3.5, 3, TITANIUM),               # the grip's collar
        _square(-3.5, -0.5, 2, TUNGSTEN),               # reel seat
        _square(-0.5, 0.5, 3, ANODISED),                # the seat's collar
        _square(0.5, 5.5, 2, TITANIUM),                 # lower blank
        _square(5.5, 9.5, 1, TITANIUM),                 # upper blank
        _square(9.5, 10.5, 1, NEON, glow=True),         # the lit tip
        # line guides, lit, hanging under the blank
        _box((2, 3), (-2, -1), (-0.5, 0.5), NEON, glow=True),
        _box((7, 8), (-1.5, -0.5), (-0.5, 0.5), NEON, glow=True),
        # the reel, slung under the seat: a body, and a reactor disc either side
        _box((-3, 0), (-4, -1), (-1, 1), TITANIUM),
        _box((-3, 0), (-4, -1), (1, 2), TUNGSTEN, ("disc_faces",), glow=True),
        _box((-3, 0), (-4, -1), (-2, -1), TUNGSTEN, ("disc_faces",), glow=True),
    ]
    return Part("rod", boxes, offset=(0.0, 0.0, 0.0), rotation=(0.0, 0.0, math.radians(45)))


def build():
    """The rod's parts, packed onto a sheet, and the sheet painted."""
    slots = {"rod": {"rod": _rod()}}
    width, height = armor._pack(slots)
    armor.check(slots, width, height)
    sheet, _ = armor.paint(slots, width, height)
    return slots, width, height, sheet


def model(texture):
    """The item model, reading its sheet as `texture`."""
    slots, width, height, _ = build()
    elements = armor.item_elements(slots["rod"], width, height)
    armor.offset_elements(elements, (8.0, 8.0, 8.0))
    return {
        "textures": {"sheet": texture, "particle": texture},
        "elements": elements,
        "display": DISPLAY_TRANSFORMS,
    }
