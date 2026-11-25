"""Loading, validating and normalising ore definitions.

An ore is described by one JSON file in the definition directory. Only `name`
and `colors` are required; everything else falls back to a sensible default so a
new ore can be three colours and a name, and still come out as a complete ore,
tool set and armour set.

`normalize()` fills in every default, so the JSON copied into the mod's
resources is always fully specified. The Java side therefore never has to
duplicate this file's defaulting rules - it reads exactly what it is given.
"""

import json
import os
import re
import sys

from . import abilities as ability_catalog
from . import recolor, tiers, vanilla

ID_PATTERN = re.compile(r"^[a-z][a-z0-9_]*$")

# a namespaced item id, as an alloy ingredient names one
ITEM_ID_PATTERN = re.compile(r"^[a-z0-9_.-]+:[a-z0-9_./-]+$")

EQUIP_SOUNDS = ("leather", "chainmail", "iron", "gold", "diamond",
                "netherite", "turtle", "generic")

GENERATION_STEPS = ("underground_ores", "underground_decoration")

# The outermost exploration ring; must match Rings.LAST in the mod.
RING_LAST = 10

# one crafting grid's worth
MAX_ALLOY_INGREDIENTS = 9

# What the eight items around a smithing template's duplication recipe are, if
# the definition does not say. Vanilla duplicates its own templates with
# diamonds, and `#c:gems/diamond` is the tag it uses to do it.
DEFAULT_TEMPLATE_MATERIAL = "#c:gems/diamond"


class SpecError(Exception):
    """A bad ore definition, reported with the file it came from."""


# ---------------------------------------------------------------------------
# small validation helpers
# ---------------------------------------------------------------------------

def _obj(spec, key, where):
    value = spec.get(key, {})
    if not isinstance(value, dict):
        raise SpecError('%s: "%s" must be an object, got %r' % (where, key, value))
    return value


def _num(spec, key, default, low, high, where):
    value = spec.get(key, default)
    if isinstance(value, bool) or not isinstance(value, (int, float)):
        raise SpecError('%s: "%s" must be a number, got %r' % (where, key, value))
    if not (low <= value <= high):
        raise SpecError('%s: "%s" must be between %s and %s, got %s'
                        % (where, key, low, high, value))
    return value


def _int(spec, key, default, low, high, where):
    value = _num(spec, key, default, low, high, where)
    if int(value) != value:
        raise SpecError('%s: "%s" must be a whole number, got %s' % (where, key, value))
    return int(value)


def _bool(spec, key, default, where):
    value = spec.get(key, default)
    if not isinstance(value, bool):
        raise SpecError('%s: "%s" must be true or false, got %r' % (where, key, value))
    return value


def _choice(spec, key, default, allowed, where):
    value = spec.get(key, default)
    if value not in allowed:
        raise SpecError('%s: "%s" must be one of %s, got %r'
                        % (where, key, ", ".join(map(str, allowed)), value))
    return value


def _range(spec, key, default_min, default_max, low, high, where):
    value = spec.get(key)
    if value is None:
        return {"min": default_min, "max": default_max}
    if isinstance(value, (int, float)) and not isinstance(value, bool):
        value = {"min": value, "max": value}
    if not isinstance(value, dict):
        raise SpecError('%s: "%s" must be a number or {"min": n, "max": n}' % (where, key))
    lo = _int(value, "min", default_min, low, high, "%s.%s" % (where, key))
    hi = _int(value, "max", default_max, low, high, "%s.%s" % (where, key))
    if lo > hi:
        raise SpecError('%s: "%s" has min %d greater than max %d' % (where, key, lo, hi))
    return {"min": lo, "max": hi}


def _ident(spec, key, default, where):
    """A bare lowercase name, as a smithing base material is."""
    value = spec.get(key, default)
    if not isinstance(value, str) or not ID_PATTERN.match(value):
        raise SpecError('%s: "%s" must be a lowercase name like "diamond", '
                        'got %r' % (where, key, value))
    return value


