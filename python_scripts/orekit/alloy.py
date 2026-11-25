"""Tungsten-titanium alloy and what is built out of it.

Seven items, in the order they are made:

    weak tungsten-titanium alloy   3 tungsten, 3 titanium, 3 ancient debris
    tungsten-titanium alloy        the weak alloy, tempered on a smithing table
                                   against an iron block
    silver circuit                 sunken silver on wood, a copper chip, two
                                   redstone torches
    nether star reactor            a nether star, walled in by four alloy and
                                   wired up by four circuits
    motor                          a redstone block between two sticky
                                   pistons, cased in six sunken silver
    typhoon coolant                three typhoon rods down a column of copper
    ender goggles                  two eyes of ender set in seven enderite

The two ingots are vanilla sprites recoloured, the way every ingot in the mod
is. The circuit, the reactor, the motor, the coolant and the goggles have
nothing in vanilla to start from, so they are painted here pixel by pixel. The reactor is the
chestplate's disc - violet, ringed, white-hot at the core - set in a housing
of the alloy.
"""

import math

from . import recolor

WEAK = {
    "id": "weak_tungsten_titanium_alloy",
    "display_name": "Weak Tungsten-Titanium Alloy",
    # Scrap, not an ingot: rough, pitted, not yet one metal.
    "template": "netherite_scrap",
    "colors": {"highlight": "#9ca2aa", "base": "#5a5f67", "shadow": "#1d1f23"},
}
ALLOY = {
    "id": "tungsten_titanium_alloy",
    "display_name": "Tungsten-Titanium Alloy",
    # A finished ingot, with titanium's blue in the shine.
    "template": "netherite_ingot",
    "colors": {"highlight": "#d6e0ff", "base": "#6c778f", "shadow": "#1a1c25"},
}
# Titanium tempered with gold on a smithing table: champagne gold, warmer
# than titanium and paler than gold.
GOLD_TITANIUM = {
    "id": "gold_titanium_alloy",
    "display_name": "Gold-Titanium Alloy",
    "template": "gold_ingot",
    "colors": {"highlight": "#fff3c4", "base": "#bfa463", "shadow": "#3a3224"},
}
CIRCUIT = {"id": "silver_circuit", "display_name": "Silver Circuit"}
REACTOR = {"id": "nether_star_reactor", "display_name": "Nether Star Reactor"}
MOTOR = {"id": "motor", "display_name": "Motor"}
COOLANT = {"id": "typhoon_coolant", "display_name": "Typhoon Coolant"}
GOGGLES = {"id": "ender_goggles", "display_name": "Ender Goggles"}

ITEMS = (WEAK, ALLOY, GOLD_TITANIUM, CIRCUIT, REACTOR, MOTOR, COOLANT, GOGGLES)

CLEAR = (0, 0, 0, 0)

# the plate armour's two metals, as shadow, base, light
TUNGSTEN = ((15, 16, 19), (44, 47, 52), (98, 103, 112))
TITANIUM = ((46, 51, 58), (94, 101, 110), (156, 164, 175))


def _canvas():
    return [[CLEAR] * 16 for _ in range(16)]


def _rgb(c):
    return tuple(c[:3]) + (255,)


# -- the circuit -------------------------------------------------------------

PLANK = ((92, 62, 34), (150, 108, 62), (188, 142, 88))        # shadow, base, light
SILVER = ((108, 116, 126), (176, 186, 196), (234, 240, 246))
COPPER = ((118, 58, 34), (190, 100, 60), (238, 150, 98))
TORCH_STICK = (74, 52, 30)
TORCH_FLAME = ((170, 20, 12), (255, 62, 40), (255, 176, 140))


def circuit():
    """A wooden board with silver traces, a copper chip at the top middle and a
    redstone torch either side of it - the recipe's own layout, read top down.
    """
    px = _canvas()
    # the board: planks, lit along the top, shadowed along the bottom
    for y in range(5, 14):
        for x in range(1, 15):
            tone = PLANK[1]
            if y == 5 or x == 1:
                tone = PLANK[2]
            if y == 13 or x == 14:
                tone = PLANK[0]
            px[y][x] = _rgb(tone)
    # silver traces: a bus across the middle, two legs down, pads at the ends
    for x in range(3, 13):
        px[9][x] = _rgb(SILVER[1])
    for y in range(6, 13):
        px[y][4] = _rgb(SILVER[1])
        px[y][11] = _rgb(SILVER[1])
    for (x, y) in ((4, 12), (11, 12), (3, 9), (12, 9)):
        px[y][x] = _rgb(SILVER[2])
    for (x, y) in ((5, 12), (12, 12), (4, 10), (13, 9)):
        px[y][x] = _rgb(SILVER[0])
    # the copper chip, standing on the top edge, with silver legs into the bus
    for y in range(3, 8):
        for x in range(6, 10):
            tone = COPPER[1]
            if y == 3 or x == 6:
                tone = COPPER[2]
            if y == 7 or x == 9:
                tone = COPPER[0]
            px[y][x] = _rgb(tone)
    px[8][7] = _rgb(SILVER[2])
    px[8][8] = _rgb(SILVER[1])
    # the two torches, one either side of the chip
    for x in (2, 13):
        for y in (3, 4):
            px[y][x] = _rgb(TORCH_STICK)
        px[2][x] = _rgb(TORCH_FLAME[1])
        px[1][x] = _rgb(TORCH_FLAME[2])
        px[2][x + (1 if x == 2 else -1)] = _rgb(TORCH_FLAME[0])
    return px


