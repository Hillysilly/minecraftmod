"""Special weapons: one-off arms that belong to no ore.

An ore's gear is a set - eight tools and four armour pieces with one material's
numbers behind them all. A special weapon is the opposite: a single item with
its own numbers, its own recipe and its own look, answering to nothing. The
anchor hits like a falling building and swings about as fast.

One JSON in `weapondefs/` describes one weapon, and the rules are the same as
everywhere else here: the file says what it wants, this module fills in every
default and range-checks the rest, and the mod reads a definition that is
already complete.

A weapon may also carry a `scaling` block, which makes its length something the
player changes in the hand and its numbers follow from - see `_scaling`. The
anchor has none and never will; the Jingu Bang is nothing else.

Where the art comes from is the one real difference. An ore borrows a vanilla
sprite and recolours it, because vanilla has a sword to borrow. Vanilla has no
anchor, so a weapon may instead name a `shape` the generator knows how to paint
- see `orekit/shapes.py`. Adding a shape is a function there, the same way
adding an ability is a factory in Abilities.java.
"""

import json
import os
import re

from . import abilities as ability_catalog
from . import recolor, shapes, sword3d

ID_PATTERN = re.compile(r"^[a-z][a-z0-9_]*$")
ITEM_ID_PATTERN = re.compile(r"^#?[a-z0-9_.-]+:[a-z0-9_./-]+$")

# What a weapon joins unless it says otherwise. The enchantable tags are what
# make enchanting possible at all - an item outside them cannot be enchanted
# whatever its enchantment value - and these are the ones vanilla puts its own
# heavy weapon, the mace, into.
DEFAULT_TAGS = (
    "enchantable/weapon",
    "enchantable/durability",
    "enchantable/fire_aspect",
    "breaks_decorated_pots",
)

# Vanilla's baseline swing rate. An attack speed in a definition is written the
# way a player reads one - attacks per second, where a diamond sword is 1.6 and
# vanilla's mace is 0.6 - and becomes a modifier against this.
BASE_ATTACK_SPEED = 4.0

# one crafting grid
MAX_INGREDIENTS = 9


class WeaponError(Exception):
    """A bad special-weapon definition, reported with the file it came from."""


# ---------------------------------------------------------------------------
# small validators
# ---------------------------------------------------------------------------

def _unknown(spec, known, where):
    # A leading underscore is a note to a reader, not a key: `_tags` beside
    # `tags` saying why that tag and not another, `_recipe` where there is no
    # recipe saying that the omission is deliberate. JSON has no comments and
    # these definitions are the place the reasoning belongs, so the schema
    # makes room for it rather than making every note a whitelist entry.
    extra = sorted(k for k in set(spec) - set(known) if not k.startswith("_"))
    if extra:
        raise WeaponError("%s: unknown key(s): %s (known: %s)"
                          % (where, ", ".join(extra), ", ".join(sorted(known))))


def _obj(spec, key, where):
    value = spec.get(key, {})
    if not isinstance(value, dict):
        raise WeaponError('%s: "%s" must be an object, got %r' % (where, key, value))
    return value


def _num(spec, key, default, low, high, where):
    value = spec.get(key, default)
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise WeaponError('%s: "%s" must be a number, got %r' % (where, key, value))
    if not (low <= value <= high):
        raise WeaponError('%s: "%s" must be between %s and %s, got %s'
                          % (where, key, low, high, value))
    return float(value)


def _int(spec, key, default, low, high, where):
    value = _num(spec, key, default, low, high, where)
    if int(value) != value:
        raise WeaponError('%s: "%s" must be a whole number, got %s' % (where, key, value))
    return int(value)


def _bool(spec, key, default, where):
    value = spec.get(key, default)
    if not isinstance(value, bool):
        raise WeaponError('%s: "%s" must be true or false, got %r' % (where, key, value))
    return value


def _ingredient(value, where):
    if not isinstance(value, str) or not ITEM_ID_PATTERN.match(value):
        raise WeaponError('%s: expected an item id like "minecraft:iron_ingot" '
                          'or a "#tag", got %r' % (where, value))
    return value


def _title(name):
    return " ".join(word.capitalize() for word in name.split("_"))


# ---------------------------------------------------------------------------
# the recipe
# ---------------------------------------------------------------------------