def _ingredient(spec, key, default, where):
    """An item id, or a #tag of items - either may stand in a recipe slot."""
    value = spec.get(key, default)
    if not isinstance(value, str):
        raise SpecError('%s: "%s" must be an item id or #tag, got %r'
                        % (where, key, value))
    if not ITEM_ID_PATTERN.match(value.lstrip("#")):
        raise SpecError('%s: "%s" must be a namespaced id like '
                        '"minecraft:netherrack" or a "#tag", got %r'
                        % (where, key, value))
    return value


def _ingredient_list(listed, where, limit):
    """Read a shapeless recipe's ingredients: ids, or {"item", "count"} pairs.

    Shapeless recipes have no notion of a stack in one slot, so a count of 4 is
    four separate slots - which is why the total has to fit a crafting grid.
    """
    if not isinstance(listed, list) or not listed:
        raise SpecError('%s: "ingredients" must be a non-empty list' % where)
    ingredients = []
    total = 0
    for index, entry in enumerate(listed):
        iw = "%s.ingredients[%d]" % (where, index)
        if isinstance(entry, str):
            entry = {"item": entry}
        if not isinstance(entry, dict):
            raise SpecError('%s: expected an item id or {"item": id, "count": n}' % iw)
        _unknown(entry, ("item", "count"), iw)
        item_id = _ingredient(entry, "item", None, iw)
        count = _int(entry, "count", 1, 1, limit, iw)
        total += count
        ingredients.append({"item": item_id, "count": count})
    if total > limit:
        raise SpecError('%s: %d ingredients will not fit in a crafting grid '
                        '(max %d)' % (where, total, limit))
    return ingredients


def _unknown(spec, known, where):
    # A leading underscore is a note to a reader, not a key: `_tags` beside
    # `tags` saying why that tag and not another, `_recipe` where there is no
    # recipe saying that the omission is deliberate. JSON has no comments and
    # these definitions are the place the reasoning belongs, so the schema
    # makes room for it rather than making every note a whitelist entry.
    extra = sorted(k for k in set(spec) - set(known) if not k.startswith("_"))
    if extra:
        raise SpecError("%s: unknown key(s): %s (known: %s)"
                        % (where, ", ".join(extra), ", ".join(sorted(known))))


def _title(name):
    return " ".join(word.capitalize() for word in name.split("_"))


def _base(material, vanilla_materials, trident=False, tool=False):
    """One smithing base: a vanilla material, or another ore in the pack.

    Which of the two it is cannot be settled here - this function only ever
    sees one definition - so a name vanilla has no gear for is left marked as
    not-vanilla and checked against the rest of the pack in resolve_bases().
    """
    base = {
        "material": material,
        "vanilla": material in vanilla_materials,
        "display_name": _title(material),
    }
    if trident:
        # Vanilla has exactly one trident, and every material shares it, so a
        # vanilla base always has one to upgrade. An ore base only has one if
        # its own definition asked for it - which resolve_bases() looks up.
        base["has_trident"] = base["vanilla"]
    if tool:
        # And the same question for the weapon classes, with the opposite
        # answer for vanilla: there is no diamond scythe to upgrade, so a
        # vanilla base can chain none of them and an ore base chains whichever
        # ones it has. An empty set here is what leaves these three craftable.
        base["weapon_kinds"] = ()
    return base


# ---------------------------------------------------------------------------
# normalisation
# ---------------------------------------------------------------------------

