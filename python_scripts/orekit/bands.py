"""Depth bands of the Deep Sea: how far you can see, by how deep you are.

The dimension used to be one column of water from the bedrock to the sky, the
same everywhere. These split it by height, so that going down is going
somewhere: the open water near the surface sees further than the overworld's
ocean does, and the abyss at the bottom sees almost nothing at all.

**They are not biomes**, whatever they look like. Two reasons, and both are
worth writing down because "make them biomes" is the obvious first idea:

* Minecraft's flat generator takes one fixed biome for the whole world and has
  no way to vary it by height. Getting biomes to change with depth means
  replacing the generator, which would cost the clean water column that makes
  the dimension what it is.
* Fog *distance* is not a biome property anyway. A biome chooses the water's
  colour. How far you can see through it is decided by the client at render
  time, which is the one place a biome cannot reach.

So a band is applied by the mod from the player's own y, and the JSON below is
its whole definition. Ordered from the floor up; each band runs from the
previous one's `max_y` to its own, and the last has none and runs to the top.
"""

import json
import os
import re

from . import recolor

ID_PATTERN = re.compile(r"^[a-z][a-z0-9_]*$")
BIOME_PATTERN = re.compile(r"^[a-z0-9_.-]+:[a-z0-9_./-]+$")


class BandError(Exception):
    """A malformed depth-band file, reported with the band that caused it."""


def _unknown(spec, known, where):
    # A leading underscore is a note to a reader, not a key: `_tags` beside
    # `tags` saying why that tag and not another, `_recipe` where there is no
    # recipe saying that the omission is deliberate. JSON has no comments and
    # these definitions are the place the reasoning belongs, so the schema
    # makes room for it rather than making every note a whitelist entry.
    extra = sorted(k for k in set(spec) - set(known) if not k.startswith("_"))
    if extra:
        raise BandError("%s: unknown key(s): %s (known: %s)"
                        % (where, ", ".join(extra), ", ".join(sorted(known))))


def _num(spec, key, default, low, high, where):
    value = spec.get(key, default)
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise BandError('%s: "%s" must be a number, got %r' % (where, key, value))
    if not (low <= value <= high):
        raise BandError('%s: "%s" must be between %s and %s, got %s'
                        % (where, key, low, high, value))
    return float(value)


def _int(spec, key, default, low, high, where):
    value = _num(spec, key, default, low, high, where)
    if int(value) != value:
        raise BandError('%s: "%s" must be a whole number, got %s'
                        % (where, key, value))
    return int(value)


def _bool(spec, key, default, where):
    value = spec.get(key, default)
    if not isinstance(value, bool):
        raise BandError('%s: "%s" must be true or false, got %r' % (where, key, value))
    return value


def _title(name):
    return " ".join(word.capitalize() for word in name.split("_"))