# -- the motor ---------------------------------------------------------------

REDSTONE = ((96, 8, 6), (190, 22, 14), (255, 88, 64))
SLIME = (126, 196, 96)


def motor():
    """An electric motor on its side: a silver drum with its windings showing
    through a redstone band, end plates, two feet, and the shaft out of the
    right-hand end - capped in a sticky piston's slime green.
    """
    px = _canvas()
    top, bottom = 4, 11
    # the drum, shaded as a cylinder: lit along the top, dark along the bottom
    for y in range(top, bottom + 1):
        t = (y - top) / float(bottom - top)
        tone = SILVER[2] if t < 0.2 else SILVER[1] if t < 0.7 else SILVER[0]
        for x in range(2, 12):
            px[y][x] = _rgb(tone)
    # a cooling rib either side of the band, set in a shade darker
    for x in (4, 9):
        for y in range(top + 1, bottom):
            px[y][x] = _rgb(SILVER[0] if y > top + 1 else SILVER[1])
    # the redstone band round the middle, over the windings
    for y in range(top, bottom + 1):
        t = (y - top) / float(bottom - top)
        tone = REDSTONE[2] if t < 0.2 else REDSTONE[1] if t < 0.7 else REDSTONE[0]
        for x in (6, 7):
            px[y][x] = _rgb(tone)
    # end plates, a step proud of the drum
    for x in (1, 12):
        for y in range(top + 1, bottom):
            px[y][x] = _rgb(TUNGSTEN[2] if y == top + 1 else TUNGSTEN[1])
        px[bottom - 1][x] = _rgb(TUNGSTEN[0])
    # the shaft, and its slime-green end
    for x in (13, 14):
        px[7][x] = _rgb(SILVER[2])
        px[8][x] = _rgb(SILVER[0])
    px[7][15] = _rgb(SLIME)
    px[8][15] = _rgb(SLIME)
    # two feet to bolt it down by
    for x in (3, 4, 9, 10):
        px[12][x] = _rgb(TUNGSTEN[1])
    for x in (2, 3, 4, 5, 8, 9, 10, 11):
        px[13][x] = _rgb(TUNGSTEN[0])
    return px


# -- the coolant -------------------------------------------------------------

GLASS = (206, 234, 244)
STORM = ((24, 92, 150), (70, 182, 222), (196, 246, 255))     # deep, fluid, spray


def coolant():
    """A canister of coolant: copper caps top and bottom, a glass wall, and
    inside it the storm the typhoon rods were made of, still turning - pale
    streaks wound round the fluid in a spiral.
    """
    px = _canvas()
    left, right, top, bottom = 4, 11, 3, 12
    # the fluid, darker towards the right-hand wall, with a spiral of spray
    for y in range(top, bottom + 1):
        for x in range(left, right + 1):
            px[y][x] = _rgb(STORM[1] if x < right - 1 else STORM[0])
    for y in range(top, bottom + 1):
        # two turns of the spiral as it climbs the canister
        x = left + 1 + int(round(2.5 + 2.5 * math.sin((y - top) * 0.9)))
        px[y][x] = _rgb(STORM[2])
        if x + 1 <= right - 1:
            px[y][x + 1] = _rgb(STORM[1])
    # the glass: a lit wall down the left, and its edges
    for y in range(top, bottom + 1):
        px[y][left] = _rgb(GLASS)
        px[y][right] = _rgb(STORM[0])
    # copper caps, with a lit rim and a dark underside
    for (row, cap) in ((top - 2, 0), (top - 1, 1), (bottom + 1, 0), (bottom + 2, 1)):
        for x in range(left - 1, right + 2):
            tone = COPPER[2] if cap == 0 else COPPER[1]
            if x == right + 1:
                tone = COPPER[0]
            px[row][x] = _rgb(tone)
    # the valve on top
    px[top - 3][7] = _rgb(COPPER[2])
    px[top - 3][8] = _rgb(COPPER[1])
    return px


