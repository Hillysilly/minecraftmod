"""Paint the nanotech suit's texture: a Mark 85-style Iron Man.

Standalone, not part of generate_ore_mod.py - the suit is Java plus
hand-written assets (see minecraftMod/.../nanotech/NanotechSuit.java). Writes
two 64x64 images in the standard (wide-arm) player-skin layout:

    textures/entity/nanotech_suit.png       the suit
    textures/entity/nanotech_suit_glow.png  opaque wherever the suit glows

The mod reads them with NanotechShell, which samples each of its tiles from
the skin pixel under it, so any Iron Man skin in the wide 64x64 layout can be
dropped in over nanotech_suit.png instead. The overlay layer (hat, jacket,
sleeves, trousers) is honoured where it is opaque.

    python paint_nanotech_suit.py [--preview out/nanotech_suit_preview.png]
"""

import argparse
import os
import struct
import zlib

MOD = os.path.join(os.path.dirname(__file__), "..", "minecraftMod", "src", "main",
                   "resources", "assets", "hillysillymod", "textures", "entity")

# -- palette ---------------------------------------------------------------

RED = (158, 27, 31)
RED_HI = (196, 40, 45)
RED_LO = (112, 17, 21)
GOLD = (217, 164, 65)
GOLD_HI = (240, 200, 102)
GOLD_LO = (170, 122, 40)
SEAM = (58, 30, 32)
SILVER = (178, 186, 196)
SILVER_LO = (120, 128, 140)
SOLE = (48, 46, 52)
EYE = (232, 252, 255)
CORE = (196, 248, 255)
RING = (110, 220, 245)

GLOWING = {EYE, CORE, RING}

# -- the skin layout ---------------------------------------------------------

# (u, v) texture offset and (w, h, d) box size of each part, wide arms
PARTS = {
    "head": ((0, 0), (8, 8, 8)),
    "body": ((16, 16), (8, 12, 4)),
    "right_arm": ((40, 16), (4, 12, 4)),
    "left_arm": ((32, 48), (4, 12, 4)),
    "right_leg": ((0, 16), (4, 12, 4)),
    "left_leg": ((16, 48), (4, 12, 4)),
}


def faces(part):
    """Each face's (u, v, width, height), seen from outside, upright."""
    (u, v), (w, h, d) = PARTS[part]
    return {
        "top": (u + d, v, w, d),
        "bottom": (u + d + w, v, w, d),
        "right": (u, v + d, d, h),        # the wearer's right side, front at the right edge
        "front": (u + d, v + d, w, h),
        "left": (u + d + w, v + d, d, h),  # front at the left edge
        "back": (u + d + w + d, v + d, w, h),
    }


class Canvas:
    def __init__(self, size=64):
        self.size = size
        self.px = [[(0, 0, 0, 0)] * size for _ in range(size)]

    def face(self, part, name, paint):
        """Fill one face; paint(x, y, w, h) gives an (r, g, b) or None."""
        u, v, w, h = faces(part)[name]
        for y in range(h):
            for x in range(w):
                colour = paint(x, y, w, h)
                if colour is not None:
                    self.px[v + y][u + x] = tuple(colour) + (255,)

    def write(self, path, scale=1):
        rows = []
        for row in self.px:
            line = b"".join(bytes(p) * scale for p in row)
            rows.extend([line] * scale)
        n = self.size * scale
        raw = b"".join(b"\x00" + r for r in rows)

        def chunk(kind, data):
            return (struct.pack(">I", len(data)) + kind + data
                    + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF))

        with open(path, "wb") as out:
            out.write(b"\x89PNG\r\n\x1a\n"
                      + chunk(b"IHDR", struct.pack(">IIBBBBB", n, n, 8, 6, 0, 0, 0))
                      + chunk(b"IDAT", zlib.compress(raw, 9))
                      + chunk(b"IEND", b""))


def shade(colour, x, y, w, h, seed=0):
    """Light from above and a little noise, so plates read as metal."""
    if colour in GLOWING:
        return colour
    k = 1.06 - 0.12 * (y / max(h - 1, 1))
    n = ((x * 73856093) ^ (y * 19349663) ^ (seed * 83492791)) & 0xFF
    k *= 0.95 + 0.05 * (n / 255.0)
    return tuple(max(0, min(255, round(c * k))) for c in colour)


# -- the suit --------------------------------------------------------------

def head(c):
    plate = [
        "rrrrrrrr",
        "rGGGGGGr",
        "rGHGGHGr",
        "rEEGGEEr",
        "rGgGGgGr",
        "rGGGGGGr",
        "rrGkkGrr",
        "rrGGGGrr",
    ]
    key = {"r": RED, "G": GOLD, "H": GOLD_HI, "g": GOLD_LO, "k": SEAM, "E": EYE}
    c.face("head", "front", lambda x, y, w, h: shade(key[plate[y][x]], x, y, w, h, 1))

    def side(front_at_right):
        def paint(x, y, w, h):
            edge = w - 1 if front_at_right else 0
            if 3 <= y <= 5 and x in (3, 4):
                return shade(SILVER if y == 4 else SILVER_LO, x, y, w, h, 2)  # earpiece
            if x == edge and 1 <= y <= 7:
                return SEAM  # where the faceplate meets the helmet
            return shade(RED_HI if y < 2 else RED, x, y, w, h, 3)
        return paint

    c.face("head", "right", side(True))
    c.face("head", "left", side(False))
    c.face("head", "top", lambda x, y, w, h:
           shade(RED_LO if x in (3, 4) else RED_HI, x, y, w, h, 4))
    c.face("head", "back", lambda x, y, w, h:
           shade(SEAM if y == 5 else (RED_LO if y > 5 else RED), x, y, w, h, 5))
    c.face("head", "bottom", lambda x, y, w, h: SEAM)


