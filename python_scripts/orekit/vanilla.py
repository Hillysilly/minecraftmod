"""Access to the vanilla texture set that ForgeGradle already downloaded.

Nothing is vendored into this repo: textures are read straight out of the
`client-extra` jar in the mod's Gradle cache and only the recoloured results are
written out. That keeps Mojang's assets where they came from and means the
templates always match the Minecraft version the mod is actually built against.
"""

import glob
import os
import zipfile

from . import png

JAR_GLOB = os.path.join(
    ".gradle", "mavenizer", "repo", "net", "minecraft", "client-extra",
    "*", "client-extra-*.jar",
)

TEXTURE_ROOT = "assets/minecraft/textures/"


class VanillaError(Exception):
    """The vanilla asset jar could not be found or read."""


# ---------------------------------------------------------------------------
# Template tables
#
# Each entry names the vanilla textures a generated ore borrows its *shape*
# from. Colour never comes from here - only the pixel layout and shading.
# ---------------------------------------------------------------------------

# Rock a generated ore can be embedded in. An ore borrows its blob *shape* from
# one vanilla ore and its *background* from here, which is what lets an ore exist
# in the End, where vanilla has no ore to copy.
ROCK_TEMPLATES = {
    "stone": "stone",
    "deepslate": "deepslate",
    "netherrack": "netherrack",
    "end_stone": "end_stone",
    "blackstone": "blackstone",
    "basalt": "basalt_side",
    "tuff": "tuff",
    "granite": "granite",
    "diorite": "diorite",
    "andesite": "andesite",
    "calcite": "calcite",
    "sandstone": "sandstone",
}

# ore template -> (stone-variant ore texture, deepslate-variant ore texture,
#                  rock behind the stone variant, rock behind the deepslate one)
ORE_TEMPLATES = {
    "coal":          ("coal_ore", "deepslate_coal_ore", "stone", "deepslate"),
    "iron":          ("iron_ore", "deepslate_iron_ore", "stone", "deepslate"),
    "copper":        ("copper_ore", "deepslate_copper_ore", "stone", "deepslate"),
    "gold":          ("gold_ore", "deepslate_gold_ore", "stone", "deepslate"),
    "redstone":      ("redstone_ore", "deepslate_redstone_ore", "stone", "deepslate"),
    "lapis":         ("lapis_ore", "deepslate_lapis_ore", "stone", "deepslate"),
    "emerald":       ("emerald_ore", "deepslate_emerald_ore", "stone", "deepslate"),
    "diamond":       ("diamond_ore", "deepslate_diamond_ore", "stone", "deepslate"),
    "nether_quartz": ("nether_quartz_ore", None, "netherrack", None),
    "nether_gold":   ("nether_gold_ore", None, "netherrack", None),
    "ancient_debris": ("ancient_debris_side", None, "netherrack", None),
}

# Plain ground and building blocks a generated block borrows its *grain* from.
# Kept apart from ROCK_TEMPLATES, which is the background an ore blob is set
# into: these are whole blocks in their own right, so the list is wider and
# includes the things nothing would ever hide an ore in - dirt, sand, gravel.
TERRAIN_TEMPLATES = {
    "stone": "stone",
    "cobblestone": "cobblestone",
    "mossy_cobblestone": "mossy_cobblestone",
    "stone_bricks": "stone_bricks",
    "smooth_stone": "smooth_stone",
    "deepslate": "deepslate",
    "tuff": "tuff",
    "andesite": "andesite",
    "diorite": "diorite",
    "granite": "granite",
    "calcite": "calcite",
    "dirt": "dirt",
    "coarse_dirt": "coarse_dirt",
    "rooted_dirt": "rooted_dirt",
    "mud": "mud",
    "clay": "clay",
    "gravel": "gravel",
    "sand": "sand",
    "sandstone": "sandstone",
    "prismarine": "prismarine",
    "prismarine_bricks": "prismarine_bricks",
    "dark_prismarine": "dark_prismarine",
    # The volcanic end of the list, for the deep ocean's hydrothermal vents.
    # Gilded blackstone is here for its *speckles*: it is the only vanilla
    # rock with bright inclusions in a dark matrix, which is what a scoria
    # wants and what no amount of recolouring plain blackstone would produce.
    "blackstone": "blackstone",
    "gilded_blackstone": "gilded_blackstone",
    "basalt": "basalt_side",
    "smooth_basalt": "smooth_basalt",
    "sulfur": "sulfur",
    # Animated, and the only entry here that is. A blockdef cannot name it -
    # the terrain schema has nowhere to put the .png.mcmeta that goes with an
    # animation - but the deep ocean recolours it in emit.py, which can.
    "magma": "magma",
    # The two halves of a fluid. Unlike every other entry here these are
    # animation sheets rather than single tiles - lava_still is twenty frames
    # stacked, lava_flow thirty-two - which the recolour does not care about
    # and the .mcmeta beside them does.
    "lava_still": "lava_still",
    "lava_flow": "lava_flow",
}

