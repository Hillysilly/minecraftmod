"""Terrain blocks: ground and stone that belong to no ore.

An ore definition produces a whole material - a block to mine, an item, tools,
armour, worldgen. A terrain block is the other extreme: one block that is just
itself. Sea stone is stone that happens to be blue. There is nothing to smelt
it into and nothing to make out of it but more of it.

That makes this the smallest schema in the project. A definition needs a name,
three colours and the vanilla block whose grain it borrows; everything else has
a default that matches the material it was copied from.

Two things here are not just smaller versions of what an ore does:

* **Contrast is preserved, not normalised.** Every other texture in this mod is
  stretched to fill its palette. Ground cannot be - see `recolor_terrain` in
  `orekit/recolor.py` for why, at length. `contrast` is the one dial over it.

* **A block may drop something other than itself**, the way vanilla stone drops
  cobblestone, with silk touch giving the block back. `drops` is the whole of
  that; the loot table falls out of it.

One JSON in `blockdefs/` describes one block, the same bargain as everywhere
else here: the file says what it wants, this module fills in every default and
range-checks the rest, and the mod reads a definition that is already complete.
"""

import json
import os
import re

from . import recolor, vanilla

ID_PATTERN = re.compile(r"^[a-z][a-z0-9_]*$")
ITEM_ID_PATTERN = re.compile(r"^#?[a-z0-9_.-]+:[a-z0-9_./-]+$")

# The tool a block is mineable with, and so which vanilla block tag it joins.
# "none" means it breaks at full speed by hand, like dirt does without a shovel
# - a shovel is faster, but nothing is required.
TOOLS = ("pickaxe", "shovel", "axe", "hoe", "none")

# Break and step sounds, by the name of the vanilla SoundType the mod resolves
# them to. Kept as a closed list rather than a free string so that a typo is
# caught here instead of becoming a silent fallback at registration.
SOUNDS = ("stone", "deepslate", "tuff", "calcite", "gravel", "sand", "mud",
          "rooted_dirt", "wet_grass", "metal", "wood", "amethyst",
          # the deep ocean's volcanic end
          "basalt", "netherrack", "sulfur")

# Map colours, as the vanilla MapColor constants. Only the ones a sea-themed
# ground block plausibly wants; adding one is a line here and a line in
# BlockContent.java's table.
MAP_COLORS = ("stone", "dirt", "water", "color_blue", "color_light_blue",
              "color_cyan", "color_gray", "color_light_gray", "terracotta_cyan",
              "terracotta_blue", "color_black", "sand",
              # the deep ocean's volcanic end
              "color_red", "color_orange", "color_purple", "color_yellow",
              "nether")

# one crafting grid
MAX_INGREDIENTS = 9


class BlockError(Exception):
    """A bad terrain-block definition, reported with the file it came from."""


# ---------------------------------------------------------------------------
# small validators - the same shapes weapons.py uses, for the same reasons
# ---------------------------------------------------------------------------

def _unknown(spec, known, where):
    # A leading underscore is a note to a reader, not a key: `_tags` beside
    # `tags` saying why that tag and not another, `_recipe` where there is no
    # recipe saying that the omission is deliberate. JSON has no comments and
    # these definitions are the place the reasoning belongs, so the schema
    # makes room for it rather than making every note a whitelist entry.
    extra = sorted(k for k in set(spec) - set(known) if not k.startswith("_"))
    if extra:
        raise BlockError("%s: unknown key(s): %s (known: %s)"
                         % (where, ", ".join(extra), ", ".join(sorted(known))))


def _obj(spec, key, where):
    value = spec.get(key, {})
    if not isinstance(value, dict):
        raise BlockError('%s: "%s" must be an object, got %r' % (where, key, value))
    return value


def _num(spec, key, default, low, high, where):
    value = spec.get(key, default)
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise BlockError('%s: "%s" must be a number, got %r' % (where, key, value))
    if not (low <= value <= high):
        raise BlockError('%s: "%s" must be between %s and %s, got %s'
                         % (where, key, low, high, value))
    return float(value)


def _int(spec, key, default, low, high, where):
    value = _num(spec, key, default, low, high, where)
    if int(value) != value:
        raise BlockError('%s: "%s" must be a whole number, got %s' % (where, key, value))
    return int(value)


def _bool(spec, key, default, where):
    value = spec.get(key, default)
    if not isinstance(value, bool):
        raise BlockError('%s: "%s" must be true or false, got %r' % (where, key, value))
    return value


def _choice(spec, key, default, allowed, where):
    value = spec.get(key, default)
    if value not in allowed:
        raise BlockError('%s: "%s" must be one of %s, got %r'
                         % (where, key, ", ".join(map(str, allowed)), value))
    return value


def _ingredient(value, where):
    if not isinstance(value, str) or not ITEM_ID_PATTERN.match(value):
        raise BlockError('%s: expected an item id like "minecraft:cobblestone" '
                         'or a "#tag", got %r' % (where, value))
    return value


def _title(name):
    return " ".join(word.capitalize() for word in name.split("_"))


