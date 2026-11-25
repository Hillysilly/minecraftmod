#!/usr/bin/env python3
"""Build the Hillysilly Mod's ores from JSON definitions.

Every ore in `oredefs/` becomes a full set of content in the mod: an ore block
(plus a deepslate form), a storage block, a drop item, a raw item, eight tools
and four armour pieces, with textures recoloured from vanilla where there is
vanilla art to recolour and painted where there is not, plus the models,
loot tables, recipes, tags and worldgen to go with them. The normalised
definitions are copied into the mod's resources, and the mod reads those at
startup to decide what to register - so adding an ore means adding one JSON
file here and re-running this script.

Usage:
    python generate_ore_mod.py                    # oredefs/ -> ../minecraftMod
    python generate_ore_mod.py --check            # validate definitions only
    python generate_ore_mod.py --preview out/ores.png
    python generate_ore_mod.py --defs oredefs --mod ../minecraftMod
    python generate_ore_mod.py --blocks blockdefs

Textures are read out of the `client-extra` jar that ForgeGradle already
downloaded into the mod's `.gradle` cache, so no vanilla assets are stored in
this repo and the templates always match the Minecraft version being built.
"""

import argparse
import os
import sys

from orekit import (abilities, bands, blocks, emit, overrides, png, recolor,
                    spec, tiers, vanilla, weapons)

HERE = os.path.dirname(os.path.abspath(__file__))
DEFAULT_DEFS = os.path.join(HERE, "oredefs")
DEFAULT_MOD = os.path.normpath(os.path.join(HERE, os.pardir, "minecraftMod"))
DEFAULT_MODID = "hillysillymod"
DEFAULT_TIERS = os.path.join(HERE, "tiers.json")
DEFAULT_ABILITIES = os.path.join(HERE, "abilities.json")
DEFAULT_WEAPONS = os.path.join(HERE, "weapondefs")
DEFAULT_BLOCKS = os.path.join(HERE, "blockdefs")
DEFAULT_BANDS = os.path.join(HERE, "seabands.json")
DEFAULT_OVERRIDES = os.path.join(HERE, "vanilladefs")