def normalize(spec, where, ladder=None, catalog=None):
    """Validate one raw definition and return it with every default filled in."""
    ladder = ladder or tiers.Ladder([])
    catalog = catalog or ability_catalog.Catalog({})
    if not isinstance(spec, dict):
        raise SpecError("%s: expected a JSON object, got %s" % (where, type(spec).__name__))
    _unknown(spec, ("name", "display_name", "colors", "textures", "ore",
                    "storage_block", "worldgen", "tool", "armor", "alloy",
                    "smithing", "abilities"), where)

    name = spec.get("name")
    if not isinstance(name, str) or not ID_PATTERN.match(name):
        raise SpecError('%s: "name" must be a lowercase identifier like '
                        '"star_iron", got %r' % (where, name))
    if "colors" not in spec:
        raise SpecError('%s: missing required "colors" (%s)'
                        % (where, ", ".join(recolor.COLOR_KEYS)))
    try:
        palette = recolor.parse_palette(spec["colors"], "%s: colors" % where)
    except recolor.RecolorError as exc:
        raise SpecError(str(exc))

    display = spec.get("display_name", _title(name))
    if not isinstance(display, str) or not display:
        raise SpecError('%s: "display_name" must be a non-empty string' % where)

    # --- textures -----------------------------------------------------------
    tex = _obj(spec, "textures", where)
    tw = "%s: textures" % where
    _unknown(tex, ("ore_template", "ore_rock", "storage_template", "item_template",
                   "raw_template", "tool_template", "armor_template"), tw)
    textures = {
        "ore_template": _choice(tex, "ore_template", "diamond",
                                sorted(vanilla.ORE_TEMPLATES), tw),
        "storage_template": _choice(tex, "storage_template", "diamond",
                                    sorted(vanilla.BLOCK_TEMPLATES), tw),
        "item_template": _choice(tex, "item_template", "diamond",
                                 sorted(vanilla.ITEM_TEMPLATES), tw),
        "raw_template": _choice(tex, "raw_template", "raw_iron",
                                sorted(vanilla.ITEM_TEMPLATES), tw),
        "tool_template": _choice(tex, "tool_template", "diamond",
                                 sorted(vanilla.TOOL_TEMPLATES), tw),
        "armor_template": _choice(tex, "armor_template", "diamond",
                                  sorted(vanilla.ARMOR_TEMPLATES), tw),
        # resolved below, once the dimension is known
        "ore_rock": tex.get("ore_rock"),
    }
    if textures["ore_rock"] is not None:
        textures["ore_rock"] = _choice(tex, "ore_rock", None,
                                       sorted(vanilla.ROCK_TEMPLATES), tw)

    # --- the ore block ------------------------------------------------------
    ore = _obj(spec, "ore", where)
    ow = "%s: ore" % where
    _unknown(ore, ("enabled", "harvest_level", "hardness", "blast_resistance",
                   "deepslate_hardness", "deepslate_variant", "experience",
                   "drops", "raw_item"), ow)
    ore_out = {
        "enabled": _bool(ore, "enabled", True, ow),
        "harvest_level": _choice(ore, "harvest_level", "iron",
                                 ladder.harvest_levels, ow),
        "hardness": _num(ore, "hardness", 3.0, 0.0, 100.0, ow),
        "blast_resistance": _num(ore, "blast_resistance", 3.0, 0.0, 1200.0, ow),
        "deepslate_hardness": _num(ore, "deepslate_hardness", 4.5, 0.0, 100.0, ow),
        "deepslate_variant": _bool(ore, "deepslate_variant", True, ow),
        "experience": _range(ore, "experience", 3, 7, 0, 10, ow),
        "drops": _range(ore, "drops", 1, 1, 1, 64, ow),
        "raw_item": _bool(ore, "raw_item", True, ow),
    }

    if not ore_out["enabled"]:
        # no ore block means no deepslate form and nothing to drop raw
        ore_out["deepslate_variant"] = False
        ore_out["raw_item"] = False

    template = vanilla.ORE_TEMPLATES[textures["ore_template"]]
    if ore_out["deepslate_variant"] and template[1] is None:
        raise SpecError('%s: ore_template %r has no deepslate form in vanilla, so '
                        '"ore.deepslate_variant" must be false'
                        % (ow, textures["ore_template"]))

    # --- the storage block --------------------------------------------------
    storage = _obj(spec, "storage_block", where)
    sw = "%s: storage_block" % where
    _unknown(storage, ("enabled", "hardness", "blast_resistance", "harvest_level"), sw)
    storage_out = {
        "enabled": _bool(storage, "enabled", True, sw),
        "hardness": _num(storage, "hardness", 5.0, 0.0, 100.0, sw),
        "blast_resistance": _num(storage, "blast_resistance", 6.0, 0.0, 1200.0, sw),
        "harvest_level": _choice(storage, "harvest_level",
                                 ore_out["harvest_level"], ladder.harvest_levels, sw),
    }

    # --- world generation ---------------------------------------------------
    gen = _obj(spec, "worldgen", where)
    gw = "%s: worldgen" % where
    _unknown(gen, ("naturally_spawns", "dimension", "vein_size", "veins_per_chunk",
                   "min_y", "max_y", "discard_chance_on_air_exposure",
                   "biomes", "deep_sea", "step", "rings"), gw)

    # Which exploration rings the ore generates in (2500-block rings out from
    # 0,0; see ring/Rings.java in the mod). Absent means everywhere. A list
    # becomes a hillysillymod:in_rings placement filter on the placed feature.
    rings = gen.get("rings")
    if rings is not None:
        if (not isinstance(rings, list) or not rings
                or not all(isinstance(r, int) and not isinstance(r, bool)
                           and 0 <= r <= RING_LAST for r in rings)):
            raise SpecError('%s: "rings" must be a non-empty list of ring numbers '
                            '0-%d, got %r' % (gw, RING_LAST, rings))
        if len(set(rings)) != len(rings):
            raise SpecError('%s: "rings" lists a ring twice: %r' % (gw, rings))
        rings = sorted(rings)

    dimension = _choice(gen, "dimension", "overworld",
                        sorted(vanilla.DIMENSIONS), gw)
    dimension_defaults = vanilla.DIMENSIONS[dimension]

    biomes = gen.get("biomes", dimension_defaults["biomes"])
    if isinstance(biomes, str):
        pass
    elif isinstance(biomes, list) and all(isinstance(b, str) for b in biomes):
        if not biomes:
            raise SpecError('%s: "biomes" list must not be empty' % gw)
    else:
        raise SpecError('%s: "biomes" must be a biome id, a list of ids, or a '
                        '#tag, got %r' % (gw, biomes))

    # Whether the ore also generates in the Deep Sea. That dimension is made
    # of its own biomes, so an overworld ore reaches it only by being named
    # there as well - see the second biome modifier the emitter writes. An ore
    # that already lists its own biomes has said where it goes, and an ore in
    # the Nether or the End is not in this ocean at all; both default to off
    # and saying otherwise is a mistake worth catching.
    # On by default for an ordinary overworld ore, and off for one that has
    # picked its own biomes - naming a biome list is how the three sea ores say
    # they belong to the Deep Sea and nowhere else, and offering them the whole
    # dimension on top of that would undo it. Most definitions spell out the
    # overworld tag rather than leaving it off, so this compares the value
    # rather than whether the key is present.
    picked_own_biomes = biomes != dimension_defaults["biomes"]
    deep_sea = _bool(gen, "deep_sea",
                     dimension == "overworld" and not picked_own_biomes, gw)
    if deep_sea and dimension != "overworld":
        raise SpecError('%s: "deep_sea" needs an overworld ore, but "dimension" '
                        'is %s' % (gw, dimension))

    if dimension != "overworld" and ore_out["deepslate_variant"]:
        raise SpecError('%s: there is no deepslate in the %s, so '
                        '"ore.deepslate_variant" must be false'
                        % (gw, dimension))

    gen_out = {
        # an ore that does not spawn is still craftable - see "alloy"
        "naturally_spawns": _bool(gen, "naturally_spawns",
                                  ore_out["enabled"], gw),
        "dimension": dimension,
        "vein_size": _int(gen, "vein_size", 8, 1, 64, gw),
        "veins_per_chunk": _int(gen, "veins_per_chunk", 2, 1, 256, gw),
        "min_y": _int(gen, "min_y", dimension_defaults["min_y"], -64, 320, gw),
        "max_y": _int(gen, "max_y", dimension_defaults["max_y"], -64, 320, gw),
        "discard_chance_on_air_exposure":
            _num(gen, "discard_chance_on_air_exposure", 0.0, 0.0, 1.0, gw),
        "biomes": biomes,
        "deep_sea": deep_sea,
        "step": _choice(gen, "step", "underground_ores", GENERATION_STEPS, gw),
        "rings": rings,
    }
    if gen_out["min_y"] > gen_out["max_y"]:
        raise SpecError('%s: "min_y" (%d) is above "max_y" (%d)'
                        % (gw, gen_out["min_y"], gen_out["max_y"]))
    if gen_out["naturally_spawns"] and not ore_out["enabled"]:
        raise SpecError('%s: "naturally_spawns" needs an ore block to spawn, but '
                        '"ore.enabled" is false' % gw)

    # An ore sits in its dimension's rock unless told otherwise.
    if textures["ore_rock"] is None:
        textures["ore_rock"] = dimension_defaults["rock"]

    # --- tools --------------------------------------------------------------
    tool = _obj(spec, "tool", where)
    tlw = "%s: tool" % where
    _unknown(tool, ("enabled", "durability", "mining_speed", "attack_damage_bonus",
                    "enchantment_value", "mining_level", "trident")
                   + vanilla.WEAPON_KINDS, tlw)
    tool_out = {
        "enabled": _bool(tool, "enabled", True, tlw),
        "durability": _int(tool, "durability", 1561, 1, 100000, tlw),
        "mining_speed": _num(tool, "mining_speed", 8.0, 0.1, 100.0, tlw),
        # The mod raises vanilla's 2048-point attack damage ceiling (see
        # AttributeCaps), so this bound is only here to catch typos.
        "attack_damage_bonus": _num(tool, "attack_damage_bonus", 3.0, 0.0,
                                    1_000_000.0, tlw),
        "enchantment_value": _int(tool, "enchantment_value", 10, 0, 100, tlw),
        "mining_level": _choice(tool, "mining_level", "diamond",
                                ladder.tool_levels, tlw),
        # A sixth tool, and the only one that is never craftable: vanilla has
        # no trident recipe either. The smithing check is below, once the
        # smithing section has been read.
        "trident": _bool(tool, "trident", False, tlw),
    }
    # The weapon classes vanilla has no equivalent of. On by default, unlike
    # the trident: a trident is a whole progression of its own and an ore opts
    # into it, whereas these are simply what a tool set contains here. An ore
    # that wants the plain vanilla five turns them off one at a time.
    #
    # The default follows "enabled" rather than being flatly true, because a
    # material may have armour and no tools at all - which nothing had asked
    # for until the turtle set, and which an unconditional default made
    # impossible to say: the contradiction check below fired on defaults
    # nobody had written. Asking for one of these *explicitly* with tools off
    # is still an error, which is the case that check is for.
    for kind in vanilla.WEAPON_KINDS:
        tool_out[kind] = _bool(tool, kind, tool_out["enabled"], tlw)
    if tool_out["trident"] and not tool_out["enabled"]:
        raise SpecError('%s: "trident" needs tools, but "enabled" is false' % tlw)
    for kind in vanilla.WEAPON_KINDS:
        if tool_out[kind] and not tool_out["enabled"]:
            raise SpecError('%s: "%s" needs tools, but "enabled" is false'
                            % (tlw, kind))

    # --- armour -------------------------------------------------------------
    armor = _obj(spec, "armor", where)
    aw = "%s: armor" % where
    _unknown(armor, ("enabled", "crafted", "durability_multiplier", "defense",
                     "toughness", "knockback_resistance", "enchantment_value",
                     "equip_sound"), aw)
    defense = _obj(armor, "defense", aw)
    _unknown(defense, vanilla.ARMOR_KINDS, "%s.defense" % aw)
    defaults = {"helmet": 3, "chestplate": 8, "leggings": 6, "boots": 3}
    armor_out = {
        "enabled": _bool(armor, "enabled", True, aw),
        # Whether the four pieces get the shaped recipe every other set gets.
        # Off means something else in the mod is the only way to obtain them,
        # the way a trident is only ever smithed and the Jingu Bang is only
        # ever pulled out of the ground. Smithing already suppresses these
        # recipes when it replaces them; this is the case where nothing
        # generated replaces them at all, because the source is Java.
        "crafted": _bool(armor, "crafted", True, aw),
        "durability_multiplier": _int(armor, "durability_multiplier", 33, 1, 1000, aw),
        # No upper bound here on purpose. Minecraft's own armor attribute
        # clamps a wearer's *total* to 30 (Attributes.ARMOR is a RangedAttribute
        # with max 30.0, and AttributeInstance sanitises against it), so numbers
        # past that are simply not felt in play - but that is the game's call to
        # make, not this validator's.
        "defense": dict((k, _int(defense, k, defaults[k], 0, 1000, "%s.defense" % aw))
                        for k in vanilla.ARMOR_KINDS),
        "toughness": _num(armor, "toughness", 2.0, 0.0, 20.0, aw),
        "knockback_resistance": _num(armor, "knockback_resistance", 0.0, 0.0, 1.0, aw),
        "enchantment_value": _int(armor, "enchantment_value", 10, 0, 100, aw),
        "equip_sound": _choice(armor, "equip_sound", "diamond", EQUIP_SOUNDS, aw),
    }

    # --- abilities ----------------------------------------------------------
    # Behaviour has to live in Java, so all a definition can do is name one of
    # the abilities the mod implements and tune it. The catalog decides which
    # names exist and what each one may be given; see orekit/abilities.py.
    listed = spec.get("abilities", [])
    if not isinstance(listed, list):
        raise SpecError('%s: "abilities" must be a list, got %r' % (where, listed))

    abilities_out = []
    seen_abilities = set()
    swapped = {}
    for index, entry in enumerate(listed):
        aw = "%s: abilities[%d]" % (where, index)
        try:
            parsed = catalog.normalize(entry, aw)
        except ability_catalog.AbilityError as exc:
            raise SpecError(str(exc))

        # The same ability twice with different settings is fine - two set
        # effects, say - but twice with identical settings is a copy-paste slip.
        fingerprint = json.dumps(parsed, sort_keys=True)
        if fingerprint in seen_abilities:
            raise SpecError("%s: %r is listed twice with the same settings"
                            % (aw, parsed["ability"]))
        seen_abilities.add(fingerprint)

        # An ability needs the gear it hangs off to exist at all.
        needs = ability_catalog.TRIGGERS[parsed["trigger"]]
        have, wants = {
            "armor": (armor_out["enabled"], 'armour ("armor.enabled" is false)'),
            "tool": (tool_out["enabled"], 'tools ("tool.enabled" is false)'),
            "trident": (tool_out["trident"],
                        'a trident ("tool.trident" is false)'),
        }[needs]
        if not have:
            raise SpecError("%s: %r is a %r ability, so it needs %s"
                            % (aw, parsed["ability"], parsed["trigger"], wants))
        # Two abilities dressing the same gear in different clothes would
        # leave the item definition with one arbitrary winner, so say so
        # instead. In practice this catches picking two of a family.
        swap = catalog.entry(parsed["ability"]).get("item_swap")
        if swap is not None:
            clash = swapped.get(parsed["trigger"])
            if clash is not None:
                raise SpecError("%s: %r and %r both change how %s gear looks; "
                                "an ore can only have one of them"
                                % (aw, clash, parsed["ability"], parsed["trigger"]))
            swapped[parsed["trigger"]] = parsed["ability"]

        abilities_out.append(parsed)

    # --- alloying -----------------------------------------------------------
    # Minecraft has no alloy furnace, so an alloy is a shapeless recipe - the
    # same way vanilla makes a netherite ingot out of scrap and gold.
    alloy = _obj(spec, "alloy", where)
    alw = "%s: alloy" % where
    _unknown(alloy, ("enabled", "ingredients", "count"), alw)
    alloy_enabled = _bool(alloy, "enabled", "ingredients" in alloy, alw)

    ingredients = []
    if alloy_enabled:
        ingredients = _ingredient_list(alloy.get("ingredients"), alw,
                                       MAX_ALLOY_INGREDIENTS)

    alloy_out = {
        "enabled": alloy_enabled,
        "ingredients": ingredients,
        "count": _int(alloy, "count", 1, 1, 64, alw),
    }

    # --- smithing -----------------------------------------------------------
    # Netherite's shape: gear of a weaker material goes in the smithing table
    # with a template and this ore's drop, and comes out upgraded, keeping the
    # enchantments it already had. Turning this on takes the crafting recipe
    # away, the same way vanilla has no recipe for a netherite pickaxe.
    smith = _obj(spec, "smithing", where)
    smw = "%s: smithing" % where
    _unknown(smith, ("enabled", "tools", "armor", "base", "base_tool",
                     "base_armor", "replaces_crafting", "template"), smw)
    # naming any part of it is enough to ask for it, as with "alloy"
    smithing_enabled = _bool(smith, "enabled",
                             bool(set(smith) - {"enabled"}), smw)

    smith_tools = _bool(smith, "tools", tool_out["enabled"], smw) and smithing_enabled
    smith_armor = _bool(smith, "armor", armor_out["enabled"], smw) and smithing_enabled
    if smithing_enabled:
        if smith_tools and not tool_out["enabled"]:
            raise SpecError('%s: "tools" cannot be smithed when "tool.enabled" '
                            'is false' % smw)
        if smith_armor and not armor_out["enabled"]:
            raise SpecError('%s: "armor" cannot be smithed when "armor.enabled" '
                            'is false' % smw)
        # A trident is smithed whether or not the rest of the set is, so an
        # ore may turn both halves off and still have something to upgrade.
        if not smith_tools and not smith_armor and not tool_out["trident"]:
            raise SpecError('%s: neither "tools" nor "armor" is being smithed '
                            'and there is no trident, so there is nothing to '
                            'upgrade' % smw)

    # A base is either a vanilla material - diamond gear upgrades into this -
    # or the name of another ore in the pack, which is how a pack builds a
    # chain. Which one it is cannot be known from this file alone, so the
    # lookup happens in resolve_bases() once every definition has been read.
    base = _ident(smith, "base", "diamond", smw)
    base_tool = _base(_ident(smith, "base_tool", base, smw),
                      vanilla.TOOL_BASE_MATERIALS, trident=tool_out["trident"],
                      tool=True)
    base_armor = _base(_ident(smith, "base_armor", base, smw),
                       vanilla.ARMOR_BASE_MATERIALS)

    template = _obj(smith, "template", smw)
    tpw = "%s.template" % smw
    _unknown(template, ("enabled", "texture", "block", "material", "count",
                        "duplicate", "craft"), tpw)
    template_enabled = _bool(template, "enabled", True, tpw) and smithing_enabled
    template_out = {
        "enabled": template_enabled,
        "texture": _choice(template, "texture", "netherite_upgrade",
                           sorted(vanilla.SMITHING_TEMPLATES), tpw),
        "block": _ingredient(template, "block",
                             dimension_defaults["template_block"], tpw),
        "material": _ingredient(template, "material",
                                DEFAULT_TEMPLATE_MATERIAL, tpw),
        "count": _int(template, "count", 2, 1, 64, tpw),
        "duplicate": _bool(template, "duplicate", True, tpw),
        "craft": (_ingredient_list(template.get("craft"), tpw,
                                   MAX_ALLOY_INGREDIENTS)
                  if template.get("craft") is not None else []),
    }
    if template_enabled and not template_out["craft"]:
        sys.stderr.write(
            "warning: %s: %s's smithing template has no craft recipe, so the "
            "first one can only come from creative%s\n"
            % (where, name,
               ' ("duplicate" only copies one you already have)'
               if template_out["duplicate"] else ""))

    smithing_out = {
        "enabled": smithing_enabled,
        "tools": smith_tools,
        "armor": smith_armor,
        "replaces_crafting": _bool(smith, "replaces_crafting", True, smw),
        "base_tool": base_tool,
        "base_armor": base_armor,
        "template": template_out,
    }

    if tool_out["trident"] and not template_enabled:
        raise SpecError('%s: a trident is only ever obtained by smithing, so '
                        '"tool.trident" needs "smithing" on with a template '
                        '(vanilla has no trident recipe either)' % where)

    if not ore_out["enabled"] and not alloy_enabled:
        sys.stderr.write(
            "warning: %s: neither an ore block nor an alloy recipe, so %s is only "
            "obtainable in creative\n" % (where, name))

    return {
        "name": name,
        "display_name": display,
        "colors": dict((k, "#%02x%02x%02x" % palette[k][:3]) for k in recolor.COLOR_KEYS),
        "textures": textures,
        "ore": ore_out,
        "storage_block": storage_out,
        "worldgen": gen_out,
        "tool": tool_out,
        "armor": armor_out,
        "alloy": alloy_out,
        "smithing": smithing_out,
        "abilities": abilities_out,
    }