def normalize(raw, where, min_y, max_height):
    """Validate the whole file and return the bands with their ranges resolved.

    The ranges are worked out here rather than written out, because a band's
    floor is the one below it and saying so twice is how they drift apart.
    """
    if not isinstance(raw, dict):
        raise BandError("%s: expected a JSON object" % where)
    _unknown(raw, ("bands", "blend", "tints", "crush"), where)

    # How many blocks a boundary takes to cross, centred on it. A hard switch
    # is visible as a snap - the water changes depth and reach between one
    # block and the next - so the two bands are mixed across this window.
    blend = _num(raw, "blend", 5.0, 0.0, 64.0, where)

    listed = raw.get("bands")
    if not isinstance(listed, list) or not listed:
        raise BandError('%s: "bands" must be a non-empty list, floor first' % where)

    top = min_y + max_height
    out = []
    floor = min_y
    seen = set()

    for index, spec in enumerate(listed):
        bw = "%s: bands[%d]" % (where, index)
        if not isinstance(spec, dict):
            raise BandError("%s: expected an object" % bw)
        _unknown(spec, ("name", "display_name", "max_y", "fog_start", "fog_end",
                        "fog_color", "night_vision", "darkness",
                        "render_distance"), bw)

        name = spec.get("name")
        if not isinstance(name, str) or not ID_PATTERN.match(name):
            raise BandError('%s: "name" must be a lowercase identifier, got %r'
                            % (bw, name))
        if name in seen:
            raise BandError("%s: duplicate band name %r" % (bw, name))
        seen.add(name)
        bw = "%s: %s" % (where, name)

        last = index == len(listed) - 1
        if last:
            if "max_y" in spec:
                raise BandError('%s: the topmost band must not set "max_y" - it '
                                "runs to the top of the dimension (%d)" % (bw, top))
            ceiling = top
        else:
            if "max_y" not in spec:
                raise BandError('%s: needs a "max_y"; only the topmost band may '
                                "leave it out" % bw)
            ceiling = _num(spec, "max_y", None, min_y, top, bw)
            if int(ceiling) != ceiling:
                raise BandError('%s: "max_y" must be a whole number' % bw)
            ceiling = int(ceiling)
            if ceiling <= floor:
                raise BandError('%s: "max_y" is %d, which is not above the band '
                                "below it (%d) - bands are listed floor first and "
                                "may not overlap" % (bw, ceiling, floor))

        fog_start = _num(spec, "fog_start", 0.0, 0.0, 10000.0, bw)
        fog_end = _num(spec, "fog_end", 64.0, 0.1, 10000.0, bw)
        if fog_start >= fog_end:
            raise BandError('%s: "fog_start" (%s) must be less than "fog_end" '
                            "(%s), or the water closes in before it begins"
                            % (bw, fog_start, fog_end))

        try:
            colour = recolor.parse_color(spec.get("fog_color", "#0a2030"),
                                         "%s: fog_color" % bw)
        except recolor.RecolorError as exc:
            raise BandError(str(exc))

        out.append({
            "name": name,
            "display_name": spec.get("display_name", _title(name)),
            "min_y": floor,
            "max_y": ceiling,
            "fog_start": fog_start,
            "fog_end": fog_end,
            # as 0xRRGGBB, which is what the client wants
            "fog_color": (colour[0] << 16) | (colour[1] << 8) | colour[2],
            "night_vision": _bool(spec, "night_vision", True, bw),
            "darkness": _bool(spec, "darkness", False, bw),
            # 0 means "leave the player's own setting alone". See the note in
            # seabands.json for why any of the others are worth having.
            "render_distance": _int(spec, "render_distance", 0, 0, 32, bw),
        })
        floor = ceiling

    if out[-1]["max_y"] != top:
        raise BandError("%s: the bands stop at %d but the dimension runs to %d"
                        % (where, out[-1]["max_y"], top))

    # A window wider than the band it sits in would reach past its neighbour
    # into the one beyond, which this blends no further than.
    thinnest = min(b["max_y"] - b["min_y"] for b in out)
    if blend > thinnest:
        raise BandError("%s: \"blend\" is %s blocks but the thinnest band is only "
                        "%d - a window wider than a band would reach past its "
                        "neighbour" % (where, blend, thinnest))
    return {"blend": blend, "bands": out, "tints": _tints(raw, where, top),
            "crush": _crush(raw, where)}


def _crush(raw, where):
    """The crushing depth: how deep armour lets you go, and what it costs past that.

    The dimension is the only thing in the mod that fights back by existing.
    Past a depth the water itself does the damage, the rate grows the deeper
    you are, and the only thing that moves the line is what you are wearing -
    which is what makes the ore ladder a route down rather than a shopping
    list.

    `safe_y` is where a **full set** of that material stops protecting you.
    Partial sets interpolate: see CrushingDepth on the mod side for why a
    quarter of a set is worth a quarter of the difference rather than nothing.
    """
    if "crush" not in raw:
        return None
    crush = raw["crush"]
    cw = "%s: crush" % where
    if not isinstance(crush, dict):
        raise BandError("%s: expected an object" % cw)
    _unknown(crush, ("baseline_y", "blocks_per_damage", "interval_ticks",
                     "armor"), cw)

    listed = crush.get("armor")
    if not isinstance(listed, list) or not listed:
        raise BandError('%s: "armor" must be a non-empty list' % cw)

    armor = []
    seen = set()
    for index, spec in enumerate(listed):
        aw = "%s: armor[%d]" % (cw, index)
        if not isinstance(spec, dict):
            raise BandError("%s: expected an object" % aw)
        _unknown(spec, ("material", "safe_y"), aw)
        material = spec.get("material")
        if not isinstance(material, str) or not ID_PATTERN.match(material):
            raise BandError('%s: "material" must be an ore name like '
                            '"sunken_silver", got %r' % (aw, material))
        if material in seen:
            raise BandError("%s: duplicate material %r" % (aw, material))
        seen.add(material)
        if "safe_y" not in spec:
            raise BandError('%s: %s needs a "safe_y"' % (cw, material))
        armor.append({
            "material": material,
            "safe_y": _int(spec, "safe_y", None, -2048, 2048, aw),
        })

    return {
        # Where the water starts to bite with nothing on. Everything else is
        # measured as an improvement on this.
        "baseline_y": _int(crush, "baseline_y", 250, -2048, 2048, cw),
        # The slope, as the plan writes it: five blocks deeper is one more
        # damage a second.
        "blocks_per_damage": _num(crush, "blocks_per_damage", 5.0, 0.1,
                                  1000.0, cw),
        "interval_ticks": _int(crush, "interval_ticks", 20, 1, 200, cw),
        "armor": armor,
    }


