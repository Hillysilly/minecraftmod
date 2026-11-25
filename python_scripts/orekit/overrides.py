"""Changes to things vanilla already has.

Everything else in this generator makes something new. This makes something
existing different: a diamond chestplate with more toughness, an iron sword that
hits harder, a diamond ore that gives up three diamonds instead of one.

One JSON in `vanilladefs/` per thing changed, naming exactly one of:

    "item":  "minecraft:diamond_sword"    - gear stats
    "block": "minecraft:diamond_ore"      - what it drops

Which of the two decides what the rest of the file may say, because the two
reach the game by completely different roads. Item stats are components, changed
as the game builds each item; block drops are a loot table, which a data pack can
simply replace. What is *not* here is anything that lives in a block's own code -
hardness, and the experience an ore drops - because no amount of data reaches
those, and pretending otherwise would be worse than the gap.
"""

import json
import os
import re

ITEM_ID_PATTERN = re.compile(r"^[a-z0-9_.-]+:[a-z0-9_./-]+$")

# Gear stats, and the attribute each one is. The names are what a player would
# call them rather than what the attribute is called, since "armor_toughness"
# and "movement_speed" are the game's vocabulary and not the tooltip's.
ITEM_STATS = {
    "attack_damage": "minecraft:attack_damage",
    "attack_speed": "minecraft:attack_speed",
    "knockback": "minecraft:attack_knockback",
    "armor": "minecraft:armor",
    "toughness": "minecraft:armor_toughness",
    "knockback_resistance": "minecraft:knockback_resistance",
}

# Attack speed is written the way a player reads it - swings per second, where a
# diamond sword is 1.6 - and the attribute wants the difference from a bare
# hand's rate. Every other stat is already the number the attribute holds.
BASE_ATTACK_SPEED = 4.0

ITEM_KEYS = tuple(ITEM_STATS) + ("item", "durability", "enchantment_value")
BLOCK_KEYS = ("block", "drops")


class OverrideError(Exception):
    """A bad vanilla override, reported with the file it came from."""


def _unknown(spec, known, where):
    # A leading underscore is a note to a reader, not a key: `_tags` beside
    # `tags` saying why that tag and not another, `_recipe` where there is no
    # recipe saying that the omission is deliberate. JSON has no comments and
    # these definitions are the place the reasoning belongs, so the schema
    # makes room for it rather than making every note a whitelist entry.
    extra = sorted(k for k in set(spec) - set(known) if not k.startswith("_"))
    if extra:
        raise OverrideError("%s: unknown key(s): %s (known here: %s)"
                            % (where, ", ".join(extra), ", ".join(sorted(known))))


def _id(value, key, where):
    if not isinstance(value, str) or not ITEM_ID_PATTERN.match(value):
        raise OverrideError('%s: "%s" must be a namespaced id like '
                            '"minecraft:diamond_sword", got %r' % (where, key, value))
    return value


def _num(spec, key, low, high, where):
    value = spec[key]
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise OverrideError('%s: "%s" must be a number, got %r' % (where, key, value))
    if not (low <= value <= high):
        raise OverrideError('%s: "%s" must be between %s and %s, got %s'
                            % (where, key, low, high, value))
    return float(value)


def _int(spec, key, low, high, where):
    value = _num(spec, key, low, high, where)
    if int(value) != value:
        raise OverrideError('%s: "%s" must be a whole number, got %s' % (where, key, value))
    return int(value)


# ---------------------------------------------------------------------------
# normalisation
# ---------------------------------------------------------------------------

def _item_override(spec, where):
    _unknown(spec, ITEM_KEYS, where)
    target = _id(spec["item"], "item", where)

    stats = {}
    for key in sorted(ITEM_STATS):
        if key not in spec:
            continue
        if key == "attack_speed":
            speed = _num(spec, key, 0.05, 20.0, where)
            stats[ITEM_STATS[key]] = speed - BASE_ATTACK_SPEED
        else:
            stats[ITEM_STATS[key]] = _num(spec, key, -1024.0, 10000.0, where)

    out = {
        "kind": "item",
        "target": target,
        # what the mod matches on: an item knows this about itself from the
        # moment it is built, which the registry cannot promise that early
        "description_id": "item.%s" % target.replace(":", ".").replace("/", "."),
        "attributes": stats,
        "durability": None,
        "enchantment_value": None,
    }
    if "durability" in spec:
        out["durability"] = _int(spec, "durability", 1, 100000, where)
    if "enchantment_value" in spec:
        out["enchantment_value"] = _int(spec, "enchantment_value", 1, 100, where)

    if not stats and out["durability"] is None and out["enchantment_value"] is None:
        raise OverrideError("%s: names an item but changes nothing about it" % where)
    return out


def _block_override(spec, where):
    _unknown(spec, BLOCK_KEYS, where)
    target = _id(spec["block"], "block", where)
    if "drops" not in spec:
        raise OverrideError('%s: names a block, so it needs "drops" - block '
                            "hardness and ore experience are not data and cannot "
                            "be changed from here" % where)

    drops = spec["drops"]
    if not isinstance(drops, dict):
        raise OverrideError('%s: "drops" must be an object' % where)
    dw = "%s: drops" % where
    _unknown(drops, ("item", "min", "max", "fortune", "silk_touch"), dw)

    item = _id(drops.get("item", target), "item", dw)
    low = _int(drops, "min", 0, 64, dw) if "min" in drops else 1
    high = _int(drops, "max", 0, 64, dw) if "max" in drops else low
    if low > high:
        raise OverrideError('%s: "min" (%d) is above "max" (%d)' % (dw, low, high))
    fortune = drops.get("fortune", True)
    silk = drops.get("silk_touch", True)
    for key, value in (("fortune", fortune), ("silk_touch", silk)):
        if not isinstance(value, bool):
            raise OverrideError('%s: "%s" must be true or false, got %r'
                                % (dw, key, value))

    return {
        "kind": "block",
        "target": target,
        "drops": {"item": item, "min": low, "max": high,
                  "fortune": fortune, "silk_touch": silk},
    }


def normalize(spec, where):
    """Validate one override and return it with every default filled in."""
    if not isinstance(spec, dict):
        raise OverrideError("%s: expected a JSON object, got %s"
                            % (where, type(spec).__name__))
    named = [key for key in ("item", "block") if key in spec]
    if len(named) != 1:
        raise OverrideError('%s: name exactly one of "item" (gear stats) or '
                            '"block" (what it drops)' % where)
    return (_item_override if named[0] == "item" else _block_override)(spec, where)


def load_directory(path):
    """Read every .json in `path`. No directory means no overrides, not an error."""
    if not os.path.isdir(path):
        return []
    out = []
    seen = {}
    for filename in sorted(f for f in os.listdir(path) if f.lower().endswith(".json")):
        full = os.path.join(path, filename)
        with open(full, "r") as handle:
            try:
                raw = json.load(handle)
            except ValueError as exc:
                raise OverrideError("%s: invalid JSON (%s)" % (full, exc))
        override = normalize(raw, full)
        key = (override["kind"], override["target"])
        if key in seen:
            raise OverrideError("%s is overridden twice, in %s and %s"
                                % (override["target"], seen[key], full))
        seen[key] = full
        out.append(override)
    return out
