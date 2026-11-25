"""Turn normalised ore definitions into every file the mod needs.

One ore produces, in the mod's resource tree:

  textures   ore block (+ deepslate), storage block, drop item, raw item,
             eight tools, four armour pieces, two worn-armour layers, and a
             smithing template if the ore's gear is upgraded rather than crafted
  models     blockstates, block/item models and 1.21.4-style item definitions
  data       loot tables, ore worldgen, a Forge biome modifier, recipes and
             the block/item tags that drive mining levels and tool repair
  runtime    the normalised definition itself, under /hillysilly_ores, which is
             what the mod reads at startup to decide what to register

Everything written is tracked in a manifest so that removing an ore definition
removes its files on the next run, rather than leaving a half-registered ore
behind.
"""

import colorsys
import json
import math
import os
import random

from . import abilities as ability_catalog
from . import blocks as block_spec
from . import alloy, assassin, eel_rod3d, plate_armor, png, recolor, shapes, sword3d, tiers, vanilla

MANIFEST = "orekit-manifest.json"

# where the mod looks for its ore definitions at runtime (classpath root)
RUNTIME_DIR = "hillysilly_ores"

# the ability catalog, copied in beside them
ABILITY_CATALOG = "abilities.json"

# special weapons, read by different code for a different reason
WEAPON_DIR = "hillysilly_weapons"

# terrain blocks, which register like ore blocks but belong to no material
BLOCK_DIR = "hillysilly_blocks"

# the one item each mob drops and nothing else does
TROPHY_DIR = "hillysilly_trophies"

# how far you can see, by how deep you are
BAND_DIR = "hillysilly_bands"

# Vanilla's own handheld transforms, which a 3D weapon has to supply for itself
# - `item/handheld` only carries them for a flat sprite, and a model with its
# own `elements` has no parent to inherit them from.
HANDHELD_DISPLAY = {
    "thirdperson_righthand": {"rotation": [0, -90, 55],
                              "translation": [0, 4.0, 0.5], "scale": 0.85},
    "thirdperson_lefthand": {"rotation": [0, 90, -55],
                             "translation": [0, 4.0, 0.5], "scale": 0.85},
    "firstperson_righthand": {"rotation": [0, -90, 25],
                              "translation": [1.13, 3.2, 1.13], "scale": 0.68},
    "firstperson_lefthand": {"rotation": [0, 90, -25],
                             "translation": [1.13, 3.2, 1.13], "scale": 0.68},
}

# The contexts that show the item small and in a box. These do NOT scale with
# the staff's length: a twelve-block staff drawn at three times size would
# simply overflow an inventory slot, and the tooltip already says how long it
# is. Only the hands grow.
FIXED_DISPLAY = {
    "gui": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": 0.62},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": 0.40},
    "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": 0.50},
    "head": {"rotation": [0, 0, 0], "translation": [0, 13, 7], "scale": 1.0},
}

