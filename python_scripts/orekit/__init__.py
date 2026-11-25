"""orekit - build a Minecraft ore mod's assets from JSON ore definitions.

    spec     read and validate the ore definition files
    vanilla  pull template textures out of the Minecraft jar Gradle downloaded
    recolor  repaint those templates from an ore's three colours
    emit     write textures, models, data and runtime definitions into the mod
    png      stdlib PNG reader/writer used by the rest

The CLI wrapper is `generate_ore_mod.py` one directory up.
"""

__all__ = ["spec", "vanilla", "recolor", "emit", "png"]