def _recipe(spec, where, result):
    """A shaped pattern or a shapeless list - whichever the definition wrote."""
    recipe = _obj(spec, "recipe", where)
    rw = "%s: recipe" % where
    _unknown(recipe, ("pattern", "key", "ingredients", "count"), rw)
    count = _int(recipe, "count", 1, 1, 64, rw)

    shaped = "pattern" in recipe
    shapeless = "ingredients" in recipe
    if shaped and shapeless:
        raise WeaponError('%s: a recipe is either a "pattern" or a list of '
                          '"ingredients", not both' % rw)
    if not shaped and not shapeless:
        return None                    # no recipe: creative, or another mod's job

    if shaped:
        pattern = recipe["pattern"]
        if (not isinstance(pattern, list) or not 1 <= len(pattern) <= 3
                or not all(isinstance(row, str) for row in pattern)):
            raise WeaponError('%s: "pattern" must be one to three rows of text' % rw)
        if len({len(row) for row in pattern}) != 1 or not 1 <= len(pattern[0]) <= 3:
            raise WeaponError('%s: every "pattern" row must be the same length, '
                              "one to three characters" % rw)
        key = _obj(recipe, "key", rw)
        used = {c for row in pattern for c in row if c != " "}
        missing = sorted(used - set(key))
        if missing:
            raise WeaponError('%s: "pattern" uses %s, which "key" does not define'
                              % (rw, ", ".join(repr(c) for c in missing)))
        unused = sorted(set(key) - used)
        if unused:
            raise WeaponError('%s: "key" defines %s, which "pattern" never uses'
                              % (rw, ", ".join(repr(c) for c in unused)))
        return {
            "type": "minecraft:crafting_shaped",
            "category": "equipment",
            "pattern": list(pattern),
            "key": dict((c, _ingredient(v, "%s.key[%r]" % (rw, c)))
                        for c, v in sorted(key.items())),
            "result": {"id": result, "count": count},
        }

    listed = recipe["ingredients"]
    if not isinstance(listed, list) or not 1 <= len(listed) <= MAX_INGREDIENTS:
        raise WeaponError('%s: "ingredients" must be one to %d items'
                          % (rw, MAX_INGREDIENTS))
    return {
        "type": "minecraft:crafting_shapeless",
        "category": "equipment",
        "ingredients": [_ingredient(v, "%s.ingredients[%d]" % (rw, i))
                        for i, v in enumerate(listed)],
        "result": {"id": result, "count": count},
    }


# ---------------------------------------------------------------------------
# scaling - a weapon whose length the player changes
# ---------------------------------------------------------------------------

def _scaling(spec, where):
    """A weapon that grows and shrinks, and the three numbers that follow.

    Every other weapon here has fixed attributes, written out and registered
    once. This one has a *length* - a whole number of blocks the player changes
    in the hand - and its damage, reach and speed are all derived from it. So
    the definition does not write three numbers, it writes the rules:

        damage = damage_per_block x length
        reach  = reach_per_block  x length
        speed  = speed_constant / length, clamped

    The first two are proportional because a longer pole hits harder and
    further, and the third is inverse because it is heavier to swing. That
    inverse is worth understanding before tuning it: damage rising with length
    while speed falls with it means damage per second is roughly *flat*. Growing
    the staff is not an upgrade, it is a trade - reach and per-hit weight
    against swings. The one number that would make it a power ladder instead is
    `damage_per_block`, and it is deliberately the easiest to find.
    """
    if "scaling" not in spec:
        return None
    scale = _obj(spec, "scaling", where)
    sw = "%s: scaling" % where
    _unknown(scale, ("min_length", "max_length", "length", "damage_per_block",
                     "reach_per_block", "speed_constant", "min_speed",
                     "max_speed"), sw)

    lo = _int(scale, "min_length", 1, 1, 64, sw)
    hi = _int(scale, "max_length", 12, 1, 64, sw)
    if hi <= lo:
        raise WeaponError('%s: "max_length" (%d) must be above "min_length" (%d)'
                          % (sw, hi, lo))
    start = _int(scale, "length", lo, lo, hi, sw)

    out = {
        "min_length": lo,
        "max_length": hi,
        "length": start,
        "damage_per_block": _num(scale, "damage_per_block", 2.5, 0.0, 1000.0, sw),
        "reach_per_block": _num(scale, "reach_per_block", 1.0, 0.0, 64.0, sw),
        "speed_constant": _num(scale, "speed_constant", 4.8, 0.05, 1000.0, sw),
        "min_speed": _num(scale, "min_speed", 0.35, 0.05, 20.0, sw),
        "max_speed": _num(scale, "max_speed", 2.5, 0.05, 20.0, sw),
    }
    if out["min_speed"] >= out["max_speed"]:
        raise WeaponError('%s: "min_speed" (%s) must be below "max_speed" (%s)'
                          % (sw, out["min_speed"], out["max_speed"]))
    return out