def body(c):
    def front(x, y, w, h):
        cx, cy = x - 3.5, y - 3.5
        if abs(cx) < 1 and abs(cy) < 1:
            return CORE
        if abs(cx) < 2 and abs(cy) < 2:
            # a lit ring at the four sides, the housing at the corners
            return RING if (abs(cx) < 1 or abs(cy) < 1) else SILVER_LO
        if y == 6 and 1 <= x <= 6:
            return SEAM  # under the chest plates
        if 7 <= y <= 10 and 2 <= x <= 5:
            if y in (8, 10) or (x == 3 and y == 9):
                return GOLD_LO  # the lines between the abdominal plates
            return shade(GOLD, x, y, w, h, 6)
        if y == 11:
            return GOLD_LO if 3 <= x <= 4 else RED_LO
        if y <= 1:
            return shade(RED_HI, x, y, w, h, 7)
        return shade(RED, x, y, w, h, 8)

    def back(x, y, w, h):
        if x in (3, 4) and 1 <= y <= 10:
            return SEAM if x == 3 else RED_LO  # spine
        if 2 <= y <= 6 and x in (1, 2, 5, 6):
            return shade(SILVER if y < 6 else SILVER_LO, x, y, w, h, 9)  # back flaps
        if y == 11:
            return RED_LO
        return shade(RED, x, y, w, h, 10)

    def side(x, y, w, h):
        if 6 <= y <= 10:
            return shade(GOLD, x, y, w, h, 11)
        if y == 11:
            return RED_LO
        return shade(RED, x, y, w, h, 12)

    c.face("body", "front", front)
    c.face("body", "back", back)
    c.face("body", "right", side)
    c.face("body", "left", side)
    c.face("body", "top", lambda x, y, w, h: shade(RED_HI, x, y, w, h, 13))
    c.face("body", "bottom", lambda x, y, w, h: SEAM)


def arm(c, part):
    def paint(x, y, w, h):
        if y <= 3:
            return shade(RED_HI if y == 0 else RED, x, y, w, h, 14)
        if y <= 6:
            return shade(GOLD_HI if y == 4 else GOLD, x, y, w, h, 15)
        if y == 7:
            return SEAM  # elbow
        if y == 10:
            return shade(SILVER, x, y, w, h, 16)  # wrist
        if y == 11:
            return shade(GOLD_LO if x % 2 else RED, x, y, w, h, 17)  # knuckles
        return shade(RED, x, y, w, h, 18)

    for name in ("front", "back", "right", "left"):
        c.face(part, name, paint)
    c.face(part, "top", lambda x, y, w, h: shade(RED_HI, x, y, w, h, 19))
    # the palm, pointed forward when the arm is raised
    c.face(part, "bottom", lambda x, y, w, h:
           CORE if x in (1, 2) and y in (1, 2) else (RING if 0 < x < 3 or 0 < y < 3 else RED_LO))


def leg(c, part):
    def paint(x, y, w, h):
        if y <= 4:
            return shade(RED, x, y, w, h, 20)
        if y == 5:
            return SEAM
        if y <= 8:
            if y == 6 and x in (1, 2):
                return SILVER  # kneecap
            return shade(GOLD, x, y, w, h, 21)
        if y == 9:
            return SEAM
        return shade(RED_HI if y == 10 else RED, x, y, w, h, 22)  # boot

    for name in ("front", "back", "right", "left"):
        c.face(part, name, paint)
    c.face(part, "top", lambda x, y, w, h: RED_LO)
    # boot jets
    c.face(part, "bottom", lambda x, y, w, h:
           CORE if x in (1, 2) and y in (1, 2) else SOLE)


def suit():
    c = Canvas()
    head(c)
    body(c)
    arm(c, "right_arm")
    arm(c, "left_arm")
    leg(c, "right_leg")
    leg(c, "left_leg")
    return c


def glow_of(c):
    g = Canvas()
    for y in range(64):
        for x in range(64):
            p = c.px[y][x]
            if p[3] and p[:3] in GLOWING:
                g.px[y][x] = p
    return g


def preview(c, path, scale=8):
    """Front and back views side by side, assembled like a player."""
    out = Canvas(size=40)

    def blit(part, name, ox, oy):
        u, v, w, h = faces(part)[name]
        for y in range(h):
            for x in range(w):
                out.px[oy + y][ox + x] = c.px[v + y][u + x]

    for ox, name, arms in ((2, "front", ("right_arm", "left_arm")),
                           (22, "back", ("left_arm", "right_arm"))):
        blit("head", name, ox + 4, 2)
        blit("body", name, ox + 4, 10)
        blit(arms[0], name, ox, 10)
        blit(arms[1], name, ox + 12, 10)
        legs = ("right_leg", "left_leg") if name == "front" else ("left_leg", "right_leg")
        blit(legs[0], name, ox + 4, 22)
        blit(legs[1], name, ox + 8, 22)
    out.write(path, scale)


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--preview", help="also write a front/back preview here")
    args = parser.parse_args()
    c = suit()
    c.write(os.path.join(MOD, "nanotech_suit.png"))
    glow_of(c).write(os.path.join(MOD, "nanotech_suit_glow.png"))
    print("wrote nanotech_suit.png and nanotech_suit_glow.png into", os.path.normpath(MOD))
    if args.preview:
        preview(c, args.preview)
        print("preview:", args.preview)


if __name__ == "__main__":
    main()