def build_sheet(tiles, scale=4, pad=2, columns=12):
    """Lay the generated 16x16 textures out in a grid for a quick eyeball."""
    if not tiles:
        raise emit.EmitError("no 16x16 textures to preview")
    columns = min(columns, len(tiles))
    rows = (len(tiles) + columns - 1) // columns
    size = 16 * scale
    background = (26, 26, 30, 255)
    width = columns * size + pad * (columns + 1)
    height = rows * size + pad * (rows + 1)
    sheet = [[background] * width for _ in range(height)]
    for index, pixels in enumerate(tiles):
        big = png.upscale(pixels, scale)
        ox = pad + (index % columns) * (size + pad)
        oy = pad + (index // columns) * (size + pad)
        for y, row in enumerate(big):
            sheet[oy + y][ox:ox + size] = row
    return sheet


def main(argv=None):
    parser = argparse.ArgumentParser(
        description="Generate Hillysilly Mod ore content from JSON definitions.")
    parser.add_argument("--defs", default=DEFAULT_DEFS, metavar="DIR",
                        help="directory of ore definitions (default: oredefs)")
    parser.add_argument("--mod", default=DEFAULT_MOD, metavar="DIR",
                        help="the mod project to write into (default: ../minecraftMod)")
    parser.add_argument("--modid", default=DEFAULT_MODID,
                        help="mod id to namespace everything under (default: %s)"
                             % DEFAULT_MODID)
    parser.add_argument("--tiers", default=DEFAULT_TIERS, metavar="PATH",
                        help="mining tiers past netherite (default: tiers.json)")
    parser.add_argument("--weapons", default=DEFAULT_WEAPONS, metavar="DIR",
                        help="directory of special weapon definitions "
                             "(default: weapondefs)")
    parser.add_argument("--blocks", default=DEFAULT_BLOCKS, metavar="DIR",
                        help="directory of terrain block definitions "
                             "(default: blockdefs)")
    parser.add_argument("--bands", default=DEFAULT_BANDS, metavar="PATH",
                        help="depth bands of the Deep Sea "
                             "(default: seabands.json)")
    parser.add_argument("--vanilla", default=DEFAULT_OVERRIDES, metavar="DIR",
                        help="directory of changes to vanilla items and blocks "
                             "(default: vanilladefs)")
    parser.add_argument("--abilities", default=DEFAULT_ABILITIES, metavar="PATH",
                        help="the abilities the mod implements "
                             "(default: abilities.json)")
    parser.add_argument("--mc-jar", metavar="PATH",
                        help="vanilla client-extra jar to take templates from "
                             "(default: found in the mod's Gradle cache)")
    parser.add_argument("--check", action="store_true",
                        help="validate the definitions and exit without writing")
    parser.add_argument("--preview", metavar="PATH",
                        help="also write a contact sheet of every 16x16 texture")
    parser.add_argument("--list-templates", action="store_true",
                        help="print the vanilla templates a definition may name")
    parser.add_argument("--list-abilities", action="store_true",
                        help="print the abilities a definition may name")
    args = parser.parse_args(argv)

    if args.list_templates:
        for label, table in (("ore_template", vanilla.ORE_TEMPLATES),
                             ("ore_rock", vanilla.ROCK_TEMPLATES),
                             ("worldgen.dimension", vanilla.DIMENSIONS),
                             ("storage_template", vanilla.BLOCK_TEMPLATES),
                             ("item_template / raw_template", vanilla.ITEM_TEMPLATES),
                             ("block template", vanilla.TERRAIN_TEMPLATES),
                             ("tool_template", vanilla.TOOL_TEMPLATES),
                             ("armor_template", vanilla.ARMOR_TEMPLATES),
                             ("smithing.template.texture",
                              vanilla.SMITHING_TEMPLATES)):
            print("%s:\n  %s" % (label, "  ".join(sorted(table))))
        for label, materials in (
                ("smithing.base_tool", vanilla.TOOL_BASE_MATERIALS),
                ("smithing.base_armor", vanilla.ARMOR_BASE_MATERIALS)):
            print("%s:\n  %s  (or the name of another ore in this pack)"
                  % (label, "  ".join(sorted(materials))))
        return 0

    if args.list_abilities:
        catalog = abilities.load(args.abilities)
        if not len(catalog):
            print("no abilities in %s" % args.abilities)
            return 0
        for name in catalog.names:
            entry = catalog.entry(name)
            print("%s  (%s)" % (name, entry["trigger"]))
            print("  %s" % entry["summary"])
            for key, schema in sorted(entry["params"].items()):
                default = ("default %r" % (schema["default"],)
                           if "default" in schema else "required")
                allowed = ("one of %s" % ", ".join(schema["values"])
                           if schema["type"] == "choice" else schema["type"])
                print("    %-12s %-10s %-16s %s"
                      % (key, allowed, default, schema.get("doc", "")))
        return 0

    try:
        ladder = tiers.load(args.tiers)
        catalog = abilities.load(args.abilities)
        if len(catalog):
            print("abilities: %s" % "  ".join(catalog.names))
        if ladder.custom:
            print("mining tiers past netherite: %s" % " < ".join(ladder.custom))
        ores = spec.load_directory(args.defs, ladder, catalog)
        arms = weapons.load_directory(args.weapons, args.modid, catalog)
        terrain = blocks.load_directory(args.blocks, args.modid, ladder)
        depths = bands.load(args.bands, emit.DEEP_SEA_MIN_Y,
                            emit.DEEP_SEA_HEIGHT)
        tweaks = overrides.load_directory(args.vanilla)
        print("read %d ore definition(s) from %s"
              % (len(ores), os.path.relpath(args.defs, HERE)))
        for ore in ores:
            where = ore["worldgen"]["dimension"]
            if not ore["worldgen"]["naturally_spawns"]:
                where = "alloy only" if ore["alloy"]["enabled"] else "not generated"
            print("  %-16s %-14s %s" % (ore["name"], ore["display_name"], where))
        for weapon in arms:
            if weapon["scaling"] is not None:
                sc = weapon["scaling"]
                print("  %-16s %-14s length %d-%d, %.1f damage/block"
                      % (weapon["name"], weapon["display_name"],
                         sc["min_length"], sc["max_length"],
                         sc["damage_per_block"]))
            else:
                print("  %-16s %-14s %.1f damage, %.2f/sec"
                      % (weapon["name"], weapon["display_name"],
                         weapon["damage"], weapon["attack_speed"]))
        for block in terrain:
            drops = block["drops"] or "itself"
            print("  %-16s %-14s %s, drops %s"
                  % (block["name"], block["display_name"],
                     block["template"], drops))
        for band in (depths or {}).get("bands", []):
            print("  %-16s %-14s y %d..%d, sight %.0f-%.0f%s"
                  % (band["name"], band["display_name"],
                     band["min_y"], band["max_y"],
                     band["fog_start"], band["fog_end"],
                     "" if band["night_vision"] else ", fixed"))
        if depths:
            print("  %-16s %s blocks" % ("band blend", depths["blend"]))
        for tweak in tweaks:
            print("  %-16s %s" % (tweak["kind"], tweak["target"]))
        if args.check:
            print("definitions are valid")
            return 0

        if not os.path.isdir(args.mod):
            raise emit.EmitError("no such mod directory: %s" % args.mod)
        assets = (vanilla.VanillaAssets(args.mc_jar) if args.mc_jar
                  else vanilla.VanillaAssets.locate(args.mod))
        print("templates from Minecraft %s" % assets.version)

        emitter = emit.Emitter(assets, args.mod, args.modid, ladder,
                               catalog=catalog)
        removed = emitter.emit_all(ores, arms, tweaks, terrain, depths)

        print("wrote %d file(s) into %s"
              % (len(emitter.written), os.path.join(args.mod, "src", "main", "resources")))
        print("  %d new, %d changed, %d already current"
              % (emitter.created, emitter.updated, emitter.unchanged))
        if removed:
            print("  removed %d stale file(s) from a previous run" % len(removed))

        if args.preview:
            sheet = build_sheet(emitter.tiles)
            folder = os.path.dirname(os.path.abspath(args.preview))
            if folder and not os.path.isdir(folder):
                os.makedirs(folder)
            with open(args.preview, "wb") as handle:
                handle.write(png.encode_png(sheet))
            print("preview: %s (%d textures)" % (args.preview, len(emitter.tiles)))
    except (spec.SpecError, emit.EmitError, recolor.RecolorError,
            tiers.TierError, vanilla.VanillaError, png.PngError,
            abilities.AbilityError, weapons.WeaponError, blocks.BlockError,
            bands.BandError, overrides.OverrideError) as exc:
        sys.stderr.write("error: %s\n" % exc)
        return 1
    except (IOError, OSError) as exc:
        sys.stderr.write("error: %s\n" % exc)
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main())