# ---------------------------------------------------------------------------
# abilities - behaviour the mod implements, named here
# ---------------------------------------------------------------------------

def _abilities(spec, where, catalog):
    """The abilities this weapon carries, checked against the same catalog the
    ores use.

    A weapon gets only the triggers you can reach with something held: a
    `worn` ability on a sword has nothing to hang off, and there is no armour
    here to count pieces of. So this refuses those rather than shipping a
    definition whose tooltip promises a set bonus that can never apply.

    Anything else is the ores' machinery unchanged - the catalog decides which
    names exist and what each may be given, and the normalised result carries
    its trigger with it so the mod dispatches without a second table.
    """
    listed = spec.get("abilities", [])
    if not isinstance(listed, list):
        raise WeaponError('%s: "abilities" must be a list, got %r' % (where, listed))

    out = []
    seen = set()
    for index, entry in enumerate(listed):
        aw = "%s: abilities[%d]" % (where, index)
        try:
            parsed = catalog.normalize(entry, aw)
        except ability_catalog.AbilityError as exc:
            raise WeaponError(str(exc))

        needs = ability_catalog.TRIGGERS[parsed["trigger"]]
        if needs != "tool":
            raise WeaponError("%s: %r is a %r ability, and a special weapon is "
                              "neither armour nor a trident - it can only carry "
                              "the ones that hang off a swing"
                              % (aw, parsed["ability"], parsed["trigger"]))

        fingerprint = json.dumps(parsed, sort_keys=True)
        if fingerprint in seen:
            raise WeaponError("%s: %r is listed twice with the same settings"
                              % (aw, parsed["ability"]))
        seen.add(fingerprint)
        out.append(parsed)
    return out


# ---------------------------------------------------------------------------
# normalisation
# ---------------------------------------------------------------------------