# The boomerang is the only item here that is a 3D model *and* gets thrown,
# so it needs a `ground` transform that answers to two jobs at once: lying on
# the floor as a dropped item, and being drawn in flight, which is the context
# vanilla's thrown-item renderer resolves. No rotation and no offset, because
# the renderer wants the model where the model says it is and adds its own
# spin; the scale is the one number, and 0.6 is close to what vanilla gives a
# dropped item without being too small to read going past you.
BOOMERANG_GROUND = {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": 0.6}

# And how it sits in a slot. The model lies flat, so a slot looking straight
# down -z would see two units of edge and nothing else; 75 degrees about x
# brings the face round to be looked at, and the 30 of yaw is what keeps the
# thickness visible so it reads as an object rather than as a worse sprite.
BOOMERANG_GUI = {"rotation": [75, 30, 0], "translation": [0, 0, 0], "scale": 0.85}

# the cuts you get off the ones worth eating. Unlike a trophy these carry
# numbers - how much hunger and saturation - so the mod reads a definition
# rather than a bare list of names.
FOOD_DIR = "hillysilly_foods"

# How long each way of cooking takes, in ticks. Vanilla's own: a furnace is the
# baseline, a smoker is twice as fast, a campfire three times as slow.
COOK_TIMES = (("smelting", 200), ("smoking", 100), ("campfire_cooking", 600))

# Experience for cooking one cut, matching vanilla's fish and meat.
COOK_EXPERIENCE = 0.35

# changes to vanilla gear, applied as the game builds each item
OVERRIDE_DIR = "hillysilly_vanilla"

# The vanilla item tag each piece of gear belongs in. Vanilla builds every
# minecraft:enchantable/* tag out of these - enchantable/mining is
# "#axes #pickaxes #shovels #hoes", enchantable/durability adds the armour tags,
# and so on - so joining them is what makes generated gear enchantable,
# repairable and generally treated as equipment. Items outside them look like
# tools but cannot be enchanted.
GEAR_TAGS = {
    "sword": "swords",
    "pickaxe": "pickaxes",
    "axe": "axes",
    "shovel": "shovels",
    "hoe": "hoes",
    "helmet": "head_armor",
    "chestplate": "chest_armor",
    "leggings": "leg_armor",
    "boots": "foot_armor",
    # pickaxes additionally: mining an amethyst cluster with one drops the lot
    "cluster_max_harvestables": "cluster_max_harvestables",
}


# The same question for the weapon classes vanilla has no equivalent of, and it
# has to be answered by hand because there is no #scythes tag to join.
#
# Membership runs inward, not outward. Sharpness asks for
# #enchantable/sharp_weapon, and #enchantable/weapon *contains* that rather
# than the reverse - so naming a scythe into the outer tag would grant it
# nothing from the inner one and leave it enchantable in name only. That cost a
# debug cycle on the Jingu Bang. #swords is the tag that actually carries a
# melee weapon: vanilla builds enchantable/melee_weapon out of it, and from
# there sharp_weapon, fire_aspect, sweeping and durability all follow.
#
# A boomerang is not a sword and is not swung, so it is named into the two tags
# it genuinely wants and nothing else - the same way the trident is.
WEAPON_GEAR_TAGS = {
    "scythe": ("swords",),
    "dagger": ("swords",),
    "boomerang": ("enchantable/durability", "enchantable/sharp_weapon"),
}


# And one tag per class of our own, holding every ore's version of it.
#
# Nothing reads these yet. They exist because the thing that will read them -
# armour that knows what you are holding - needs a way to ask "is this a
# scythe?" that is not a string match on the end of an item id, and a tag is
# that question asked once in the generator instead of everywhere else.
def weapon_class_tag(kind):
    return "%ss" % kind


# What gear an ability's trigger rides on, as the suffixes of an ore's item ids.
# Only used to decide which items an "item_swap" applies to.
TRIGGER_GEAR = {
    "worn": vanilla.ARMOR_KINDS,
    "hurt": vanilla.ARMOR_KINDS,
    "melee_hit": vanilla.MELEE_KINDS,
    "trident": ("trident",),
}


# A trident is in no gear tag of its own - vanilla puts minecraft:trident in
# these three by name, so a generated one has to be named in them the same way.
# enchantable/trident is what Loyalty, Riptide, Channeling and Impaling look at.
TRIDENT_TAGS = ("enchantable/trident", "enchantable/durability",
                "breaks_decorated_pots")


# The sea dragon: the one thing in the mod whose shape is written by hand, in
# SeaDragonModel. Everything about its texture is still generated - the hide is
# painted through the same ramp an ore is - so it belongs to the same world.
# Where each mob this mod adds is allowed to spawn - every mob has a home.
#
# Until 2026-09-27 every mob went into every Deep Sea biome while they were
# being looked at in play. Now the biome is the whole of a mob's range: the
# graveyard has the skeletons, the vents have the golems and the feeders, the
# deep-ocean floor has the anglerfish, the shallows have the jellyfish, and the
# normal ocean has everything else. That is also why the old depth caps on the
# sea dragon and the tortoise are gone - they were standing in for a biome.
#
# Only ever biomes that exist in the Deep Sea and nowhere else: a biome
# modifier has no way to name a dimension, so naming these is what keeps the
# mobs out of the overworld's oceans. A list, a single id or a #tag all work.
NORMAL_OCEAN = "hillysillymod:normal_ocean"
SHALLOW_OCEAN = "hillysillymod:shallow_ocean"
GRAVEYARD = "hillysillymod:graveyard"
VENTS = ["hillysillymod:hydrothermal_vents", "hillysillymod:poison_vents"]
DEEP_OCEAN = "#hillysillymod:is_deep_ocean"   # deep sea, graveyard, both vents"

SEA_DRAGON = {
    "id": "sea_dragon",
    "display_name": "Sea Dragon",
    "colors": {"highlight": "#7fe8d6", "base": "#1d6b7a", "shadow": "#07242f"},
    "texture_size": 128,
    # must match the head cube in SeaDragonModel: texOffs(0, 0), 8 x 7 x 9
    "head_uv": (0, 0),
    "head_size": (8, 7, 9),
    "egg_template": "guardian_spawn_egg",
    # No ordinary drop. It used to give abyssal aquamarine, on the reasoning
    # that a mob drops what it is made of and the dragon shares a habitat with
    # the ore - but that made the ore huntable as well as minable, which is a
    # second route onto the armour ladder that the depth mechanic never
    # accounted for. The scale and the flank are what it is worth killing for.
    "meat": {
        "id": "raw_dragon_flank",
        "display_name": "Raw Dragon Flank",
        "shape": "flank",
        "colors": {"highlight": "#ffb0c0", "base": "#a8465f", "shadow": "#3d1526"},
        "nutrition": 4,
        "saturation": 0.3,
        "count": (1, 3),
        "cooked": {
            "id": "cooked_dragon_flank",
            "display_name": "Cooked Dragon Flank",
            "colors": {"highlight": "#e0b075", "base": "#93552c", "shadow": "#3a1c11"},
            "nutrition": 10,
            "saturation": 1.2,
        },
    },
    "trophy": {
        "id": "sea_dragon_scale",
        "display_name": "Sea Dragon Scale",
        "shape": "scale",
        "colors": {"highlight": "#8ff0dd", "base": "#1f7a86", "shadow": "#06212c"},
        "count": (2, 4),
    },
    "drop_rolls": (2, 5),
    "biome": NORMAL_OCEAN,
    "weight": 12,
    "impaling": True,
}

# The merfolk: two materials and one animal, so the sheet is split. Everything
# above `scale_band` is skin and everything below it is tail, and the model
# takes its faces from whichever band it belongs in.
MERFOLK = {
    "id": "merfolk",
    "display_name": "Merfolk",
    "skin": {"highlight": "#cfe9d8", "base": "#4e9a86", "shadow": "#1b4448"},
    "scales": {"highlight": "#9ff0e2", "base": "#1f7f8c", "shadow": "#0a2b3a"},
    "texture_size": (64, 80),
    "scale_band": 40,
    "egg_template": "axolotl_spawn_egg",
    # must match the head cube in MerfolkModel: texOffs(0, 0), 8 x 8 x 8
    "head_uv": (0, 0),
    "head_size": (8, 8, 8),
    # offsets into the front of the head, left to right
    "eyes": ((1, 3), (5, 3)),
    "mouth": ((3, 6), (4, 6)),
    "drop": "minecraft:prismarine_shard",
    "trophy": {
        "id": "merfolk_pearl",
        "display_name": "Merfolk Pearl",
        "shape": "pearl",
        "colors": {"highlight": "#f2fff8", "base": "#7fc9b4", "shadow": "#2c5f5a"},
        "count": (0, 1),
    },
    "biome": NORMAL_OCEAN,
    "weight": 20,
    "pack": (2, 4),
    "impaling": True,
}

MOUTH_COLOR = (58, 30, 34, 255)
BROW_COLOR = (18, 26, 38, 255)


# The tortoise: a shell and the animal under it, split the same way the merfolk
# is. Its plates are few and big where a fish's scales are many and small, which
# is what `scute_size` is for.
TORTOISE = {
    "id": "tortoise",
    "display_name": "Deepshell Tortoise",
    "shell": {"highlight": "#8fae7a", "base": "#3f5a3a", "shadow": "#16241c"},
    "hide": {"highlight": "#c2b596", "base": "#6b6350", "shadow": "#2a2620"},
    "texture_size": (128, 128),
    "hide_band": 86,
    "scute_size": (16, 12),
    "egg_template": "turtle_spawn_egg",
    # must match the head cube in TortoiseModel: texOffs(80, 86), 8 x 8 x 9
    "head_uv": (80, 86),
    "head_size": (8, 8, 9),
    "eyes": ((1, 2), (5, 2)),
    "drop": "minecraft:turtle_scute",
    "meat": {
        "id": "raw_tortoise_meat",
        "display_name": "Raw Tortoise Meat",
        "shape": "flank",
        "colors": {"highlight": "#f0b09a", "base": "#a8604a", "shadow": "#3a1d16"},
        "nutrition": 3,
        "saturation": 0.3,
        "count": (1, 2),
        "cooked": {
            "id": "cooked_tortoise_meat",
            "display_name": "Cooked Tortoise Meat",
            "colors": {"highlight": "#e0b075", "base": "#93552c", "shadow": "#3a1c11"},
            "nutrition": 8,
            "saturation": 0.8,
        },
    },
    "trophy": {
        "id": "ancient_scute",
        "display_name": "Ancient Scute",
        "shape": "scute",
        "colors": {"highlight": "#9cbf85", "base": "#46633f", "shadow": "#18271d"},
        "count": (1, 2),
    },
    "drop_rolls": (2, 6),
    "biome": NORMAL_OCEAN,
    "weight": 6,
    "impaling": True,
}


# The typhoon spirit: water rather than hide, so it is painted as streaks
# dragged around a swirl instead of as cells of anything.
TYPHOON = {
    "id": "typhoon_spirit",
    "display_name": "Typhoon Spirit",
    "ball": "water_ball",
    "colors": {"highlight": "#e2fbff", "base": "#2f86c9", "shadow": "#0b2a52"},
    "texture_size": (128, 128),
    "egg_template": "vex_spawn_egg",
    # must match the core cube in TyphoonSpiritModel: texOffs(0, 0), 8 x 8 x 8
    "head_uv": (0, 0),
    "head_size": (8, 8, 8),
    "face": "menacing",
    "drop": "minecraft:prismarine_crystals",
    "trophy": {
        "id": "typhoon_rod",
        "display_name": "Typhoon Rod",
        "template": "breeze_rod",
        "colors": {"highlight": "#f2fdff", "base": "#6fb6e8", "shadow": "#1d4a7a"},
        "count": (1, 2),
    },
    "biome": NORMAL_OCEAN,
    "weight": 10,
    "impaling": True,
}


# The electric eel: dark scales with the charge showing through them.
EEL = {
    "id": "electric_eel",
    "display_name": "Electric Eel",
    "colors": {"highlight": "#5d7a86", "base": "#20323d", "shadow": "#080d14"},
    "spark": {"highlight": "#ffffff", "base": "#8fe6ff", "shadow": "#2d7fb8"},
    "texture_size": (64, 64),
    "scale_size": (4, 3),
    "forks": 7,
    "seed": 8151,
    "egg_template": "guardian_spawn_egg",
    # must match the head cube in ElectricEelModel: texOffs(0, 0), 5 x 5 x 6
    "head_uv": (0, 0),
    "head_size": (5, 5, 6),
    "eyes": ((1, 1), (3, 1)),
    "drop": "minecraft:copper_ingot",
    "meat": {
        "id": "raw_eel",
        "display_name": "Raw Eel",
        "shape": "fillet",
        "colors": {"highlight": "#ffe2d8", "base": "#cf9b8a", "shadow": "#4e3229"},
        "nutrition": 2,
        "saturation": 0.2,
        "count": (1, 2),
        "cooked": {
            "id": "cooked_eel",
            "display_name": "Cooked Eel",
            "colors": {"highlight": "#e0b075", "base": "#93552c", "shadow": "#3a1c11"},
            "nutrition": 6,
            "saturation": 0.7,
        },
    },
    "trophy": {
        "id": "eel_spine",
        "display_name": "Eel Spine",
        "shape": "spine",
        "colors": {"highlight": "#ffffff", "base": "#9fe8ff", "shadow": "#2c6f96"},
        "count": (1, 2),
    },
    "drop_rolls": (1, 2),
    "biome": NORMAL_OCEAN,
    "weight": 14,
    "impaling": True,
}

# A shark: smooth hide rather than scales, darker along the back of the sheet.
SHARK = {
    "id": "shark",
    "display_name": "Shark",
    "colors": {"highlight": "#cfd8dd", "base": "#5f7482", "shadow": "#1e2b36"},
    "texture_size": (64, 96),
    "egg_template": "dolphin_spawn_egg",
    # must match the body cube in SharkModel: texOffs(0, 0), 8 x 9 x 20
    "head_uv": (0, 0),
    "head_size": (8, 9, 20),
    "eyes": ((3, 2), (14, 2)),
    "meat": {
        "id": "raw_shark",
        "display_name": "Raw Shark",
        "shape": "steak",
        "colors": {"highlight": "#ffb2a8", "base": "#b85a58", "shadow": "#47211f"},
        "nutrition": 3,
        "saturation": 0.2,
        "count": (1, 3),
        "cooked": {
            "id": "cooked_shark",
            "display_name": "Cooked Shark",
            "colors": {"highlight": "#e0b075", "base": "#93552c", "shadow": "#3a1c11"},
            "nutrition": 8,
            "saturation": 0.9,
        },
    },
    "biome": NORMAL_OCEAN,
    "weight": 8,
    "trophy": {
        "id": "shark_tooth",
        "display_name": "Shark Tooth",
        "shape": "tooth",
        "colors": {"highlight": "#fffdf2", "base": "#d8cfb6", "shadow": "#6b6250"},
        "count": (1, 3),
    },
    "impaling": True,
}

# A crab: shell plates, and a dark patch where the eye stalks take their faces.
CRAB = {
    "id": "crab",
    "display_name": "Crab",
    "colors": {"highlight": "#ffb98a", "base": "#c4472a", "shadow": "#5a1a10"},
    "texture_size": (64, 32),
    "scale_size": (5, 4),
    # the eye stalk cube in CrabModel: texOffs(0, 13), 1 x 3 x 1
    "stalk_uv": (0, 13),
    "stalk_size": (4, 4),
    "egg_template": "strider_spawn_egg",
    "drop": "minecraft:kelp",
    "meat": {
        "id": "raw_crab_leg",
        "display_name": "Raw Crab Leg",
        "shape": "crab_leg",
        "colors": {"highlight": "#ffd9c0", "base": "#cf7a58", "shadow": "#4f2418"},
        "nutrition": 2,
        "saturation": 0.2,
        "count": (1, 3),
        "cooked": {
            "id": "cooked_crab_leg",
            "display_name": "Cooked Crab Leg",
            "colors": {"highlight": "#ffb070", "base": "#d4502a", "shadow": "#511508"},
            "nutrition": 6,
            "saturation": 0.8,
        },
    },
    "trophy": {
        "id": "crab_claw",
        "display_name": "Crab Claw",
        "shape": "claw",
        "colors": {"highlight": "#ffb98a", "base": "#c4472a", "shadow": "#5a1a10"},
        "count": (1, 2),
    },
    "biome": NORMAL_OCEAN,
    "weight": 16,
    "pack": (2, 4),
    "impaling": True,
}


# A jellyfish: no scales, no face, nothing but a soft gradient. It is the one
# mob here with no hard edge anywhere on it, and the texture has to agree.
JELLYFISH = {
    "id": "jellyfish",
    "display_name": "Jellyfish",
    "colors": {"highlight": "#ffe6f7", "base": "#b877d6", "shadow": "#3d1f5c"},
    "texture_size": (64, 32),
    "egg_template": "slime_spawn_egg",
    "drop": "minecraft:slime_ball",
    "trophy": {
        "id": "venom_sac",
        "display_name": "Venom Sac",
        "shape": "sac",
        "colors": {"highlight": "#ffd9f4", "base": "#a85fc6", "shadow": "#35174f"},
        "count": (0, 1),
    },
    "biome": SHALLOW_OCEAN,
    "weight": 20,
    "pack": (1, 3),
    "impaling": True,
}

# An anglerfish: nearly black, with one small patch that is not.
ANGLERFISH = {
    "id": "anglerfish",
    "display_name": "Anglerfish",
    "colors": {"highlight": "#5a5f52", "base": "#241f24", "shadow": "#080608"},
    "lure": {"highlight": "#ffffff", "base": "#c8ff8a", "shadow": "#4e7a24"},
    "texture_size": (64, 48),
    "egg_template": "cod_spawn_egg",
    # must match the head cube in AnglerfishModel: texOffs(0, 16), 8 x 8 x 7
    "head_uv": (0, 16),
    "head_size": (8, 8, 7),
    "face": "menacing",
    # must match the lure cube: texOffs(52, 13), 2 x 2 x 2
    "lure_uv": (52, 13),
    "lure_size": (8, 4),
    "drop": "minecraft:glow_ink_sac",
    "meat": {
        "id": "raw_anglerfish",
        "display_name": "Raw Anglerfish",
        "shape": "fillet",
        "colors": {"highlight": "#e8cfc4", "base": "#9c7b72", "shadow": "#38282a"},
        "nutrition": 2,
        "saturation": 0.1,
        "count": (1, 2),
        "cooked": {
            "id": "cooked_anglerfish",
            "display_name": "Cooked Anglerfish",
            "colors": {"highlight": "#e0b075", "base": "#93552c", "shadow": "#3a1c11"},
            "nutrition": 5,
            "saturation": 0.6,
        },
    },
    "trophy": {
        "id": "anglerfish_lure",
        "display_name": "Anglerfish Lure",
        "shape": "lure",
        "colors": {"highlight": "#ffffff", "base": "#c8ff8a", "shadow": "#4e7a24"},
        "count": (1, 1),
    },
    "biome": DEEP_OCEAN,
    "weight": 8,
    "impaling": True,
}

# A barracuda: bright metal with dark bars down it, which is what a shoal of
# them reads as at distance - a flicker rather than a shape.
BARRACUDA = {
    "id": "barracuda",
    "display_name": "Barracuda",
    "colors": {"highlight": "#ffffff", "base": "#9aa8b0", "shadow": "#2b3540"},
    "texture_size": (64, 32),
    "bars": 9,
    "egg_template": "cod_spawn_egg",
    # must match the head cube in BarracudaModel: texOffs(0, 19), 4 x 5 x 5
    "head_uv": (0, 19),
    "head_size": (4, 5, 5),
    "eyes": ((0, 1), (2, 1)),
    "meat": {
        "id": "raw_barracuda",
        "display_name": "Raw Barracuda",
        "shape": "fillet",
        "colors": {"highlight": "#fff0ea", "base": "#c9989c", "shadow": "#4a3336"},
        "nutrition": 2,
        "saturation": 0.2,
        "count": (1, 2),
        "cooked": {
            "id": "cooked_barracuda",
            "display_name": "Cooked Barracuda",
            "colors": {"highlight": "#e0b075", "base": "#93552c", "shadow": "#3a1c11"},
            "nutrition": 6,
            "saturation": 0.6,
        },
    },
    "biome": NORMAL_OCEAN,
    "weight": 12,
    "trophy": {
        "id": "barracuda_fin",
        "display_name": "Barracuda Fin",
        "template": "phantom_membrane",
        "colors": {"highlight": "#ffffff", "base": "#9aa8b0", "shadow": "#2b3540"},
        "count": (1, 2),
    },
    "pack": (3, 5),
    "impaling": True,
}

# A hermit crab: shell plates over the whole sheet, and a spiral over the part
# of it the shell cube takes, because a shell that is not a spiral is a rock.
HERMIT_CRAB = {
    "id": "hermit_crab",
    "display_name": "Hermit Crab",
    "colors": {"highlight": "#ffe0b0", "base": "#b9793c", "shadow": "#432310"},
    "texture_size": (64, 32),
    "scale_size": (4, 3),
    # must match the shell cube in HermitCrabModel: texOffs(0, 0), 10 x 8 x 10
    "spiral_uv": (0, 0),
    "spiral_size": (40, 18),
    # the eye stalk cube: texOffs(42, 4), 1 x 2 x 1
    "stalk_uv": (42, 4),
    "stalk_size": (4, 3),
    "egg_template": "turtle_spawn_egg",
    "drop": "minecraft:nautilus_shell",
    "meat": {
        "id": "raw_hermit_tail",
        "display_name": "Raw Hermit Crab Tail",
        "shape": "crab_leg",
        "colors": {"highlight": "#ffd2b4", "base": "#c4744e", "shadow": "#472013"},
        "nutrition": 2,
        "saturation": 0.2,
        "count": (1, 1),
        "cooked": {
            "id": "cooked_hermit_tail",
            "display_name": "Cooked Hermit Crab Tail",
            "colors": {"highlight": "#ffb070", "base": "#d4502a", "shadow": "#511508"},
            "nutrition": 5,
            "saturation": 0.6,
        },
    },
    "trophy": {
        "id": "hermit_shell",
        "display_name": "Hermit Shell",
        "shape": "shell",
        "colors": {"highlight": "#ffe0b0", "base": "#b9793c", "shadow": "#432310"},
        "count": (1, 1),
    },
    "biome": NORMAL_OCEAN,
    "weight": 10,
    "impaling": True,
}

# A coelacanth: deep blue with pale flecks, the way the real animal is marked.
COELACANTH = {
    "id": "coelacanth",
    "display_name": "Coelacanth",
    "colors": {"highlight": "#dfe9f5", "base": "#2f5f8f", "shadow": "#0d1d33"},
    "texture_size": (64, 32),
    "flecks": 90,
    "seed": 1938,
    "egg_template": "salmon_spawn_egg",
    # must match the head cube in CoelacanthModel: texOffs(0, 20), 5 x 6 x 4
    "head_uv": (0, 20),
    "head_size": (5, 6, 4),
    "eyes": ((0, 1), (3, 1)),
    "meat": {
        "id": "raw_coelacanth",
        "display_name": "Raw Coelacanth",
        "shape": "fillet",
        "colors": {"highlight": "#c8d4d8", "base": "#6f7f88", "shadow": "#27313a"},
        # A real coelacanth is oil, wax and urea, and is not eaten by anyone
        # who has a choice. It is the only cut here with no cooked form:
        # cooking it does not help, and the numbers say so rather than a
        # tooltip. The same argument sunken silver makes about being worse.
        "nutrition": 1,
        "saturation": 0.1,
        "count": (1, 2),
        "cooked": None,
    },
    "trophy": {
        "id": "fossil_scale",
        "display_name": "Fossil Scale",
        "shape": "fossil",
        "colors": {"highlight": "#dfe9f5", "base": "#2f5f8f", "shadow": "#0d1d33"},
        "count": (1, 2),
    },
    "biome": NORMAL_OCEAN,
    "weight": 14,
    "pack": (1, 3),
    "impaling": True,
}


# Everything this mod puts in the water, for the things that treat them alike.
MOBS = (SEA_DRAGON, MERFOLK, TORTOISE, TYPHOON, EEL, SHARK, CRAB,
        JELLYFISH, ANGLERFISH, BARRACUDA, HERMIT_CRAB, COELACANTH)


# one scale, in pixels
SCALE_W, SCALE_H = 7, 5

EYE_COLOR = (255, 214, 92, 255)
EYE_PUPIL = (26, 14, 8, 255)
EYE_GLINT = (255, 249, 222, 255)


# The debugging staff is not an ore, but it is part of the mod, so it is
# generated the same way everything else is: a vanilla stick, repainted.
SURVEY_STAFF = {
    "id": "survey_staff",
    "display_name": "Survey Staff",
    "template": "stick",
    "colors": {"highlight": "#9fd8ff", "base": "#3d7fd0", "shadow": "#1b3f73"},
}

# The eel rod: a fishing rod recoloured into eel skin, whose line is the one
# bright thing on it. Recolouring is the right call here and not laziness -
# vanilla's sprite already reads as "rod and line" at sixteen pixels, and the
# only thing that needs saying is what it is made of.
ELECTRIC_EEL_ROD = {
    "id": "electric_eel_rod",
    "display_name": "Electric Eel Rod",
    "colors": {"highlight": "#ffe86b", "base": "#63c6de", "shadow": "#16323d"},
}

# Neither are these: the Deep Sea Key will one day open the way to an
# underwater dimension, and the elder guardian's eye is the ingredient that
# cannot be farmed. Both are vanilla item textures repainted.
EXTRA_ITEMS = (
    {
        "id": "elder_guardian_eye",
        "display_name": "Elder Guardian Eye",
        "template": "ender_eye",
        "colors": {"highlight": "#e4e6e7", "base": "#8b9093", "shadow": "#2e3336"},
    },
    {
        "id": "deep_sea_key",
        "display_name": "Deep Sea Key",
        # Drawn by hand, not recoloured from a vanilla sprite. The generator
        # leaves the texture file alone entirely - see Emitter.protect.
        "hand_made": True,
    },
    {
        "id": "depth_meter",
        "display_name": "Depth Meter",
        # A heart of the sea is already a round instrument face that catches
        # the light, which is the whole of what a dial has to look like at
        # sixteen pixels. Taken to the copper and redstone it is built out of.
        "template": "heart_of_the_sea",
        "colors": {"highlight": "#ffd9a8", "base": "#c86a3a", "shadow": "#3a1108"},
    },
    {
        "id": "pearl",
        "display_name": "Pearl",
        # What a clam is worth opening. Recoloured from the ender pearl, which
        # is already a small round thing that catches the light.
        "template": "ender_pearl",
        "colors": {"highlight": "#ffffff", "base": "#e3e6ea", "shadow": "#8d9aa8"},
    },
    {
        "id": "acid_glue",
        "display_name": "Acid Glue",
        # A slime ball is already a glob of something that sticks, so the only
        # thing that needs saying is that this one bites. Recoloured rather
        # than painted for exactly the reason the eel rod is: vanilla's sprite
        # reads as the right kind of object at sixteen pixels and a hand-drawn
        # blob would be a worse copy of it.
        "template": "slime_ball",
        "colors": {"highlight": "#e8ff7a", "base": "#87ab2b", "shadow": "#2a3a0f"},
    },
)

# What the turtle-shell ritual is built out of, and the one place to change it.
# The base is hard-coded to one material on purpose: the ritual is a specific
# thing that happens to drowned mithril, not a general upgrade path, and a
# general one would need a definition schema of its own rather than three
# constants.
SHELL_BASE = "drowned_mithril"
SHELL_RESULT = "turtle_mithril"
SHELL_STAGES = 3
# The Deepshell Tortoise's trophy (2.12), not vanilla's Turtle Shell. It is the
# plate off the animal whose armour this is becoming, it ties the set to a mob
# in this mod's own dimension rather than to overworld turtles - and, not
# incidentally, it is not a helmet, which is what let the interaction stop
# fighting vanilla. See TurtleRitual.
SHELL_ITEM = "ancient_scute"
SHELL_ITEM_NAME = "Ancient Scute"
SHELL_RUNTIME_DIR = "hillysilly_shelling"
# Five minutes at twenty ticks a second. Read by the mod rather than
# hard-coded there, so the wait is a number in one file.
SHELL_BONDING_TICKS = 600
# Coarse on purpose - see _shell_mask. Plates, not speckle.
SHELL_NOISE_SCALE = 9
SHELL_SEED = "turtle_shell"
# How much of the plate placement is noise and how much is the armour's own
# brightness. See _shell_mask: all noise put the leftover on the highlights.
SHELL_NOISE_WEIGHT = 0.45
# How far a plate's lapping edge is darkened against its own face.
SHELL_EDGE = 0.62

# minecraft:entities/<id> is where an entity's drops live, and half the elder
# guardians that die give up an eye
ELDER_GUARDIAN_LOOT_TABLE = "minecraft:entities/elder_guardian"
ELDER_GUARDIAN_EYE_CHANCE = 0.5

# The dimension the key opens. A flat generator is enough while it is nothing
# but water: one layer of bedrock on the floor and water the rest of the way to
# the build height, which is min_y + height. Both have to be multiples of 16.
DEEP_SEA = "deep_sea"
DEEP_SEA_MIN_Y = -64
# -64 to 383. The extra sixty-four blocks over the old 384 are the only
# reason a volcano can break the surface: the sea level is 320, and a
# dimension 384 tall starting at -64 has its ceiling at y=319 - one block
# *under* the water, with nowhere for anything to stand up into. Every
# attempt to grow the cones taller stopped dead at 318 until this moved.
DEEP_SEA_HEIGHT = 448
DEEP_SEA_BIOME = "hillysillymod:deep_sea"

# Which biome the Deep Sea picks, and where. The noise router feeds six
# parameters; an entry claims a box in that space and the nearest box wins, so
# the boxes below are written to tile rather than overlap. Only two parameters
# do any work yet: continentalness separates the deep basin from the shelf, and
# erosion sorts the shelf into island chains, volcanoes and flat ground. The
# rest are left wide so nothing becomes unreachable.
#
# WIDE is the whole of a parameter's range. The numbers must agree with the
# splines in worldgen/density_function/deep_sea - the same erosion value that
# picks `island_chain` here is what lifts the floor above the water there.
WIDE = (-2.0, 2.0)

# The four depth zones, as cuts in the `continents` slot - which is
# `deep_sea/zone`, the same jittered continentalness the floor staircase is
# splined over. That is the whole reason the two agree: a column cannot be in
# the shallow zone for terrain and the deep zone for biome, because both are
# reading one number.
#
# The numbers are the midpoints of the three risers in
# density_function/deep_sea/floor_height.json. **Change one and you must
# change the other**, or biomes will straddle cliffs.
# Exactly the midpoints of the three risers, to four decimals. Rounder
# numbers left slivers a thousandth wide where the floor had already stepped
# up but the biome had not - which is a coral reef sitting on the normal
# ocean's shelf, or the other way about.
ABYSS_ZONE = (-2.0, -0.42175)
DEEP_ZONE = (-0.42175, -0.07225)
NORMAL_ZONE = (-0.07225, 0.18725)
SHALLOW_ZONE = (0.18725, 2.0)

# A zone owns the water directly over its own floor, and nothing higher.
#
# Without this a biome is the same biome at every height above it, because the
# `depth` slot is a plain gradient and the entries left it wide open. That is
# how you end up three hundred blocks over a graveyard looking at green water:
# the biome up there really is the graveyard, so its `water_color` tints the
# water and no amount of fading the fog will touch it. Fog was the half of the
# problem that could be fixed in the client; this is the other half.
#
# `depth` runs 1.5 at y=-64 down to -1.5 at y=320, so d(y) = 1.5 - (y+64)/128.
# These are the three floors expressed in it: a zone's biomes reach up to the
# floor of the zone above, and OPEN_WATER takes everything over that.
def _depth_at(y):
    return round(1.5 - (y + 64) / 128.0, 5)


DEPTH_AT_DEEP = _depth_at(0)        #  1.0
DEPTH_AT_NORMAL = _depth_at(100)    #  0.21875
DEPTH_AT_SHALLOW = _depth_at(250)   # -0.95313
OPEN_WATER_BIOME = "hillysillymod:open_water"


# Where the shelf's biomes divide. Measured percentiles of the erosion and
# temperature fields over the shelf - p22 and p32 of erosion, p35.3 and p67.6
# of temperature - which is what turns "22% each" into numbers. See
# DEEP_SEA_CLIMATE for what each one separates and what else depends on it.
ISLAND_EROSION = -0.2394
VOLCANIC_EROSION = -0.1483
SHELF_COLD = -0.184
SHELF_WARM = 0.172

DEEP_SEA_CLIMATE = (
    # -- the abyss, y = -50 ------------------------------------------------
    # One biome, and empty. The plan builds this last, as the Cthulhu arena.
    {"biome": "hillysillymod:abyss", "continentalness": ABYSS_ZONE,
     "depth": (DEPTH_AT_DEEP, 2.0)},
    {"biome": OPEN_WATER_BIOME, "continentalness": ABYSS_ZONE,
     "depth": (-2.0, DEPTH_AT_DEEP)},

    # -- the deep ocean, y = 0 ---------------------------------------------
    # Split four ways by temperature alone. Nothing else does any work down
    # here: the shelf uses erosion for relief and humidity for what grows, and
    # the deep ocean has neither. One parameter also makes the four read as a
    # gradient rather than a patchwork - cold graveyard, ordinary sea, sulfur,
    # then the vents - because a single noise field cannot jump.
    #
    # The cuts are the measured 25th, 50th and 75th percentiles of the
    # temperature field over 42,000 samples, not round numbers: round numbers
    # against a bell centred on zero had the graveyard at 4.9% of the
    # dimension and the poison vents at 23.7%. They are tied to
    # temperature.json's xz_scale - change the frequency and re-measure.
    {"biome": "hillysillymod:graveyard",
     "continentalness": DEEP_ZONE, "temperature": (-2.0, -0.249),
     "depth": (DEPTH_AT_NORMAL, 2.0)},
    {"biome": DEEP_SEA_BIOME,
     "continentalness": DEEP_ZONE, "temperature": (-0.249, 0.008),
     "depth": (DEPTH_AT_NORMAL, 2.0)},
    {"biome": "hillysillymod:poison_vents",
     "continentalness": DEEP_ZONE, "temperature": (0.008, 0.265),
     "depth": (DEPTH_AT_NORMAL, 2.0)},
    {"biome": "hillysillymod:hydrothermal_vents",
     "continentalness": DEEP_ZONE, "temperature": (0.265, 2.0),
     "depth": (DEPTH_AT_NORMAL, 2.0)},

    # -- the normal ocean, y = 100 -----------------------------------------
    # One biome, plain. The plan wants more ideas before this becomes
    # anything.
    {"biome": OPEN_WATER_BIOME, "continentalness": DEEP_ZONE,
     "depth": (-2.0, DEPTH_AT_NORMAL)},

    {"biome": "hillysillymod:normal_ocean", "continentalness": NORMAL_ZONE,
     "depth": (DEPTH_AT_SHALLOW, 2.0)},
    {"biome": OPEN_WATER_BIOME, "continentalness": NORMAL_ZONE,
     "depth": (-2.0, DEPTH_AT_SHALLOW)},

    # -- the shallow ocean, y = 250 ----------------------------------------
    # Erosion first, for how much relief the shelf has, then temperature and
    # humidity for what grows on the flat part of it.
    # Erosion splits the shelf three ways and temperature splits the biggest
    # of those three ways again. Every cut is a measured percentile of the
    # field over 153,000 samples of the shelf itself, not a round number - the
    # same lesson the deep ocean taught, where round numbers against a bell
    # centred on zero gave one biome 4.9% and another 23.7%.
    #
    # Targets, from chat.md: islands, coral, mangrove and plain shelf about
    # 22% each, volcanic about 10%.
    #
    # ISLAND_EROSION and VOLCANIC_EROSION are also the ends of the splines in
    # density_function/deep_sea/island_height.json and volcano_height.json.
    # Move a cut here and those have to move with it, or islands get volcanic
    # relief and volcanoes get none.
    {"biome": "hillysillymod:island_chain",
     "continentalness": SHALLOW_ZONE, "erosion": (-2.0, ISLAND_EROSION)},
    {"biome": "hillysillymod:volcanic_shallows",
     "continentalness": SHALLOW_ZONE,
     "erosion": (ISLAND_EROSION, VOLCANIC_EROSION)},
    {"biome": "hillysillymod:shallow_ocean",
     "continentalness": SHALLOW_ZONE, "erosion": (VOLCANIC_EROSION, 2.0),
     "temperature": (-2.0, SHELF_COLD)},
    {"biome": "hillysillymod:mangrove_jungle",
     "continentalness": SHALLOW_ZONE, "erosion": (VOLCANIC_EROSION, 2.0),
     "temperature": (SHELF_COLD, SHELF_WARM)},
    {"biome": "hillysillymod:coral_reef",
     "continentalness": SHALLOW_ZONE, "erosion": (VOLCANIC_EROSION, 2.0),
     "temperature": (SHELF_WARM, 2.0)},
)

# The four biomes of the deep ocean zone, and the three of them anything hunts
# in - the plan says in as many words that there are no enemies in the poison
# vents. The normal ocean is in the hunting list too: it is open water and the
# mod's sea life belongs there as much as anywhere.
DEEP_OCEAN_BIOMES = (
    "hillysillymod:graveyard",
    DEEP_SEA_BIOME,
    "hillysillymod:poison_vents",
    "hillysillymod:hydrothermal_vents",
)
POISON_VENTS_BIOME = "hillysillymod:poison_vents"
NORMAL_OCEAN_BIOME = "hillysillymod:normal_ocean"
DEEP_OCEAN_WILDLIFE = (tuple(b for b in DEEP_OCEAN_BIOMES
                             if b != POISON_VENTS_BIOME)
                       + (NORMAL_OCEAN_BIOME, OPEN_WATER_BIOME))

# ---------------------------------------------------------------------------
# The deep ocean
#
# Three biomes and the content that only exists inside them. The terrain,
# biomes and features are hand-written JSON under the mod resources, the same
# as the shallow ocean is; what is here is everything that has to be drawn or
# derived - two blocks, two items and seven mobs.
# ---------------------------------------------------------------------------

# Blocks with behaviour behind them, which is why they are not blockdefs: one
# hurts you for standing on it and the other keeps a timer, and the terrain
# schema has no way to write either down. Registered in Java by
# com.hillysilly.hillysillymod.deep.DeepContent; drawn here.
DEEP_BLOCKS = (
    {
        "id": "scorching_magma",
        "display_name": "Scorching Magma",
        # Vanilla magma, recoloured. It is a three-frame animation, so the
        # .mcmeta beside it is copied across too - without it the sheet would
        # be drawn as one very tall block texture.
        "template": "magma",
        "animated": True,
        "colors": {"highlight": "#f6a3ff", "base": "#7b2ba6", "shadow": "#1b0726"},
        "contrast": 1.2,
    },
    {
        "id": "poison_core",
        "display_name": "Poison Core",
        # Sulfur, in a colour sulfur is not. The grain is right and the hue is
        # the tell: a vent mound is built of real sulfur, and the one block in
        # it that is going to hurt you should not look like the rest.
        "template": "sulfur",
        "colors": {"highlight": "#e9ff8a", "base": "#5f8a1c", "shadow": "#17260a"},
        "contrast": 1.3,
    },
)

# The abyss totem: a totem of undying reforged in the deep, which also leaves
# the one it saves Worthy for thirty seconds. Registered in Java by
# com.hillysilly.hillysillymod.deep.DeepContent, because what it does is a data
# component and a component is set where the item is built; drawn and named
# here. Deliberately not in DEEP_ITEMS - everything there is registered as a
# plain item through the trophy index, and this one would be registered twice.
ABYSS_TOTEM = {
    "id": "abyss_totem",
    "display_name": "Abyss Totem",
    "template": "totem_of_undying",
    # Its gold takes the colours of this ore, read from the ore's own
    # definition so the two cannot drift apart if the ore is ever retuned.
    "material": "abyssal_aquamarine",
    # Anything this far round the hue wheel is the totem's emerald eyes, which
    # stay as they are; everything else on the sprite is its gold.
    "keep_hue_from": 80,
    "keep_hue_to": 200,
}

DEEP_FLUIDS = (
    {
        "id": "abyssal_lava",
        "display_name": "Abyssal Lava",
        # Vanilla lava taken right down. It has to still read as molten - the
        # light and the motion are the tell - while being obviously not the
        # lava anyone knows, because it does not behave like it: water does
        # not skin it over, and standing in it burns you in a way that
        # swimming out of it does not stop.
        "still_template": "lava_still",
        "flow_template": "lava_flow",
        "colors": {"highlight": "#d9541b", "base": "#7a1e06", "shadow": "#1c0402"},
        # Left at one. Lava's own sheet is already the most contrasty thing in
        # the block folder and stretching it further just blows the highlights.
        "contrast": 1.0,
        "bucket": {
            "id": "abyssal_lava_bucket",
            "display_name": "Bucket of Abyssal Lava",
            "template": "lava_bucket",
        },
    },
)

# Four fragments make a soul, as the plan says. The number is the whole of the
# progression: a fragment comes off every skeleton animal and a soul off a lost
# sailor, so a player can either fight the dangerous thing or kill four of the
# easy ones, and both roads pay the same.
FRAGMENTS_PER_SOUL = 4

DEEP_ITEMS = (
    {
        "id": "soul_fragment",
        "display_name": "Soul Fragment",
        "template": "prismarine_shard",
        "colors": {"highlight": "#eafffb", "base": "#4ec3b7", "shadow": "#11413f"},
    },
    {
        "id": "soul",
        "display_name": "Soul",
        # A ghast tear is already a small held thing with a light inside it.
        "template": "ghast_tear",
        "colors": {"highlight": "#f2fffd", "base": "#41c8c0", "shadow": "#0e3b3d"},
    },
)

# The seven mobs the deep ocean adds. Deliberately a smaller record than MOBS:
# these have no trophy and no meat - a skeleton is not made of anything you
# would eat and a golem is not made of anything at all - so what is left is a
# skin, an egg and a loot table.
#
# "paint" names the painter, "drops" is the loot table in the order it rolls.
# weight, pack size and home for the seven deep-ocean mobs. The weights and
# packs were lifted from the hand-written spawner lists they used to live in, so
# the numbers are unchanged; the homes are the ones they were written for.
DEEP_MOB_SPAWNS = {
    "skeleton_fish": (30, (3, 5), GRAVEYARD),
    "skeleton_shark": (14, (1, 2), GRAVEYARD),
    "skeleton_whale": (4, (1, 1), GRAVEYARD),
    "lost_soul": (20, (1, 3), GRAVEYARD),
    "vent_feeder": (30, (3, 6), VENTS),
    "rock_golem": (12, (1, 2), VENTS),
    "lava_golem": (5, (1, 1), VENTS),
}

DEEP_MOBS = (
    {
        "id": "skeleton_fish",
        "display_name": "Skeleton Fish",
        "paint": "bone",
        "texture_size": (512, 512),
        "cell": 6,
        "egg_template": "cod_spawn_egg",
        "colors": {"highlight": "#fffdf2", "base": "#d9d2ba", "shadow": "#4c483a"},
        "drops": (("minecraft:bone", (1, 2)),
                  ("hillysillymod:soul_fragment", (0, 1))),
    },
    {
        "id": "skeleton_shark",
        "display_name": "Skeleton Shark",
        "paint": "bone",
        "texture_size": (512, 512),
        "cell": 8,
        "egg_template": "dolphin_spawn_egg",
        "colors": {"highlight": "#f6f2e2", "base": "#c8c0a6", "shadow": "#413d31"},
        "drops": (("minecraft:bone", (2, 4)),
                  ("hillysillymod:soul_fragment", (1, 2))),
    },
    {
        "id": "skeleton_whale",
        "display_name": "Skeleton Whale",
        "paint": "bone",
        "texture_size": (512, 512),
        "cell": 11,
        "egg_template": "squid_spawn_egg",
        "colors": {"highlight": "#efe9d6", "base": "#b8b096", "shadow": "#38352b"},
        "drops": (("minecraft:bone", (5, 9)),
                  ("hillysillymod:soul_fragment", (2, 4))),
    },
    {
        "id": "lost_soul",
        "display_name": "Lost Soul",
        # The one skin in the mod taken from a whole vanilla entity rather than
        # painted: it is drawn with vanilla's drowned model, and a hand-made
        # 64x64 humanoid would have to line up with that model to the pixel.
        "paint": "skin",
        "skin_template": "entity/zombie/drowned.png",
        "egg_template": "drowned_spawn_egg",
        "colors": {"highlight": "#dff6ee", "base": "#4e8d86", "shadow": "#12262c"},
        "drops": (("minecraft:bone", (1, 3)),
                  ("hillysillymod:soul", (0, 1))),
    },
    {
        "id": "vent_feeder",
        "display_name": "Vent Feeder",
        "paint": "shell",
        "texture_size": (32, 32),
        "scale_size": (3, 3),
        "egg_template": "silverfish_spawn_egg",
        "colors": {"highlight": "#ffd9a0", "base": "#c2532b", "shadow": "#3d1108"},
        # Nothing. The plan files the vent fields drops under FUTURE, and an
        # invented drop now is a thing to unpick later.
        "drops": (),
    },
    {
        "id": "rock_golem",
        "display_name": "Rock Golem",
        "paint": "rock",
        "texture_size": (128, 64),
        "egg_template": "husk_spawn_egg",
        "colors": {"highlight": "#8c8d95", "base": "#4a4b53", "shadow": "#1c1d22"},
        "drops": (("hillysillymod:scoria", (1, 3)),),
    },
    {
        "id": "lava_golem",
        "display_name": "Lava Golem",
        "paint": "rock",
        "texture_size": (128, 64),
        "egg_template": "magma_cube_spawn_egg",
        "colors": {"highlight": "#7a6a63", "base": "#3d332f", "shadow": "#161110"},
        # The cracks. A second palette rather than a brighter highlight on the
        # first, because what shows through is a different material.
        "glow": {"highlight": "#fff0b0", "base": "#ff7a1a", "shadow": "#a12a05"},
        "glow_density": 0.30,
        "drops": (("hillysillymod:scoria", (2, 4)),
                  ("minecraft:magma_cream", (1, 2))),
    },
)


CLIMATE_PARAMETERS = ("temperature", "humidity", "continentalness",
                      "erosion", "depth", "weirdness")


def _climate(entry):
    """One multi_noise entry, with every parameter it did not name left wide."""
    parameters = {"offset": 0.0}
    for name in CLIMATE_PARAMETERS:
        low, high = entry.get(name, WIDE)
        parameters[name] = [low, high]
    return {"biome": entry["biome"], "parameters": parameters}


def _segment_distance(x, y, start, end):
    """Distance from a pixel to a line segment, clamped at its ends."""
    x0, y0 = start
    x1, y1 = end
    dx, dy = x1 - x0, y1 - y0
    span = dx * dx + dy * dy
    if span <= 0.0:
        return math.hypot(x - x0, y - y0)
    t = ((x - x0) * dx + (y - y0) * dy) / span
    t = min(1.0, max(0.0, t))
    return math.hypot(x - (x0 + t * dx), y - (y0 + t * dy))


def _scale_row(width, y, palette, cell_w=None, cell_h=None):
    """One row of the scale field, as both the dragon and the merfolk wear it.

    Each scale is an ellipse in a brick-offset grid, bright at its centre and
    falling to a dark rim where the next laps over it, with the upper half
    lifted because the light is above.
    """
    cell_w = cell_w or SCALE_W
    cell_h = cell_h or SCALE_H
    row = []
    line = y // cell_h
    for x in range(width):
        sx = x + (cell_w // 2 if line % 2 else 0)
        nx = ((sx % cell_w) / float(cell_w)) * 2.0 - 1.0
        ny = ((y % cell_h) / float(cell_h)) * 2.0 - 1.0

        d = math.sqrt(nx * nx * 0.8 + ny * ny)
        shade = 0.78 - 0.42 * d - 0.20 * ny
        if d > 0.92:
            shade -= 0.26
        shade += 0.09 * math.sin((x * 0.10) + (y * 0.065))
        shade += 0.04 * math.sin((x * 0.29) - (y * 0.21))
        row.append(recolor.ramp(palette, min(1.0, max(0.0, shade))) + (255,))
    return row


def _paint_menace(pixels, mob):
    """A face built to be unfriendly, on the front of a head cube.

    Two dots and a line reads as a toy. What reads as a threat is the brow: a
    pair of strokes angling down towards the middle, with the eyes tucked under
    the low inner end of each. The mouth is a jagged line rather than a straight
    one, because a straight one reads as a mouth and a broken one reads as teeth.

    Everything is placed off the head cube's own numbers, so the face follows if
    the cube is ever resized - which it was, from six across to eight, precisely
    because six left no room for any of this.
    """
    u, v = mob["head_uv"]
    w, h, d = mob["head_size"]
    left, top = u + d, v + d          # the front face of the box

    def put(x, y, colour):
        if 0 <= x < w and 0 <= y < h:
            pixels[top + y][left + x] = colour

    mid = w // 2
    # Brows: from the outer top corner down towards the nose. The steeper the
    # angle the angrier it looks; one pixel of drop per pixel across is plenty.
    for i in range(mid - 1):
        put(i, 1 + i, BROW_COLOR)
        put(w - 1 - i, 1 + i, BROW_COLOR)

    # Eyes directly under the inner, low end of each brow - close together and
    # deep-set. Set them wide and the face goes back to looking surprised.
    eye_y = mid
    for dx in (mid - 2, mid + 1):
        put(dx, eye_y, EYE_COLOR)
        put(dx, eye_y + 1, EYE_GLINT)

    # A broken mouth: alternate pixels dropped, which the eye fills in as teeth.
    mouth_y = h - 2
    for x in range(1, w - 1):
        put(x, mouth_y + (x % 2), MOUTH_COLOR)


def _paint_face(pixels, mob):
    """Eyes, and a mouth, into the front face of a head cube.

    A mob that wants a different sort of face says so with "face"; this is the
    plain one, two eyes and an optional mouth.

    A box of width W, height H and depth D at offset (u, v) puts its front face
    at (u + D, v + D), W wide and H tall - so the whole face is addressable from
    the numbers the model already writes down.
    """
    if mob.get("face") == "menacing":
        _paint_menace(pixels, mob)
        return
    u, v = mob["head_uv"]
    w, h, d = mob["head_size"]
    left, top = u + d, v + d
    for dx, dy in mob["eyes"]:
        pixels[top + dy][left + dx] = EYE_COLOR
        pixels[top + dy][left + dx + 1] = EYE_PUPIL
    for dx, dy in mob.get("mouth", ()):
        pixels[top + dy][left + dx] = MOUTH_COLOR


def _listed(parts, conjunction):
    """"a", "a and b", "a, b, or c" - the way a tooltip line reads."""
    if len(parts) == 1:
        return parts[0]
    if len(parts) == 2:
        return "%s %s %s" % (parts[0], conjunction, parts[1])
    return "%s, %s %s" % (", ".join(parts[:-1]), conjunction, parts[-1])


def _upgrade_text(ore):
    """The two lines a smithing template's tooltip needs.

    Vanilla's netherite template reads "Diamond Equipment" and "Add diamond
    armor, weapon, or tool", and a template upgrading a whole gear set from one
    material says exactly that. Anything narrower - half a set, two different
    base materials, a trident - is spelled out instead, so the tooltip never
    promises more than the recipes deliver.
    """
    smithing = ore["smithing"]
    tool = smithing["base_tool"]["display_name"]
    armor = smithing["base_armor"]["display_name"]
    trident = ore["tool"]["trident"]

    if smithing["tools"] and smithing["armor"] and tool == armor and not trident:
        return ("%s Equipment" % tool,
                "Add %s armor, weapon, or tool" % tool.lower())

    applies, slots = [], []
    if smithing["tools"]:
        applies.append("%s Tools" % tool)
        slots.append("a %s weapon or tool" % tool.lower())
    if smithing["armor"]:
        applies.append("%s Armor" % armor)
        slots.append("%s armor" % armor.lower())
    if trident:
        applies.append("Tridents")
        slots.append("a trident")
    # what it applies to is a list of things; the base slot takes one of them
    return (_listed(applies, "and"), "Add %s" % _listed(slots, "or"))


class EmitError(Exception):
    """Something went wrong while writing the mod's resources."""


def _rolls(count):
    """A loot pool's roll count, written as the one number when it is fixed.

    `{"min": 1, "max": 1}` and `1.0` behave identically, but the second is what
    a person reads as "always one", so a fixed count is not dressed up as a
    range it does not have.
    """
    low, high = count
    if low == high:
        return float(low)
    return {"type": "minecraft:uniform", "min": float(low), "max": float(high)}


def _span(edge, direction, length, low, high):
    """A box `length` long from `edge`, running in `direction` along x.

    Saves writing each cap out twice with the signs flipped, which is how the
    two ends of a symmetrical thing drift apart.
    """
    a, b = (edge, edge + length) if direction > 0 else (edge - length, edge)
    return (a, low, low), (b, high, high)


def _looting():
    """Looting adds up to one more, the way it does for any vanilla mob drop."""
    return {
        "function": "minecraft:enchanted_count_increase",
        "enchantment": "minecraft:looting",
        "count": {"type": "minecraft:uniform", "min": 0.0, "max": 1.0},
    }


CLEAR = (0, 0, 0, 0)


def _reef_palette(colors):
    """The three colours of a reef animal, as RGBA."""
    return (recolor.parse_color(colors["shadow"], "shadow"),
            recolor.parse_color(colors["base"], "base"),
            recolor.parse_color(colors["highlight"], "highlight"))


def _reef_tile(colors, arms):
    """The block texture: the animal seen from above, on a clear background.

    Drawn rather than recoloured, because vanilla has no sprite of a starfish
    to borrow. Both shapes are distance fields around the middle of the tile -
    a five-armed star for the starfish, an oval for the clam - which keeps
    them symmetrical without a pixel-by-pixel table.
    """
    shadow, base, highlight = _reef_palette(colors)
    rows = []
    for y in range(16):
        row = []
        for x in range(16):
            dx = (x + 0.5 - 8.0) / 7.0
            dy = (y + 0.5 - 8.0) / 7.0
            radius = math.hypot(dx, dy)
            if arms:
                # a star: the edge pulses in and out `arms` times around
                angle = math.atan2(dy, dx)
                edge = 0.42 + 0.48 * abs(math.cos(arms * angle / 2.0))
            else:
                # a clam: wider than it is deep
                edge = 0.85 - 0.25 * abs(dy)
            if radius > edge:
                row.append(CLEAR)
            elif radius > edge - 0.18:
                row.append(shadow)
            elif radius < edge * 0.45:
                row.append(highlight)
            else:
                row.append(base)
        rows.append(row)
    return rows


def _reef_skin(colors):
    """The entity texture: a plain hide, dappled so it is not flat plastic."""
    shadow, base, highlight = _reef_palette(colors)
    rows = []
    for y in range(16):
        row = []
        for x in range(32):
            # a fixed checker-ish dapple, so two runs give the same file
            speck = (x * 7 + y * 13) % 11
            row.append(highlight if speck == 0 else shadow if speck == 1 else base)
        rows.append(row)
    return rows


# The square BoneSwimmerModel points its eye sockets at, as (x0, y0, x1, y1) on
# the 512x512 skeleton sheet. The sheet is that big because UV texels equal model
# units one for one, and the whale's spine alone unwraps to 283 by 141 of them.
# Kept solid dark so that a cube of any size mapped inside it comes out dark -
# see _bone_sheet. Change it here and in the model's UV_DARK together.
BONE_SOCKET_PATCH = (384, 384, 512, 512)


def _bone_sheet(palette, width, height, cell):
    """Ivory panelled by a grid of dark grooves, with one square kept dark.

    A skeleton model is a lot of thin boxes, and what a thin box wants from its
    texture is an edge: the grooves land on the seams between one bone and the
    next however the cubes happen to unwrap, so every rib reads as a separate
    rib rather than as one pale surface with a fish drawn on it. `cell` is how
    far apart they are, which is the one thing that differs between a skeleton
    fish and a skeleton whale.

    BONE_SOCKET_PATCH is the exception: a hole in a skull. It cannot be painted
    where a hole actually belongs, because the braincase's side faces move
    around the sheet with the mob's girth - a socket drawn for the whale lands
    on the shark's jaw. So the model insets small cubes into the skull and maps
    them here instead, and a patch that is uniformly dark is dark at every size.
    Nothing else samples it; the model's UV table leaves it clear.
    """
    x0, y0, x1, y1 = BONE_SOCKET_PATCH
    # A shade of the mob's own darkest bone rather than flat black, so the
    # sockets sit in the same colour family as the skeleton around them.
    socket = tuple(int(c * 0.35) for c in recolor.ramp(palette, 0.0)) + (255,)

    pixels = []
    for y in range(height):
        row = []
        for x in range(width):
            if x0 <= x < x1 and y0 <= y < y1:
                row.append(socket)
                continue
            groove = 1.0 if (x % cell == 0 or y % cell == 0) else 0.0
            t = 0.88 - 0.62 * groove
            # A little grain, so the flat parts are not literally flat.
            t += 0.06 * math.sin(x * 0.9 + y * 0.4)
            t += 0.04 * math.sin(x * 0.23 - y * 1.1)
            row.append(recolor.ramp(palette, min(1.0, max(0.0, t))) + (255,))
        pixels.append(row)
    return pixels


def _rock_sheet(palette, width, height, glow=None, density=0.0):
    """Lumpy stone, optionally with something lit running through it.

    The veins are a ridge field - two sine waves added and folded about zero -
    which gives branching lines rather than stripes. `density` is how wide the
    lit band around each ridge is, and it is the whole difference between a
    rock golem and a lava golem.
    """
    pixels = []
    for y in range(height):
        row = []
        for x in range(width):
            t = (0.5
                 + 0.22 * math.sin(x * 0.7 + y * 0.4)
                 + 0.14 * math.sin(x * 1.9 - y * 1.3)
                 + 0.09 * math.sin(x * 0.31 + y * 2.1))
            colour = recolor.ramp(palette, min(1.0, max(0.0, t)))
            if glow is not None and density > 0.0:
                ridge = abs(math.sin(x * 0.42 + y * 0.27)
                            + math.sin(x * 0.11 - y * 0.53))
                if ridge < density:
                    lit = 1.0 - ridge / density
                    colour = recolor.ramp(glow, min(1.0, 0.4 + 0.6 * lit))
            row.append(colour + (255,))
        pixels.append(row)
    return pixels


def _pretty(obj):
    return (json.dumps(obj, indent=2, sort_keys=True) + "\n").encode("utf-8")


class Emitter(object):
    def __init__(self, assets, mod_dir, modid, ladder=None, resources=None,
                 catalog=None):
        self.assets = assets
        self.ladder = ladder or tiers.Ladder([])
        self.catalog = catalog or ability_catalog.Catalog({})
        self.mod_dir = mod_dir
        self.modid = modid
        self.resources = resources or os.path.join(mod_dir, "src", "main", "resources")
        self.written = {}
        self.protected = set()   # hand-made files: never written, never pruned
        self.created = 0
        self.updated = 0
        self.unchanged = 0
        self.tiles = []          # 16x16 textures, kept for the preview sheet
        self._wood = {}          # vanilla's tool handle, read back per template

    # -- file plumbing ------------------------------------------------------

    def write(self, relative, data):
        """Write one file under the resource root, skipping identical content."""
        relative = relative.replace("\\", "/")
        if relative in self.written:
            raise EmitError("two ores both want to write %s" % relative)
        path = os.path.join(self.resources, *relative.split("/"))
        folder = os.path.dirname(path)
        if not os.path.isdir(folder):
            os.makedirs(folder)
        existing = None
        if os.path.isfile(path):
            with open(path, "rb") as handle:
                existing = handle.read()
        if existing is None:
            self.created += 1
        elif existing != data:
            self.updated += 1
        else:
            self.unchanged += 1
            self.written[relative] = True
            return
        with open(path, "wb") as handle:
            handle.write(data)
        self.written[relative] = True

    def texture(self, relative, pixels):
        self.write(relative, png.encode_png(pixels))
        if len(pixels) == 16 and len(pixels[0]) == 16:
            self.tiles.append(pixels)

    def json_file(self, relative, obj):
        self.write(relative, _pretty(obj))

    def protect(self, relative):
        """Claim a path without writing it, so that prune() leaves it alone.

        This is how a file that was generated once and has since been edited by
        hand stays edited. It drops out of the manifest as well, so later runs
        have no record of it to delete either.
        """
        relative = relative.replace("\\", "/")
        if not os.path.isfile(os.path.join(self.resources, *relative.split("/"))):
            raise EmitError("%s is hand-made, but no such file exists - either "
                            "draw it or drop the hand_made flag" % relative)
        self.protected.add(relative)

    def prune(self):
        """Delete files a previous run wrote that this one did not."""
        manifest_path = os.path.join(self.mod_dir, MANIFEST)
        previous = []
        if os.path.isfile(manifest_path):
            try:
                with open(manifest_path, "r") as handle:
                    previous = json.load(handle).get("files", [])
            except ValueError:
                previous = []

        removed = []
        for relative in previous:
            if relative in self.written or relative in self.protected:
                continue
            path = os.path.join(self.resources, *relative.split("/"))
            if os.path.isfile(path):
                os.remove(path)
                removed.append(relative)
        # clear out directories the removals emptied
        for relative in removed:
            folder = os.path.dirname(os.path.join(self.resources, *relative.split("/")))
            while folder.startswith(self.resources) and folder != self.resources:
                if os.path.isdir(folder) and not os.listdir(folder):
                    os.rmdir(folder)
                    folder = os.path.dirname(folder)
                else:
                    break

        with open(manifest_path, "w") as handle:
            json.dump({"files": sorted(self.written)}, handle, indent=2)
            handle.write("\n")
        return removed

    # -- naming -------------------------------------------------------------

    def rid(self, path):
        return "%s:%s" % (self.modid, path)

    # -- textures -----------------------------------------------------------

    def _ore_texture(self, ore, deepslate):
        """Recolour a vanilla ore's blobs and set them in this ore's own rock."""
        template = vanilla.ORE_TEMPLATES[ore["textures"]["ore_template"]]
        ore_name, ds_name, native_rock, native_ds_rock = template
        source, native = ((ds_name, native_ds_rock) if deepslate
                          else (ore_name, native_rock))

        _, _, ore_px = self.assets.block(source)
        _, _, native_px = self.assets.block(native)
        mask = recolor.ore_mask(ore_px, native_px)
        painted = recolor.recolor(ore_px, mask, ore["palette"])

        wanted = "deepslate" if deepslate else ore["textures"]["ore_rock"]
        rock = vanilla.ROCK_TEMPLATES[wanted]
        if rock == native:
            return painted
        _, _, background = self.assets.block(rock)
        return recolor.composite(background, painted, mask)

    @staticmethod
    def _tool_kinds(ore):
        """Every kind in this ore's tool set, vanilla's five first.

        The order is the one the creative tab and the language file show, and
        it is deliberate: the five a player already knows, then the three this
        pack adds.
        """
        return vanilla.TOOL_KINDS + tuple(
            kind for kind in vanilla.WEAPON_KINDS if ore["tool"][kind])

    @staticmethod
    def _smithed_weapon_kinds(ore):
        """The weapon classes this ore smiths rather than crafts.

        A class chains only where there is something to chain from. Vanilla has
        no scythe, dagger or boomerang, so an ore whose smithing base is a
        vanilla material crafts all three however thoroughly the rest of its
        set is smithed; an ore whose base is another ore in the pack smiths
        whichever of the three that ore also has.
        """
        smithing = ore["smithing"]
        if not (smithing["enabled"] and smithing["tools"]):
            return ()
        return tuple(kind for kind in smithing["base_tool"]["weapon_kinds"]
                     if ore["tool"][kind])

    def _handle_palette(self, template):
        """The wood this ore's own five crafted tools have their grips made of.

        A painted weapon has to sit in a hotbar beside this ore's own sword and
        axe, and those have a wooden handle because vanilla drew one. Inventing
        a brown here would be a second answer to a question the jar has already
        answered, so the colours are read back off the handle itself - the
        pixels that are byte-identical across three materials, which is exactly
        what a handle is.

        **Which handle, though, is per template rather than per game.** The
        mask says where a handle is and it is the same everywhere; the colours
        in it are not. Five of the six templates share one olive brown, and
        netherite alone is a dark maroon - Mojang redrew the grip for it. Half
        the ores here are netherite-templated, so reading the palette once off
        an iron sword gave those an olive scythe hanging beside five maroon
        handles, which is exactly the mismatch this method exists to prevent.
        The mask still comes from the three materials that agree, because that
        is how the handle is *found*; only the colours come from the template
        the ore's other tools are actually drawn from.
        """
        if template not in self._wood:
            variants = [self.assets.item("%s_sword" % m)[2]
                        for m in vanilla.HANDLE_REFERENCE_MATERIALS]
            grip = self.assets.item("%s_sword" % vanilla.TOOL_TEMPLATES[template])[2]
            self._wood[template] = recolor.palette_from(
                grip, recolor.shared_mask(variants))
        return self._wood[template]

    def _weapon_texture(self, ore, kind):
        """A weapon class vanilla has no art for, painted from shapes.py.

        The five crafted tools are recoloured from a vanilla sprite; these have
        nothing to recolour, so they are drawn. The seed is the item id rather
        than the shape's name, so two ores' scythes differ in the same small
        ways two fillets do - and an ore's own three stay put when another ore
        is added beside it.
        """
        return shapes.paint(kind, ore["palette"],
                            "%s_%s" % (ore["name"], kind),
                            handle_palette=self._handle_palette(
                                ore["textures"]["tool_template"]))

    def _tool_texture(self, ore, kind):
        prefix = vanilla.TOOL_TEMPLATES[ore["textures"]["tool_template"]]
        _, _, base = self.assets.item("%s_%s" % (prefix, kind))
        variants = [self.assets.item("%s_%s" % (m, kind))[2]
                    for m in vanilla.HANDLE_REFERENCE_MATERIALS]
        handle = recolor.shared_mask(variants)
        mask = recolor.opaque_mask(base) - handle
        if not mask:
            raise EmitError("%s: nothing to recolour on the %s template's %s"
                            % (ore["name"], ore["textures"]["tool_template"], kind))
        return recolor.recolor(base, mask, ore["palette"])

    def emit_textures(self, ore):
        name = ore["name"]
        tex = ore["textures"]
        palette = ore["palette"]
        root = "assets/%s/textures" % self.modid

        if ore["ore"]["enabled"]:
            self.texture("%s/block/%s_ore.png" % (root, name),
                         self._ore_texture(ore, False))
        if ore["ore"]["deepslate_variant"]:
            self.texture("%s/block/deepslate_%s_ore.png" % (root, name),
                         self._ore_texture(ore, True))

        if ore["storage_block"]["enabled"]:
            source = vanilla.BLOCK_TEMPLATES[tex["storage_template"]]
            _, _, px = self.assets.block(source)
            self.texture("%s/block/%s_block.png" % (root, name),
                         recolor.recolor_all(px, palette))

        _, _, item_px = self.assets.item(vanilla.ITEM_TEMPLATES[tex["item_template"]])
        self.texture("%s/item/%s.png" % (root, name),
                     recolor.recolor_all(item_px, palette))

        if ore["ore"]["raw_item"]:
            _, _, raw_px = self.assets.item(vanilla.ITEM_TEMPLATES[tex["raw_template"]])
            self.texture("%s/item/raw_%s.png" % (root, name),
                         recolor.recolor_all(raw_px, palette))

        if ore["tool"]["enabled"]:
            for kind in vanilla.TOOL_KINDS:
                self.texture("%s/item/%s_%s.png" % (root, name, kind),
                             self._tool_texture(ore, kind))
            for kind in vanilla.WEAPON_KINDS:
                if ore["tool"][kind]:
                    self.texture("%s/item/%s_%s.png" % (root, name, kind),
                                 self._weapon_texture(ore, kind))
            if ore["tool"]["boomerang"]:
                self.texture("%s/item/%s_boomerang_sheet.png" % (root, name),
                             self._boomerang_sheet(palette,
                                                   self._handle_palette(
                                                       tex["tool_template"])))

        if ore["tool"]["trident"]:
            # No handle to spare here, unlike the five crafted tools: vanilla's
            # trident is metal from tip to butt, so all of it is material.
            _, _, trident_px = self.assets.item(vanilla.TRIDENT_TEMPLATE)
            self.texture("%s/item/%s_trident.png" % (root, name),
                         recolor.recolor_all(trident_px, palette))
            # The sheet the *3D* trident wears, which is a different image
            # from the inventory sprite and lives outside every atlas - a
            # model renderer names it directly.
            #
            # Matched against the sprite rather than normalised on its own.
            # The two are one object and have to read as one, and this sheet
            # covers a far narrower brightness range than the sprite does, so
            # normalising it against its own extremes stretches that range
            # over the whole palette and drops the handle - mid-grey in
            # vanilla - onto the shadow colour. See recolor_matched.
            _, _, thrown_px = self.assets.texture(vanilla.TRIDENT_ENTITY_TEXTURE)
            self.texture("%s/entity/trident/%s.png" % (root, name),
                         recolor.recolor_matched(thrown_px, palette, trident_px))

        for item, swap in sorted(self._item_swaps(ore).items()):
            # one sprite per swap, however many pieces of gear share it
            stand_in = "%s_%s" % (name, swap["suffix"])
            path = "%s/item/%s.png" % (root, stand_in)
            if path not in self.written:
                _, _, swap_px = self.assets.item(swap["texture"])
                self.texture(path, recolor.recolor_all(swap_px, palette))

        if ore["smithing"]["template"]["enabled"]:
            source = vanilla.SMITHING_TEMPLATES[ore["smithing"]["template"]["texture"]]
            _, _, template_px = self.assets.item(source)
            self.texture("%s/item/%s.png" % (root, self._template_item(ore)),
                         recolor.recolor_all(template_px, palette))

        if ore["armor"]["enabled"]:
            prefix = vanilla.ARMOR_TEMPLATES[tex["armor_template"]]
            for kind in vanilla.ARMOR_KINDS:
                _, _, px = self.assets.item("%s_%s" % (prefix, kind))
                self.texture("%s/item/%s_%s.png" % (root, name, kind),
                             recolor.recolor_all(px, palette))
            material = vanilla.ARMOR_LAYER_MATERIAL[tex["armor_template"]]
            for layer in ("humanoid", "humanoid_leggings"):
                _, _, px = self.assets.equipment_layer(layer, material)
                self.texture("%s/entity/equipment/%s/%s.png" % (root, layer, name),
                             recolor.recolor_all(px, palette))

    # -- client-side models -------------------------------------------------

    def _block_model(self, block):
        self.json_file("assets/%s/blockstates/%s.json" % (self.modid, block),
                       {"variants": {"": {"model": self.rid("block/" + block)}}})
        self.json_file("assets/%s/models/block/%s.json" % (self.modid, block),
                       {"parent": "minecraft:block/cube_all",
                        "textures": {"all": self.rid("block/" + block)}})
        self.json_file("assets/%s/items/%s.json" % (self.modid, block),
                       {"model": {"type": "minecraft:model",
                                  "model": self.rid("block/" + block)}})

    def _item_model(self, item, parent="minecraft:item/generated", swap=None):
        """A texture, the model that shows it, and the definition that picks it.

        With a `swap`, the definition is a choice rather than a single model:
        while the named data component is on the stack the slot shows the
        stand-in model instead. Vanilla does the same thing for a cast fishing
        rod - the item's look follows its state, which is the only way a player
        can see that state at all.
        """
        self.json_file("assets/%s/models/item/%s.json" % (self.modid, item),
                       {"parent": parent,
                        "textures": {"layer0": self.rid("item/" + item)}})
        model = {"type": "minecraft:model", "model": self.rid("item/" + item)}
        if swap is not None:
            model = {
                "type": "minecraft:condition",
                "property": "minecraft:has_component",
                "component": swap["component"],
                "on_true": {"type": "minecraft:model",
                            "model": self.rid("item/" + swap["stand_in"])},
                "on_false": model,
            }
        self.json_file("assets/%s/items/%s.json" % (self.modid, item),
                       {"model": model})

    # What the hands and the throw show, as opposed to the slot. Both are
    # vanilla models carrying transforms and nothing else, so they are
    # inherited rather than copied - only the particle colour is ours.
    TRIDENT_POSES = (("in_hand", "minecraft:item/trident_in_hand"),
                     ("throwing", "minecraft:item/trident_throwing"))

    # Vanilla's own, kept verbatim. It flips the model on two axes for the
    # throwing pose and belongs to the node that holds the two specials.
    TRIDENT_TRANSFORM = {
        "left_rotation": [0.0, 0.0, 0.0, 1.0],
        "right_rotation": [0.0, 0.0, 0.0, 1.0],
        "scale": [1.0, -1.0, -1.0],
        "translation": [0.0, 0.0, 0.0],
    }

    def _trident_model(self, name, swap=None):
        """A trident drawn in 3D, in this ore's colour.

        Vanilla draws a trident twice: a flat sprite in the slot and a real
        model in the hands. The model half was out of reach until now because
        `TridentSpecialRenderer` hardcodes its texture, so a recoloured
        trident came out teal the moment you picked it up and this emitter
        wrote a flat handheld model for every pose instead.

        What unlocks it is that a special model's *type* is a registered id,
        not a fixed list: the mod registers `hillysillymod:trident`, which is
        vanilla's renderer with the texture as a field. From here it is only
        JSON - the same shape vanilla's `items/trident.json` has, with our
        type in place of `minecraft:trident`.
        """
        item = "%s_trident" % name
        self.json_file("assets/%s/models/item/%s.json" % (self.modid, item),
                       {"parent": "minecraft:item/handheld",
                        "textures": {"layer0": self.rid("item/" + item)}})
        for pose, parent in self.TRIDENT_POSES:
            self.json_file("assets/%s/models/item/%s_%s.json"
                           % (self.modid, item, pose),
                           {"parent": parent,
                            "textures": {"particle": self.rid("item/" + item)}})

        def special(pose):
            # The texture here is a **file path**, not a logical texture id,
            # and it is the only field in this generator that is. Everything
            # else - a model's `textures`, an equipment asset's layers - names
            # something a loader then expands, so `hillysillymod:item/foo`
            # finds `textures/item/foo.png` on its own. A special model's
            # texture goes straight to `submitModel` as the identifier it is,
            # and vanilla's own constant says the shape it has to be:
            #
            #   TridentModel.TEXTURE =
            #       Identifier.withDefaultNamespace("textures/entity/trident/trident.png")
            #
            # Written the short way it resolved to nothing and the trident wore
            # the missing texture in the hand and in flight, which is a long
            # way from the sheet being wrong - and looked exactly like it.
            return {"type": "minecraft:special",
                    "base": self.rid("item/%s_%s" % (item, pose)),
                    "model": {"type": self.rid("trident"),
                              "texture": self.rid(
                                  "textures/entity/trident/%s.png" % name)}}

        model = {
            "type": "minecraft:select",
            "property": "minecraft:display_context",
            # The slot keeps the sprite. A trident model in a 16-pixel slot is
            # a grey smear, which is why vanilla does the same thing.
            "cases": [{"when": ["gui", "ground", "fixed", "on_shelf"],
                       "model": {"type": "minecraft:model",
                                 "model": self.rid("item/" + item)}}],
            "fallback": {
                "type": "minecraft:condition",
                "property": "minecraft:using_item",
                "on_false": special("in_hand"),
                "on_true": special("throwing"),
                "transformation": self.TRIDENT_TRANSFORM,
            },
        }
        if swap is not None:
            # A tethered harpoon is a rope, and a rope is not a trident: the
            # swap wraps the whole thing rather than sitting inside it.
            model = {
                "type": "minecraft:condition",
                "property": "minecraft:has_component",
                "component": swap["component"],
                "on_true": {"type": "minecraft:model",
                            "model": self.rid("item/" + swap["stand_in"])},
                "on_false": model,
            }
        self.json_file("assets/%s/items/%s.json" % (self.modid, item),
                       {"model": model})

    def _item_swaps(self, ore):
        """Gear whose slot shows a different texture while a component is on it.

        An ability declares this in the catalog rather than here - which
        component, which vanilla texture stands in for the gear while it is
        set - so the one ability that needs it does not put a special case in
        the generator. The swap applies to whatever gear its trigger rides on.
        """
        swaps = {}
        for entry in ore["abilities"]:
            swap = self.catalog.entry(entry["ability"]).get("item_swap")
            if swap is None:
                continue
            for kind in TRIGGER_GEAR[entry["trigger"]]:
                swaps["%s_%s" % (ore["name"], kind)] = dict(
                    swap, stand_in="%s_%s" % (ore["name"], swap["suffix"]))
        return swaps

    def emit_models(self, ore):
        name = ore["name"]
        swaps = self._item_swaps(ore)
        for swap in {s["suffix"]: s for s in swaps.values()}.values():
            self._item_model("%s_%s" % (name, swap["suffix"]))
        if ore["ore"]["enabled"]:
            self._block_model("%s_ore" % name)
        if ore["ore"]["deepslate_variant"]:
            self._block_model("deepslate_%s_ore" % name)
        if ore["storage_block"]["enabled"]:
            self._block_model("%s_block" % name)

        self._item_model(name)
        if ore["ore"]["raw_item"]:
            self._item_model("raw_%s" % name)
        if ore["tool"]["enabled"]:
            for kind in self._tool_kinds(ore):
                item = "%s_%s" % (name, kind)
                if kind == "boomerang":
                    # Two models and a select between them, rather than one
                    # flat model. No ability swaps a boomerang, and one that
                    # did would need this to grow a condition the way the
                    # trident's did - so it is an error rather than a texture
                    # that quietly stops changing.
                    if item in swaps:
                        raise EmitError(
                            "%s: an ability wants to swap the boomerang's "
                            "sprite, which its 3D model has no case for yet"
                            % item)
                    self._boomerang_model(name)
                    continue
                self._item_model(item, "minecraft:item/handheld", swaps.get(item))
        if ore["tool"]["trident"]:
            self._trident_model(name, swaps.get("%s_trident" % name))
        if ore["smithing"]["template"]["enabled"]:
            self._item_model(self._template_item(ore))
        if ore["armor"]["enabled"]:
            for kind in vanilla.ARMOR_KINDS:
                item = "%s_%s" % (name, kind)
                self._item_model(item, swap=swaps.get(item))
            # the worn-armour asset the ArmorMaterial's assetId points at
            self.json_file("assets/%s/equipment/%s.json" % (self.modid, name), {
                "layers": {
                    "humanoid": [{"texture": self.rid(name)}],
                    "humanoid_leggings": [{"texture": self.rid(name)}],
                }
            })

    # -- loot ---------------------------------------------------------------

    def _simple_loot(self, block):
        self.json_file("data/%s/loot_table/blocks/%s.json" % (self.modid, block), {
            "type": "minecraft:block",
            "random_sequence": self.rid("blocks/" + block),
            "pools": [{
                "rolls": 1.0,
                "conditions": [{"condition": "minecraft:survives_explosion"}],
                "entries": [{"type": "minecraft:item", "name": self.rid(block)}],
            }],
        })

    def _ore_loot(self, ore, block, drop):
        counts = ore["ore"]["drops"]
        functions = []
        if counts["min"] != counts["max"]:
            functions.append({
                "function": "minecraft:set_count",
                "count": {"type": "minecraft:uniform",
                          "min": float(counts["min"]), "max": float(counts["max"])},
            })
            functions.append({
                "function": "minecraft:apply_bonus",
                "enchantment": "minecraft:fortune",
                "formula": "minecraft:uniform_bonus_count",
                "parameters": {"bonusMultiplier": 1},
            })
        else:
            functions.append({
                "function": "minecraft:apply_bonus",
                "enchantment": "minecraft:fortune",
                "formula": "minecraft:ore_drops",
            })
        functions.append({"function": "minecraft:explosion_decay"})

        self.json_file("data/%s/loot_table/blocks/%s.json" % (self.modid, block), {
            "type": "minecraft:block",
            "random_sequence": self.rid("blocks/" + block),
            "pools": [{
                "rolls": 1.0,
                "entries": [{
                    "type": "minecraft:alternatives",
                    "children": [
                        {
                            "type": "minecraft:item",
                            "name": self.rid(block),
                            "conditions": [{
                                "condition": "minecraft:match_tool",
                                "predicate": {"predicates": {
                                    "minecraft:enchantments": [{
                                        "enchantments": "minecraft:silk_touch",
                                        "levels": {"min": 1},
                                    }]
                                }},
                            }],
                        },
                        {"type": "minecraft:item", "name": self.rid(drop),
                         "functions": functions},
                    ],
                }],
            }],
        })

    def emit_loot(self, ore):
        name = ore["name"]
        drop = ("raw_%s" % name) if ore["ore"]["raw_item"] else name
        if ore["ore"]["enabled"]:
            self._ore_loot(ore, "%s_ore" % name, drop)
        if ore["ore"]["deepslate_variant"]:
            self._ore_loot(ore, "deepslate_%s_ore" % name, drop)
        if ore["storage_block"]["enabled"]:
            self._simple_loot("%s_block" % name)

    # -- world generation ---------------------------------------------------

    def emit_worldgen(self, ore):
        if not ore["worldgen"]["naturally_spawns"]:
            return
        name = ore["name"]
        gen = ore["worldgen"]
        feature = "ore_%s" % name
        dimension = vanilla.DIMENSIONS[gen["dimension"]]

        # What the ore may replace depends on the dimension: the Overworld and
        # Nether have replaceable-block tags, the End has none and matches
        # end_stone directly.
        targets = [{"target": dict(predicate),
                    "state": {"Name": self.rid("%s_ore" % name)}}
                   for predicate in dimension["targets"]]
        if ore["ore"]["deepslate_variant"] and dimension["deepslate_target"]:
            targets.append({
                "target": dict(dimension["deepslate_target"]),
                "state": {"Name": self.rid("deepslate_%s_ore" % name)},
            })

        self.json_file("data/%s/worldgen/configured_feature/%s.json" % (self.modid, feature), {
            "type": "minecraft:ore",
            "config": {
                "size": gen["vein_size"],
                "discard_chance_on_air_exposure": gen["discard_chance_on_air_exposure"],
                "targets": targets,
            },
        })

        placement = [
            {"type": "minecraft:count", "count": gen["veins_per_chunk"]},
            {"type": "minecraft:in_square"},
        ]
        # The ring filter goes straight after in_square, where the position
        # has been scattered within its chunk; before it, x and z are still
        # the chunk corner.
        if gen["rings"] is not None:
            placement.append({"type": "%s:in_rings" % self.modid, "rings": gen["rings"]})
        placement += [
            {"type": "minecraft:height_range",
             "height": {"type": "minecraft:uniform",
                        "min_inclusive": {"absolute": gen["min_y"]},
                        "max_inclusive": {"absolute": gen["max_y"]}}},
            {"type": "minecraft:biome"},
        ]
        self.json_file("data/%s/worldgen/placed_feature/%s.json" % (self.modid, feature), {
            "feature": self.rid(feature),
            "placement": placement,
        })

        self.json_file("data/%s/forge/biome_modifier/add_%s.json" % (self.modid, feature), {
            "type": "forge:add_features",
            "biomes": gen["biomes"],
            "features": self.rid(feature),
            "step": gen["step"],
        })

        # A second modifier rather than one list holding both: the overworld
        # half is a vanilla tag and the deep sea half is this mod's, and two
        # files that each name one tag are harder to get wrong than one file
        # mixing them. The placed feature is shared, so the ore keeps the same
        # depth band in both - there is rock under the whole sea floor, from
        # the bedrock up to whatever the terrain put above it.
        if gen["deep_sea"]:
            self.json_file("data/%s/forge/biome_modifier/add_%s_deep_sea.json"
                           % (self.modid, feature), {
                "type": "forge:add_features",
                "biomes": "#%s:is_deep_sea" % self.modid,
                "features": self.rid(feature),
                "step": gen["step"],
            })

    # -- recipes ------------------------------------------------------------

    def _recipe(self, name, obj):
        self.json_file("data/%s/recipe/%s.json" % (self.modid, name), obj)

    def emit_recipes(self, ore):
        name = ore["name"]
        item = self.rid(name)
        material_tag = "#%s" % self.rid("%s_tool_materials" % name)

        # ore (or raw ore) -> the refined item
        sources = []
        if ore["ore"]["raw_item"]:
            sources.append(("raw_%s" % name, self.rid("raw_%s" % name)))
        elif ore["ore"]["enabled"]:
            sources.append(("%s_ore" % name, self.rid("%s_ore" % name)))
            if ore["ore"]["deepslate_variant"]:
                sources.append(("deepslate_%s_ore" % name,
                                self.rid("deepslate_%s_ore" % name)))
        for suffix, ingredient in sources:
            for kind, seconds in (("smelting", None), ("blasting", None)):
                self._recipe("%s_from_%s_%s" % (name, kind, suffix), {
                    "type": "minecraft:%s" % kind,
                    "group": name,
                    "ingredient": ingredient,
                    "experience": 1.0,
                    "result": {"id": item},
                })

        # Alloying. Minecraft has no alloy furnace, so this is a shapeless
        # recipe - the same shape vanilla uses to make a netherite ingot out of
        # scrap and gold. An ingredient asking for 2 of something is simply
        # listed twice, which is how a shapeless recipe counts.
        if ore["alloy"]["enabled"]:
            ingredients = []
            for entry in ore["alloy"]["ingredients"]:
                ingredients.extend([entry["item"]] * entry["count"])
            self._recipe("%s_alloy" % name, {
                "type": "minecraft:crafting_shapeless",
                "category": "misc",
                "group": name,
                "ingredients": ingredients,
                "result": {"id": item, "count": ore["alloy"]["count"]},
            })

        if ore["storage_block"]["enabled"]:
            self._recipe("%s_block" % name, {
                "type": "minecraft:crafting_shaped",
                "category": "building",
                "key": {"#": item},
                "pattern": ["###", "###", "###"],
                "result": {"id": self.rid("%s_block" % name)},
            })
            self._recipe("%s_from_%s_block" % (name, name), {
                "type": "minecraft:crafting_shapeless",
                "category": "misc",
                "ingredients": [self.rid("%s_block" % name)],
                "result": {"id": item, "count": 9},
            })

        # Gear that is smithed has no crafting recipe, the same way vanilla
        # has none for a netherite pickaxe - unless the definition says to keep
        # both routes open.
        smithed = ore["smithing"]["replaces_crafting"]

        if ore["tool"]["enabled"]:
            patterns = {
                "sword": ["X", "X", "#"],
                "pickaxe": ["XXX", " # ", " # "],
                "axe": ["XX", "X#", " #"],
                "shovel": ["X", "#", "#"],
                "hoe": ["XX", " #", " #"],
                # A scythe is a hoe that went wrong, so its recipe has to be
                # visibly not a hoe's: the blade runs the full width and the
                # snath the full height, which is also what makes it dearer.
                "scythe": ["XXX", "  #", "  #"],
                # Half a sword and one stick. The cheapest weapon in the pack
                # on purpose - what a dagger costs you is the damage of a
                # single blow, not material.
                "dagger": ["X", "#"],
                # No stick: a boomerang is one bent piece and there is nothing
                # to haft, so the pattern is just the silhouette.
                "boomerang": [" X", " X", "XX"],
            }
            # Gear that is smithed has no crafting recipe, the same way vanilla
            # has none for a netherite pickaxe - but the weapon classes are
            # smithed only where there is a base to smith them from, so this is
            # decided per kind rather than for the set at once.
            never_crafted = set()
            if smithed:
                never_crafted.update(self._smithed_weapon_kinds(ore))
                if ore["smithing"]["tools"]:
                    never_crafted.update(vanilla.TOOL_KINDS)
            for kind in self._tool_kinds(ore):
                if kind in never_crafted:
                    continue
                pattern = patterns[kind]
                # Only the symbols the pattern actually uses. A key declaring a
                # symbol the pattern never mentions is a load error, not a
                # harmless extra - which the boomerang found, being the one
                # recipe here with no stick in it.
                used = set("".join(pattern))
                key = dict((symbol, item) for symbol, item
                           in (("#", "minecraft:stick"), ("X", material_tag))
                           if symbol in used)
                self._recipe("%s_%s" % (name, kind), {
                    "type": "minecraft:crafting_shaped",
                    "category": "equipment",
                    "key": key,
                    "pattern": pattern,
                    "result": {"id": self.rid("%s_%s" % (name, kind))},
                })

        if (ore["armor"]["enabled"] and ore["armor"]["crafted"]
                and not (ore["smithing"]["armor"] and smithed)):
            patterns = {
                "helmet": ["XXX", "X X"],
                "chestplate": ["X X", "XXX", "XXX"],
                "leggings": ["XXX", "X X", "X X"],
                "boots": ["X X", "X X"],
            }
            for kind in vanilla.ARMOR_KINDS:
                self._recipe("%s_%s" % (name, kind), {
                    "type": "minecraft:crafting_shaped",
                    "category": "equipment",
                    "key": {"X": item},
                    "pattern": patterns[kind],
                    "result": {"id": self.rid("%s_%s" % (name, kind))},
                })

    # -- smithing -----------------------------------------------------------

    def _template_item(self, ore):
        """The item id of the template that upgrades gear into this ore's."""
        return "%s_upgrade_smithing_template" % ore["name"]

    def _base_item(self, base, kind):
        """The gear an upgrade starts from - vanilla's, or another ore's."""
        if base["vanilla"]:
            return "minecraft:%s_%s" % (base["material"], kind)
        return self.rid("%s_%s" % (base["material"], kind))

    def _trident_base(self, smithing):
        """What a trident upgrade starts from.

        There is no diamond trident to upgrade - vanilla draws one trident and
        every material shares it - so the tool base only carries the trident
        over when it is an ore that has one of its own. Otherwise the chain
        starts where vanilla's does, at a plain trident.
        """
        base = smithing["base_tool"]
        if base["vanilla"] or not base["has_trident"]:
            return "minecraft:trident"
        return self.rid("%s_trident" % base["material"])

    def emit_smithing(self, ore):
        """Upgrade recipes, and the recipes for the template they need.

        A smithing_transform keeps the base item's components, so an upgraded
        pickaxe arrives with the enchantments and the name it already had -
        which is the whole reason to smith gear rather than craft it. The
        template is optional in the recipe format, so a definition that asks
        for none produces upgrades that need only the gear and the material.
        """
        smithing = ore["smithing"]
        if not smithing["enabled"]:
            return
        name = ore["name"]
        template = smithing["template"]
        template_item = self.rid(self._template_item(ore)) if template["enabled"] else None
        # the same tag that crafts and repairs this ore's gear
        addition = "#%s" % self.rid("%s_tool_materials" % name)

        # what is being upgraded, as (the result's suffix, the item it starts from)
        upgrades = []
        if smithing["tools"]:
            upgrades.extend((kind, self._base_item(smithing["base_tool"], kind))
                            for kind in vanilla.TOOL_KINDS)
            # The weapon classes chain only as far back as the pack itself goes
            # - see _smithed_weapon_kinds. Where they do not, the crafting
            # recipe is what keeps them obtainable.
            upgrades.extend((kind, self._base_item(smithing["base_tool"], kind))
                            for kind in self._smithed_weapon_kinds(ore))
        if smithing["armor"]:
            upgrades.extend((kind, self._base_item(smithing["base_armor"], kind))
                            for kind in vanilla.ARMOR_KINDS)
        if ore["tool"]["trident"]:
            upgrades.append(("trident", self._trident_base(smithing)))

        for kind, base_item in upgrades:
            recipe = {
                "type": "minecraft:smithing_transform",
                "base": base_item,
                "addition": addition,
                "result": {"id": self.rid("%s_%s" % (name, kind))},
            }
            if template_item is not None:
                recipe["template"] = template_item
            self._recipe("%s_%s_smithing" % (name, kind), recipe)

        if template_item is None:
            return

        if template["craft"]:
            ingredients = []
            for entry in template["craft"]:
                ingredients.extend([entry["item"]] * entry["count"])
            self._recipe("%s_smithing_template" % name, {
                "type": "minecraft:crafting_shapeless",
                "category": "misc",
                "group": name,
                "ingredients": ingredients,
                "result": {"id": template_item},
            })

        if template["duplicate"]:
            # vanilla's shape for copying a template: the template in the
            # middle, the block it belongs to underneath it, and the material
            # filling the rest of the grid
            self._recipe("%s_smithing_template_duplicate" % name, {
                "type": "minecraft:crafting_shaped",
                "category": "misc",
                "key": {"#": template["material"],
                        "C": template["block"],
                        "S": template_item},
                "pattern": ["#S#", "#C#", "###"],
                "result": {"id": template_item, "count": template["count"]},
            })

    # -- the sea dragon -----------------------------------------------------

    def emit_sea_dragon(self):
        """Paint the dragon's hide, and the egg that spawns one.

        Nothing here is recoloured from a vanilla mob, because no vanilla mob is
        this shape. The sheet is painted instead: a field of scales through the
        same shadow-base-highlight ramp every ore texture goes through, so the
        dragon belongs to the same world as the rest of the mod even though its
        model is the one piece of geometry written by hand.

        The scales cover the whole sheet rather than being laid out per part.
        A model this shape has no interesting UV story - every face wants hide -
        so the model only has to keep its cubes from overlapping, and whatever
        it claims lands on something that looks like a dragon. The eyes are the
        one exception: they go where the head cube says they go.
        """
        palette = recolor.parse_palette(SEA_DRAGON["colors"], "sea_dragon: colors")
        pixels = self._dragon_hide(palette)
        self._dragon_eyes(pixels)
        self.texture("assets/%s/textures/entity/%s.png" % (self.modid, SEA_DRAGON["id"]),
                     pixels)

        self._mob_extras(SEA_DRAGON, palette)

    def _dragon_hide(self, palette):
        """A sheet of scales, the same field the merfolk wears below the waist."""
        size = SEA_DRAGON["texture_size"]
        return [_scale_row(size, y, palette) for y in range(size)]

    def _dragon_eyes(self, pixels):
        """Two eyes, on the faces of the head cube that face outwards.

        A box of width W, height H and depth D at texture offset (u, v) unwraps
        with its side faces on the row below the top: the right face at (u, v+D)
        and the left at (u+D+W, v+D), each D wide and H tall. Those are the two
        the model shows in profile, so that is where an eye goes.
        """
        u, v = SEA_DRAGON["head_uv"]
        w, h, d = SEA_DRAGON["head_size"]
        for face_u in (u, u + d + w):
            # towards the front of the head, a third of the way down its side
            eye_x = face_u + d - 3
            eye_y = v + d + h // 3
            for dx in range(2):
                for dy in range(2):
                    pixels[eye_y + dy][eye_x + dx] = EYE_COLOR
            # a pupil slit, one pixel, and a glint above it
            pixels[eye_y + 1][eye_x] = EYE_PUPIL
            pixels[eye_y - 1][eye_x + 1] = EYE_GLINT

    def emit_merfolk(self):
        """Paint the merfolk: skin across the top of the sheet, scales below.

        The model takes its upper faces from one band and its tail from the
        other, which is the whole reason the sheet is split - a merfolk is two
        materials and one animal. The face is painted into the front of the head
        cube, at the coordinates the model says that cube claims.
        """
        skin = recolor.parse_palette(MERFOLK["skin"], "merfolk: skin")
        scale = recolor.parse_palette(MERFOLK["scales"], "merfolk: scales")
        width, height = MERFOLK["texture_size"]
        split = MERFOLK["scale_band"]

        pixels = []
        for y in range(height):
            if y < split:
                # Skin: soft, close-toned, with a slow mottle so it is not flat.
                row = []
                for x in range(width):
                    t = 0.56 + 0.10 * math.sin(x * 0.21 + y * 0.17) \
                            + 0.05 * math.sin(x * 0.07 - y * 0.11)
                    row.append(recolor.ramp(skin, min(1.0, max(0.0, t))) + (255,))
                pixels.append(row)
            else:
                pixels.append(_scale_row(width, y - split, scale))
        _paint_face(pixels, MERFOLK)
        self.texture("assets/%s/textures/entity/%s.png" % (self.modid, MERFOLK["id"]),
                     pixels)

        self._mob_extras(MERFOLK, scale)

    def emit_tortoise(self):
        """Scutes across the top of the sheet, hide across the bottom.

        The same two-band trick the merfolk uses, with the cells enlarged: a
        tortoise's plates are few and big where a fish's scales are many and
        small, and the difference between shell and skin is most of what makes
        the animal read at a glance.
        """
        shell = recolor.parse_palette(TORTOISE["shell"], "tortoise: shell")
        hide = recolor.parse_palette(TORTOISE["hide"], "tortoise: hide")
        width, height = TORTOISE["texture_size"]
        split = TORTOISE["hide_band"]
        scute_w, scute_h = TORTOISE["scute_size"]

        pixels = []
        for y in range(height):
            if y < split:
                pixels.append(_scale_row(width, y, shell, scute_w, scute_h))
            else:
                row = []
                for x in range(width):
                    t = 0.50 + 0.12 * math.sin(x * 0.19 + y * 0.13) \
                            + 0.06 * math.sin(x * 0.06 - y * 0.09)
                    row.append(recolor.ramp(hide, min(1.0, max(0.0, t))) + (255,))
                pixels.append(row)
        _paint_face(pixels, TORTOISE)
        self.texture("assets/%s/textures/entity/%s.png" % (self.modid, TORTOISE["id"]),
                     pixels)

        self._mob_extras(TORTOISE, shell)

    def emit_typhoon(self):
        """Churned water, and the ball it throws.

        Not scales and not skin: this one is painted as moving water, streaks
        dragged around a swirl centre so that a band cut from anywhere on the
        sheet has the grain running across it. Spun by the model, it churns.
        """
        palette = recolor.parse_palette(TYPHOON["colors"], "typhoon: colors")
        width, height = TYPHOON["texture_size"]

        pixels = []
        for y in range(height):
            row = []
            for x in range(width):
                # distance and angle from a swirl centre, so the streaks curve
                dx, dy = x - width * 0.5, y - height * 0.5
                radius = math.hypot(dx, dy)
                angle = math.atan2(dy, dx)
                swirl = angle * 2.0 + radius * 0.35
                t = 0.55 + 0.30 * math.sin(swirl) + 0.12 * math.sin(swirl * 3.1 + 1.0)
                # foam catches the light where the streaks crowd together
                if math.sin(swirl) > 0.86:
                    t += 0.22
                row.append(recolor.ramp(palette, min(1.0, max(0.0, t))) + (255,))
            pixels.append(row)
        _paint_face(pixels, TYPHOON)
        self.texture("assets/%s/textures/entity/%s.png" % (self.modid, TYPHOON["id"]),
                     pixels)

        # the projectile's sprite: a painted orb, like the anchor is a painted anchor
        self.texture("assets/%s/textures/item/%s.png" % (self.modid, TYPHOON["ball"]),
                     shapes.paint("orb", palette))
        self._item_model(TYPHOON["ball"])

        self._mob_extras(TYPHOON, palette)

    def emit_electric_eel(self):
        """A dark hide with the charge showing through it.

        Scales, as the dragon and the merfolk wear them, but small and dark -
        and then lightning runs over the top: bright forks struck across the
        sheet at intervals, so wherever a body segment takes its faces from,
        some of that segment is lit.
        """
        palette = recolor.parse_palette(EEL["colors"], "electric_eel: colors")
        spark = recolor.parse_palette(EEL["spark"], "electric_eel: spark")
        width, height = EEL["texture_size"]
        cell_w, cell_h = EEL["scale_size"]

        pixels = [_scale_row(width, y, palette, cell_w, cell_h) for y in range(height)]

        # The forks. Each is a line walked down the sheet, wandering a pixel at
        # a time, which is close enough to how lightning looks and much closer
        # than a straight line would be.
        rng = random.Random(EEL["seed"])
        for _ in range(EEL["forks"]):
            x = rng.randrange(width)
            for y in range(height):
                x = (x + rng.choice((-1, 0, 0, 1))) % width
                pixels[y][x] = recolor.ramp(spark, 1.0) + (255,)
                if rng.random() < 0.3:
                    pixels[y][(x + 1) % width] = recolor.ramp(spark, 0.5) + (255,)

        _paint_face(pixels, EEL)
        self.texture("assets/%s/textures/entity/%s.png" % (self.modid, EEL["id"]),
                     pixels)

        self._mob_extras(EEL, palette)

    def emit_impaling(self):
        """Put every sea creature this mod adds in front of a trident.

        Impaling is entirely data: the enchantment adds its damage against
        anything in `minecraft:sensitive_to_impaling`, so joining that tag is
        the whole of it - no code, and no second opinion about what counts as a
        sea creature. Tag files merge, so vanilla's own list is kept.
        """
        listed = [self.rid(mob["id"]) for mob in MOBS if mob.get("impaling")]
        if listed:
            self.json_file("data/minecraft/tags/entity_type/sensitive_to_impaling.json",
                           {"values": sorted(listed)})

    def emit_shark(self):
        """Smooth hide, darker along the top of the sheet.

        No scales and no bands. A shark is one uniform surface with a slow
        grain to it, and a scale field would read as a fish - which is the one
        thing the silhouette is working hard not to be.
        """
        palette = recolor.parse_palette(SHARK["colors"], "shark: colors")
        width, height = SHARK["texture_size"]

        pixels = []
        for y in range(height):
            row = []
            for x in range(width):
                # darker up the sheet, with a long grain across it
                t = 0.62 - 0.22 * (1.0 - y / float(height))
                t += 0.07 * math.sin(x * 0.08 + y * 0.03)
                t += 0.03 * math.sin(x * 0.27 - y * 0.19)
                row.append(recolor.ramp(palette, min(1.0, max(0.0, t))) + (255,))
            pixels.append(row)
        _paint_face(pixels, SHARK)
        self.texture("assets/%s/textures/entity/%s.png" % (self.modid, SHARK["id"]),
                     pixels)
        self._mob_extras(SHARK, palette)

    def emit_crab(self):
        """Shell plates, and a dark patch for the eye stalks.

        The plates are the same field the dragon and the merfolk wear, sized
        between the two. The stalks are the one place a flat colour is wanted:
        they are a pixel across, so any pattern on them is noise.
        """
        palette = recolor.parse_palette(CRAB["colors"], "crab: colors")
        width, height = CRAB["texture_size"]
        cell_w, cell_h = CRAB["scale_size"]

        pixels = [_scale_row(width, y, palette, cell_w, cell_h) for y in range(height)]

        u, v = CRAB["stalk_uv"]
        w, h = CRAB["stalk_size"]
        for y in range(v, min(height, v + h)):
            for x in range(u, min(width, u + w)):
                pixels[y][x] = EYE_PUPIL
        self.texture("assets/%s/textures/entity/%s.png" % (self.modid, CRAB["id"]),
                     pixels)
        self._mob_extras(CRAB, palette)

    def emit_jellyfish(self):
        """A soft radial gradient, and nothing else at all.

        No scales, no bands, no face. Every other sheet in this mod has some
        kind of structure on it because every other animal has a surface; a
        jellyfish does not, and putting one on would make it look like a lamp.
        The only variation is a slow diagonal swell, which is what keeps it
        from reading as a flat fill.
        """
        palette = recolor.parse_palette(JELLYFISH["colors"], "jellyfish: colors")
        width, height = JELLYFISH["texture_size"]

        pixels = []
        for y in range(height):
            row = []
            for x in range(width):
                # bright in the middle of the sheet and falling away, so the
                # top of the bell catches the light wherever it is unwrapped
                nx = (x / float(width)) * 2.0 - 1.0
                ny = (y / float(height)) * 2.0 - 1.0
                t = 0.80 - 0.35 * math.sqrt(nx * nx * 0.5 + ny * ny)
                t += 0.08 * math.sin(x * 0.11 + y * 0.09)
                row.append(recolor.ramp(palette, min(1.0, max(0.0, t))) + (255,))
            pixels.append(row)

        self.texture("assets/%s/textures/entity/%s.png"
                     % (self.modid, JELLYFISH["id"]), pixels)
        self._mob_extras(JELLYFISH, palette)

    def emit_anglerfish(self):
        """Near-black hide, and one patch that glows.

        The contrast is the whole animal: the darkest palette in the mod
        everywhere except the two-by-two square the lure cube unwraps onto,
        which gets its own light palette painted straight over the top. Without
        that the lure is a dark pixel on a dark fish and the ambush has no tell.
        """
        palette = recolor.parse_palette(ANGLERFISH["colors"], "anglerfish: colors")
        lure = recolor.parse_palette(ANGLERFISH["lure"], "anglerfish: lure")
        width, height = ANGLERFISH["texture_size"]

        # The hide used to be `0.30 + 0.10*sin(..) + 0.05*sin(..)`, which never
        # left the range 0.15 to 0.45 - the bottom half of the ramp. On a
        # palette this dark that is shadow to base and nothing else: the fish
        # came out a flat black rectangle with a face floating on it, and no
        # amount of squinting found the shape. The ramp is only useful if a
        # texture actually uses it.
        pixels = []
        for y in range(height):
            row = []
            for x in range(width):
                t = 0.44 + 0.34 * shapes.mottle(x, y, 9.0, 4211)
                t += 0.13 * shapes.mottle(x, y, 3.0, 977)
                row.append(recolor.ramp(palette, min(1.0, max(0.0, t))) + (255,))
            pixels.append(row)

        # The bulb, bright and lit from its own centre.
        u, v = ANGLERFISH["lure_uv"]
        w, h = ANGLERFISH["lure_size"]
        for y in range(v, min(height, v + h)):
            for x in range(u, min(width, u + w)):
                nx = (x - u) / float(max(1, w - 1)) * 2.0 - 1.0
                ny = (y - v) / float(max(1, h - 1)) * 2.0 - 1.0
                t = 1.0 - 0.45 * math.sqrt(nx * nx + ny * ny)
                pixels[y][x] = recolor.ramp(lure, min(1.0, max(0.0, t))) + (255,)

        _paint_face(pixels, ANGLERFISH)
        self.texture("assets/%s/textures/entity/%s.png"
                     % (self.modid, ANGLERFISH["id"]), pixels)
        self._mob_extras(ANGLERFISH, palette)

    def emit_barracuda(self):
        """Bright metal, with dark bars down it.

        Vertical bars rather than the horizontal bands the typhoon wears. On a
        fish that is mostly length they cut across the silhouette, which is
        what makes a group of them read as several animals instead of one long
        one - the exact thing this mob needs the player to be able to count.
        """
        palette = recolor.parse_palette(BARRACUDA["colors"], "barracuda: colors")
        width, height = BARRACUDA["texture_size"]
        bars = BARRACUDA["bars"]

        pixels = []
        for y in range(height):
            row = []
            for x in range(width):
                # bright along the flank, falling off towards both edges
                ny = (y / float(height)) * 2.0 - 1.0
                t = 0.78 - 0.30 * abs(ny)
                # the bars themselves, as a hard-edged square wave
                if math.sin(x * (math.pi * bars / float(width))) > 0.55:
                    t -= 0.30
                t += 0.05 * math.sin(x * 0.23 + y * 0.17)
                row.append(recolor.ramp(palette, min(1.0, max(0.0, t))) + (255,))
            pixels.append(row)

        _paint_face(pixels, BARRACUDA)
        self.texture("assets/%s/textures/entity/%s.png"
                     % (self.modid, BARRACUDA["id"]), pixels)
        self._mob_extras(BARRACUDA, palette)

    def emit_hermit_crab(self):
        """Plates for the crab, and a spiral over the part the shell uses.

        The spiral is the only reason this is not just a small crab. It is
        drawn as a polar ramp - brightness following the angle around a centre,
        stepped by radius - which on a ten-by-eight box face comes out as the
        whorl of a shell rather than as a target.
        """
        palette = recolor.parse_palette(HERMIT_CRAB["colors"], "hermit_crab: colors")
        width, height = HERMIT_CRAB["texture_size"]
        cell_w, cell_h = HERMIT_CRAB["scale_size"]

        pixels = [_scale_row(width, y, palette, cell_w, cell_h) for y in range(height)]

        u, v = HERMIT_CRAB["spiral_uv"]
        w, h = HERMIT_CRAB["spiral_size"]
        cx, cy = u + w / 2.0, v + h / 2.0
        for y in range(v, min(height, v + h)):
            for x in range(u, min(width, u + w)):
                dx, dy = x - cx, y - cy
                angle = math.atan2(dy, dx)
                radius = math.sqrt(dx * dx + dy * dy)
                # one turn of the whorl every few pixels of radius
                whorl = (angle / (2.0 * math.pi) + radius / 5.0) % 1.0
                t = 0.35 + 0.45 * whorl
                pixels[y][x] = recolor.ramp(palette, min(1.0, max(0.0, t))) + (255,)

        u, v = HERMIT_CRAB["stalk_uv"]
        w, h = HERMIT_CRAB["stalk_size"]
        for y in range(v, min(height, v + h)):
            for x in range(u, min(width, u + w)):
                pixels[y][x] = EYE_PUPIL

        self.texture("assets/%s/textures/entity/%s.png"
                     % (self.modid, HERMIT_CRAB["id"]), pixels)
        self._mob_extras(HERMIT_CRAB, palette)

    def emit_coelacanth(self):
        """Deep blue, flecked with pale spots.

        The flecks are what the real fish is known for and they are the only
        marking on it. Scattered from a seeded generator rather than a grid,
        because a grid of spots reads as a pattern and a pattern reads as
        deliberate - and nothing about this animal should look designed.
        """
        palette = recolor.parse_palette(COELACANTH["colors"], "coelacanth: colors")
        width, height = COELACANTH["texture_size"]

        pixels = []
        for y in range(height):
            row = []
            for x in range(width):
                ny = (y / float(height)) * 2.0 - 1.0
                t = 0.52 - 0.18 * ny
                t += 0.05 * math.sin(x * 0.14 + y * 0.11)
                row.append(recolor.ramp(palette, min(1.0, max(0.0, t))) + (255,))
            pixels.append(row)

        rng = random.Random(COELACANTH["seed"])
        pale = recolor.ramp(palette, 0.95) + (255,)
        for _ in range(COELACANTH["flecks"]):
            x, y = rng.randrange(width), rng.randrange(height)
            pixels[y][x] = pale

        _paint_face(pixels, COELACANTH)
        self.texture("assets/%s/textures/entity/%s.png"
                     % (self.modid, COELACANTH["id"]), pixels)
        self._mob_extras(COELACANTH, palette)

    def _mob_extras(self, mob, palette):
        """The trophy, the spawn egg, the loot table and the spawn entry.

        Written once here rather than thirteen times. Five of the mobs each
        grew their own copy of this before it existed and kept them; folding
        those back in was the price of giving every mob a trophy, and it is
        cheaper than editing the same block six times.

        The only thing that varied between those copies was how many ordinary
        drops the mob gives, which is `drop_rolls`.
        """
        self._mob_trophy(mob)
        self._mob_meat(mob)

        # Every vanilla spawn egg is the same shell and speckles in a different
        # pair of colours, drawn as one sprite rather than tinted at runtime, so
        # this borrows a sea creature's and runs it through the mob's own ramp.
        # The speckles survive: they differ from the shell in brightness, and
        # brightness is what the ramp keeps.
        _, _, egg_px = self.assets.item(mob["egg_template"])
        self.texture("assets/%s/textures/item/%s_spawn_egg.png"
                     % (self.modid, mob["id"]),
                     recolor.recolor_all(egg_px, palette))
        self._item_model("%s_spawn_egg" % mob["id"])

        self._mob_loot(mob)

        # Offer it to the biome the Deep Sea is made of. That biome exists
        # nowhere else, so this is also what keeps these mobs out of the
        # overworld's oceans - a biome modifier has no other way to name a
        # dimension.
        self.json_file("data/%s/forge/biome_modifier/add_%s.json"
                       % (self.modid, mob["id"]), {
            "type": "forge:add_spawns",
            "biomes": mob["biome"],
            # a weighted list, each entry the spawner's own fields plus a weight
            "spawners": [{
                "type": self.rid(mob["id"]),
                "weight": mob["weight"],
                "minCount": mob.get("pack", (1, 1))[0],
                "maxCount": mob.get("pack", (1, 1))[1],
            }],
        })

    def _mob_trophy(self, mob):
        """The one item that comes from this mob and nothing else.

        Painted the same two ways a special weapon is - a vanilla sprite
        recoloured where vanilla has something close enough to borrow, a shape
        from `orekit/shapes.py` where it does not. A crab's claw and a squid's
        beak are the second kind; vanilla draws neither.

        The item itself is plain, with no behaviour at all, so the mod needs
        nothing but its id - see `emit_trophy_runtime`.
        """
        trophy = mob["trophy"]
        palette = recolor.parse_palette(trophy["colors"],
                                        "%s: trophy colors" % mob["id"])
        if "shape" in trophy:
            pixels = shapes.paint(trophy["shape"], palette)
        else:
            _, _, source = self.assets.item(trophy["template"])
            pixels = recolor.recolor_all(source, palette)
        self.texture("assets/%s/textures/item/%s.png"
                     % (self.modid, trophy["id"]), pixels)
        self._item_model(trophy["id"])

    def _mob_meat(self, mob):
        """The raw cut and, for most of them, the cooked one.

        One shape serves both, with only the palette changing - which is how
        vanilla draws its own: cooked cod is the same fish as raw cod, browner.
        A second silhouette would say the cooking changed its shape.

        Three mobs have no meat at all and each for a different reason: the
        merfolk are people, the typhoon spirit is weather with a face, and a
        jellyfish is water held in a bag. None of them is an oversight.
        """
        meat = mob.get("meat")
        if meat is None:
            return
        for cut in (meat, meat["cooked"]):
            if cut is None:
                continue
            palette = recolor.parse_palette(cut["colors"],
                                            "%s: %s colors" % (mob["id"], cut["id"]))
            self.texture("assets/%s/textures/item/%s.png"
                         % (self.modid, cut["id"]),
                         shapes.paint(meat["shape"], palette, cut["id"]))
            self._item_model(cut["id"])

        cooked = meat["cooked"]
        if cooked is None:
            return
        # Every way vanilla lets you cook a piece of meat, so a smoker is worth
        # building for these the same as for anything else.
        for kind, ticks in COOK_TIMES:
            self._recipe("%s_from_%s" % (cooked["id"], kind), {
                "type": "minecraft:%s" % kind,
                "category": "food",
                "ingredient": self.rid(meat["id"]),
                "cookingtime": ticks,
                "experience": COOK_EXPERIENCE,
                "result": {"id": self.rid(cooked["id"])},
            })

    def emit_food_runtime(self):
        """What the mod needs to build a FoodProperties for each cut.

        A trophy is a name and nothing else, so its index carries names. A cut
        has numbers, so this one carries them - the mod has no business knowing
        that a cooked dragon flank is the best food in the pack, only that it
        is worth ten hunger.
        """
        foods = []
        for mob in MOBS:
            meat = mob.get("meat")
            if meat is None:
                continue
            for cut in (meat, meat["cooked"]):
                if cut is not None:
                    foods.append({"id": cut["id"],
                                  "nutrition": cut["nutrition"],
                                  "saturation": cut["saturation"]})
        self.json_file("%s/index.json" % FOOD_DIR, {"foods": foods})

    def _mob_loot(self, mob):
        """Two pools: the trophy, then whatever the mob dropped before it had one.

        Keeping the second is the point of splitting them. The ordinary drop is
        what the animal is made of - a shark is fish, an eel is copper - and
        the trophy is the reason to hunt a *particular* one.

        Not every mob has one. The sea dragon's used to be abyssal aquamarine
        and no longer is: an ore that drops from a mob is a way onto the armour
        ladder that does not involve going deep for it, which is the whole of
        what the ladder is for.
        """
        trophy = mob["trophy"]
        pools = [{
            "rolls": _rolls(trophy["count"]),
            "entries": [{
                "type": "minecraft:item",
                "name": self.rid(trophy["id"]),
                # Looting reads on a trophy the way it does on any mob drop.
                "functions": [_looting()],
            }],
        }]

        meat = mob.get("meat")
        if meat is not None:
            functions = []
            # Killed by fire, the meat comes out cooked - the same courtesy
            # vanilla does a pig that walks into lava. Only for the cuts that
            # have a cooked form; the coelacanth has none, on purpose.
            if meat["cooked"] is not None:
                functions.append({
                    "function": "minecraft:furnace_smelt",
                    "conditions": [{
                        "condition": "minecraft:entity_properties",
                        "entity": "this",
                        "predicate": {"flags": {"is_on_fire": True}},
                    }],
                })
            functions.append(_looting())
            pools.append({
                "rolls": _rolls(meat["count"]),
                "entries": [{"type": "minecraft:item",
                             "name": self.rid(meat["id"]),
                             "functions": functions}],
            })

        # An ordinary drop is optional now. The shark, the barracuda and the
        # coelacanth used to drop vanilla fish, which was only ever a stand-in
        # for meat of their own; having the real thing, they drop no stand-in.
        drop = mob.get("drop")
        if drop is not None:
            # A bare name means this mod's own namespace, which is how the sea
            # dragon has always named the ore it drops.
            if ":" not in drop:
                drop = self.rid(drop)
            self._check_vanilla_item(drop, mob["id"], "drops")
            pools.append({
                "rolls": _rolls(mob.get("drop_rolls", (1, 3))),
                "entries": [{"type": "minecraft:item", "name": drop}],
            })

        self.json_file("data/%s/loot_table/entities/%s.json"
                       % (self.modid, mob["id"]), {
            "type": "minecraft:entity",
            "random_sequence": self.rid("entities/" + mob["id"]),
            "pools": pools,
        })

    def emit_trophy_runtime(self):
        """The ids the mod registers as plain items, listed by an index.

        A trophy has no numbers and no behaviour - it is a thing you have - so
        unlike an ore or a weapon there is no definition to read, only a name.
        The index is still the mechanism, for the reason it always is here: the
        same code has to work from a built jar and from a dev run.
        """
        # The deep ocean\'s two soul items ride along here. They are mob
        # drops with no behaviour, which is exactly what this index is for -
        # the alternative was two more hand-registered one-offs in
        # OreContent for items that have nothing to say about themselves.
        self.json_file("%s/index.json" % TROPHY_DIR, {
            "items": ([mob["trophy"]["id"] for mob in MOBS]
                      + [item["id"] for item in DEEP_ITEMS]),
        })

    # -- special weapons ----------------------------------------------------

    # -- terrain blocks -----------------------------------------------------

    def emit_blocks(self, blocks):
        """Ground and stone: a texture, the models, a loot table, recipes.

        The whole of a terrain block, bar the tags, which are shared with the
        ore blocks and written together in emit_tags. Nothing here is new
        machinery - it is the same block emitter an ore's storage block uses -
        except the texture, which is recoloured with its contrast kept rather
        than normalised, and the loot table, which may name another block.
        """
        for block in blocks:
            name = block["name"]
            palette = recolor.parse_palette(block["colors"], "%s: colors" % name)

            source = vanilla.TERRAIN_TEMPLATES[block["template"]]
            _, _, pixels = self.assets.block(source)
            self.texture("assets/%s/textures/block/%s.png" % (self.modid, name),
                         recolor.recolor_terrain(pixels, palette,
                                                 block["contrast"]))
            self._block_model(name)
            self._terrain_loot(block)

            if block["drops"] is not None:
                self._check_vanilla_item(block["drops"], name, "drops")
            if block["recipe"] is not None:
                self._check_ingredients(block["recipe"], name)
                self._recipe(name, block["recipe"])
            for cooked in block["smelting"] or ():
                self._check_vanilla_item(cooked["ingredient"], name,
                                         "the smelting recipe names")
                suffix = "_from_blasting" if cooked["type"].endswith("blasting") else "_from_smelting"
                self._recipe(name + suffix, cooked)

        self.emit_block_runtime(blocks)

    def _terrain_loot(self, block):
        """Itself, or - like vanilla stone - something else unless silk touched."""
        name = block["name"]
        if block["drops"] is None:
            self._simple_loot(name)
            return
        self.json_file("data/%s/loot_table/blocks/%s.json" % (self.modid, name), {
            "type": "minecraft:block",
            "random_sequence": self.rid("blocks/" + name),
            "pools": [{
                "rolls": 1.0,
                "conditions": [{"condition": "minecraft:survives_explosion"}],
                "entries": [{
                    "type": "minecraft:alternatives",
                    "children": [
                        {
                            "type": "minecraft:item",
                            "name": self.rid(name),
                            "conditions": [{
                                "condition": "minecraft:match_tool",
                                "predicate": {"predicates": {
                                    "minecraft:enchantments": [{
                                        "enchantments": "minecraft:silk_touch",
                                        "levels": {"min": 1},
                                    }]
                                }},
                            }],
                        },
                        {"type": "minecraft:item", "name": block["drops"]},
                    ],
                }],
            }],
        })

    def emit_block_runtime(self, blocks):
        """The definitions the mod reads at startup, listed by an index.

        The index carries the two closed vocabularies as well as the names.
        This side refuses a sound or a map colour outside them, but only the
        mod can say whether one this side *allows* is one it can turn into a
        real SoundType - so it is handed the lists and checks them at startup,
        the same contract the ability catalog keeps.
        """
        for block in blocks:
            self.json_file("%s/%s.json" % (BLOCK_DIR, block["name"]), block)
        self.json_file("%s/index.json" % BLOCK_DIR, {
            "blocks": [b["name"] for b in blocks],
            "sounds": list(block_spec.SOUNDS),
            "map_colors": list(block_spec.MAP_COLORS),
        })

    def emit_weapons(self, weapons):
        """One-off arms: a sprite, a recipe, and the numbers the mod reads.

        Far less comes out of a weapon than out of an ore - there is no block,
        no worldgen and no set - so this is the whole of it bar the tags, which
        are shared with the ore gear and written together in emit_tags.
        """
        for weapon in weapons:
            name = weapon["name"]
            palette = recolor.parse_palette(weapon["colors"], "%s: colors" % name)

            # Either a vanilla sprite recoloured, as an ore's gear is, or a
            # shape painted from nothing, for the things vanilla has no art for.
            if weapon["texture"]["model"] is not None:
                pixels = sword3d.MODELS[weapon["texture"]["model"]]["icon"]()
            elif weapon["texture"]["shape"] is not None:
                pixels = shapes.paint(weapon["texture"]["shape"], palette)
            else:
                _, _, source = self.assets.item(weapon["texture"]["template"])
                pixels = recolor.recolor_all(source, palette)
            if weapon["scaling"] is not None:
                # The flat sprite stays, as the inventory icon; the 3D model
                # gets a sheet of its own for its faces to read from.
                self.texture("assets/%s/textures/item/%s_flat.png"
                             % (self.modid, name), pixels)
                self.json_file("assets/%s/models/item/%s_flat.json"
                               % (self.modid, name),
                               {"parent": "minecraft:item/handheld",
                                "textures": {"layer0": self.rid("item/%s_flat" % name)}})
                self.texture("assets/%s/textures/item/%s.png" % (self.modid, name),
                             self._staff_texture(palette))
                self.emit_scaling_weapon(weapon)
            if weapon["placed"]:
                self.emit_placed_weapon(weapon, palette)
            elif weapon["texture"]["model"] is not None:
                self.emit_model_weapon(weapon, pixels)
            else:
                self.texture("assets/%s/textures/item/%s.png" % (self.modid, name),
                             pixels)
                self._item_model(name, "minecraft:item/handheld")

            if weapon["recipe"] is not None:
                self._check_ingredients(weapon["recipe"], name)
                self._recipe(name, weapon["recipe"])

        self.emit_weapon_runtime(weapons)

    def emit_model_weapon(self, weapon, icon):
        """A weapon drawn as a hand-built 3D model - see sword3d.

        The same split the Jingu Bang makes: the inventory, the ground and an
        item frame keep a flat sprite, because a two-and-a-half-block sword in
        a slot is not an icon, and both hands get the model. The model's faces
        read one sheet of their own; the icon is its own 16x16 sprite.
        """
        name = weapon["name"]
        spec = sword3d.MODELS[weapon["texture"]["model"]]

        self.texture("assets/%s/textures/item/%s_flat.png" % (self.modid, name), icon)
        self.json_file("assets/%s/models/item/%s_flat.json" % (self.modid, name),
                       {"parent": "minecraft:item/handheld",
                        "textures": {"layer0": self.rid("item/%s_flat" % name)}})

        self.texture("assets/%s/textures/item/%s.png" % (self.modid, name), spec["sheet"]())
        display = {}
        for context, t in list(HANDHELD_DISPLAY.items()) + list(FIXED_DISPLAY.items()):
            display[context] = {"rotation": list(t["rotation"]),
                                "translation": list(t["translation"]),
                                "scale": [t["scale"]] * 3}
        elements = spec["elements"]()
        try:
            sword3d.check_uvs(elements, name)
        except ValueError as exc:
            raise EmitError(str(exc))
        self.json_file("assets/%s/models/item/%s.json" % (self.modid, name), {
            "texture_size": [sword3d.SHEET, sword3d.SHEET],
            "textures": {"sheet": self.rid("item/" + name),
                         "particle": self.rid("item/%s_flat" % name)},
            "elements": elements,
            "display": display,
        })

        def model(path):
            return {"type": "minecraft:model", "model": self.rid("item/" + path)}

        self.json_file("assets/%s/items/%s.json" % (self.modid, name), {
            "model": {
                "type": "minecraft:select",
                "property": "minecraft:display_context",
                "cases": [{"when": ["gui", "fixed", "ground"],
                           "model": model(name + "_flat")}],
                "fallback": model(name),
            },
        })

    def _staff_texture(self, palette):
        """The sheet a 3D staff's faces read from, in three square-ish regions.

        Left half is the shaft, shaded across its width and flat along its
        length - the long faces stretch one column over forty-odd units, so
        anything varying along that axis smears, and anything varying across it
        becomes the highlight running down a cylinder.

        The right half is the gold, split so the bands' sides and their ends
        each get a square to map onto rather than sharing one tall strip and
        being squashed by it. Both carry engraving, which is the whole point of
        a flourish: at item scale the silhouette says "staff" and the engraving
        is the only thing left to say "and an old and important one".
        """
        pixels = []
        for y in range(16):
            row = []
            for x in range(16):
                if x < 8:
                    # the shaft, brightest a third of the way across
                    t = 0.46 - 0.26 * abs(x - 2.4) / 5.0
                    t += 0.05 * shapes.mottle(x, y, 2.5, 61)
                elif y < 8:
                    # a band's side: gold, edged dark, with three grooves cut
                    # across it and a lozenge raised in the middle
                    u, v = x - 8, y
                    t = 0.97 - 0.26 * abs(u - 2.6) / 5.5
                    if v == 0 or v == 7:
                        t -= 0.45                      # the band's rims
                    if u in (1, 6):
                        t -= 0.30                      # grooves down its length
                    if abs(u - 3.5) + abs(v - 3.5) <= 1.6:
                        t = 1.0                        # the lozenge
                    elif abs(u - 3.5) + abs(v - 3.5) <= 2.6:
                        t -= 0.22                      # and its shadowed border
                else:
                    # a band's end: concentric rings, like a struck coin
                    d = max(abs(x - 11.5), abs(y - 11.5))
                    t = 0.95 - 0.10 * d
                    if d >= 3.5:
                        t -= 0.40                      # the outer rim
                    elif 1.5 <= d < 2.5:
                        t -= 0.28                      # an engraved ring
                row.append(recolor.ramp(palette, min(1.0, max(0.0, t))) + (255,))
            pixels.append(row)
        return pixels

    def _staff_model(self, name, length, default_length):
        """One 3D staff, at one length.

        The geometry is the same at every length and only the display scale
        differs, because a model's elements are confined to -16..32 - three
        blocks - and a twelve-block staff does not fit in that however it is
        drawn. Scaling the transform is the only way to be longer than the box
        the model lives in.

        The rod is built along x and turned 45 degrees about z, so it lies on
        the same diagonal a sword sprite does. That is what lets vanilla's own
        handheld transforms hold it correctly: they were written for a blade
        drawn corner to corner, and a rod on that diagonal is the same shape.
        """
        turn = {"origin": [8, 8, 8], "axis": "z", "angle": 45}

        # The rod runs along x before the turn, so "side" faces are the four
        # that show its length and "end" faces are the two that cap it.
        SIDES = ("north", "south", "up", "down")
        ENDS = ("east", "west")

        def box(frm, to, side_uv, end_uv):
            faces = {}
            for f in SIDES:
                faces[f] = {"uv": list(side_uv), "texture": "#all"}
            for f in ENDS:
                faces[f] = {"uv": list(end_uv), "texture": "#all"}
            return {"from": list(frm), "to": list(to),
                    "rotation": dict(turn), "faces": faces}

        SHAFT = ((0, 0, 8, 16), (0, 0, 8, 8))
        GOLD = ((8, 0, 16, 8), (8, 8, 16, 16))

        def cap(outer, inward):
            """One end's flourish: a nub, a ring, the band, and a ring.

            Four steps rather than one box, because at item scale the outline
            is most of what is read. A plain cuboid band reads as a smudge of
            gold; a stepped one reads as a fitting."""
            d = 1 if inward > 0 else -1
            return [
                # the nub past the very end of the shaft
                box((outer - d * 1.5, 7, 7), (outer, 9, 9), *GOLD)
                if d > 0 else
                box((outer, 7, 7), (outer + 1.5, 9, 9), *GOLD),
                # the outer ring, one narrower than the band
                box(*_span(outer, d, 1.0, 6.5, 9.5), *GOLD),
                # the band itself, the widest part
                box(*_span(outer + d * 1.0, d, 4.0, 6.0, 10.0), *GOLD),
                # the inner ring, stepping back down to the shaft
                box(*_span(outer + d * 5.0, d, 1.0, 6.5, 9.5), *GOLD),
            ]

        scale = float(length) / float(default_length)
        display = {}
        for context, t in HANDHELD_DISPLAY.items():
            display[context] = {
                "rotation": list(t["rotation"]),
                "translation": list(t["translation"]),
                "scale": [round(t["scale"] * scale, 4)] * 3,
            }
        for context, t in FIXED_DISPLAY.items():
            display[context] = {
                "rotation": list(t["rotation"]),
                "translation": list(t["translation"]),
                "scale": [t["scale"]] * 3,
            }

        self.json_file("assets/%s/models/item/%s_%d.json" % (self.modid, name, length), {
            "textures": {"all": self.rid("item/" + name),
                         "particle": self.rid("item/" + name)},
            "elements": [box((-14, 7, 7), (30, 9, 9), *SHAFT)]
                        + cap(-14, +1) + cap(30, -1),
            "display": display,
        })

    def emit_placed_weapon(self, weapon, palette):
        """The weapon standing in the world: a column of blocks, no recipe.

        A block model's elements are confined to -16..32, so a staff twelve
        blocks tall cannot be one block however it is drawn - the same wall the
        item model hits, and the item model gets around it by scaling its
        transform, which a block in the world has no equivalent of. So the
        placed staff is a *column*: one block per metre, three models between
        them, and a `part` property saying which is which.

        It reuses none of the item model, for one unavoidable reason: the block
        atlas stitches `textures/block` and nothing else, so a block model
        pointing at an `item/` texture gets the missing-texture chequer. The
        sheet is therefore written twice, once under each prefix, which is the
        whole cost of the duplication.
        """
        name = weapon["name"]
        placed = "placed_%s" % name
        self.texture("assets/%s/textures/block/%s.png" % (self.modid, placed),
                     self._staff_texture(palette))

        # Upright, so the sides are the four compass faces and the ends are up
        # and down - the opposite of the item model, where the rod lies along x.
        SIDES = ("north", "south", "east", "west")
        ENDS = ("up", "down")
        SHAFT = ((0, 0, 8, 16), (0, 0, 8, 8))
        GOLD = ((8, 0, 16, 8), (8, 8, 16, 16))

        def piece(y0, y1, half, uv):
            """One slice of the staff, centred on the block's axis.

            Everything is written as a height and a half-width because that is
            how the thing is actually shaped - a lathe turning, not a box - and
            because stating it that way keeps every element inside 0..16
            by construction rather than by checking afterwards.
            """
            low, high = 8.0 - half, 8.0 + half
            faces = {}
            for face in SIDES:
                faces[face] = {"uv": list(uv[0]), "texture": "#all"}
            for face in ENDS:
                faces[face] = {"uv": list(uv[1]), "texture": "#all"}
            return {"from": [low, min(y0, y1), low],
                    "to": [high, max(y0, y1), high],
                    "faces": faces}

        # The cap, as four stepped widths. Read bottom-up for the base and
        # top-down for the tip, which is why it is a list of (span, half) and
        # not four calls: the tip is the same shape reflected, and writing it
        # twice by hand is how a mirrored model ends up subtly different.
        CAP = ((2.0, 3.0),      # the nub, past the end
               (1.5, 3.5),      # the outer ring
               (8.5, 4.0),      # the band
               (2.0, 3.5))      # the inner ring
        ROD = 2.0               # the shaft's half-width

        def cap(base, up, scale=1.0):
            """The flourish at one end, laid out from that end inward.

            Returns the elements and the height it reached, so that whatever
            comes next starts exactly where it stopped and no arithmetic has
            to be repeated - repeating it is how the two ends of a mirrored
            model end up not quite meeting.
            """
            out, y = [], base
            for thickness, half in CAP:
                step = thickness * scale
                step = step if up else -step
                out.append(piece(y, y + step, half, GOLD))
                y += step
            return out, y

        def model(part, elements):
            self.json_file("assets/%s/models/block/%s.json"
                           % (self.modid, part),
                           {"textures": {"all": self.rid("block/" + placed),
                                         "particle": self.rid("block/" + placed)},
                            "elements": elements})

        bottom, top = cap(0.0, True)
        model(placed + "_base", bottom + [piece(top, 16.0, ROD, SHAFT)])
        model(placed + "_shaft", [piece(0.0, 16.0, ROD, SHAFT)])
        upper, under = cap(16.0, False)
        model(placed + "_tip", upper + [piece(0.0, under, ROD, SHAFT)])

        # The whole staff squeezed into one block, for the inventory. Without
        # it the creative tab shows the base segment, which on its own is a
        # gold stub and says nothing about what it is part of. Both flourishes
        # have to shrink to fit: at full size they are fourteen units each and
        # would pass straight through one another.
        SQUEEZE = 0.42
        lower, low = cap(0.0, True, SQUEEZE)
        upper, high = cap(16.0, False, SQUEEZE)
        model(placed, lower + upper + [piece(low, high, ROD, SHAFT)])

        self.json_file("assets/%s/blockstates/%s.json" % (self.modid, placed),
                       {"variants": {
                           "part=base": {"model": self.rid("block/%s_base" % placed)},
                           "part=shaft": {"model": self.rid("block/%s_shaft" % placed)},
                           "part=tip": {"model": self.rid("block/%s_tip" % placed)}}})
        self.json_file("assets/%s/items/%s.json" % (self.modid, placed),
                       {"model": {"type": "minecraft:model",
                                  "model": self.rid("block/" + placed)}})

    def emit_scaling_weapon(self, weapon):
        """A weapon drawn in 3D, and drawn differently at every length.

        Two selections, nested. The outer one is on the display context: the
        inventory, the ground and an item frame keep the flat sprite, because a
        staff three times the size of a slot is not an icon. Everything else -
        which is to say, both hands - gets the 3D model.

        The inner one is on the length component itself, which is what makes
        the staff visibly grow. `minecraft:component` is a registered select
        property, so this needs no code at all: the client reads the number off
        the stack the item already carries.
        """
        scaling = weapon["scaling"]
        name = weapon["name"]
        lengths = list(range(scaling["min_length"], scaling["max_length"] + 1))
        for length in lengths:
            self._staff_model(name, length, scaling["length"])

        def model(path):
            return {"type": "minecraft:model", "model": self.rid("item/" + path)}

        self.json_file("assets/%s/items/%s.json" % (self.modid, name), {
            "model": {
                "type": "minecraft:select",
                "property": "minecraft:display_context",
                "cases": [{"when": ["gui", "fixed", "ground"],
                           "model": model(name + "_flat")}],
                "fallback": {
                    "type": "minecraft:select",
                    "property": "minecraft:component",
                    "component": self.rid("length"),
                    "cases": [{"when": length, "model": model("%s_%d" % (name, length))}
                              for length in lengths],
                    # a stack with no length yet - given away by a command, say
                    "fallback": model("%s_%d" % (name, scaling["length"])),
                },
            },
        })

    def _check_vanilla_item(self, item, where, what="names"):
        """Refuse a vanilla item id this version does not have.

        Ids are renamed between versions - a plain chain became an iron one, a
        scute a turtle scute - and a data pack naming a missing one fails
        quietly at load, hours after the mistake. The jar lists every item it
        ships, so ask it. Tags and other mods' ids are not ours to check.
        """
        if item.startswith("#") or not item.startswith("minecraft:"):
            return
        if item[len("minecraft:"):] not in self.assets.items():
            raise EmitError("%s: %s %s, which Minecraft %s does not have"
                            % (where, what, item, self.assets.version))

    def _check_ingredients(self, recipe, where):
        """Every vanilla item a recipe names has to exist."""
        for item in list(recipe.get("key", {}).values()) + recipe.get("ingredients", []):
            self._check_vanilla_item(item, where, "the recipe names")

    def emit_weapon_runtime(self, weapons):
        """The definitions the mod reads at startup, listed by an index.

        Kept apart from the ores' directory because the two are read by
        different code for different reasons, and an index that mixed them
        would have to say which was which anyway.
        """
        for weapon in weapons:
            self.json_file("%s/%s.json" % (WEAPON_DIR, weapon["name"]), weapon)
        self.json_file("%s/index.json" % WEAPON_DIR,
                       {"weapons": [w["name"] for w in weapons]})

    # -- changes to what vanilla already has --------------------------------

    def emit_overrides(self, overrides):
        """Two roads, because the two halves are nothing alike.

        A block's drops are a loot table, and a data pack in the `minecraft`
        namespace simply replaces vanilla's - no code involved. An item's stats
        are components, which no data pack can reach, so those go into the
        runtime directory for the mod to apply as each item is built.
        """
        for override in overrides:
            if override["kind"] == "block":
                self._vanilla_loot(override)

        items = [o for o in overrides if o["kind"] == "item"]
        for override in items:
            self.json_file("%s/%s.json" % (OVERRIDE_DIR,
                                           override["target"].split(":", 1)[1]),
                           override)
        self.json_file("%s/index.json" % OVERRIDE_DIR,
                       {"items": [o["target"].split(":", 1)[1] for o in items]})

    def _vanilla_loot(self, override):
        """Replace a vanilla block's loot table with one that drops differently.

        Written into `data/minecraft/...`, which is the whole trick: a file at
        the path vanilla's own loot table lives at, loaded after it, wins.
        """
        block = override["target"].split(":", 1)[1]
        drops = override["drops"]

        functions = []
        if drops["min"] != drops["max"]:
            functions.append({
                "function": "minecraft:set_count",
                "count": {"type": "minecraft:uniform",
                          "min": float(drops["min"]), "max": float(drops["max"])},
            })
        elif drops["min"] != 1:
            functions.append({"function": "minecraft:set_count",
                              "count": float(drops["min"])})
        if drops["fortune"]:
            functions.append({
                "function": "minecraft:apply_bonus",
                "enchantment": "minecraft:fortune",
                "formula": "minecraft:ore_drops",
            })
        functions.append({"function": "minecraft:explosion_decay"})

        dropped = {"type": "minecraft:item", "name": drops["item"],
                   "functions": functions}
        if drops["silk_touch"]:
            # the block itself when the tool says so, the drops otherwise
            entry = {
                "type": "minecraft:alternatives",
                "children": [
                    {
                        "type": "minecraft:item",
                        "name": override["target"],
                        "conditions": [{
                            "condition": "minecraft:match_tool",
                            "predicate": {"predicates": {
                                "minecraft:enchantments": [{
                                    "enchantments": "minecraft:silk_touch",
                                    "levels": {"min": 1},
                                }]
                            }},
                        }],
                    },
                    dropped,
                ],
            }
        else:
            entry = dropped

        self.json_file("data/minecraft/loot_table/blocks/%s.json" % block, {
            "type": "minecraft:block",
            "random_sequence": "minecraft:blocks/%s" % block,
            "pools": [{"rolls": 1.0, "entries": [entry]}],
        })

    # -- language -----------------------------------------------------------

    def _painted_item(self, item, parent="minecraft:item/generated"):
        """Give an item a texture and the model that shows it.

        A "hand_made" item keeps whatever texture is already on disk; the model
        is still generated, since there is nothing hand-made about it.
        """
        texture = "assets/%s/textures/item/%s.png" % (self.modid, item["id"])
        if item.get("hand_made"):
            self.protect(texture)
        else:
            palette = recolor.parse_palette(item["colors"],
                                            "%s: colors" % item["id"])
            _, _, source = self.assets.item(item["template"])
            self.texture(texture, recolor.recolor_all(source, palette))
        self._item_model(item["id"], parent)

    def emit_electric_eel_rod(self):
        """The rod, in both its states, and the recipe that makes one.

        Two sprites, not one: a fishing rod's look follows whether it is cast,
        and vanilla switches between them on `minecraft:fishing_rod/cast` - a
        select property, not a data component, which is why this writes the
        item definition by hand instead of going through `_item_model`'s
        component swap.
        """
        item = ELECTRIC_EEL_ROD
        name = item["id"]
        palette = recolor.parse_palette(item["colors"], "%s: colors" % name)
        for suffix, template in (("", "fishing_rod"), ("_cast", "fishing_rod_cast")):
            _, _, source = self.assets.item(template)
            # Contrast-preserving, not normalised: five sixths of vanilla's
            # rod sits in the bottom third of the luminance range, so
            # stretching it to fill the palette drops the whole shaft into
            # shadow and leaves a black rod with a bright line. Anchoring to a
            # fixed span puts the wood mid-palette where it can be seen.
            self.texture("assets/%s/textures/item/%s%s.png"
                         % (self.modid, name, suffix),
                         recolor.recolor_terrain(source, palette))
            self.json_file("assets/%s/models/item/%s%s.json"
                           % (self.modid, name, suffix),
                           {"parent": "minecraft:item/handheld_rod",
                            "textures": {"layer0":
                                         self.rid("item/%s%s" % (name, suffix))}})
        self.json_file("assets/%s/items/%s.json" % (self.modid, name), {
            "model": {
                "type": "minecraft:condition",
                "property": "minecraft:fishing_rod/cast",
                "on_false": {"type": "minecraft:model",
                             "model": self.rid("item/" + name)},
                "on_true": {"type": "minecraft:model",
                            "model": self.rid("item/%s_cast" % name)},
            }})

        # Vanilla's own rod pattern with the eel's spine down the shaft, so
        # that the thing that carries the charge is the thing that had it.
        self._recipe(name, {
            "type": "minecraft:crafting_shaped",
            "category": "equipment",
            "key": {"#": "minecraft:stick",
                    "S": self.rid("eel_spine"),
                    "X": "minecraft:string"},
            "pattern": ["  S", " SX", "# X"],
            "result": {"id": self.rid(name)},
        })

        self._upgraded_eel_rod(name)

    def _upgraded_eel_rod(self, base):
        """The eel rod rebuilt in tungsten and titanium - see eel_rod3d.

        One model for cast and uncast alike: vanilla's two sprites differ only
        in whether the line hangs off the tip, and this rod has no drawn line.

        Made from the eel rod, ringed with the two metals: tungsten in the
        corners, titanium at the sides.
        """
        name = eel_rod3d.NAME
        _, _, _, sheet = eel_rod3d.build()
        self.texture("assets/%s/textures/item/%s.png" % (self.modid, name), sheet)
        self.json_file("assets/%s/models/item/%s.json" % (self.modid, name),
                       eel_rod3d.model(self.rid("item/" + name)))
        self.json_file("assets/%s/items/%s.json" % (self.modid, name), {
            "model": {"type": "minecraft:model", "model": self.rid("item/" + name)}})
        self._recipe(name, {
            "type": "minecraft:crafting_shaped",
            "category": "equipment",
            "key": {"T": self.rid("tungsten"),
                    "I": self.rid("titanium"),
                    "R": self.rid(base)},
            "pattern": ["TIT", "IRI", "TIT"],
            "result": {"id": self.rid(name)},
        })

    # -- the turtle-shell ritual --------------------------------------------

    def _shell_mask(self, layer_px, stage, stages, seed):
        """Which pixels of an armour layer have shell on them at this stage.

        Chosen by **rank rather than by threshold**. The obvious way is to keep
        every pixel whose noise value is under some number, and then tune the
        number until the coverage looks right - but it has to be retuned per
        layer, because `humanoid` has 699 opaque pixels and `humanoid_leggings`
        272 and the noise does not know that. Sorting the opaque pixels by
        noise and taking the first third, then two thirds, then all of them
        gives exact coverage on any layer and, more to the point, makes the
        stages **nested**: everything shelled at stage one is still shelled at
        stage two, so shells accumulate rather than move about.

        The noise is coarse - `SHELL_NOISE_SCALE` pixels - for the reason
        2.13 found the hard way with the meat: a period of two or three wraps
        several times across a small texture and what survives is speckle
        rather than structure. A shell is a few big pieces.
        """
        lums = [recolor.luminance(pixel) for row in layer_px for pixel in row
                if pixel[3]]
        lo, span = min(lums), max(max(lums) - min(lums), 1.0)

        ranked = []
        for y, row in enumerate(layer_px):
            for x, pixel in enumerate(row):
                if not pixel[3]:
                    continue
                # Noise alone decides *where* a plate goes, and it knows
                # nothing about the armour it is going onto. Ranked on that by
                # itself, the last quarter of mithril came out clumped on the
                # helmet's face and the middle of the chest - which are the
                # brightest pixels Mojang drew, so the leftover was the
                # highlights, and bright blue blobs on a green field read as
                # holes in the texture rather than as plating not yet finished.
                #
                # So brightness is half the ordering: the shell covers what
                # stands out first and the last mithril showing is down in the
                # shade, where a gap between plates would be. The noise is
                # still what gives them their shape.
                bright = (recolor.luminance(pixel) - lo) / span
                noise = (shapes.mottle(x, y, SHELL_NOISE_SCALE, seed) + 1.0) / 2.0
                ranked.append((SHELL_NOISE_WEIGHT * noise
                               + (1.0 - SHELL_NOISE_WEIGHT) * (1.0 - bright),
                               x, y))
        ranked.sort()
        # Deliberately `stages + 1`, so the last stage covers three quarters
        # and not all of it. Drawn to full coverage, the third shell looks
        # exactly like the finished armour - which is wrong twice over: it
        # promises the ritual is over when the glue has not gone on yet, and
        # it makes the five minutes invisible. A quarter of the mithril still
        # showing through at the seams is what the glue then closes.
        keep = len(ranked) * stage // (stages + 1)
        return set((x, y) for (_, x, y) in ranked[:keep])

    def _shell_layer(self, layer, material, base_palette, shell_palette,
                     stage, stages, seed):
        """One armour layer with shell plates laid over part of it.

        Two recolours of the *same* vanilla layer, picked between by the mask,
        which is what keeps Mojang's shading. Painting the plates a flat colour
        would read as a sticker: an armour layer carries all of its form in its
        own light and shade, and a plate has to inherit that or the shoulder
        stops being a shoulder wherever the plate covers it.
        """
        _, _, px = self.assets.equipment_layer(layer, material)
        metal = recolor.recolor_all(px, base_palette)
        plate = recolor.recolor_all(px, shell_palette)
        mask = self._shell_mask(px, stage, stages, seed)
        height, width = len(px), len(px[0])

        out = []
        for y in range(height):
            line = []
            for x in range(width):
                if not px[y][x][3] or (x, y) not in mask:
                    line.append(metal[y][x])
                    continue
                r, g, b, a = plate[y][x]
                # The edge where a plate laps onto the metal. Without it the
                # shell is a colour change rather than an object lying on top
                # of something, which is the whole of what this has to show.
                on_edge = False
                for (dx, dy) in ((-1, 0), (1, 0), (0, -1), (0, 1)):
                    nx, ny = x + dx, y + dy
                    if not (0 <= nx < width and 0 <= ny < height):
                        continue
                    if px[ny][nx][3] and (nx, ny) not in mask:
                        on_edge = True
                        break
                if on_edge:
                    r, g, b = (int(v * SHELL_EDGE) for v in (r, g, b))
                line.append((r, g, b, a))
            out.append(line)
        return out

    def emit_turtle_shelling(self, ores):
        """The part-shelled looks an armour piece wears part way through the ritual.

        Three of them, and they are equipment **assets** rather than items. A
        worn look is chosen by the `asset_id` inside the
        `minecraft:equippable` component, which is per *stack* -
        `HumanoidArmorLayer` reads `itemStack.get(DataComponents.EQUIPPABLE)`
        and nothing else - so the ritual advances the look by rewriting one
        component and the client picks it up off the sync it already does.
        That is the bargain the Jingu Bang's attributes make (2.8): put it in a
        component and nothing else has to know the item is unusual.

        Which is why there are no intermediate items here. Three stages times
        four slots is twelve items to register, name, keep out of the creative
        tab and keep out of every recipe, and all twelve would be the same four
        items wearing a different coat.
        """
        by_name = dict((ore["name"], ore) for ore in ores)
        base = by_name.get(SHELL_BASE)
        result = by_name.get(SHELL_RESULT)
        if base is None or result is None:
            # The ritual is Java but its art is not, and a half-generated one
            # would show up as a missing texture in play rather than here.
            raise EmitError(
                "the turtle ritual needs both %r and %r in oredefs/"
                % (SHELL_BASE, SHELL_RESULT))

        material = vanilla.ARMOR_LAYER_MATERIAL[base["textures"]["armor_template"]]
        finished = vanilla.ARMOR_LAYER_MATERIAL[result["textures"]["armor_template"]]
        if material != finished:
            # The stages are drawn onto the base's layer, so a result drawn
            # onto a different one would change shape at the last step.
            raise EmitError(
                "%r and %r must share an armor_template: the shelling stages "
                "are drawn onto the first and the finished armour onto the "
                "second, so they have to be the same shape (%r vs %r)"
                % (SHELL_BASE, SHELL_RESULT, material, finished))

        root = "assets/%s" % self.modid
        for stage in range(1, SHELL_STAGES + 1):
            name = "%s_shelling_%d" % (SHELL_RESULT, stage)
            for layer in ("humanoid", "humanoid_leggings"):
                self.texture(
                    "%s/textures/entity/equipment/%s/%s.png" % (root, layer, name),
                    self._shell_layer(layer, material, base["palette"],
                                      result["palette"], stage, SHELL_STAGES,
                                      SHELL_SEED))
            self.json_file("%s/equipment/%s.json" % (root, name), {
                "layers": {
                    "humanoid": [{"texture": self.rid(name)}],
                    "humanoid_leggings": [{"texture": self.rid(name)}],
                }
            })

        # The mod reads this rather than being told the ids in Java, so that
        # renaming either material, or changing how many shells it takes, is
        # one edit here and none there. Same bargain as the ability catalog.
        self.json_file("%s/index.json" % SHELL_RUNTIME_DIR, {
            "base": SHELL_BASE,
            "result": SHELL_RESULT,
            "shells": SHELL_STAGES,
            "shell_item": self.rid(SHELL_ITEM),
            "glue_item": self.rid("acid_glue"),
            "bonding_ticks": SHELL_BONDING_TICKS,
            "stage_assets": ["%s_shelling_%d" % (SHELL_RESULT, n)
                             for n in range(1, SHELL_STAGES + 1)],
        })

    # -- the boomerang, in three dimensions ---------------------------------

    def _boomerang_sheet(self, palette, handle_palette):
        """The sheet a 3D boomerang's faces are cut from.

        The staff gets away with reusing its own 16x16 sprite, picking a UV
        rect out of the left half for the shaft and the right half for the
        gold. A boomerang's sprite cannot do that: it is a thin crescent on a
        diagonal, so nearly every rectangle inside it is mostly transparent and
        a face cut from one comes out with holes in it.

        So this is a sheet rather than a sprite - two horizontal bands, metal
        over wood, each shaded top to bottom so that a face takes its light
        from the texture rather than from a renderer. Any rectangle inside a
        band is that material, which is the property the sprite lacked.
        """
        pixels = []
        for y in range(16):
            band = palette if y < 8 else handle_palette
            # Bright at the top of each band and falling away down it, so a
            # face reads as lit from above wherever in the band it was cut.
            local = (y % 8) / 7.0
            tone = 0.88 - 0.52 * local
            row = []
            for x in range(16):
                # A little along the length as well, or a four-pixel-wide end
                # cap is one flat colour and the cuboid loses its corner.
                shade = min(1.0, max(0.0, tone + 0.05 * math.sin(x * 0.9)))
                row.append(recolor.ramp(band, shade) + (255,))
            pixels.append(row)
        return pixels

    def _boomerang_model(self, name):
        """Two arms and a bound grip, as cuboids in the horizontal plane.

        **Why it lies flat.** A thrown boomerang spins about the axis through
        its own middle, and the only way that reads at item scale is for the
        thing to be flat and to turn like a frisbee - which the renderer does
        by spinning it about y. Standing it up instead would mean picking a
        world direction for its plane and being edge-on to it from half the
        angles you might watch a throw from.

        **Why three cuboids.** A model element may carry exactly one rotation,
        about one axis, at one of five fixed angles - so a smooth arc is not
        available however it is written. Three boxes with the outer two turned
        22.5 degrees is a shallow V of 135, which is about what a boomerang is
        and is as close to the sprite's crescent as the format allows.

        The middle box takes the wood band, so the grip the sprite has (2.20)
        survives into the model rather than being a thing only the flat version
        knows about.
        """
        SIDES = ("north", "south", "east", "west")
        METAL = ((0, 0, 16, 8), (0, 0, 4, 8))
        WOOD = ((0, 8, 16, 16), (0, 8, 4, 16))

        def box(frm, to, uv, turn=None):
            side_uv, end_uv = uv
            faces = {}
            for face in SIDES:
                faces[face] = {"uv": list(side_uv), "texture": "#all"}
            for face in ("up", "down"):
                faces[face] = {"uv": list(side_uv), "texture": "#all"}
            for face in ("east", "west"):
                faces[face] = {"uv": list(end_uv), "texture": "#all"}
            element = {"from": list(frm), "to": list(to), "faces": faces}
            if turn is not None:
                element["rotation"] = turn
            return element

        # Two units thick, centred on the middle of the model box, so the spin
        # the renderer applies about y turns it about its own middle.
        elements = [
            box((0, 7, 7), (6, 9, 9), METAL,
                {"angle": 22.5, "axis": "y", "origin": [6, 8, 8]}),
            box((6, 7, 7), (10, 9, 9), WOOD),
            box((10, 7, 7), (16, 9, 9), METAL,
                {"angle": -22.5, "axis": "y", "origin": [10, 8, 8]}),
        ]

        display = {}
        for context, t in HANDHELD_DISPLAY.items():
            display[context] = {"rotation": list(t["rotation"]),
                                "translation": list(t["translation"]),
                                "scale": [t["scale"]] * 3}
        display["ground"] = {"rotation": list(BOOMERANG_GROUND["rotation"]),
                             "translation": list(BOOMERANG_GROUND["translation"]),
                             "scale": [BOOMERANG_GROUND["scale"]] * 3}

        # The slot gets the model too. It was a `display_context` select at
        # first, keeping the flat sprite for `gui` on the argument the trident
        # makes (2.3) - that seven flat tools and one small 3D one is a hotbar
        # that looks like a mistake. The difference is that a trident in a slot
        # is a grey smear and a boomerang is not: it is a compact shape that
        # survives being small, and the select was costing an inventory icon
        # that did not match the thing being thrown. So there is one model now
        # and the select is gone.
        display["gui"] = {"rotation": list(BOOMERANG_GUI["rotation"]),
                          "translation": list(BOOMERANG_GUI["translation"]),
                          "scale": [BOOMERANG_GUI["scale"]] * 3}
        display["fixed"] = dict(display["gui"])
        display["head"] = {"rotation": [0, 0, 0], "translation": [0, 13, 7],
                           "scale": [1.0, 1.0, 1.0]}

        item = "%s_boomerang" % name
        self.json_file("assets/%s/models/item/%s.json" % (self.modid, item), {
            "textures": {"all": self.rid("item/%s_sheet" % item),
                         "particle": self.rid("item/" + item)},
            "elements": elements,
            "display": display,
        })
        self.json_file("assets/%s/items/%s.json" % (self.modid, item), {
            "model": {"type": "minecraft:model",
                      "model": self.rid("item/" + item)}})

    def emit_survey_staff(self):
        """The blue stick that verifies ore generation from inside the game."""
        self._painted_item(SURVEY_STAFF, "minecraft:item/handheld")

    # -- the Deep Sea Key ---------------------------------------------------

    def emit_extra_items(self):
        """The key, its guardian-drop ingredient, and how both are obtained."""
        for item in EXTRA_ITEMS:
            self._painted_item(item)

        # seven gold blocks around a heart of the sea, under the eye
        self._recipe("deep_sea_key", {
            "type": "minecraft:crafting_shaped",
            "category": "misc",
            "key": {
                "G": "minecraft:gold_block",
                "E": self.rid("elder_guardian_eye"),
                "H": "minecraft:heart_of_the_sea",
            },
            "pattern": ["GEG", "GHG", "GGG"],
            "result": {"id": self.rid("deep_sea_key")},
        })

        # EPE / EIE / ECE. An observer to watch the ground, an eye of ender
        # to find it through the dark, copper for the dial and redstone to
        # carry the reading.
        self._recipe("depth_meter", {
            "type": "minecraft:crafting_shaped",
            "category": "misc",
            "key": {
                "E": "minecraft:redstone_block",
                "P": "minecraft:ender_eye",
                "I": "minecraft:observer",
                "C": "minecraft:copper_ingot",
            },
            "pattern": ["EPE", "EIE", "ECE"],
            "result": {"id": self.rid("depth_meter")},
        })

        # Slime for the stick, a jellyfish's venom sac for the bite. Shapeless
        # because there is no arrangement of two ingredients worth insisting
        # on, and the same call the alloy recipes make.
        self._recipe("acid_glue", {
            "type": "minecraft:crafting_shapeless",
            "category": "misc",
            "ingredients": ["minecraft:slime_ball", self.rid("venom_sac")],
            "result": {"id": self.rid("acid_glue")},
        })

        # A global loot modifier adds the eye on top of whatever the elder
        # guardian already dropped, so vanilla's table stays untouched and
        # other mods that touch it still work.
        self.json_file("data/%s/loot_modifiers/elder_guardian_eye.json" % self.modid, {
            "type": self.rid("add_item"),
            "conditions": [
                {"condition": "forge:loot_table_id",
                 "loot_table_id": ELDER_GUARDIAN_LOOT_TABLE},
                {"condition": "minecraft:random_chance",
                 "chance": ELDER_GUARDIAN_EYE_CHANCE},
            ],
            "item": self.rid("elder_guardian_eye"),
        })
        # modifiers only run if they are listed here, and "replace" stays false
        # so this list layers onto every other mod's rather than clearing it
        self.json_file("data/forge/loot_modifiers/global_loot_modifiers.json", {
            "replace": False,
            "entries": [self.rid("elder_guardian_eye")],
        })

    def emit_deep_sea(self):
        """The dimension the key opens: bedrock floor, water to the sky."""
        # No "attributes" block: leaving it out means the deep ocean biome's own
        # fog, sky and water colours come through unmodified, which is what an
        # ocean should look like anyway.
        self.json_file("data/%s/dimension_type/%s.json" % (self.modid, DEEP_SEA), {
            "ambient_light": 0.0,
            "coordinate_scale": 1.0,
            "default_clock": "minecraft:overworld",
            "has_ceiling": False,
            "has_ender_dragon_fight": False,
            "has_fixed_time": False,
            "has_skylight": True,
            "height": DEEP_SEA_HEIGHT,
            "infiniburn": "#minecraft:infiniburn_overworld",
            "logical_height": DEEP_SEA_HEIGHT,
            "min_y": DEEP_SEA_MIN_Y,
            "monster_spawn_block_light_limit": 0,
            "monster_spawn_light_level": {
                "type": "minecraft:uniform",
                "min_inclusive": 0,
                "max_inclusive": 7,
            },
            "skybox": "overworld",
            # a normal day/night cycle, same as the overworld's
            "timelines": "#minecraft:in_overworld",
        })

        # The terrain is hand-written rather than generated: "settings" is the
        # id of data/hillysillymod/worldgen/noise_settings/deep_sea.json, which
        # this file must not touch, and the density functions it references
        # live under worldgen/density_function/deep_sea.
        # Every biome the dimension is made of, as one tag. An overworld ore
        # with "deep_sea": true is offered to this rather than to each biome by
        # name, so adding a sixth biome later does not mean editing every ore.
        self.json_file("data/%s/tags/worldgen/biome/is_deep_sea.json" % self.modid, {
            "replace": False,
            "values": sorted({entry["biome"] for entry in DEEP_SEA_CLIMATE}),
        })

        # The basin alone, and the part of the basin that has anything living
        # in it. See DEEP_OCEAN_BIOMES for why these are two tags.
        self.json_file("data/%s/tags/worldgen/biome/is_deep_ocean.json" % self.modid, {
            "replace": False,
            "values": sorted(DEEP_OCEAN_BIOMES),
        })
        self.json_file("data/%s/tags/worldgen/biome/deep_ocean_wildlife.json"
                       % self.modid, {
            "replace": False,
            "values": sorted(DEEP_OCEAN_WILDLIFE),
        })

        self.json_file("data/%s/dimension/%s.json" % (self.modid, DEEP_SEA), {
            "type": self.rid(DEEP_SEA),
            "generator": {
                "type": "minecraft:noise",
                "settings": self.rid(DEEP_SEA),
                "biome_source": {
                    "type": "minecraft:multi_noise",
                    "biomes": [_climate(entry) for entry in DEEP_SEA_CLIMATE],
                },
            },
        })

    # The coral reef's two hiding animals. Each is a block and an entity at
    # once - see the `reef` package - so each needs both sets of resources: a
    # block model and a block loot table, plus an entity texture and an entity
    # loot table. The behaviour is Java; everything here is what it looks like.
    REEF = (
        {"id": "starfish", "display_name": "Starfish",
         "colors": {"highlight": "#ff9a52", "base": "#d1552a", "shadow": "#7a2a13"},
         "arms": 5},
        {"id": "clam", "display_name": "Clam",
         "colors": {"highlight": "#f6ead2", "base": "#cfb894", "shadow": "#7d6b4f"},
         "arms": 0},
    )

    def emit_reef(self):
        for animal in self.REEF:
            name = animal["id"]
            palette = animal["colors"]

            # Flat to the floor, and see-through around the shape, so the
            # silhouette is the animal rather than a tile.
            self.texture("assets/%s/textures/block/%s.png" % (self.modid, name),
                         _reef_tile(palette, animal["arms"]))
            self.texture("assets/%s/textures/entity/%s.png" % (self.modid, name),
                         _reef_skin(palette))

            self.json_file("assets/%s/blockstates/%s.json" % (self.modid, name),
                           {"variants": {"": {"model": self.rid("block/" + name)}}})
            # One quad a hair above the floor. A cube would be a rock; a flat
            # plate reads as something lying on the sand.
            self.json_file("assets/%s/models/block/%s.json" % (self.modid, name), {
                "render_type": "minecraft:cutout",
                "textures": {"particle": self.rid("block/" + name),
                             "top": self.rid("block/" + name)},
                "elements": [{
                    "from": [2, 0.25, 2],
                    "to": [14, 0.25, 14],
                    "faces": {
                        "up": {"texture": "#top", "uv": [0, 0, 16, 16]},
                        "down": {"texture": "#top", "uv": [0, 0, 16, 16]},
                    },
                }],
            })
            self.json_file("assets/%s/models/item/%s.json" % (self.modid, name),
                           {"parent": "minecraft:item/generated",
                            "textures": {"layer0": self.rid("block/" + name)}})
            # the flat sprite, not the block model: the block is a single
            # horizontal quad and would be invisible edge-on in a hotbar
            self.json_file("assets/%s/items/%s.json" % (self.modid, name),
                           {"model": {"type": "minecraft:model",
                                      "model": self.rid("item/" + name)}})

            # Broken as a block, it is just picked back up.
            self.json_file("data/%s/loot_table/blocks/%s.json" % (self.modid, name), {
                "type": "minecraft:block",
                "random_sequence": "%s:blocks/%s" % (self.modid, name),
                "pools": [{
                    "rolls": 1.0,
                    "conditions": [{"condition": "minecraft:survives_explosion"}],
                    "entries": [{"type": "minecraft:item", "name": self.rid(name)}],
                }],
            })

        # Killed as an animal, a starfish is still a starfish; a clam is worth
        # more than one, which is the only reason to disturb the reef at all.
        self.json_file("data/%s/loot_table/entities/starfish.json" % self.modid, {
            "type": "minecraft:entity",
            "random_sequence": "%s:entities/starfish" % self.modid,
            "pools": [{
                "rolls": 1.0,
                "entries": [{"type": "minecraft:item", "name": self.rid("starfish")}],
            }],
        })
        self.json_file("data/%s/loot_table/entities/clam.json" % self.modid, {
            "type": "minecraft:entity",
            "random_sequence": "%s:entities/clam" % self.modid,
            "pools": [{
                "rolls": {"type": "minecraft:uniform", "min": 1.0, "max": 2.0},
                "entries": [{
                    "type": "minecraft:item",
                    "name": self.rid("pearl"),
                    "functions": [{
                        "function": "minecraft:enchanted_count_increase",
                        "enchantment": "minecraft:looting",
                        "count": {"type": "minecraft:uniform", "min": 0.0, "max": 1.0},
                    }],
                }],
            }],
        })

    # -- the deep ocean -----------------------------------------------------

    def emit_deep_ocean(self):
        """Everything the deep ocean needs drawn, derived or written down.

        Not the terrain, the biomes or the features: those are hand-written
        JSON under the mod resources, for the reason the shallow ocean is -
        a biome is a hundred lines of worldgen that nothing here would
        usefully generate. What this writes is the half that is mechanical:
        block and item sprites, the seven mob skins, their eggs and their loot
        tables, and the one recipe.
        """
        for block in DEEP_BLOCKS:
            self._deep_block(block)
        for fluid in DEEP_FLUIDS:
            self._deep_fluid(fluid)
        for item in DEEP_ITEMS:
            self._painted_item(item)
        for mob in DEEP_MOBS:
            self._deep_mob(mob)

        # Four fragments, one soul. Shapeless, because four of the same thing
        # has no arrangement worth insisting on.
        self._recipe("soul", {
            "type": "minecraft:crafting_shapeless",
            "category": "misc",
            "ingredients": [self.rid("soul_fragment")] * FRAGMENTS_PER_SOUL,
            "result": {"id": self.rid("soul")},
        })

    def emit_abyss_totem(self, ores):
        """The totem's sprite, model and recipe.

        Only the gold is recoloured, through a mask the way a bucket's fluid
        is: vanilla's totem is seven shades of gold and two of emerald, and
        the emerald eyes are what make it a face rather than a lump of metal.
        """
        item = ABYSS_TOTEM
        material = next((ore for ore in ores if ore["name"] == item["material"]),
                        None)
        if material is None:
            raise EmitError("%s: no ore called %r to take its colours from"
                            % (item["id"], item["material"]))
        _, _, source = self.assets.item(item["template"])

        def is_gold(px):
            hue = colorsys.rgb_to_hsv(px[0] / 255.0, px[1] / 255.0,
                                      px[2] / 255.0)[0] * 360.0
            return not item["keep_hue_from"] <= hue <= item["keep_hue_to"]

        mask = set((x, y)
                   for y, row in enumerate(source)
                   for x, px in enumerate(row)
                   if px[3] > 0 and is_gold(px))
        self.texture("assets/%s/textures/item/%s.png" % (self.modid, item["id"]),
                     recolor.recolor(source, mask, material["palette"]))
        self._item_model(item["id"])

        # The gems in the corners, the tortoise's shell above and below, a
        # soul either side, and the totem held in the middle of it all.
        self._recipe(item["id"], {
            "type": "minecraft:crafting_shaped",
            "category": "misc",
            "pattern": [
                "GSG",
                "OTO",
                "GSG",
            ],
            "key": {
                "G": self.rid(item["material"]),
                "S": self.rid("ancient_scute"),
                "O": self.rid("soul"),
                "T": "minecraft:totem_of_undying",
            },
            "result": {"id": self.rid(item["id"])},
        })

    def emit_plate_armor(self):
        """Tungsten-titanium plate: its worn sheet, its shape, its icons.

        The worn look is an equipment asset like any ore's, but the sheet it
        points at is not laid out like vanilla's - it is painted for the boxes
        plate_armor builds, and the mod builds the model from the shape file
        written beside it. Both layers point at the same sheet: the one layout
        covers every piece, leggings included.

        The helmet's slits and the disc in the chest glow: they are painted a
        second time onto a sheet that is clear everywhere else, which the mod
        draws over the armour at full brightness (PlateArmorGlow).

        In the inventory each piece is its worn self, as an item model built
        from the same boxes and reading the same sheet - see _plate_item.

        Every piece has a recipe, each built on the tungsten piece it
        replaces. What mends the set is either metal, through a tag of its own.
        """
        slots, width, height = plate_armor.build()
        try:
            plate_armor.check(slots, width, height)
        except plate_armor.PlateArmorError as exc:
            raise EmitError(str(exc))
        name = plate_armor.SET
        root = "assets/%s" % self.modid
        sheet, glow = plate_armor.paint(slots, width, height)
        for layer in ("humanoid", "humanoid_leggings"):
            self.texture("%s/textures/entity/equipment/%s/%s.png" % (root, layer, name), sheet)
        self.texture("%s/textures/entity/%s_glow.png" % (root, name), glow)
        # An item model can only read textures in the block atlas, which the
        # equipment sheets are not, so the item gets its own copy.
        self.texture("%s/textures/item/%s_worn.png" % (root, name), sheet)
        self.json_file("%s/equipment/%s.json" % (root, name), {
            "layers": {
                "humanoid": [{"texture": self.rid(name)}],
                "humanoid_leggings": [{"texture": self.rid(name)}],
            }
        })
        self.json_file("%s/armor_models/%s.json" % (root, name),
                       plate_armor.to_json(slots, width, height))
        for kind, slot in (("helmet", "head"), ("chestplate", "chest"),
                           ("leggings", "legs"), ("boots", "feet")):
            self._plate_item("%s_%s" % (name, kind), slots[slot], width, height)
        self.json_file("data/%s/tags/item/%s_repair.json" % (self.modid, name),
                       {"values": [self.rid(metal) for metal in plate_armor.METALS]})

        # The chestplate: a tungsten chestplate rebuilt round a nether star
        # reactor, with alloy either side, motors at its feet and coolant on
        # top.
        self._recipe("%s_chestplate" % name, {
            "type": "minecraft:crafting_shaped",
            "category": "equipment",
            "key": {"K": self.rid(alloy.COOLANT["id"]),
                    "A": self.rid(alloy.ALLOY["id"]),
                    "R": self.rid(alloy.REACTOR["id"]),
                    "M": self.rid(alloy.MOTOR["id"]),
                    "T": self.rid("tungsten_chestplate")},
            "pattern": [" K ", "ARA", "MTM"],
            "result": {"id": self.rid("%s_chestplate" % name)},
        })

        # The helmet: a tungsten helmet with ender goggles over its face,
        # coolant either side and circuits beneath.
        self._recipe("%s_helmet" % name, {
            "type": "minecraft:crafting_shaped",
            "category": "equipment",
            "key": {"G": self.rid(alloy.GOGGLES["id"]),
                    "K": self.rid(alloy.COOLANT["id"]),
                    "H": self.rid("tungsten_helmet"),
                    "C": self.rid(alloy.CIRCUIT["id"])},
            "pattern": [" G ", "KHK", "C C"],
            "result": {"id": self.rid("%s_helmet" % name)},
        })

        # The boots: tungsten boots walked through fire - magma either side,
        # scoria above, crying obsidian at the corners beneath.
        self._recipe("%s_boots" % name, {
            "type": "minecraft:crafting_shaped",
            "category": "equipment",
            "key": {"S": self.rid("scoria"),
                    "M": "minecraft:magma_block",
                    "B": self.rid("tungsten_boots"),
                    "C": "minecraft:crying_obsidian"},
            "pattern": ["S S", "MBM", "C C"],
            "result": {"id": self.rid("%s_boots" % name)},
        })

        # The leggings: tungsten leggings with a motor at each hip, knee and
        # ankle - three down either leg.
        self._recipe("%s_leggings" % name, {
            "type": "minecraft:crafting_shaped",
            "category": "equipment",
            "key": {"M": self.rid(alloy.MOTOR["id"]),
                    "L": self.rid("tungsten_leggings")},
            "pattern": ["M M", "MLM", "M M"],
            "result": {"id": self.rid("%s_leggings" % name)},
        })

    def _plate_item(self, item, parts, width, height):
        """One piece as a 3D item model, centred, and sized to fill a slot.

        Every view scales off how big the piece is, so a helmet and a
        chestplate - a third again as wide - both fill the slot rather than
        the chestplate spilling out of it.
        """
        try:
            elements = plate_armor.item_elements(parts, width, height)
        except plate_armor.PlateArmorError as exc:
            raise EmitError("%s: %s" % (item, exc))
        lo = [min(e["from"][k] for e in elements) for k in range(3)]
        hi = [max(e["to"][k] for e in elements) for k in range(3)]
        plate_armor.offset_elements(
            elements, [8.0 - (lo[k] + hi[k]) / 2.0 for k in range(3)])
        for e in elements:
            if min(e["from"]) < -16 or max(e["to"]) > 32:
                raise EmitError("%s: a box lands outside an item model's -16..32" % item)
        fit = 16.0 / max(hi[k] - lo[k] for k in range(3))

        def view(rotation, translation, scale):
            return {"rotation": rotation, "translation": translation,
                    "scale": [round(scale * fit, 4)] * 3}

        self.json_file("assets/%s/models/item/%s.json" % (self.modid, item), {
            "textures": {"sheet": self.rid("item/%s_worn" % plate_armor.SET),
                         "particle": self.rid("item/%s_worn" % plate_armor.SET)},
            "elements": elements,
            # Turned to show the front - it faces north, the way the wearer
            # does - with a little of one side and the top.
            "display": {
                "gui": view([22, 200, 0], [0, 0, 0], 0.72),
                "ground": view([0, 180, 0], [0, 2, 0], 0.3),
                "fixed": view([0, 180, 0], [0, 0, 0], 0.7),
                "thirdperson_righthand": view([75, 225, 0], [0, 2.5, 0], 0.4),
                "thirdperson_lefthand": view([75, 225, 0], [0, 2.5, 0], 0.4),
                "firstperson_righthand": view([0, 225, 0], [0, 2, 0], 0.45),
                "firstperson_lefthand": view([0, 225, 0], [0, 2, 0], 0.45),
            },
        })
        self.json_file("assets/%s/items/%s.json" % (self.modid, item), {
            "model": {"type": "minecraft:model", "model": self.rid("item/" + item)}})

    def emit_assassin_cloak(self):
        """The Assassin's Cloak (assassin/AssassinContent.java): an iron
        helmet's stats with a hood's look - the icon, and the worn sheet the
        equipment asset points at. See orekit/assassin.py."""
        root = "assets/%s" % self.modid
        self.texture("%s/textures/item/%s.png" % (root, assassin.ID), assassin.icon())
        self._item_model(assassin.ID)
        self.texture("%s/textures/entity/equipment/humanoid/%s.png" % (root, assassin.ID),
                     assassin.worn())
        self.json_file("%s/equipment/%s.json" % (root, assassin.ID), {
            "layers": {"humanoid": [{"texture": self.rid(assassin.ID)}]}
        })

    def emit_alloy(self):
        """Tungsten-titanium alloy, the silver circuit, the nether star
        reactor, the motor, the typhoon coolant and the ender goggles: their
        sprites and the recipes that chain them together."""
        for item in alloy.ITEMS:
            self.texture("assets/%s/textures/item/%s.png" % (self.modid, item["id"]),
                         alloy.texture(item, self.assets))
            self._item_model(item["id"])

        # Three of each metal and three ancient debris, in any arrangement,
        # for one weak ingot: nine things in, one out, the price of a block.
        self._recipe(alloy.WEAK["id"], {
            "type": "minecraft:crafting_shapeless",
            "category": "misc",
            "ingredients": [self.rid("tungsten")] * 3 + [self.rid("titanium")] * 3
                           + ["minecraft:ancient_debris"] * 3,
            "result": {"id": self.rid(alloy.WEAK["id"])},
        })

        # Tempered against an iron block on a smithing table. No template:
        # the recipe format lets it go without one.
        self._recipe(alloy.ALLOY["id"], {
            "type": "minecraft:smithing_transform",
            "base": self.rid(alloy.WEAK["id"]),
            "addition": "minecraft:iron_block",
            "result": {"id": self.rid(alloy.ALLOY["id"])},
        })

        # Gold-titanium: a titanium ingot with gold worked into it on a
        # smithing table, no template, the same way as the alloy above.
        self._recipe(alloy.GOLD_TITANIUM["id"], {
            "type": "minecraft:smithing_transform",
            "base": self.rid("titanium"),
            "addition": "minecraft:gold_ingot",
            "result": {"id": self.rid(alloy.GOLD_TITANIUM["id"])},
        })

        # The circuit, laid out as it is drawn: torches either side of the
        # copper along the top, the silver across the middle, wood beneath.
        self._recipe(alloy.CIRCUIT["id"], {
            "type": "minecraft:crafting_shaped",
            "category": "misc",
            "key": {"R": "minecraft:redstone_torch",
                    "C": "minecraft:copper_ingot",
                    "S": self.rid("sunken_silver"),
                    "W": "#minecraft:planks"},
            "pattern": ["RCR", "SSS", "WWW"],
            "result": {"id": self.rid(alloy.CIRCUIT["id"])},
        })

        # The star in the middle, alloy on its four sides, circuits in the corners.
        self._recipe(alloy.REACTOR["id"], {
            "type": "minecraft:crafting_shaped",
            "category": "misc",
            "key": {"N": "minecraft:nether_star",
                    "A": self.rid(alloy.ALLOY["id"]),
                    "C": self.rid(alloy.CIRCUIT["id"])},
            "pattern": ["CAC", "ANA", "CAC"],
            "result": {"id": self.rid(alloy.REACTOR["id"])},
        })

        # A redstone block between two sticky pistons, cased in silver.
        self._recipe(alloy.MOTOR["id"], {
            "type": "minecraft:crafting_shaped",
            "category": "misc",
            "key": {"S": self.rid("sunken_silver"),
                    "P": "minecraft:sticky_piston",
                    "R": "minecraft:redstone_block"},
            "pattern": ["SPS", "SRS", "SPS"],
            "result": {"id": self.rid(alloy.MOTOR["id"])},
        })

        # Three typhoon rods down the middle, copper either side.
        self._recipe(alloy.COOLANT["id"], {
            "type": "minecraft:crafting_shaped",
            "category": "misc",
            "key": {"C": "minecraft:copper_ingot",
                    "T": self.rid("typhoon_rod")},
            "pattern": ["CTC", "CTC", "CTC"],
            "result": {"id": self.rid(alloy.COOLANT["id"])},
        })

        # Goggles, as the grid draws them: the strap across the top, the two
        # eyes either side of the bridge, the frame's lower rim beneath.
        self._recipe(alloy.GOGGLES["id"], {
            "type": "minecraft:crafting_shaped",
            "category": "misc",
            "key": {"N": self.rid("enderite"),
                    "E": "minecraft:ender_eye"},
            "pattern": ["NNN", "ENE", "NNN"],
            "result": {"id": self.rid(alloy.GOGGLES["id"])},
        })

    def _deep_block(self, block):
        """One of the two blocks that carry behaviour: sprite, models, loot."""
        palette = recolor.parse_palette(block["colors"],
                                        "%s: colors" % block["id"])
        source = vanilla.TERRAIN_TEMPLATES[block["template"]]
        width, height, pixels = self.assets.block(source)
        self.texture("assets/%s/textures/block/%s.png" % (self.modid, block["id"]),
                     recolor.recolor_terrain(pixels, palette,
                                             block.get("contrast", 1.0)))
        if block.get("animated"):
            # The frame list is vanilla's own and has nothing in it worth
            # changing - the recolour did not alter the number of frames or
            # how long each one is shown.
            self.write("assets/%s/textures/block/%s.png.mcmeta"
                       % (self.modid, block["id"]),
                       self.assets.raw("block/%s.png.mcmeta" % source))
        self._block_model(block["id"])
        self._simple_loot(block["id"])

    def _deep_fluid(self, fluid):
        """A fluid's two sheets, its blockstate and its deliberately empty model.

        A fluid is drawn by the fluid renderer off the two textures its
        `FluidType` names, not by a block model at all. The `LiquidBlock` that
        holds it is still a block though, and a block with no blockstate file
        is a missing-model complaint in the log on every load - so the
        blockstate points at a model that says nothing, which is exactly what
        vanilla ships for water and lava.
        """
        palette = recolor.parse_palette(fluid["colors"],
                                        "%s: colors" % fluid["id"])
        contrast = fluid.get("contrast", 1.0)

        for suffix, key in (("still", "still_template"), ("flow", "flow_template")):
            source = vanilla.TERRAIN_TEMPLATES[fluid[key]]
            width, height, pixels = self.assets.block(source)
            name = "%s_%s" % (fluid["id"], suffix)
            self.texture("assets/%s/textures/block/%s.png" % (self.modid, name),
                         recolor.recolor_terrain(pixels, palette, contrast))
            # Both sheets are animations, and the recolour changed neither how
            # many frames there are nor how long each is held.
            self.write("assets/%s/textures/block/%s.png.mcmeta"
                       % (self.modid, name),
                       self.assets.raw("block/%s.png.mcmeta" % source))

        self.json_file("assets/%s/blockstates/%s.json"
                       % (self.modid, fluid["id"]),
                       {"variants": {"": {
                           "model": "%s:block/%s" % (self.modid, fluid["id"])}}})
        # Not empty, whatever "a fluid has no model" suggests: vanilla's own
        # lava.json names a particle sprite and nothing else, and that sprite
        # is what the game splashes and drips with.
        self.json_file("assets/%s/models/block/%s.json"
                       % (self.modid, fluid["id"]),
                       {"textures": {"particle": "%s:block/%s_still"
                                     % (self.modid, fluid["id"])}})

        bucket = fluid.get("bucket")
        if bucket is not None:
            self.texture("assets/%s/textures/item/%s.png"
                         % (self.modid, bucket["id"]),
                         self._fluid_bucket(bucket["template"], palette))
            self._item_model(bucket["id"])

    def _fluid_bucket(self, template, palette):
        """A full bucket, with only what is in it recoloured.

        Recolouring the whole sprite the way an ore item is recoloured would
        turn the iron red as well, which reads as a red bucket rather than a
        bucket of something red. So the fluid is masked off by hue: the bucket
        is drawn in neutral greys and the fluid in it is not, and a pixel whose
        red channel leads its blue by a clear margin is fluid. Checked against
        vanilla's sprite, that is 40-odd of the 146 opaque pixels, and the set
        it picks is exactly the set that differs between `bucket` and
        `lava_bucket`.
        """
        _, _, source = self.assets.item(template)
        mask = set((x, y)
                   for y, row in enumerate(source)
                   for x, px in enumerate(row)
                   if px[3] > 0 and (px[0] - px[2]) >= self.BUCKET_FLUID_HUE)
        return recolor.recolor(source, mask, palette)

    def _deep_mob(self, mob):
        """A skin, a spawn egg and a loot table. See DEEP_MOBS for the rest."""
        palette = recolor.parse_palette(mob["colors"], "%s: colors" % mob["id"])
        skin = "assets/%s/textures/entity/%s.png" % (self.modid, mob["id"])

        if mob["paint"] == "skin":
            _, _, source = self.assets.texture(mob["skin_template"])
            self.texture(skin, recolor.recolor_all(source, palette))
        elif mob["paint"] == "bone":
            width, height = mob["texture_size"]
            self.texture(skin, _bone_sheet(palette, width, height, mob["cell"]))
        elif mob["paint"] == "rock":
            width, height = mob["texture_size"]
            glow = mob.get("glow")
            self.texture(skin, _rock_sheet(
                palette, width, height,
                recolor.parse_palette(glow, "%s: glow" % mob["id"]) if glow else None,
                mob.get("glow_density", 0.0)))
        elif mob["paint"] == "shell":
            width, height = mob["texture_size"]
            cell_w, cell_h = mob["scale_size"]
            self.texture(skin, [_scale_row(width, y, palette, cell_w, cell_h)
                                for y in range(height)])
        else:
            raise EmitError("%s: no painter called %r"
                            % (mob["id"], mob["paint"]))

        _, _, egg_px = self.assets.item(mob["egg_template"])
        self.texture("assets/%s/textures/item/%s_spawn_egg.png"
                     % (self.modid, mob["id"]),
                     recolor.recolor_all(egg_px, palette))
        self._item_model("%s_spawn_egg" % mob["id"])

        self._deep_mob_loot(mob)

        spawn = DEEP_MOB_SPAWNS.get(mob["id"])
        if spawn is not None:
            weight, pack, home = spawn
            self.json_file("data/%s/forge/biome_modifier/add_%s.json"
                           % (self.modid, mob["id"]), {
                "type": "forge:add_spawns",
                "biomes": home,
                "spawners": [{
                    "type": self.rid(mob["id"]),
                    "weight": weight,
                    "minCount": pack[0],
                    "maxCount": pack[1],
                }],
            })

    def _deep_mob_loot(self, mob):
        """What it leaves behind, one pool per kind of drop.

        One pool each rather than one pool of alternatives, because these are
        not alternatives: a skeleton shark gives up its bones *and* its
        fragment, and a pool rolls one entry.
        """
        pools = []
        for item, (low, high) in mob["drops"]:
            entry = {"type": "minecraft:item", "name": item, "functions": [{
                "function": "minecraft:set_count",
                "count": {"type": "minecraft:uniform",
                          "min": float(low), "max": float(high)},
            }, _looting()]}
            pools.append({"rolls": 1.0, "entries": [entry]})

        self.json_file("data/%s/loot_table/entities/%s.json"
                       % (self.modid, mob["id"]), {
            "type": "minecraft:entity",
            "random_sequence": "%s:entities/%s" % (self.modid, mob["id"]),
            "pools": pools,
        })

    def emit_bands(self, bands):
        """The depth bands, as the mod reads them at runtime.

        Nothing is drawn and nothing is registered: a band is a range of y and
        four numbers about fog, and every one of them is read by the client at
        render time. See `orekit/bands.py` for why these are bands rather than
        biomes.
        """
        if bands:
            self.json_file("%s/index.json" % BAND_DIR, bands)

        # The crushing depth deals its damage as its own type rather than as
        # drowning or magic: it reads correctly in the death message, and
        # anything that wants to tell it apart - a resistance, a future potion
        # from the brewing stand the progression table has in mind - can.
        if bands and bands.get("crush"):
            self.json_file("data/%s/damage_type/crushing_depth.json" % self.modid, {
                "message_id": "crushing_depth",
                # Never: the sea does not care what difficulty is set to, and
                # scaling would make the depth a different depth on easy.
                "scaling": "never",
                "exhaustion": 0.0,
            })

            # Armour points must not touch it. The protection from the depth
            # is what a material is *rated* for - the safe_y table - and
            # letting armour reduce the damage as well would count the same
            # thing twice, and worse: a full set of diamond has no rating at
            # all and would still shrug off eighty per cent of it, which puts
            # a hole straight through the ore ladder. Enchantments still
            # apply, and so does resistance - the progression table wants a
            # potion that gets you deeper, and this is the door it comes in by.
            self.json_file("data/minecraft/tags/damage_type/bypasses_armor.json", {
                "replace": False,
                "values": [self.rid("crushing_depth")],
            })

    def emit_nanotech(self):
        """The nanotech suit's unibeam damage. The suit itself is Java and
        hand-written assets - see nanotech/NanotechSuit.java and
        paint_nanotech_suit.py - and only needs data the generator owns."""
        self.json_file("data/%s/damage_type/nanotech_laser.json" % self.modid, {
            "message_id": "nanotech_laser",
            # The beam is 20 a second whatever the difficulty.
            "scaling": "never",
            "exhaustion": 0.0,
        })
        # It hits twenty times a second; with knockback each hit would push
        # the target out of the beam it is standing in. The combat drone's
        # pulse is in for the same reason: dozens of drones each landing
        # every hit (hub/CombatDrone clears the invulnerability frames) would
        # bat the target out of their range. Its damage type is hand-made.
        self.json_file("data/minecraft/tags/damage_type/no_knockback.json", {
            "replace": False,
            "values": [self.rid("nanotech_laser"), self.rid("combat_drone"),
                       # the orbital beam: 20 hits a second, iframes cleared
                       self.rid("orbital_laser"),
                       # a transformed player's beam, a nanotech beam underneath
                       self.rid("ki_blast")],
        })
        # transform/KiBeam
        self.json_file("data/%s/damage_type/ki_blast.json" % self.modid, {
            "message_id": "ki_blast",
            "scaling": "never",
            "exhaustion": 0.0,
        })

    # -- status effects -----------------------------------------------------

    # How far a pixel's red has to lead its blue before it counts as the
    # fluid in a bucket rather than the bucket. See _fluid_bucket.
    BUCKET_FLUID_HUE = 30

    # The icon beside an effect in the inventory, and in the HUD's top-right
    # corner. Eighteen pixels square, which is vanilla's size and not
    # negotiable: the effect list blits it at 18 whatever it actually is.
    EFFECT_SIZE = 18

    EFFECT_ICONS = (
        # name          shadow     base       highlight  shape
        ("worthiness", "#5c3a05", "#d9a520", "#fff0b8", "swirl"),
        ("electrocuted", "#4a3b05", "#ffd11a", "#fffbd6", "bolt"),
        # Heat coming off something. The same spiral as Worthiness with three
        # arms instead of two and half the turn, which reads as a shimmer
        # rather than a whirlpool, in abyssal lava's own ember colours.
        ("heatwave", "#4a1102", "#e05a1c", "#ffd9a8", "heat"),
    )

    # The hearts an electrocuted player sees. Recoloured from vanilla's own
    # sprites rather than drawn: they have to line up with the containers
    # underneath them to the pixel, and the surest way to match a shape is to
    # start from it.
    HEART_SPRITES = ("full", "half", "hardcore_full", "hardcore_half")
    HEART_PALETTE = {"shadow": "#6b5200", "base": "#ffd41a", "highlight": "#fffde8"}

    def emit_effects(self):
        """The mod's status effect icons, and the hearts one of them paints."""
        for name, shadow, base, highlight, shape in self.EFFECT_ICONS:
            palette = recolor.parse_palette(
                {"shadow": shadow, "base": base, "highlight": highlight},
                "effect %s" % name)
            if shape == "bolt":
                icon = self._bolt(palette)
            elif shape == "heat":
                icon = self._swirl(palette, arms=3, sweep=3.2, width=(2.6, 0.5))
            else:
                icon = self._swirl(palette)
            self.texture("assets/%s/textures/mob_effect/%s.png"
                         % (self.modid, name), icon)

        palette = recolor.parse_palette(self.HEART_PALETTE, "electrocuted hearts")
        for sprite in self.HEART_SPRITES:
            _, _, source = self.assets.texture("gui/sprites/hud/heart/%s.png"
                                               % sprite)
            # Same reason as the rod, more starkly: a vanilla heart is three
            # colours and two of them are within twenty levels of each other,
            # so normalising flattens the whole sprite onto the dark end.
            self.texture("assets/%s/textures/gui/sprites/hud/heart/"
                         "electrocuted_%s.png" % (self.modid, sprite),
                         recolor.recolor_terrain(source, palette))

    # A bolt, drawn by hand. Eighteen pixels is too few for a shape this
    # angular to survive being derived - a distance field down a polyline
    # rounds every corner, and a bolt is nothing but corners. The upper stroke
    # falls to the left, the middle juts right, and the lower stroke falls
    # away from that jut: the offset between the two strokes is the whole
    # read.
    BOLT = (
        "                  ",
        "         #####    ",
        "        #####     ",
        "       #####      ",
        "      #####       ",
        "     #####        ",
        "    ###########   ",
        "     ##########   ",
        "         #####    ",
        "        #####     ",
        "       #####      ",
        "      #####       ",
        "     #####        ",
        "    #####         ",
        "   #####          ",
        "   ####           ",
        "                  ",
        "                  ",
    )

    def _bolt(self, palette):
        """The Electrocuted icon: a lit bolt with a dark rim around it.

        The rim is a pixel of shadow outside the shape rather than inside it.
        Inside would eat a fifth of an eighteen-pixel glyph; outside costs
        nothing and is what keeps the icon readable against the pale strip
        behind the effect list.
        """
        size = self.EFFECT_SIZE
        rows = self.BOLT

        def lit(x, y):
            return 0 <= x < size and 0 <= y < size and rows[y][x] == "#"

        pixels = []
        for y in range(size):
            row = []
            for x in range(size):
                if lit(x, y):
                    # an interior pixel has the whole cross lit around it
                    inside = (lit(x - 1, y) and lit(x + 1, y)
                              and lit(x, y - 1) and lit(x, y + 1))
                    row.append(recolor.ramp(palette, 0.97 if inside else 0.62)
                               + (255,))
                elif (lit(x - 1, y) or lit(x + 1, y)
                      or lit(x, y - 1) or lit(x, y + 1)):
                    row.append(recolor.ramp(palette, 0.06) + (255,))
                else:
                    row.append((0, 0, 0, 0))
            pixels.append(row)
        return pixels

    def _swirl(self, palette, arms=2, sweep=5.0, width=(2.1, 0.7)):
        """A spiral, drawn as a distance field rather than a formula.

        The obvious way - decide per pixel whether its angle is near
        `r * turns` - leaves a spiral that breaks into dashes, because the
        arm's angular width has to shrink as r grows to keep a constant
        thickness and the rounding does not cooperate at eighteen pixels. So
        the arm is walked instead: sample the curve finely, keep each pixel's
        distance to the nearest sample, and the arm is wherever that distance
        is under the radius at that point. Continuity comes free, and so does
        the taper, which is the whole character of a swirl.
        """
        size = self.EFFECT_SIZE
        centre = (size - 1) / 2.0
        reach = centre - 0.9
        w0, w1 = width

        curve = []
        for arm in range(arms):
            start = arm * 2.0 * math.pi / arms + math.pi * 0.25
            for step in range(501):
                t = step / 500.0
                angle = start + sweep * t
                curve.append((centre + reach * t * math.cos(angle),
                              centre + reach * t * math.sin(angle),
                              w0 + (w1 - w0) * t))

        pixels = []
        for y in range(size):
            row = []
            for x in range(size):
                # how far inside the arm this pixel is, in pixels
                depth = -99.0
                for cx, cy, radius in curve:
                    inside = radius - math.hypot(x - cx, y - cy)
                    if inside > depth:
                        depth = inside
                if depth <= -0.35:
                    row.append((0, 0, 0, 0))
                    continue
                if depth < 0.45:
                    # the rim, kept dark so the icon still reads as a shape
                    # against the pale inventory background
                    tone = 0.08 + 0.30 * max(0.0, depth + 0.35) / 0.80
                else:
                    tone = 0.46 + 0.52 * min(1.0, (depth - 0.45) / 1.5)
                row.append(recolor.ramp(palette, min(1.0, max(0.0, tone)))
                           + (255,))
            pixels.append(row)
        return pixels

    def emit_lang(self, ores, weapons=(), terrain=()):
        ores_by_name = dict((ore["name"], ore) for ore in ores)
        entries = {
            "itemGroup.%s.ores" % self.modid: "Hillysilly Ores",
            "item.%s.%s" % (self.modid, SURVEY_STAFF["id"]):
                SURVEY_STAFF["display_name"],
        }
        for item in EXTRA_ITEMS:
            entries["item.%s.%s" % (self.modid, item["id"])] = item["display_name"]
        for weapon in weapons:
            entries["item.%s.%s" % (self.modid, weapon["name"])] = weapon["display_name"]
            # A scaling weapon says how long it is and how to change it. The
            # second line matters more than it looks: nothing else in the game
            # is resized by right-clicking, so without being told, nobody finds
            # it.
            if weapon["scaling"] is not None:
                key = "item.%s.%s." % (self.modid, weapon["name"])
                entries[key + "length"] = "Length: %s blocks (%s-%s)"
                entries[key + "hint"] = "Right click to grow, sneak to shrink"
            if weapon["placed"]:
                entries["block.%s.placed_%s" % (self.modid, weapon["name"])] = \
                    weapon["display_name"]
                # Shown above the hotbar, where the game already says "no"
                msg = "message.%s.%s." % (self.modid, weapon["name"])
                entries[msg + "not_worthy"] = "You are not worthy."
                entries[msg + "yielded"] = "The staff answers to you."
        # The turtle-shell ritual. Every one of these lines is the only way a
        # player finds out the step exists: three clicks with a shell, one with
        # glue and a five minute wait is not something anyone guesses, and a
        # fully shelled piece looks finished when it is not.
        tip = "item.%s.shelling." % self.modid
        entries[tip + "shells"] = "%ss fitted: %%s/%%s" % SHELL_ITEM_NAME
        entries[tip + "needs_shells"] = "Fit %ss on an armour stand"             % SHELL_ITEM_NAME.lower()
        entries[tip + "needs_glue"] = "Shelled - apply acid glue to bond it"
        entries[tip + "setting_for"] = "Glue setting: %s"
        entries[tip + "setting"] = "Glue setting"
        # Not "Bonded": that reads as finished, and this is the one state
        # where the glue has set and the piece has not been swapped yet -
        # which is only reachable for a piece that is off a stand.
        entries[tip + "ready"] = "Glue has set - put it on an armour stand"
        # Refusals, said above the hotbar where the game already says no
        msg = "message.%s.shelling." % self.modid
        entries[msg + "nothing_on_stand"] = "Put a %s piece on the stand first."             % ores_by_name[SHELL_BASE]["display_name"]
        entries[msg + "one_piece_only"] = "One piece at a time - the stand is wearing more than one."
        entries[msg + "wrong_armor"] = "This only works on %s armour."             % ores_by_name[SHELL_BASE]["display_name"]
        entries[msg + "shells_full"] = "It has all its plates. Acid glue next."
        entries[msg + "needs_shells"] = "It needs %d %ss before the glue."             % (SHELL_STAGES, SHELL_ITEM_NAME.lower())
        entries[msg + "still_setting"] = "The glue is still setting."
        # The armour tooltip. The crushing depth is the one mechanic with no
        # tell at all - the damage arrives with no warning and no visible
        # cause - so the numbers that fix it may as well be legible.
        crush = "item.%s.crush." % self.modid
        entries[crush + "depth"] = "Withstands the deep to y %s"
        entries[crush + "partial"] = "Full set; fewer pieces, less depth"
        # How the sea reads when it has killed someone.
        entries["death.attack.crushing_depth"] = "%s was crushed by the deep"
        entries["death.attack.crushing_depth.player"] =             "%s was crushed by the deep whilst fighting %s"
        entries["effect.%s.worthiness" % self.modid] = "Worthiness"
        entries["effect.%s.electrocuted" % self.modid] = "Electrocuted"
        entries["effect.%s.heatwave" % self.modid] = "Heatwave"
        # The depth meter's readout. Two numbers, because "depth" on its own
        # is ambiguous: the y the crushing-depth armour is rated against, and
        # how far down the floor is from where you are floating.
        meter = "item.%s.depth_meter." % self.modid
        entries[meter + "below"] = "Seafloor at y %s, %s blocks below you"
        entries[meter + "above"] = "Seafloor at y %s, %s blocks above you"
        entries[meter + "here"] = "Seafloor at y %s, you are standing on it"
        entries[meter + "unknown"] = "No seafloor beneath you"
        entries["item.%s.%s" % (self.modid, ELECTRIC_EEL_ROD["id"])] = \
            ELECTRIC_EEL_ROD["display_name"]
        entries["item.%s.%s" % (self.modid, eel_rod3d.NAME)] = eel_rod3d.DISPLAY
        for item in alloy.ITEMS:
            entries["item.%s.%s" % (self.modid, item["id"])] = item["display_name"]
        for block in terrain:
            entries["block.%s.%s" % (self.modid, block["name"])] =                 block["display_name"]
        for mob in MOBS:
            entries["entity.%s.%s" % (self.modid, mob["id"])] = mob["display_name"]
            trophy = mob["trophy"]
            entries["item.%s.%s" % (self.modid, trophy["id"])] =                 trophy["display_name"]
            meat = mob.get("meat")
            if meat is not None:
                for cut in (meat, meat["cooked"]):
                    if cut is not None:
                        key = "item.%s.%s" % (self.modid, cut["id"])
                        entries[key] = cut["display_name"]
            entries["item.%s.%s_spawn_egg" % (self.modid, mob["id"])] =                 "%s Spawn Egg" % mob["display_name"]
        tool_names = {"sword": "Sword", "pickaxe": "Pickaxe", "axe": "Axe",
                      "shovel": "Shovel", "hoe": "Hoe", "scythe": "Scythe",
                      "dagger": "Dagger", "boomerang": "Boomerang"}
        armor_names = {"helmet": "Helmet", "chestplate": "Chestplate",
                       "leggings": "Leggings", "boots": "Boots"}
        for ore in ores:
            name, display = ore["name"], ore["display_name"]
            # Guarded like every other line here, which it had not been: an
            # ore-less material registers no ore block, so this was naming one
            # that does not exist. Harmless - an unused key translates
            # nothing - and wrong in the way that makes a lang file stop being
            # a list of what the mod contains.
            if ore["ore"]["enabled"]:
                entries["block.%s.%s_ore" % (self.modid, name)] = "%s Ore" % display
            if ore["ore"]["deepslate_variant"]:
                entries["block.%s.deepslate_%s_ore" % (self.modid, name)] = \
                    "Deepslate %s Ore" % display
            if ore["storage_block"]["enabled"]:
                entries["block.%s.%s_block" % (self.modid, name)] = \
                    "Block of %s" % display
            entries["item.%s.%s" % (self.modid, name)] = display
            if ore["ore"]["raw_item"]:
                entries["item.%s.raw_%s" % (self.modid, name)] = "Raw %s" % display
            if ore["tool"]["enabled"]:
                for kind in self._tool_kinds(ore):
                    entries["item.%s.%s_%s" % (self.modid, name, kind)] = \
                        "%s %s" % (display, tool_names[kind])
            if ore["tool"]["trident"]:
                entries["item.%s.%s_trident" % (self.modid, name)] =                     "%s Trident" % display
            if ore["armor"]["enabled"]:
                for kind, label in armor_names.items():
                    entries["item.%s.%s_%s" % (self.modid, name, kind)] = \
                        "%s %s" % (display, label)
            if ore["smithing"]["template"]["enabled"]:
                # the item's own name, then the four lines the smithing table
                # and its tooltip read out of SmithingTemplateItem
                entries["item.%s.%s" % (self.modid, self._template_item(ore))] = \
                    "%s Upgrade Smithing Template" % display
                applies_to, base_slot = _upgrade_text(ore)
                key = "item.%s.smithing_template.%s_upgrade." % (self.modid, name)
                entries[key + "applies_to"] = applies_to
                entries[key + "ingredients"] = display
                entries[key + "base_slot_description"] = base_slot
                entries[key + "additions_slot_description"] = "Add %s" % display
        # One line per ability the mod implements, whether or not an ore uses
        # it: the format string lives in the catalog, and the implementation
        # fills in its %s arguments at tooltip time.
        for ability in self.catalog.names:
            entry = self.catalog.entry(ability)
            entries["ability.%s.%s" % (self.modid, ability)] = entry["tooltip"]
            # extra lines an ability shows only on some items
            for note, text in sorted(entry["notes"].items()):
                entries["ability.%s.%s.%s" % (self.modid, ability, note)] = text
        # the reef animals: one name each, read as a block and as an entity
        for animal in self.REEF:
            entries["block.%s.%s" % (self.modid, animal["id"])] = animal["display_name"]
            entries["entity.%s.%s" % (self.modid, animal["id"])] = animal["display_name"]
        # the deep ocean: two blocks, two items, seven mobs
        for block in DEEP_BLOCKS:
            entries["block.%s.%s" % (self.modid, block["id"])] = \
                block["display_name"]
        for fluid in DEEP_FLUIDS:
            # The block name and the fluid type's description id are the same
            # string on purpose - the bucket-less fluid has nothing else to be
            # called, and the two are read in different places.
            entries["block.%s.%s" % (self.modid, fluid["id"])] = \
                fluid["display_name"]
            entries["fluid_type.%s.%s" % (self.modid, fluid["id"])] = \
                fluid["display_name"]
            bucket = fluid.get("bucket")
            if bucket is not None:
                entries["item.%s.%s" % (self.modid, bucket["id"])] = \
                    bucket["display_name"]
        entries["item.%s.%s" % (self.modid, ABYSS_TOTEM["id"])] = \
            ABYSS_TOTEM["display_name"]
        for kind in vanilla.ARMOR_KINDS:
            entries["item.%s.%s_%s" % (self.modid, plate_armor.SET, kind)] = \
                "%s %s" % (plate_armor.DISPLAY, kind.capitalize())
        # the line under each piece naming what the whole set gives
        entries["item.%s.%s.set_bonus" % (self.modid, plate_armor.SET)] = "Full set: %s"
        # The nanotech suit is Java and hand-written assets (see
        # nanotech/NanotechSuit.java); only its words live here, since this
        # file is the one that writes the lang.
        entries["item.%s.nanotech_suit" % self.modid] = "Nanotech Suit"
        entries["item.%s.nanotech_suit.stowed" % self.modid] = "Stowed in the reactor"
        entries["item.%s.nanotech_suit.deployed" % self.modid] = "Deployed"
        # its abilities are on the ability bar (client/AbilityBar.java)
        entries["item.%s.nanotech_suit.hint" % self.modid] = \
            "Wear it, then deploy or stow it from the ability bar (top right, Ctrl + scroll)"
        entries["item.%s.nanotech_suit.abilities" % self.modid] = \
            "Deployed: flight, unibeam, repulsors (empty hand), arm blade (empty main hand), missiles"
        entries["entity.%s.nanotech_missile" % self.modid] = "Nanotech Missile"
        entries["item.%s.nanotech_suit.when_deployed" % self.modid] = \
            "When deployed (fills in with the suit):"
        entries["item.%s.nanotech_suit.protection" % self.modid] = \
            "Protection IV on every piece (%s%% less damage)"
        entries["message.%s.nanotech_suit.armor_blocked" % self.modid] = \
            "The nanotech suit covers that slot"
        entries["entity.%s.nanotech_laser" % self.modid] = "Unibeam"
        entries["death.attack.nanotech_laser"] = "%s was vaporised by a unibeam"
        entries["death.attack.nanotech_laser.player"] = "%s was vaporised by %s's unibeam"
        # Jarvis's gamerules (jarvis/JarvisRules.java). They are registered in
        # the minecraft namespace so `/gamerule creativejarvis` works as typed,
        # which puts their words under minecraft too.
        entries["gamerule.minecraft.creativejarvis"] = "Creative Jarvis"
        entries["gamerule.minecraft.creativejarvis.description"] = \
            "Lets each player's Jarvis run Minecraft commands for them, " \
            "with that player's own permissions"
        # push to talk (client/JarvisVoiceClient.java)
        entries["key.%s.jarvis_talk" % self.modid] = "Talk to Jarvis (hold)"
        # the suit interface (client/JarvisSuitScreen.java)
        entries["key.%s.jarvis_suit" % self.modid] = "Jarvis Suit Interface"
        # the network hub and its drones (hub/HubContent.java)
        # network_hub is the Network Controller: the id predates the split
        # into controller, drone hub and suit station, and placed ones keep it
        entries["block.%s.network_hub" % self.modid] = "Network Controller"
        entries["block.%s.network_drone_hub" % self.modid] = "Network Drone Hub"
        entries["block.%s.network_suit_station" % self.modid] = "Network Suit Station"
        entries["block.%s.network_orbital_laser" % self.modid] = "Network Orbital Laser"
        # the blueprint table and its prints (blueprint/BlueprintContent.java)
        entries["block.%s.blueprint_table" % self.modid] = "Blueprint Table"
        entries["item.%s.egg_print" % self.modid] = "Egg Print"
        entries["item.%s.flying_print" % self.modid] = "Flying Print"
        entries["item.%s.totem_print" % self.modid] = "Totem Print"
        entries["item.%s.fuel_print" % self.modid] = "Fuel Print"
        entries["item.%s.ore_print" % self.modid] = "Ore Print"
        entries["block.%s.suit_assembly_station" % self.modid] = "Suit Assembly Station"
        entries["item.%s.nanobots" % self.modid] = "Nanobots"
        entries["item.%s.advanced_nanobots" % self.modid] = "Advanced Nanobots"
        entries["entity.%s.orbital_beam" % self.modid] = "Orbital Beam"
        entries["death.attack.orbital_laser"] = "%s was vaporised from orbit"
        entries["death.attack.orbital_laser.player"] = "%s was vaporised from orbit by %s"
        entries["item.%s.combat_drone" % self.modid] = "Combat Drone"
        entries["entity.%s.combat_drone" % self.modid] = "Combat Drone"
        entries["death.attack.combat_drone"] = "%s was shot down by a combat drone"
        entries["death.attack.combat_drone.player"] = "%s was shot down by %s's combat drone"
        # the transformations (transform/, client/TransformationClient.java):
        # one key, an effect per form, and its potions. A potion's name key
        # is the bare potion name under minecraft, as vanilla builds it.
        entries["message.%s.transform.no_potion" % self.modid] = \
            "You need a transformation potion to transform"
        entries["subtitles.%s.transform" % self.modid] = "Energy surges"
        # the ability bar (client/AbilityBar.java): five slot keys, and the
        # name of each ability, shown while Ctrl is held
        for slot in range(1, 6):
            entries["key.%s.ability_%d" % (self.modid, slot)] = "Ability Slot %d" % slot
        for ability, name in (("suit", "Deploy/Stow Suit"), ("unibeam", "Unibeam (hold)"),
                              ("right_repulsor", "Right Repulsor (hold)"),
                              ("left_repulsor", "Left Repulsor (hold)"),
                              ("blade", "Arm Blade"), ("missile", "Missile"),
                              ("transform", "Transform"), ("ki_blast", "Ki Blast (hold)")):
            entries["hud.%s.ability.%s" % (self.modid, ability)] = name
        # the Saiyan advancement tab (transform/SaiyanAwakening.java; the
        # advancement files themselves are hand-made)
        entries["item.%s.enhanced_glowstone" % self.modid] = "Enhanced Glowstone"
        entries["message.%s.transform.locked" % self.modid] = \
            "You haven't unlocked %s yet"
        entries["advancements.%s.saiyan.root.title" % self.modid] = "Saiyan Blood"
        entries["advancements.%s.saiyan.root.description" % self.modid] = \
            "Tame an animal. Someone to protect"
        entries["advancements.%s.saiyan.super_saiyan.title" % self.modid] = "Super Saiyan"
        entries["advancements.%s.saiyan.super_saiyan.description" % self.modid] = \
            "Lose your first pet, and let the rage awaken. Unlocks brewing Super Saiyan and Super Saiyan 2"
        entries["entity.%s.ki_blast" % self.modid] = "Ki Blast"
        entries["death.attack.ki_blast"] = "%s was blasted away"
        entries["death.attack.ki_blast.player"] = "%s was blasted away by %s"
        for form, name in (("super_saiyan", "Super Saiyan"),
                           ("super_saiyan_2", "Super Saiyan 2"),
                           ("super_saiyan_blue", "Super Saiyan Blue"),
                           ("ultra_instinct", "Ultra Instinct")):
            entries["effect.%s.%s" % (self.modid, form)] = name
            entries["item.minecraft.potion.effect.%s" % form] = "Potion of %s" % name
            entries["item.minecraft.splash_potion.effect.%s" % form] = "Splash Potion of %s" % name
            entries["item.minecraft.lingering_potion.effect.%s" % form] = "Lingering Potion of %s" % name
            entries["item.minecraft.tipped_arrow.effect.%s" % form] = "Arrow of %s" % name
        entries["gamerule.minecraft.jarvismax"] = "Jarvis Max"
        entries["gamerule.minecraft.jarvismax.description"] = \
            "Lets Jarvis take screenshots and read block maps around its player; " \
            "these use far more tokens"
        for item in DEEP_ITEMS:
            entries["item.%s.%s" % (self.modid, item["id"])] = \
                item["display_name"]
        for mob in DEEP_MOBS:
            entries["entity.%s.%s" % (self.modid, mob["id"])] = \
                mob["display_name"]
            entries["item.%s.%s_spawn_egg" % (self.modid, mob["id"])] = \
                "%s Spawn Egg" % mob["display_name"]
        entries["item.%s.%s" % (self.modid, assassin.ID)] = assassin.DISPLAY_NAME
        entries["item.%s.%s.hint" % (self.modid, assassin.ID)] =             "Worn, assassins leave you alone"
        entries["ability.%s.pieces" % self.modid] = "Set bonus (%s pieces)"
        entries["ability.%s.full_set" % self.modid] = "Full set bonus"
        self.json_file("assets/%s/lang/en_us.json" % self.modid, entries)

    # -- tags ---------------------------------------------------------------

    def emit_tags(self, ores, weapons=(), terrain=()):
        # tool -> the blocks it is the right tool for. Ore blocks are all
        # pickaxe work; a terrain block names its own, which is why this is a
        # table rather than the single list it used to be.
        mineable = {"pickaxe": []}
        pickaxe = mineable["pickaxe"]
        # harvest level -> the blocks that demand it
        harvest = {}
        # vanilla item tag -> the generated items that belong in it
        gear = dict((tag, []) for tag in GEAR_TAGS.values())
        # and one of our own per weapon class, holding every ore's version
        classes = {}

        for ore in ores:
            name = ore["name"]
            blocks = []
            if ore["ore"]["enabled"]:
                blocks.append(("%s_ore" % name, ore["ore"]["harvest_level"]))
            if ore["ore"]["deepslate_variant"]:
                blocks.append(("deepslate_%s_ore" % name, ore["ore"]["harvest_level"]))
            if ore["storage_block"]["enabled"]:
                blocks.append(("%s_block" % name,
                               ore["storage_block"]["harvest_level"]))
            for block, level in blocks:
                pickaxe.append(self.rid(block))
                if level != "none":
                    harvest.setdefault(level, []).append(self.rid(block))

            # Join the vanilla gear tags. This is what makes the tools and
            # armour behave like real equipment rather than lookalike items -
            # every minecraft:enchantable/* tag is built out of these, so an
            # item outside them cannot be enchanted at all.
            if ore["tool"]["enabled"]:
                for kind in vanilla.TOOL_KINDS:
                    gear[GEAR_TAGS[kind]].append(self.rid("%s_%s" % (name, kind)))
                gear["cluster_max_harvestables"].append(self.rid("%s_pickaxe" % name))
                for kind in vanilla.WEAPON_KINDS:
                    if not ore["tool"][kind]:
                        continue
                    item = self.rid("%s_%s" % (name, kind))
                    for tag in WEAPON_GEAR_TAGS[kind]:
                        gear.setdefault(tag, []).append(item)
                    classes.setdefault(kind, []).append(item)
            if ore["tool"]["trident"]:
                for tag in TRIDENT_TAGS:
                    gear.setdefault(tag, []).append(self.rid("%s_trident" % name))
            if ore["armor"]["enabled"]:
                for kind in vanilla.ARMOR_KINDS:
                    gear[GEAR_TAGS[kind]].append(self.rid("%s_%s" % (name, kind)))

            # what repairs this ore's tools and armour, and crafts its tools
            self.json_file("data/%s/tags/item/%s_tool_materials.json" % (self.modid, name),
                           {"values": [self.rid(name)]})

        # Tungsten-titanium plate is armour like any ore's, but belongs to no ore.
        for kind in vanilla.ARMOR_KINDS:
            gear[GEAR_TAGS[kind]].append(self.rid("%s_%s" % (plate_armor.SET, kind)))

        # A special weapon belongs to no set, so it names its own tags. They
        # are the same files the ore gear writes into, which is why this
        # happens here rather than in emit_weapons.
        for weapon in weapons:
            for tag in weapon["tags"]:
                gear.setdefault(tag, []).append(self.rid(weapon["name"]))

        # Terrain blocks bring only these two: which tool breaks them faster,
        # and which tier - if any - is required to get anything out of them.
        for block in terrain:
            if block["tool"] != "none":
                mineable.setdefault(block["tool"], []).append(
                    self.rid(block["name"]))
            if block["harvest_level"] != "none":
                harvest.setdefault(block["harvest_level"], []).append(
                    self.rid(block["name"]))

        # The deep ocean\'s two Java-side blocks. They are not terrain-block
        # definitions and so are not in `terrain`, but a block tag does not
        # care where a block was declared - and a block outside
        # mineable/pickaxe is one a pickaxe is no faster on than a fist.
        for block in DEEP_BLOCKS:
            pickaxe.append(self.rid(block["id"]))
        # The network hub (hub/HubContent.java): Java-registered with hand-made
        # assets, but it needs a pickaxe to drop, and this tag is ours.
        pickaxe.append(self.rid("network_hub"))
        pickaxe.append(self.rid("network_drone_hub"))
        pickaxe.append(self.rid("network_suit_station"))
        pickaxe.append(self.rid("network_orbital_laser"))
        # the suit assembly station (blueprint/BlueprintContent.java)
        pickaxe.append(self.rid("suit_assembly_station"))

        for tag, items in sorted(gear.items()):
            if items:
                self.json_file("data/minecraft/tags/item/%s.json" % tag,
                               {"values": sorted(items)})

        for kind, items in sorted(classes.items()):
            self.json_file("data/%s/tags/item/%s.json"
                           % (self.modid, weapon_class_tag(kind)),
                           {"values": sorted(items)})

        for tool, values in sorted(mineable.items()):
            if values:
                self.json_file("data/minecraft/tags/block/mineable/%s.json" % tool,
                               {"values": sorted(values)})
        self.emit_tier_tags(harvest)

    def emit_tier_tags(self, harvest):
        """Write the block tags that define the mining ladder above diamond.

        Vanilla ships `needs_stone/iron/diamond_tool` and nothing beyond, so
        netherite and every custom tier need their `needs_*` tag created here,
        and every weaker tier's `incorrect_for_*` tag has to name them. The
        `needs_*` tags are written even when empty, because the `incorrect_for_*`
        tags reference them and a dangling tag reference fails to load.
        """
        for level in tiers.VANILLA_HARVEST_LEVELS:
            if harvest.get(level):
                self.json_file("data/minecraft/tags/block/needs_%s_tool.json" % level,
                               {"values": sorted(harvest[level])})

        for level in self.ladder.modded_harvest_levels:
            self.json_file(
                "data/%s/tags/block/needs_%s_tool.json" % (self.modid, level),
                {"values": sorted(harvest.get(level, []))})

        # vanilla tools fail on every modded level above their own
        for tier in tiers.VANILLA_TOOL_TIERS:
            blocked = self.ladder.above_vanilla(tier)
            if blocked:
                self.json_file(
                    "data/minecraft/tags/block/incorrect_for_%s_tool.json"
                    % tiers.VANILLA_TAG_NAMES[tier],
                    {"values": ["#%s" % self.rid("needs_%s_tool" % level)
                                for level in blocked]})

        # a custom tier's tools fail only on the tiers above it, so the topmost
        # tier gets an empty tag and can harvest anything
        for tier in self.ladder.custom:
            self.json_file(
                "data/%s/tags/block/incorrect_for_%s_tool.json" % (self.modid, tier),
                {"values": ["#%s" % self.rid("needs_%s_tool" % level)
                            for level in self.ladder.stronger_than(tier)]})

    # -- runtime definitions ------------------------------------------------

    def emit_runtime(self, ores):
        for ore in ores:
            payload = dict(ore)
            payload.pop("palette", None)
            self.json_file("%s/%s.json" % (RUNTIME_DIR, ore["name"]), payload)
        self.json_file("%s/index.json" % RUNTIME_DIR,
                       {"ores": [ore["name"] for ore in ores]})
        # The mod reads this to check that every ability the catalog declares
        # is one Abilities.java actually implements - the half of the contract
        # that cannot be checked from here.
        self.json_file("%s/%s" % (RUNTIME_DIR, ABILITY_CATALOG),
                       {"abilities": self.catalog.abilities})

    # -- entry point --------------------------------------------------------

    def emit_all(self, ores, weapons=(), overrides=(), terrain=(), bands=()):
        for ore in ores:
            ore["palette"] = recolor.parse_palette(ore["colors"],
                                                   "%s: colors" % ore["name"])
        for ore in ores:
            self.emit_textures(ore)
            self.emit_models(ore)
            self.emit_loot(ore)
            self.emit_worldgen(ore)
            self.emit_recipes(ore)
            self.emit_smithing(ore)
        self.emit_turtle_shelling(ores)
        self.emit_survey_staff()
        self.emit_electric_eel_rod()
        self.emit_extra_items()
        self.emit_deep_sea()
        self.emit_reef()
        self.emit_deep_ocean()
        self.emit_abyss_totem(ores)
        self.emit_plate_armor()
        self.emit_assassin_cloak()
        self.emit_alloy()
        self.emit_sea_dragon()
        self.emit_merfolk()
        self.emit_tortoise()
        self.emit_typhoon()
        self.emit_electric_eel()
        self.emit_shark()
        self.emit_crab()
        self.emit_jellyfish()
        self.emit_anglerfish()
        self.emit_barracuda()
        self.emit_hermit_crab()
        self.emit_coelacanth()
        self.emit_impaling()
        self.emit_trophy_runtime()
        self.emit_food_runtime()
        self.emit_bands(bands)
        self.emit_nanotech()
        self.emit_weapons(weapons)
        self.emit_blocks(terrain)
        self.emit_effects()
        self.emit_overrides(overrides)
        self.emit_lang(ores, weapons, terrain)
        self.emit_tags(ores, weapons, terrain)
        self.emit_runtime(ores)
        return self.prune()
