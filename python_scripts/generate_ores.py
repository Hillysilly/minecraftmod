#!/usr/bin/env python3
"""
generate_ores.py - Generate 16x16 Minecraft-style ore textures from JSON files.

Every ore is described by a small JSON file whose core is three colors
(highlight / base / shadow) used to shade the ore blobs. The surrounding rock
comes from a background palette that follows the same three-color model, so an
ore is fully described by six colors plus a few shape knobs.

Usage:
    python generate_ores.py                              # ores/ -> out/
    python generate_ores.py ores/diamond_ore.json -o textures
    python generate_ores.py ores --scale 16 --sheet out/preview.png
    python generate_ores.py ores/gold_ore.json --variants 4
    python generate_ores.py --list-backgrounds

Output is a true 16x16 RGBA PNG (drop straight into a resource pack).
--scale additionally writes an upscaled copy for eyeballing on screen.

No third-party dependencies: PNGs are encoded with zlib from the stdlib.
"""

import argparse
import json
import os
import random
import struct
import sys
import zlib

SIZE = 16

# --------------------------------------------------------------------------
# JSON format
# --------------------------------------------------------------------------
#
# {
#   "name": "diamond_ore",          # output filename stem (optional; defaults
#                                   #   to the JSON filename)
#   "colors": {                     # REQUIRED - the three ore colors
#     "highlight": "#9BF6EC",       #   lit top-left edge of each blob
#     "base":      "#4AE0D2",       #   body of the blob
#     "shadow":    "#2E9C96"        #   shaded bottom-right edge
#   },
#   "background": "stone",          # preset name, or an inline object using
#                                   #   the same three keys as "colors"
#   "clusters": 4,                  # how many ore blobs to scatter (1-8)
#   "cluster_size": 6,              # target pixels per blob (1-40)
#   "sparkle": true,                # add a bright glint pixel to each blob
#   "grain": 8,                     # per-pixel brightness noise on the rock
#   "tileable": true,               # wrap blobs and rock noise so it tiles seamlessly
#   "seed": 1901                    # omit for a seed derived from the name
# }
#
# A file may also hold a list of these objects, or {"ores": [ ... ]}.

BACKGROUNDS = {
    "stone":      {"highlight": "#9A9A9A", "base": "#7E7E7E", "shadow": "#666666"},
    "deepslate":  {"highlight": "#62626A", "base": "#4E4E52", "shadow": "#3A3A3E"},
    "netherrack": {"highlight": "#8B3E3E", "base": "#6E3232", "shadow": "#4E2222"},
    "end_stone":  {"highlight": "#EAF3B6", "base": "#DDE0A2", "shadow": "#BCBE86"},
    "blackstone": {"highlight": "#3B3540", "base": "#2C2731", "shadow": "#1E1A22"},
    "basalt":     {"highlight": "#5A5A61", "base": "#494950", "shadow": "#37373D"},
    "sandstone":  {"highlight": "#EDE0B0", "base": "#DBCE96", "shadow": "#B7AB76"},
    "tuff":       {"highlight": "#7B7B72", "base": "#6B6B62", "shadow": "#55554E"},
}

COLOR_KEYS = ("highlight", "base", "shadow")

KNOWN_KEYS = {
    "name", "colors", "background", "clusters", "cluster_size",
    "sparkle", "grain", "tileable", "seed",
}


class OreError(Exception):
    """A bad ore definition, reported with the file it came from."""


# --------------------------------------------------------------------------
# PNG encoding (stdlib only)
# --------------------------------------------------------------------------

def _chunk(tag, data):
    return (struct.pack(">I", len(data)) + tag + data
            + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF))


def _ensure_dir(path):
    if not os.path.isdir(path):
        os.makedirs(path)


def write_png(path, pixels):
    """Write a list of rows of (r, g, b, a) tuples as an RGBA PNG."""
    height = len(pixels)
    width = len(pixels[0])
    raw = bytearray()
    for row in pixels:
        raw.append(0)                       # filter type 0 (None)
        for r, g, b, a in row:
            raw += bytes((r, g, b, a))
    png = (b"\x89PNG\r\n\x1a\n"
           + _chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
           + _chunk(b"IDAT", zlib.compress(bytes(raw), 9))
           + _chunk(b"IEND", b""))
    parent = os.path.dirname(os.path.abspath(path))
    if parent:
        _ensure_dir(parent)
    with open(path, "wb") as fh:
        fh.write(png)


def upscale(pixels, factor):
    out = []
    for row in pixels:
        wide = []
        for px in row:
            wide.extend([px] * factor)
        out.extend([wide] * factor)
    return out


# --------------------------------------------------------------------------
# Colors
# --------------------------------------------------------------------------