# smithing base -> (the flag that decides whether it is used, the section of
# the base ore that has to exist, the vanilla materials it may name instead)
BASES = (
    ("base_tool", "tools", "tool", vanilla.TOOL_BASE_MATERIALS),
    ("base_armor", "armor", "armor", vanilla.ARMOR_BASE_MATERIALS),
)


def resolve_bases(ores, sources):
    """Point every smithing base that is not a vanilla material at an ore.

    A base names either vanilla gear to upgrade (`diamond`) or another ore in
    the pack (`voidsteel`), which is how a pack chains its own materials. Only
    this pass can tell the two apart, since only it has seen every definition.
    """
    by_name = dict((ore["name"], ore) for ore in ores)
    for ore in ores:
        smithing = ore["smithing"]
        if not smithing["enabled"]:
            continue
        where = sources[ore["name"]]
        for key, flag, section, materials in BASES:
            base = smithing[key]
            # the tool base doubles as the trident's, so it still has to
            # resolve when only the trident is being smithed
            used = smithing[flag] or (key == "base_tool" and ore["tool"]["trident"])
            if not used or base["vanilla"]:
                continue
            other = by_name.get(base["material"])
            if other is None:
                raise SpecError(
                    '%s: smithing "%s" is %r, which is neither an ore in this '
                    'pack nor a vanilla material with %s (%s)'
                    % (where, key, base["material"], flag,
                       ", ".join(materials)))
            if other is ore:
                raise SpecError('%s: smithing "%s" is %r, which would upgrade '
                                '%s into itself' % (where, key, ore["name"],
                                                    ore["name"]))
            if smithing[flag] and not other[section]["enabled"]:
                raise SpecError('%s: smithing "%s" is %r, but %s has no %s to '
                                'upgrade ("%s.enabled" is false)'
                                % (where, key, other["name"], other["name"],
                                   section, section))
            base["display_name"] = other["display_name"]
            if "has_trident" in base:
                # an ore's trident upgrades from its base's trident when there
                # is one, and from a plain vanilla trident when there is not
                base["has_trident"] = other["tool"]["trident"]
            if "weapon_kinds" in base:
                # A weapon class chains only as far back as the pack goes.
                # Where the base ore has the same class, this ore's smiths
                # from it; where it does not - and always where the base is
                # vanilla, which has none of them - the class stays craftable
                # rather than becoming unobtainable.
                base["weapon_kinds"] = tuple(
                    kind for kind in vanilla.WEAPON_KINDS
                    if other["tool"]["enabled"] and other["tool"][kind])


def load_directory(path, ladder=None, catalog=None):
    """Read every .json in `path`, returning normalised definitions by name."""
    if not os.path.isdir(path):
        raise SpecError("no such ore definition directory: %s" % path)
    files = sorted(f for f in os.listdir(path) if f.lower().endswith(".json"))
    if not files:
        raise SpecError("no .json ore definitions in %s" % path)

    ores = []
    seen = {}
    for filename in files:
        full = os.path.join(path, filename)
        with open(full, "r") as handle:
            try:
                raw = json.load(handle)
            except ValueError as exc:
                raise SpecError("%s: invalid JSON (%s)" % (full, exc))
        ore = normalize(raw, full, ladder, catalog)
        if ore["name"] in seen:
            raise SpecError('duplicate ore name %r in %s and %s'
                            % (ore["name"], seen[ore["name"]], full))
        seen[ore["name"]] = full
        ores.append(ore)
    resolve_bases(ores, seen)
    return ores
