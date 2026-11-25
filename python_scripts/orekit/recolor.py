"""Recolouring vanilla textures from a three-colour palette.

The idea throughout: a vanilla texture supplies the *shape and shading*, the
ore's three colours supply the *hue*. Each pixel's brightness is normalised
against the brightest and darkest pixel of the region being recoloured, then
looked up in a shadow -> base -> highlight ramp. That keeps Mojang's pixel art
intact (the glints on a diamond, the bevel on an ingot) while making the result
unmistakably its own material.

Which pixels count as "the material" depends on what is being drawn, and each
case is worked out from the vanilla assets rather than hand-painted masks:

* ore blocks - a pixel is ore if its colour appears nowhere in the surrounding
  rock's palette. Comparing against the whole palette rather than the same pixel
  of `stone.png` sidesteps the fact that Mojang re-quantises the rock background
  when they draw an ore on top of it.
* tools - the wooden handle is byte-identical across iron/diamond/gold tools,
  so the pixels that *differ* between those three are exactly the head.
* items, storage blocks and armour - every opaque pixel is material.
* terrain blocks - every opaque pixel again, but see `recolor_terrain` for why
  they cannot be normalised the way the rest are.
"""

COLOR_KEYS = ("highlight", "base", "shadow")

# How far a pixel's colour must sit from every colour in the surrounding rock
# before it counts as ore. 10 cleanly separates every vanilla ore from both
# stone and deepslate, including coal, which is nearly rock-coloured.
ORE_THRESHOLD = 10

# How many levels of luminance the shadow -> highlight ramp covers when a
# terrain texture is recoloured with its own contrast kept - see
# `recolor_terrain`. 110 is about the span of the most contrasty ground vanilla
# draws (cobblestone 99, coarse dirt 108), so those two land just inside the
# full palette and everything flatter stays proportionally flatter.
REFERENCE_SPAN = 110.0


class RecolorError(Exception):
    """A palette or template that does not make sense."""


# ---------------------------------------------------------------------------
# Colours
# ---------------------------------------------------------------------------

def parse_color(value, where):
    """Accept `#rgb` / `#rrggbb` / `#rrggbbaa` or `[r, g, b(, a)]`."""
    if isinstance(value, (list, tuple)):
        if len(value) not in (3, 4):
            raise RecolorError("%s: colour list needs 3 or 4 numbers, got %d"
                               % (where, len(value)))
        vals = [int(v) for v in value]
        if any(v < 0 or v > 255 for v in vals):
            raise RecolorError("%s: colour channels must be 0-255" % where)
        return tuple(vals) if len(vals) == 4 else tuple(vals) + (255,)
    if not isinstance(value, str):
        raise RecolorError("%s: expected a hex string or [r, g, b], got %r" % (where, value))
    text = value.strip().lstrip("#")
    if len(text) == 3:
        text = "".join(c * 2 for c in text)
    if len(text) == 6:
        text += "ff"
    if len(text) != 8:
        raise RecolorError("%s: %r is not a #rgb / #rrggbb / #rrggbbaa colour"
                           % (where, value))
    try:
        return tuple(int(text[i:i + 2], 16) for i in (0, 2, 4, 6))
    except ValueError:
        raise RecolorError("%s: %r contains non-hex digits" % (where, value))


def parse_palette(value, where):
    """Resolve the three-colour object every ore is built from."""
    if not isinstance(value, dict):
        raise RecolorError("%s: expected an object with %s"
                           % (where, "/".join(COLOR_KEYS)))
    missing = [k for k in COLOR_KEYS if k not in value]
    if missing:
        raise RecolorError("%s: missing colour(s): %s" % (where, ", ".join(missing)))
    return dict((k, parse_color(value[k], "%s.%s" % (where, k))) for k in COLOR_KEYS)


def luminance(color):
    r, g, b = color[0], color[1], color[2]
    return 0.299 * r + 0.587 * g + 0.114 * b


def _lerp(a, b, t):
    return int(round(a + (b - a) * t))


def ramp(palette, t):
    """Sample the shadow -> base -> highlight ramp at `t` in [0, 1]."""
    if t <= 0.0:
        return palette["shadow"][:3]
    if t >= 1.0:
        return palette["highlight"][:3]
    if t < 0.5:
        lo, hi, local = palette["shadow"], palette["base"], t * 2.0
    else:
        lo, hi, local = palette["base"], palette["highlight"], (t - 0.5) * 2.0
    return tuple(_lerp(lo[i], hi[i], local) for i in range(3))


