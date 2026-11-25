"""The Assassin's Cloak: a dark hood dropped by ring-3 assassins.

Its stats are an iron helmet's (the mod builds it from ArmorMaterials.IRON);
only the look is its own, painted here:

* the inventory icon, a 16x16 hood with its opening in shadow and two faint
  red eyes in it;
* the worn sheet, a 64x32 humanoid equipment layer. Only the head part is
  painted: cloth over the top, sides and back, a brim and two drapes framing
  the face, which is left clear so the wearer's face shows inside the hood.

Painted by hand as character grids, like the other painted items, so it can
be edited by eye. Never seen in game when written (2026-11-01).
"""

ID = "assassin_cloak"
DISPLAY_NAME = "Assassin's Cloak"

_COLORS = {
    ".": (0, 0, 0, 0),
    "o": (18, 14, 22, 255),     # outline
    "s": (9, 7, 11, 255),       # the shadow inside the hood
    "d": (36, 31, 44, 255),     # cloth, dark side
    "m": (52, 45, 63, 255),     # cloth
    "h": (74, 65, 88, 255),     # cloth, lit edge
    "r": (138, 24, 24, 255),    # eyes in the dark
}

_ICON = (
    "......oooo......",
    ".....ohhmmo.....",
    "....ohhmmmdo....",
    "...ohmmmmmddo...",
    "...ohmoooodd o..",
    "..ohmossssoddo..",
    "..ohmssssssddo..",
    "..ohmsrssrsddo..",
    "..ohmssssssddo..",
    "..ohmmssssmddo..",
    ".ohhmmmssmmdddo.",
    ".ohmmmmmmmmdddo.",
    "ohhmmmmmmmmmdddo",
    "ohmmmmmmmmmmdddo",
    "ohmmmmmmmmmmdddo",
    "oooooooooooooooo",
)


def _grid(rows, width):
    pixels = []
    for row in rows:
        row = row.replace(" ", "d")
        if len(row) != width:
            raise ValueError("assassin cloak: a row is %d wide, not %d: %r"
                             % (len(row), width, row))
        pixels.append([_COLORS[c] for c in row])
    return pixels


def icon():
    """The 16x16 inventory sprite."""
    return _grid(_ICON, 16)


def _cloth(x, y):
    """Cloth with a little weave, the same every run."""
    n = (x * 7 + y * 13 + (x * y) % 5) % 9
    return _COLORS["h"] if n == 0 else _COLORS["d"] if n in (1, 2, 3) else _COLORS["m"]


def worn():
    """The 64x32 humanoid layer: the hood over the head box.

    The head box's faces sit on the sheet as on a player skin: top at (8,0),
    right side at (0,8), front at (8,8), left side at (16,8), back at (24,8),
    each 8x8.
    """
    sheet = [[_COLORS["."] for _ in range(64)] for _ in range(32)]

    def paint(x0, y0, keep=lambda x, y: True, shade_bottom=True):
        for y in range(8):
            for x in range(8):
                if keep(x, y):
                    color = _cloth(x0 + x, y0 + y)
                    if shade_bottom and y >= 6:
                        color = _COLORS["d"] if color != _COLORS["h"] else _COLORS["m"]
                    sheet[y0 + y][x0 + x] = color

    paint(8, 0, shade_bottom=False)          # top
    paint(0, 8)                              # right side
    paint(16, 8)                             # left side
    paint(24, 8)                             # back
    # Front: a brim two rows deep, then a drape down each edge; the face shows.
    paint(8, 8, keep=lambda x, y: y < 2 or x == 0 or x == 7)
    for x in range(1, 7):                    # the brim's underside in shadow
        sheet[9][8 + x] = _COLORS["o"]
    return sheet