def _tints(raw, where, top):
    """Biomes that recolour the band they are seen through.

    A band decides how far you can see and, until this existed, what colour the
    water was while you did - which meant a biome could paint its fog all it
    liked and the band would paint straight over it. That was tolerable while
    every biome down there was some shade of blue. It stopped being tolerable
    with the deep ocean, where the tint *is* the biome: a graveyard is olivine
    green and a vent field is red, and neither reads as anything at all through
    a band that insists on navy.

    So a tint is a biome's claim on the colour, and only on the colour -
    `fog_start` and `fog_end` still come from the band, because how far light
    carries is a property of the depth and not of what is on the floor.
    `strength` is how much of the claim to honour, from nothing to all of it;
    short of 1.0 the band still shows through, which is what keeps the abyss
    dark in every biome rather than merely tinted.
    """
    listed = raw.get("tints", [])
    if not isinstance(listed, list):
        raise BandError('%s: "tints" must be a list' % where)

    out = []
    seen = set()
    for index, spec in enumerate(listed):
        tw = "%s: tints[%d]" % (where, index)
        if not isinstance(spec, dict):
            raise BandError("%s: expected an object" % tw)
        _unknown(spec, ("biome", "color", "strength", "max_y", "fade"), tw)

        biome = spec.get("biome")
        if not isinstance(biome, str) or not BIOME_PATTERN.match(biome):
            raise BandError('%s: "biome" must be an id like '
                            '"hillysillymod:graveyard", got %r' % (tw, biome))
        if biome in seen:
            raise BandError("%s: duplicate tint for %s" % (tw, biome))
        seen.add(biome)
        tw = "%s: %s" % (where, biome)

        if "color" not in spec:
            raise BandError('%s: needs a "color"' % tw)
        try:
            colour = recolor.parse_color(spec["color"], "%s: color" % tw)
        except recolor.RecolorError as exc:
            raise BandError(str(exc))

        # How high the tint reaches, and how far it takes to let go.
        #
        # A biome is the same biome at every height above it - the climate
        # entries leave `depth` wide open - so without a ceiling the hydrothermal
        # vents would paint the water red all the way to the surface, three
        # hundred blocks over a vent field nobody can see. The ceiling is
        # normally the floor of the zone above: rise out of the deep ocean and
        # the deep ocean stops colouring what you are looking at.
        max_y = _int(spec, "max_y", top, -1024, top, tw)
        fade = _num(spec, "fade", 24.0, 0.0, 512.0, tw)

        out.append({
            "biome": biome,
            "fog_color": (colour[0] << 16) | (colour[1] << 8) | colour[2],
            "strength": _num(spec, "strength", 1.0, 0.0, 1.0, tw),
            "max_y": max_y,
            "fade": fade,
        })
    return out


def load(path, min_y, max_height):
    """Read the depth bands, or return none if the file is absent.

    A pack with no bands is a perfectly good state: the dimension then behaves
    the way it did before they existed, which is the same everywhere.
    """
    # returns None when absent, else {"blend": float, "bands": [...]}
    if not os.path.isfile(path):
        return None
    with open(path, "r") as handle:
        try:
            raw = json.load(handle)
        except ValueError as exc:
            raise BandError("%s: invalid JSON (%s)" % (path, exc))
    return normalize(raw, path, min_y, max_height)