def parse_color(value, where):
    """Accept a hex string (#rgb / #rrggbb / #rrggbbaa) or [r, g, b(, a)]."""
    if isinstance(value, (list, tuple)):
        if len(value) not in (3, 4):
            raise OreError("%s: color list needs 3 or 4 numbers, got %d"
                           % (where, len(value)))
        vals = [int(v) for v in value]
        if any(v < 0 or v > 255 for v in vals):
            raise OreError("%s: color channels must be 0-255" % where)
        return tuple(vals) if len(vals) == 4 else tuple(vals) + (255,)

    if not isinstance(value, str):
        raise OreError("%s: expected a hex string or [r, g, b], got %r" % (where, value))

    text = value.strip().lstrip("#")
    if len(text) == 3:
        text = "".join(c * 2 for c in text)
    if len(text) == 6:
        text += "ff"
    if len(text) != 8:
        raise OreError("%s: %r is not a #rgb / #rrggbb / #rrggbbaa color" % (where, value))
    try:
        return tuple(int(text[i:i + 2], 16) for i in (0, 2, 4, 6))
    except ValueError:
        raise OreError("%s: %r contains non-hex digits" % (where, value))


def parse_palette(value, where):
    """Resolve a background preset name or an inline three-color object."""
    if isinstance(value, str):
        key = value.strip().lower()
        if key not in BACKGROUNDS:
            raise OreError("%s: unknown background %r (known: %s)"
                           % (where, value, ", ".join(sorted(BACKGROUNDS))))
        value = BACKGROUNDS[key]
    if not isinstance(value, dict):
        raise OreError("%s: expected a preset name or an object with %s"
                       % (where, "/".join(COLOR_KEYS)))
    missing = [k for k in COLOR_KEYS if k not in value]
    if missing:
        raise OreError("%s: missing color(s): %s" % (where, ", ".join(missing)))
    return dict((k, parse_color(value[k], "%s.%s" % (where, k))) for k in COLOR_KEYS)


def shift(color, amount):
    """Nudge brightness by `amount` per channel, keeping alpha."""
    r, g, b, a = color
    clamp = lambda v: 0 if v < 0 else (255 if v > 255 else v)
    return (clamp(r + amount), clamp(g + amount), clamp(b + amount), a)


def mix(color, other, t):
    r1, g1, b1, a1 = color
    r2, g2, b2, _ = other
    lerp = lambda x, y: int(round(x + (y - x) * t))
    return (lerp(r1, r2), lerp(g1, g2), lerp(b1, b2), a1)


# --------------------------------------------------------------------------
# Ore definitions
# --------------------------------------------------------------------------

def load_definitions(path):
    """Read one JSON file; return a list of (raw definition, label) pairs."""
    with open(path, "r", encoding="utf-8") as fh:
        try:
            data = json.load(fh)
        except ValueError as exc:
            raise OreError("%s: invalid JSON (%s)" % (path, exc))

    if isinstance(data, dict) and "ores" in data:
        data = data["ores"]
    entries = data if isinstance(data, list) else [data]

    stem = os.path.splitext(os.path.basename(path))[0]
    out = []
    for index, entry in enumerate(entries):
        if not isinstance(entry, dict):
            raise OreError("%s: entry %d is %s, expected an object"
                           % (path, index, type(entry).__name__))
        label = "%s[%d]" % (path, index) if len(entries) > 1 else path
        entry.setdefault("name", stem if len(entries) == 1
                         else "%s_%d" % (stem, index + 1))
        out.append((entry, label))
    return out


def normalize(spec, label):
    """Validate a raw definition and fill in defaults."""
    unknown = sorted(set(spec) - KNOWN_KEYS)
    if unknown:
        sys.stderr.write("warning: %s: ignoring unknown key(s): %s\n"
                         % (label, ", ".join(unknown)))

    if "colors" not in spec:
        raise OreError('%s: missing required "colors" (%s)'
                       % (label, ", ".join(COLOR_KEYS)))

    name = str(spec.get("name") or "ore")

    def number(key, default, low, high):
        value = spec.get(key, default)
        if isinstance(value, bool) or not isinstance(value, (int, float)):
            raise OreError('%s: "%s" must be a number, got %r' % (label, key, value))
        if not (low <= value <= high):
            raise OreError('%s: "%s" must be between %s and %s, got %s'
                           % (label, key, low, high, value))
        return value

    seed = spec.get("seed")
    if seed is None:
        seed = zlib.crc32(name.encode("utf-8"))
    elif isinstance(seed, bool) or not isinstance(seed, int):
        raise OreError('%s: "seed" must be an integer, got %r' % (label, seed))

    return {
        "name": name,
        "colors": parse_palette(spec["colors"], "%s: colors" % label),
        "background": parse_palette(spec.get("background", "stone"),
                                    "%s: background" % label),
        "clusters": int(number("clusters", 4, 1, 8)),
        "cluster_size": int(number("cluster_size", 6, 1, 40)),
        "grain": int(number("grain", 8, 0, 40)),
        "sparkle": bool(spec.get("sparkle", False)),
        "tileable": bool(spec.get("tileable", True)),
        "seed": seed,
    }