def normalize(spec, where, modid, catalog=None):
    """Validate one definition and return it with every default filled in."""
    if not isinstance(spec, dict):
        raise WeaponError("%s: expected a JSON object, got %s"
                          % (where, type(spec).__name__))
    _unknown(spec, ("name", "display_name", "colors", "texture", "durability",
                    "damage", "attack_speed", "knockback", "enchantment_value",
                    "repair", "recipe", "tags", "scaling", "placed",
                    "combo", "charge", "abilities"),
             where)

    name = spec.get("name")
    if not isinstance(name, str) or not ID_PATTERN.match(name):
        raise WeaponError('%s: "name" must be a lowercase identifier like '
                          '"anchor", got %r' % (where, name))

    display = spec.get("display_name", _title(name))
    if not isinstance(display, str) or not display:
        raise WeaponError('%s: "display_name" must be a non-empty string' % where)

    if "colors" not in spec:
        raise WeaponError('%s: missing required "colors" (%s)'
                          % (where, ", ".join(recolor.COLOR_KEYS)))
    try:
        recolor.parse_palette(spec["colors"], "%s: colors" % where)
    except recolor.RecolorError as exc:
        raise WeaponError(str(exc))

    # --- where the art comes from -------------------------------------------
    tex = _obj(spec, "texture", where)
    tw = "%s: texture" % where
    _unknown(tex, ("template", "shape", "model"), tw)
    if sum(key in tex for key in ("template", "shape", "model")) != 1:
        raise WeaponError('%s: name exactly one of "template" (recolour a '
                          'vanilla item), "shape" (paint one of %s) or "model" '
                          '(a hand-built 3D model: one of %s)'
                          % (tw, ", ".join(shapes.names()),
                             ", ".join(sword3d.names())))
    if "shape" in tex and tex["shape"] not in shapes.names():
        raise WeaponError('%s: no painted shape called %r (known: %s)'
                          % (tw, tex["shape"], ", ".join(shapes.names())))
    if "model" in tex and tex["model"] not in sword3d.names():
        raise WeaponError('%s: no 3D model called %r (known: %s)'
                          % (tw, tex["model"], ", ".join(sword3d.names())))
    texture = {"template": tex.get("template"), "shape": tex.get("shape"),
               "model": tex.get("model")}

    # --- how it fights -------------------------------------------------------
    # No upper bound on damage worth the name: the mod lifts vanilla's attack
    # damage ceiling in AttributeCaps, so this only catches typos.
    out = {
        "name": name,
        "display_name": display,
        "colors": dict(spec["colors"]),
        "texture": texture,
        "durability": _int(spec, "durability", 500, 1, 100000, where),
        "damage": _num(spec, "damage", 7.0, 0.0, 10000.0, where),
        "attack_speed": _num(spec, "attack_speed", 1.6, 0.05, 20.0, where),
        "knockback": _num(spec, "knockback", 0.0, 0.0, 10.0, where),
        "enchantment_value": _int(spec, "enchantment_value", 10, 0, 100, where),
        "repair": None,
    }

    if "repair" in spec:
        out["repair"] = _ingredient(spec["repair"], "%s: repair" % where)

    tags = spec.get("tags", list(DEFAULT_TAGS))
    if not isinstance(tags, list) or not all(isinstance(t, str) for t in tags):
        raise WeaponError('%s: "tags" must be a list of vanilla item tag names '
                          'like "enchantable/weapon"' % where)
    out["tags"] = list(tags)

    # A placed form: the weapon standing in the world as a block, which is how
    # it is meant to be met rather than crafted. No recipe and no loot table
    # come with it, so it is creative-only until something generates it.
    out["placed"] = _bool(spec, "placed", False, where)

    # A combo: swings run through a four-move chain - jab, slash left, slash
    # up and to the right, a blow from above - instead of vanilla's one chop.
    # Purely how it looks; the damage is every swing's own. See SwordCombo.
    out["combo"] = _bool(spec, "combo", False, where)
    if out["combo"] and spec.get("scaling") is not None:
        raise WeaponError('%s: "combo" and "scaling" cannot be combined - a '
                          "scaling weapon is its own item class" % where)

    # A charge: holding use drives the wielder forward for up to three seconds,
    # and anything run into takes a spear's hit - damage from how fast they
    # were going. The combo weapon's own item class carries it, so it needs
    # "combo" too. See ComboSwordItem.
    out["charge"] = _bool(spec, "charge", False, where)
    if out["charge"] and not out["combo"]:
        raise WeaponError('%s: "charge" needs "combo" as well - the charge is '
                          "built into the combo weapon's item" % where)

    out["abilities"] = _abilities(
        spec, where, catalog or ability_catalog.Catalog({}))

    out["scaling"] = _scaling(spec, where)
    if out["scaling"] is not None:
        # `damage` and `attack_speed` are derived every time the length changes,
        # so a definition that also writes them by hand has written something
        # the game will overwrite on the first click. Better to say so than to
        # let someone tune a number that does nothing.
        for key in ("damage", "attack_speed"):
            if key in spec:
                raise WeaponError('%s: "%s" is derived from "scaling" and must '
                                  "not also be set" % (where, key))

    out["recipe"] = _recipe(spec, where, "%s:%s" % (modid, name))
    return out


def load_directory(path, modid, catalog=None):
    """Read every .json in `path`, returning normalised definitions by name."""
    if not os.path.isdir(path):
        return []                      # a pack with no special weapons is fine
    weapons = []
    seen = {}
    for filename in sorted(f for f in os.listdir(path) if f.lower().endswith(".json")):
        full = os.path.join(path, filename)
        with open(full, "r") as handle:
            try:
                raw = json.load(handle)
            except ValueError as exc:
                raise WeaponError("%s: invalid JSON (%s)" % (full, exc))
        weapon = normalize(raw, full, modid, catalog)
        if weapon["name"] in seen:
            raise WeaponError("duplicate weapon name %r in %s and %s"
                              % (weapon["name"], seen[weapon["name"]], full))
        seen[weapon["name"]] = full
        weapons.append(weapon)
    return weapons