# ---------------------------------------------------------------------------
# Masks
# ---------------------------------------------------------------------------

def opaque_mask(pixels):
    """Every pixel that is not fully transparent."""
    return set((x, y)
               for y, row in enumerate(pixels)
               for x, px in enumerate(row) if px[3] > 0)


def ore_mask(ore_pixels, rock_pixels, threshold=ORE_THRESHOLD):
    """Pixels of an ore texture that are ore rather than surrounding rock."""
    rock_palette = set(px[:3] for row in rock_pixels for px in row)
    mask = set()
    for y, row in enumerate(ore_pixels):
        for x, px in enumerate(row):
            if px[3] == 0:
                continue
            distance = min(max(abs(px[i] - q[i]) for i in range(3))
                           for q in rock_palette)
            if distance > threshold:
                mask.add((x, y))
    if not mask:
        raise RecolorError("ore template is indistinguishable from its rock "
                           "background - nothing to recolour")
    return mask


def shared_mask(variants):
    """Pixels that are byte-identical across the same texture in several materials.

    For tools that is exactly the wooden handle, which every material shares;
    subtracting it from a tool's opaque pixels leaves the head.
    """
    if len(variants) < 2:
        raise RecolorError("need at least two material variants to compare")
    height = len(variants[0])
    width = len(variants[0][0])
    for v in variants:
        if len(v) != height or len(v[0]) != width:
            raise RecolorError("tool variants differ in size")

    mask = set()
    for y in range(height):
        for x in range(width):
            first = variants[0][y][x]
            if first[3] == 0:
                continue
            if all(v[y][x] == first for v in variants):
                mask.add((x, y))
    return mask