# --------------------------------------------------------------------------
# Texture generation
# --------------------------------------------------------------------------

def _value_noise(rng, cells, wrap):
    """Bilinear-interpolated lattice noise over the 16x16 grid, in 0..1.

    With `wrap` the lattice edges are shared, so the field is seamless and the
    rock tiles as cleanly as the ore blobs do.
    """
    lattice = [[rng.random() for _ in range(cells + 1)] for _ in range(cells + 1)]
    if wrap:
        for row in lattice:
            row[cells] = row[0]
        lattice[cells] = list(lattice[0])
    step = float(SIZE) / cells
    field = []
    for y in range(SIZE):
        gy = y / step
        y0 = int(gy)
        ty = gy - y0
        row = []
        for x in range(SIZE):
            gx = x / step
            x0 = int(gx)
            tx = gx - x0
            top = lattice[y0][x0] * (1 - tx) + lattice[y0][x0 + 1] * tx
            bot = lattice[y0 + 1][x0] * (1 - tx) + lattice[y0 + 1][x0 + 1] * tx
            row.append(top * (1 - ty) + bot * ty)
        field.append(row)
    return field


def draw_rock(rng, palette, grain, tileable):
    """Three-tone noisy rock background."""
    coarse = _value_noise(rng, 6, tileable)
    fine = _value_noise(rng, 16, tileable)
    pixels = []
    for y in range(SIZE):
        row = []
        for x in range(SIZE):
            n = 0.45 * coarse[y][x] + 0.55 * fine[y][x] + rng.uniform(-0.06, 0.06)
            if n < 0.40:
                color = palette["shadow"]
            elif n > 0.63:
                color = palette["highlight"]
            else:
                color = palette["base"]
            if grain:
                color = shift(color, rng.randint(-grain, grain))
            row.append(color)
        pixels.append(row)
    return pixels


def _neighbors(x, y, tileable):
    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        nx, ny = x + dx, y + dy
        if tileable:
            yield nx % SIZE, ny % SIZE
        elif 0 <= nx < SIZE and 0 <= ny < SIZE:
            yield nx, ny


def _distance(a, b, tileable):
    dx = abs(a[0] - b[0])
    dy = abs(a[1] - b[1])
    if tileable:
        dx = min(dx, SIZE - dx)
        dy = min(dy, SIZE - dy)
    return (dx * dx + dy * dy) ** 0.5


def grow_blob(rng, start, target, taken, tileable):
    """Grow a chunky blob of `target` pixels out from `start`.

    Candidates touching the blob on more than one side win, so blobs fill out
    into rounded clumps instead of wandering off as one-pixel worms.
    """
    blob = {start}
    while len(blob) < target:
        candidates = {}
        for cx, cy in blob:
            for p in _neighbors(cx, cy, tileable):
                if p in blob or p in taken:
                    continue
                candidates[p] = candidates.get(p, 0) + 1
        if not candidates:
            break
        best = max(candidates.values())
        blob.add(rng.choice(sorted(p for p, n in candidates.items() if n == best)))
    return blob


def place_blobs(rng, count, size, tileable):
    """Scatter `count` blobs, keeping their seed pixels spread apart."""
    taken = set()
    centers = []
    blobs = []
    for _ in range(count):
        start = None
        for attempt in range(60):
            candidate = (rng.randrange(SIZE), rng.randrange(SIZE))
            if candidate in taken:
                continue
            if all(_distance(candidate, c, tileable) >= 4 for c in centers):
                start = candidate
                break
            start = candidate           # last resort: take what we can get
        if start is None or start in taken:
            continue
        blob = grow_blob(rng, start, size, taken, tileable)
        taken |= blob
        centers.append(start)
        blobs.append(blob)
    return blobs


def shade_blob(blob, colors, tileable, sparkle):
    """Light the top-left edge, shade the bottom-right, fill the rest."""
    def member(x, y):
        if tileable:
            return (x % SIZE, y % SIZE) in blob
        return (x, y) in blob

    shaded = {}
    for x, y in blob:
        lit = not member(x - 1, y) or not member(x, y - 1)
        dark = not member(x + 1, y) or not member(x, y + 1)
        if lit and not dark:
            shaded[(x, y)] = colors["highlight"]
        elif dark and not lit:
            shaded[(x, y)] = colors["shadow"]
        else:
            shaded[(x, y)] = colors["base"]

    if sparkle and blob:
        glint = min(blob, key=lambda p: (p[1], p[0]))
        shaded[glint] = mix(colors["highlight"], (255, 255, 255, 255), 0.5)
    return shaded