# ---------------------------------------------------------------------------
# recipes
# ---------------------------------------------------------------------------

def _recipe(spec, where, result):
    """A shaped pattern or a shapeless list - whichever the definition wrote.

    The same shape as a weapon's recipe, and deliberately so: a definition that
    has learned one has learned both. The category differs, since a block
    belongs in the crafting book's building section rather than equipment.
    """
    recipe = _obj(spec, "recipe", where)
    rw = "%s: recipe" % where
    _unknown(recipe, ("pattern", "key", "ingredients", "count"), rw)
    count = _int(recipe, "count", 1, 1, 64, rw)

    shaped = "pattern" in recipe
    shapeless = "ingredients" in recipe
    if shaped and shapeless:
        raise BlockError('%s: a recipe is either a "pattern" or a list of '
                         '"ingredients", not both' % rw)
    if not shaped and not shapeless:
        return None                    # no recipe: found, not made

    if shaped:
        pattern = recipe["pattern"]
        if (not isinstance(pattern, list) or not 1 <= len(pattern) <= 3
                or not all(isinstance(row, str) for row in pattern)):
            raise BlockError('%s: "pattern" must be one to three rows of text' % rw)
        if len({len(row) for row in pattern}) != 1 or not 1 <= len(pattern[0]) <= 3:
            raise BlockError('%s: every "pattern" row must be the same length, '
                             "one to three characters" % rw)
        key = _obj(recipe, "key", rw)
        used = {c for row in pattern for c in row if c != " "}
        missing = sorted(used - set(key))
        if missing:
            raise BlockError('%s: "pattern" uses %s, which "key" does not define'
                             % (rw, ", ".join(repr(c) for c in missing)))
        unused = sorted(set(key) - used)
        if unused:
            raise BlockError('%s: "key" defines %s, which "pattern" never uses'
                             % (rw, ", ".join(repr(c) for c in unused)))
        return {
            "type": "minecraft:crafting_shaped",
            "category": "building",
            "pattern": list(pattern),
            "key": dict((c, _ingredient(v, "%s.key[%r]" % (rw, c)))
                        for c, v in sorted(key.items())),
            "result": {"id": result, "count": count},
        }

    listed = recipe["ingredients"]
    if not isinstance(listed, list) or not 1 <= len(listed) <= MAX_INGREDIENTS:
        raise BlockError('%s: "ingredients" must be one to %d items'
                         % (rw, MAX_INGREDIENTS))
    return {
        "type": "minecraft:crafting_shapeless",
        "category": "building",
        "ingredients": [_ingredient(v, "%s.ingredients[%d]" % (rw, i))
                        for i, v in enumerate(listed)],
        "result": {"id": result, "count": count},
    }