# -- the goggles -------------------------------------------------------------

ENDERITE = ((10, 47, 46), (27, 122, 107), (95, 245, 216))      # the ore's own
EYE = ((18, 84, 40), (52, 170, 82), (182, 255, 168))           # greener than the frame
PUPIL = (6, 16, 14)


def goggles():
    """A pair of goggles seen from the front: an enderite strap across the
    top, two round enderite frames with a bridge between them, and in each an
    eye of ender - green, lit at the top left, with its dark slit of a pupil.
    """
    px = _canvas()
    # the strap, above the frames, from edge to edge
    for x in range(16):
        px[3][x] = _rgb(ENDERITE[1])
        px[4][x] = _rgb(ENDERITE[0])
    for cx in (3.5, 11.5):
        cy = 9.0
        # a buckle joining each frame to the strap
        for y in (5,):
            px[y][int(cx)] = _rgb(ENDERITE[1])
            px[y][int(cx) + 1] = _rgb(ENDERITE[0])
        for y in range(16):
            for x in range(16):
                r = math.hypot(x + 0.5 - (cx + 0.5), y - cy)
                if r > 3.5:
                    continue
                lit = (cx - x) + (cy - y)
                if r > 2.4:
                    # the frame, lit along its top left
                    colour = ENDERITE[2] if lit > 2.0 else ENDERITE[1] if lit > -1.0 else ENDERITE[0]
                else:
                    colour = EYE[2] if lit > 1.4 else EYE[1] if lit > -1.0 else EYE[0]
                px[y][x] = _rgb(colour)
        # the pupil: a slit down the middle of the eye
        for y in (8, 9, 10):
            px[y][int(cx) + (1 if y == 9 else 0)] = _rgb(PUPIL)
    # the bridge over the nose
    for x in (7, 8):
        px[8][x] = _rgb(ENDERITE[2])
        px[9][x] = _rgb(ENDERITE[0])
    return px


# -- the reactor -------------------------------------------------------------

NEON = (48, 196, 255)
VIOLET_RING = (160, 84, 255)
VIOLET_DEEP = (96, 36, 210)
CORE = (240, 214, 255)
STAR = (255, 246, 255)


def reactor():
    """A nether star in a reactor: the chestplate's disc grown to fill the
    slot, housed in tungsten and titanium with four bolts, a neon ring inside
    the housing, and the star burning white at the centre.
    """
    px = _canvas()
    c = 7.5
    for y in range(16):
        for x in range(16):
            dx, dy = x - c, y - c
            r = math.hypot(dx, dy) / 7.6
            if r > 1.0:
                continue
            # the light falls from the top left, as on every sprite
            lit = (-dx - dy) / (7.6 * 1.414)
            if r > 0.86:
                colour = TUNGSTEN[2] if lit > 0.3 else TUNGSTEN[1] if lit > -0.3 else TUNGSTEN[0]
            elif r > 0.66:
                colour = TITANIUM[2] if lit > 0.35 else TITANIUM[1] if lit > -0.35 else TITANIUM[0]
            elif r > 0.52:
                colour = NEON
            elif r > 0.36:
                colour = VIOLET_RING
            elif r > 0.2:
                colour = VIOLET_DEEP
            else:
                colour = CORE
            px[y][x] = _rgb(colour)
    # the housing's four bolts, on the diagonals
    for (x, y) in ((4, 4), (11, 4), (4, 11), (11, 11)):
        px[y][x] = _rgb(TITANIUM[2])
        px[y + 1][x + 1] = _rgb(TUNGSTEN[0])
    # the star: four points out through the violet from a white centre
    for d in (1, 2, 3):
        for (x, y) in ((7, 7 - d), (8, 8 + d), (7 - d, 8), (8 + d, 7)):
            px[y][x] = _rgb(STAR if d < 3 else CORE)
    for (x, y) in ((7, 7), (8, 7), (7, 8), (8, 8)):
        px[y][x] = _rgb(STAR)
    return px


PAINTED = {CIRCUIT["id"]: circuit, REACTOR["id"]: reactor, MOTOR["id"]: motor,
           COOLANT["id"]: coolant, GOGGLES["id"]: goggles}


def texture(item, assets):
    """The item's 16x16 sprite, recoloured or painted."""
    if item["id"] in PAINTED:
        return PAINTED[item["id"]]()
    palette = recolor.parse_palette(item["colors"], "%s: colors" % item["id"])
    _, _, source = assets.item(item["template"])
    return recolor.recolor_all(source, palette)