# storage-block template -> vanilla block texture
BLOCK_TEMPLATES = {
    "iron": "iron_block",
    "gold": "gold_block",
    "copper": "copper_block",
    "diamond": "diamond_block",
    "emerald": "emerald_block",
    "lapis": "lapis_block",
    "redstone": "redstone_block",
    "netherite": "netherite_block",
    "coal": "coal_block",
    "amethyst": "amethyst_block",
    "raw_iron": "raw_iron_block",
    "raw_gold": "raw_gold_block",
    "raw_copper": "raw_copper_block",
}

# drop-item template -> vanilla item texture
ITEM_TEMPLATES = {
    "diamond": "diamond",
    "emerald": "emerald",
    "amethyst": "amethyst_shard",
    "quartz": "quartz",
    "lapis": "lapis_lazuli",
    "coal": "coal",
    "redstone": "redstone",
    "iron_ingot": "iron_ingot",
    "gold_ingot": "gold_ingot",
    "copper_ingot": "copper_ingot",
    "netherite_ingot": "netherite_ingot",
    "raw_iron": "raw_iron",
    "raw_gold": "raw_gold",
    "raw_copper": "raw_copper",
    "nugget": "iron_nugget",
    "shard": "prismarine_shard",
}

# tool/armor template -> the vanilla material prefix used in texture names
TOOL_TEMPLATES = {
    "wooden": "wooden",
    "stone": "stone",
    "iron": "iron",
    "golden": "golden",
    "diamond": "diamond",
    "netherite": "netherite",
}

ARMOR_TEMPLATES = {
    "leather": "leather",
    "chainmail": "chainmail",
    "iron": "iron",
    "golden": "golden",
    "diamond": "diamond",
    "netherite": "netherite",
}

# equipment-layer textures are keyed by material, not by the item prefix
ARMOR_LAYER_MATERIAL = {
    "leather": "leather",
    "chainmail": "chainmail",
    "iron": "iron",
    "golden": "gold",
    "diamond": "diamond",
    "netherite": "netherite",
}

# smithing-template art -> the vanilla item texture it is recoloured from.
# `netherite_upgrade` is the frame vanilla puts on a material upgrade; the trim
# templates are here because their frames differ, which is the easiest way to
# tell two of a pack's upgrades apart in an inventory.
SMITHING_TEMPLATES = {
    "netherite_upgrade": "netherite_upgrade_smithing_template",
    "bolt": "bolt_armor_trim_smithing_template",
    "coast": "coast_armor_trim_smithing_template",
    "dune": "dune_armor_trim_smithing_template",
    "eye": "eye_armor_trim_smithing_template",
    "flow": "flow_armor_trim_smithing_template",
    "host": "host_armor_trim_smithing_template",
    "raiser": "raiser_armor_trim_smithing_template",
    "rib": "rib_armor_trim_smithing_template",
    "sentry": "sentry_armor_trim_smithing_template",
    "shaper": "shaper_armor_trim_smithing_template",
    "silence": "silence_armor_trim_smithing_template",
    "snout": "snout_armor_trim_smithing_template",
    "spire": "spire_armor_trim_smithing_template",
    "tide": "tide_armor_trim_smithing_template",
    "vex": "vex_armor_trim_smithing_template",
    "ward": "ward_armor_trim_smithing_template",
    "wayfinder": "wayfinder_armor_trim_smithing_template",
    "wild": "wild_armor_trim_smithing_template",
}

# A trident has no template choice to make: vanilla draws exactly one, and
# every generated trident is that sprite in another colour.
TRIDENT_TEMPLATE = "trident"
# Not an item sprite: the sheet the 3D trident model is wrapped in,
# which lives outside every atlas because a model renderer names it
# directly rather than looking it up in one.
TRIDENT_ENTITY_TEXTURE = "entity/trident/trident.png"

# The vanilla gear a smithing upgrade can be applied to. Not the same two lists:
# there is no leather pickaxe and no wooden helmet, so a base material is only
# valid for the half of the gear set vanilla actually makes it in.
TOOL_BASE_MATERIALS = ("wooden", "stone", "copper", "iron", "golden",
                       "diamond", "netherite")
ARMOR_BASE_MATERIALS = ("leather", "chainmail", "copper", "iron", "golden",
                        "diamond", "netherite")

TOOL_KINDS = ("sword", "pickaxe", "axe", "shovel", "hoe")
ARMOR_KINDS = ("helmet", "chestplate", "leggings", "boots")

# The weapon classes this pack adds, which vanilla has no equivalent of.
#
# Kept apart from TOOL_KINDS for one reason, and it is not that they are
# weapons: every name in that tuple is a vanilla sprite to recolour and a
# vanilla item tag to join, and none of these is either. They are painted from
# shapes.py and named into vanilla's tags by hand - see WEAPON_GEAR_TAGS in
# emit.py. Everything downstream of the texture treats them the same.
WEAPON_KINDS = ("scythe", "dagger", "boomerang")

# Every item in an ore's tool set, in the order the creative tab shows them.
# Use this wherever the behaviour really is shared - models, the language file,
# the repair tag - and one of the narrower tuples where it is not.
ALL_TOOL_KINDS = TOOL_KINDS + WEAPON_KINDS