def render(ore, seed_offset=0):
    """Render one normalized ore definition into 16x16 rows of RGBA tuples."""
    rng = random.Random(ore["seed"] + seed_offset)
    pixels = draw_rock(rng, ore["background"], ore["grain"], ore["tileable"])
    for blob in place_blobs(rng, ore["clusters"], ore["cluster_size"], ore["tileable"]):
        for (x, y), color in shade_blob(blob, ore["colors"], ore["tileable"],
                                        ore["sparkle"]).items():
            pixels[y][x] = color
    return pixels


# --------------------------------------------------------------------------
# Contact sheet
# --------------------------------------------------------------------------

def build_sheet(tiles, scale=4, pad=2, columns=None):
    """Lay rendered textures out in a padded grid for a quick preview."""
    if not tiles:
        raise OreError("nothing to put on the contact sheet")
    if columns is None:
        columns = min(len(tiles), 6)
    rows = (len(tiles) + columns - 1) // columns
    tile = SIZE * scale
    bg = (26, 26, 30, 255)
    width = columns * tile + pad * (columns + 1)
    height = rows * tile + pad * (rows + 1)
    sheet = [[bg] * width for _ in range(height)]
    for index, pixels in enumerate(tiles):
        big = upscale(pixels, scale)
        ox = pad + (index % columns) * (tile + pad)
        oy = pad + (index // columns) * (tile + pad)
        for y, row in enumerate(big):
            sheet[oy + y][ox:ox + tile] = row
    return sheet


# --------------------------------------------------------------------------
# CLI
# --------------------------------------------------------------------------

def collect_files(inputs):
    files = []
    for item in inputs:
        if os.path.isdir(item):
            found = sorted(os.path.join(item, f) for f in os.listdir(item)
                           if f.lower().endswith(".json"))
            if not found:
                sys.stderr.write("warning: no .json files in %s\n" % item)
            files.extend(found)
        elif os.path.isfile(item):
            files.append(item)
        else:
            raise OreError("no such file or directory: %s" % item)
    return files


def main(argv=None):
    parser = argparse.ArgumentParser(
        description="Generate 16x16 Minecraft-style ore textures from JSON files.")
    parser.add_argument("inputs", nargs="*", default=["ores"],
                        help="JSON files or directories of them (default: ores)")
    parser.add_argument("-o", "--out", default="out",
                        help="output directory (default: out)")
    parser.add_argument("--scale", type=int, default=0, metavar="N",
                        help="also write an Nx upscaled preview per texture")
    parser.add_argument("--variants", type=int, default=1, metavar="N",
                        help="render N seed variants of each ore (default: 1)")
    parser.add_argument("--sheet", metavar="PATH",
                        help="also write a contact sheet of every texture")
    parser.add_argument("--list-backgrounds", action="store_true",
                        help="print the built-in background presets and exit")
    args = parser.parse_args(argv)

    if args.list_backgrounds:
        for name in sorted(BACKGROUNDS):
            colors = BACKGROUNDS[name]
            print("%-12s %s" % (name, "  ".join("%s=%s" % (k, colors[k])
                                                for k in COLOR_KEYS)))
        return 0

    if args.variants < 1:
        parser.error("--variants must be at least 1")
    if args.scale < 0:
        parser.error("--scale cannot be negative")

    try:
        files = collect_files(args.inputs)
        if not files:
            raise OreError("no ore definitions found in: %s" % ", ".join(args.inputs))

        tiles = []
        written = 0
        for path in files:
            for spec, label in load_definitions(path):
                ore = normalize(spec, label)
                for variant in range(args.variants):
                    pixels = render(ore, seed_offset=variant)
                    stem = ore["name"]
                    if args.variants > 1:
                        stem = "%s_v%d" % (stem, variant + 1)
                    target = os.path.join(args.out, stem + ".png")
                    write_png(target, pixels)
                    written += 1
                    print("%-42s <- %s" % (target, label))
                    if args.scale > 1:
                        big = os.path.join(args.out, "%s@%dx.png" % (stem, args.scale))
                        write_png(big, upscale(pixels, args.scale))
                    tiles.append(pixels)

        if args.sheet:
            write_png(args.sheet, build_sheet(tiles))
            print("%-42s <- contact sheet (%d textures)" % (args.sheet, len(tiles)))

        print("done: %d texture(s) in %s" % (written, args.out))
    except OreError as exc:
        sys.stderr.write("error: %s\n" % exc)
        return 1
    except (IOError, OSError) as exc:
        sys.stderr.write("error: %s\n" % exc)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