def palette_from(pixels, mask):
    """Read a shadow/base/highlight palette back off part of an existing texture.

    Every other palette in this mod is three colours an ore definition wrote
    down. The wooden grip vanilla puts on every tool is the one that is not: it
    belongs to no ore, it is identical in all of them, and it is already in the
    jar. So it is taken from vanilla's own art - darkest, median and brightest
    of the masked pixels - rather than written down here and kept in step with
    Mojang by hand.
    """
    if not mask:
        raise RecolorError("cannot take a palette from an empty mask")
    ranked = sorted(pixels[y][x][:3] for (x, y) in mask)
    ranked.sort(key=luminance)
    return {"shadow": ranked[0],
            "base": ranked[len(ranked) // 2],
            "highlight": ranked[-1]}



# ---------------------------------------------------------------------------
# Recolouring
# ---------------------------------------------------------------------------

def recolor(pixels, mask, palette):
    """Return a copy of `pixels` with every pixel in `mask` run through the ramp.

    Brightness is normalised across the masked region only, so a dark template
    (coal) and a bright one (diamond) both end up using the full palette.
    """
    if not mask:
        return [list(row) for row in pixels]
    lums = [luminance(pixels[y][x]) for (x, y) in mask]
    return _recolor_span(pixels, mask, palette, min(lums), max(lums))


def _recolor_span(pixels, mask, palette, lo, hi):
    """Run a mask through the ramp against an explicit brightness range.

    Clamped at both ends, because the range need not come from this image -
    see `recolor_matched`.
    """
    span = hi - lo
    out = [list(row) for row in pixels]
    for (x, y) in mask:
        src = pixels[y][x]
        t = 0.5 if span < 1e-6 else (luminance(src) - lo) / span
        r, g, b = ramp(palette, min(1.0, max(0.0, t)))
        out[y][x] = (r, g, b, src[3])
    return out


def recolor_all(pixels, palette):
    """Recolour every opaque pixel - items, storage blocks, armour."""
    return recolor(pixels, opaque_mask(pixels), palette)


def recolor_matched(pixels, palette, reference):
    """Recolour one image against *another* image's brightness range.

    For something vanilla draws twice - a trident's inventory sprite and the
    separate sheet its 3D model wears - normalising each against its own
    extremes is wrong, and wrong in a way that only shows on one of them.
    They are the same object, but the model sheet covers a much narrower
    range: 102 to 227, against the sprite's 55 to 255. Normalised on its own,
    that narrow band gets stretched across the whole palette, and the handle -
    which in vanilla is merely mid-grey, a little darker than the head - lands
    on the shadow colour. The model comes out as a bright head on a black
    stick, which is exactly what it looked like.

    Sharing one range puts the same material brightness on the same palette
    colour in both images, which is the only thing that makes them read as one
    object rather than two that happen to be the same hue.
    """
    mask = opaque_mask(pixels)
    reference_mask = opaque_mask(reference)
    if not mask or not reference_mask:
        return [list(row) for row in pixels]
    lums = [luminance(reference[y][x]) for (x, y) in reference_mask]
    lo, hi = min(lums), max(lums)
    span = hi - lo

    # ...and placed by brightness rather than by position along the ramp.
    #
    # A palette's three colours are not evenly spaced in brightness, and some
    # are wildly uneven: abyssal aquamarine runs shadow 5, base 29, highlight
    # 215, so the whole first half of its ramp lives in the dark. For a
    # sixteen-pixel sprite that is the point - the dark end is for crevices,
    # and almost every pixel sits up near the highlight. For a model seen at
    # arm's length it is a trap, because a broad flat area like a trident's
    # handle sits mid-ramp by rights and comes out black.
    #
    # So the target is a *luminance*, interpolated across the palette's own
    # range, and the ramp is then solved for the position that produces it.
    # The recoloured image keeps the source's brightness structure instead of
    # its ramp positions, which is what "the same object in another colour"
    # should have meant all along.
    dark, light = luminance(palette["shadow"]), luminance(palette["highlight"])

    out = [list(row) for row in pixels]
    for (x, y) in mask:
        src = pixels[y][x]
        t = 0.5 if span < 1e-6 else (luminance(src) - lo) / span
        t = min(1.0, max(0.0, t))
        r, g, b = ramp(palette, _t_for_luminance(palette, dark + (light - dark) * t, t))
        out[y][x] = (r, g, b, src[3])
    return out


def _t_for_luminance(palette, target, fallback, steps=20):
    """Where on the ramp a given brightness sits, by bisection.

    Falls back to the caller's linear position if the ramp is not brighter at
    the top than at the bottom, since bisection means nothing then. Twenty
    halvings of [0, 1] is finer than the eight bits the answer is rounded to.
    """
    low, high = luminance(palette["shadow"]), luminance(palette["highlight"])
    if high - low < 1e-6:
        return fallback
    lo_t, hi_t = 0.0, 1.0
    for _ in range(steps):
        mid = (lo_t + hi_t) / 2.0
        if luminance(ramp(palette, mid)) < target:
            lo_t = mid
        else:
            hi_t = mid
    return (lo_t + hi_t) / 2.0


def recolor_terrain(pixels, palette, contrast=1.0):
    """Recolour a terrain texture, keeping the contrast the source already has.

    Everywhere else here, brightness is normalised against the masked region's
    own darkest and brightest pixel, so every material fills the whole palette.
    That is right for an item - a diamond should glint - but wrong for ground.
    Vanilla's terrain textures differ enormously in how contrasty they are, and
    that difference is the art: `stone` spans 39 levels of luminance and reads
    as smooth rock, `cobblestone` spans 99 and reads as loose lumps. Stretching
    both to fill the palette erases exactly that distinction, and the flatter
    the source, the worse it gets - normalised stone turns its subtle grain
    into bright streaks that vanilla stone does not have.

    So the ramp is anchored to a fixed span instead of the texture's own: the
    mean pixel sits at the middle of the palette, and REFERENCE_SPAN levels of
    luminance cover the whole of it. A flat source stays flat and a lumpy one
    stays lumpy, in the new colours. `contrast` scales that if a definition
    wants to argue with the result.

    The mean is used rather than the midpoint because a few stray pixels - the
    grey pebbles in `dirt` - should not decide where the whole texture sits.
    """
    mask = opaque_mask(pixels)
    if not mask:
        return [list(row) for row in pixels]

    lums = [luminance(pixels[y][x]) for (x, y) in mask]
    mean = sum(lums) / len(lums)

    out = [list(row) for row in pixels]
    for (x, y) in mask:
        src = pixels[y][x]
        t = 0.5 + (luminance(src) - mean) * contrast / REFERENCE_SPAN
        r, g, b = ramp(palette, min(1.0, max(0.0, t)))
        out[y][x] = (r, g, b, src[3])
    return out


def composite(background, foreground, mask):
    """Paint `mask` pixels of `foreground` onto a copy of `background`.

    This is what lets an ore live in rock vanilla never put it in - End stone,
    say - by taking the blob shape from one vanilla ore and the surrounding
    stone from somewhere else entirely.
    """
    height = len(background)
    width = len(background[0])
    if len(foreground) != height or len(foreground[0]) != width:
        raise RecolorError("cannot composite textures of different sizes")
    out = [list(row) for row in background]
    for (x, y) in mask:
        out[y][x] = foreground[y][x]
    return out