# What a "melee_hit" ability rides on. All eight, the boomerang included: the
# mod runs this ore's melee abilities on a boomerang's thrown hit as well as on
# a swing, so leaving it out here would have the generator and AbilityEvents
# disagreeing about which items carry an ability - and the generator writes the
# tooltips. A trident is still not here; it has a trigger of its own.
MELEE_KINDS = ALL_TOOL_KINDS

# materials compared against each other to work out which pixels of a tool are
# the wooden handle (identical in every material) and which are the head
HANDLE_REFERENCE_MATERIALS = ("iron", "diamond", "golden")

# Where an ore generates, and what that implies. `rock` is the default rock the
# texture sits in, `template_block` the block that duplicates its smithing
# template, `biomes` the default biome set, and `targets` how the ore feature
# decides which blocks it may replace.
#
# The Overworld and Nether have replaceable-block tags; the End has none, so an
# End ore matches end_stone directly.
DIMENSIONS = {
    "overworld": {
        "rock": "stone",
        "template_block": "minecraft:stone",
        "biomes": "#minecraft:is_overworld",
        "min_y": -64, "max_y": 16,
        "targets": [{"predicate_type": "minecraft:tag_match",
                     "tag": "minecraft:stone_ore_replaceables"}],
        "deepslate_target": {"predicate_type": "minecraft:tag_match",
                             "tag": "minecraft:deepslate_ore_replaceables"},
    },
    "nether": {
        "rock": "netherrack",
        "template_block": "minecraft:netherrack",
        "biomes": "#minecraft:is_nether",
        "min_y": 10, "max_y": 117,
        "targets": [{"predicate_type": "minecraft:tag_match",
                     "tag": "minecraft:base_stone_nether"}],
        "deepslate_target": None,
    },
    "end": {
        "rock": "end_stone",
        "template_block": "minecraft:end_stone",
        "biomes": "#minecraft:is_end",
        "min_y": 0, "max_y": 72,
        "targets": [{"predicate_type": "minecraft:block_match",
                     "block": "minecraft:end_stone"}],
        "deepslate_target": None,
    },
}


class VanillaAssets(object):
    """Lazy, cached reader over the vanilla client jar."""

    def __init__(self, jar_path):
        self.jar_path = jar_path
        self._zip = zipfile.ZipFile(jar_path)
        self._cache = {}
        self._items = None

    @classmethod
    def locate(cls, mod_dir):
        """Find the client-extra jar inside a mod project's Gradle cache."""
        pattern = os.path.join(mod_dir, JAR_GLOB)
        found = sorted(glob.glob(pattern))
        if not found:
            raise VanillaError(
                "no vanilla asset jar under %s\n"
                "  Run a Gradle task in the mod project first (for example "
                "`gradlew build`) so ForgeGradle downloads the Minecraft assets."
                % os.path.join(mod_dir, os.path.dirname(JAR_GLOB))
            )
        return cls(found[-1])

    @property
    def version(self):
        stem = os.path.basename(self.jar_path)
        return stem[len("client-extra-"):-len(".jar")]

    def texture(self, relative):
        """Load `block/stone.png`-style paths, cached, as (w, h, pixels)."""
        if relative in self._cache:
            return self._cache[relative]
        entry = TEXTURE_ROOT + relative
        try:
            data = self._zip.read(entry)
        except KeyError:
            raise VanillaError("%s has no %s" % (os.path.basename(self.jar_path), entry))
        try:
            image = png.read_png(data)
        except png.PngError as exc:
            raise VanillaError("%s: %s" % (entry, exc))
        self._cache[relative] = image
        return image

    def has_texture(self, relative):
        return (TEXTURE_ROOT + relative) in self._zip.namelist()

    def items(self):
        """Every vanilla item id, from the item definitions the jar ships.

        Enough to catch a recipe naming something that no longer exists - ids
        do get renamed between versions, and the alternative is finding out
        from a server log when the data pack fails to load.
        """
        if self._items is None:
            prefix, suffix = "assets/minecraft/items/", ".json"
            self._items = frozenset(
                name[len(prefix):-len(suffix)] for name in self._zip.namelist()
                if name.startswith(prefix) and name.endswith(suffix))
        return self._items

    def raw(self, relative):
        """The bytes of a texture-folder file, unread and uninterpreted.

        For the files beside a texture rather than the texture: an animated
        block ships a `.png.mcmeta` naming its frames, and a recolour changes
        none of what that file says. Copying it verbatim is both the correct
        answer and the only one that stays correct when Mojang retimes an
        animation.
        """
        entry = TEXTURE_ROOT + relative
        try:
            return self._zip.read(entry)
        except KeyError:
            raise VanillaError("%s has no %s"
                               % (os.path.basename(self.jar_path), entry))

    def block(self, name):
        return self.texture("block/%s.png" % name)

    def item(self, name):
        return self.texture("item/%s.png" % name)

    def equipment_layer(self, layer, material):
        return self.texture("entity/equipment/%s/%s.png" % (layer, material))