def _smelting(spec, where, result):
    """Optionally, a furnace recipe that turns something else into this block.

    Written as "what goes in", not "what comes out", because that is the way
    round it reads at the definition that owns the result: sea stone is what
    you get when you cook sea cobblestone, exactly as vanilla stone is.
    """
    if "smelting" not in spec:
        return None
    smelt = _obj(spec, "smelting", where)
    sw = "%s: smelting" % where
    _unknown(smelt, ("from", "experience", "time", "blasting"), sw)
    if "from" not in smelt:
        raise BlockError('%s: needs a "from" - the item that is cooked' % sw)

    source = _ingredient(smelt["from"], "%s.from" % sw)
    time = _int(smelt, "time", 200, 1, 32000, sw)
    out = [{
        "type": "minecraft:smelting",
        "category": "blocks",
        "ingredient": source,
        "cookingtime": time,
        "experience": _num(smelt, "experience", 0.1, 0.0, 100.0, sw),
        "result": {"id": result},
    }]
    # A blast furnace halves the time, the way it does for every ore vanilla
    # lets it take. Off by default: vanilla will not blast-furnace cobblestone.
    if _bool(smelt, "blasting", False, sw):
        blasted = dict(out[0], type="minecraft:blasting",
                       cookingtime=max(1, time // 2))
        out.append(blasted)
    return out


# ---------------------------------------------------------------------------
# normalisation
# ---------------------------------------------------------------------------

def normalize(spec, where, modid, ladder):
    """Validate one definition and return it with every default filled in."""
    if not isinstance(spec, dict):
        raise BlockError("%s: expected a JSON object, got %s"
                         % (where, type(spec).__name__))
    _unknown(spec, ("name", "display_name", "colors", "template", "contrast",
                    "tool", "requires_tool", "harvest_level", "hardness",
                    "blast_resistance", "sound", "map_color", "drops",
                    "recipe", "smelting"), where)

    name = spec.get("name")
    if not isinstance(name, str) or not ID_PATTERN.match(name):
        raise BlockError('%s: "name" must be a lowercase identifier like '
                         '"sea_stone", got %r' % (where, name))

    display = spec.get("display_name", _title(name))
    if not isinstance(display, str) or not display:
        raise BlockError('%s: "display_name" must be a non-empty string' % where)

    if "colors" not in spec:
        raise BlockError('%s: missing required "colors" (%s)'
                         % (where, ", ".join(recolor.COLOR_KEYS)))
    try:
        recolor.parse_palette(spec["colors"], "%s: colors" % where)
    except recolor.RecolorError as exc:
        raise BlockError(str(exc))

    template = spec.get("template")
    if template not in vanilla.TERRAIN_TEMPLATES:
        raise BlockError('%s: "template" must be one of %s, got %r'
                         % (where, ", ".join(sorted(vanilla.TERRAIN_TEMPLATES)),
                            template))

    out = {
        "name": name,
        "display_name": display,
        "colors": dict(spec["colors"]),
        "template": template,
        # 0 flattens the texture to one colour, 2 doubles what the source has.
        "contrast": _num(spec, "contrast", 1.0, 0.0, 4.0, where),
        "tool": _choice(spec, "tool", "pickaxe", TOOLS, where),
        # Three states, not two, and an ore only ever needs two of them. An ore
        # always demands at least a stone pickaxe, so its `harvest_level` can
        # carry both "is a tool required" and "which tier". Ground cannot: dirt
        # requires nothing, stone requires a pickaxe of *any* tier, and only
        # something rarer requires a tier by name. Vanilla has no
        # `needs_wooden_tool` tag precisely because that middle state is the
        # block's own flag rather than a tag - so it is a flag here too.
        "requires_tool": _bool(spec, "requires_tool", False, where),
        "harvest_level": _choice(spec, "harvest_level", "none",
                                 ladder.harvest_levels, where),
        "hardness": _num(spec, "hardness", 1.5, 0.0, 100.0, where),
        "blast_resistance": _num(spec, "blast_resistance", 6.0, 0.0, 1200.0, where),
        "sound": _choice(spec, "sound", "stone", SOUNDS, where),
        "map_color": _choice(spec, "map_color", "stone", MAP_COLORS, where),
        # None means "drops itself", which is what almost everything does.
        "drops": None,
    }

    # Naming a tier means a tool is required; saying otherwise in the same
    # breath is a contradiction rather than something to silently pick a side of.
    if out["harvest_level"] != "none":
        if spec.get("requires_tool") is False:
            raise BlockError('%s: "harvest_level" is %r, which requires a tool, '
                             'but "requires_tool" is false'
                             % (where, out["harvest_level"]))
        out["requires_tool"] = True

    # A block that requires a tool it can never be broken with correctly is a
    # block nobody can ever collect, and the mistake is invisible until someone
    # tries. Vanilla has no such block, and neither should this.
    if out["requires_tool"] and out["tool"] == "none":
        raise BlockError('%s: "requires_tool" is true but "tool" is "none", so '
                         'no tool can ever harvest this block - give it a tool '
                         'or let it drop for anything' % where)

    if "drops" in spec and spec["drops"] is not None:
        drops = _ingredient(spec["drops"], "%s: drops" % where)
        if drops.startswith("#"):
            raise BlockError('%s: "drops" must be one item, not a tag' % where)
        # Naming yourself is the default written out longhand; treat it as the
        # default rather than emitting a silk-touch table that does nothing.
        if drops != "%s:%s" % (modid, name):
            out["drops"] = drops

    out["recipe"] = _recipe(spec, where, "%s:%s" % (modid, name))
    out["smelting"] = _smelting(spec, where, "%s:%s" % (modid, name))
    return out


def load_directory(path, modid, ladder):
    """Read every .json in `path`, returning normalised definitions in order."""
    if not os.path.isdir(path):
        return []                      # a pack with no terrain blocks is fine
    blocks = []
    seen = {}
    for filename in sorted(f for f in os.listdir(path) if f.lower().endswith(".json")):
        full = os.path.join(path, filename)
        with open(full, "r") as handle:
            try:
                raw = json.load(handle)
            except ValueError as exc:
                raise BlockError("%s: invalid JSON (%s)" % (full, exc))
        block = normalize(raw, full, modid, ladder)
        if block["name"] in seen:
            raise BlockError("duplicate block name %r in %s and %s"
                             % (block["name"], seen[block["name"]], full))
        seen[block["name"]] = full
        blocks.append(block)

    _resolve(blocks, seen, modid)
    return blocks


def _resolve(blocks, where, modid):
    """Check the references blocks make to each other, once all are known.

    A second pass for the same reason the ores' smithing bases need one: only
    a pass that has seen every definition can tell a typo from a block defined
    in the file next door. Vanilla ids are the emitter's to check against the
    jar; ids in this mod's own namespace are ours, and nothing else would ever
    catch them - a loot table naming a block that does not exist loads without
    complaint and drops nothing.
    """
    known = set(b["name"] for b in blocks)
    prefix = modid + ":"

    def check(value, block, field):
        if value is None or not value.startswith(prefix):
            return
        path = value[len(prefix):]
        if path not in known:
            raise BlockError('%s: "%s" names %s, which is not a block in '
                             "blockdefs (known: %s)"
                             % (where[block["name"]], field, value,
                                ", ".join(sorted(known))))

    for block in blocks:
        check(block["drops"], block, "drops")
        for cooked in block["smelting"] or ():
            check(cooked["ingredient"], block, "smelting.from")
