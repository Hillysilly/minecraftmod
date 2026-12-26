# Ore templating

[agentinstructions](../README.md) / ore-templating

One JSON file per ore, and a generator that recolours vanilla's art and writes every file the game needs.

## Design

```
oredefs/*.json      ─┐
weapondefs/*.json    │
blockdefs/*.json     │
vanilladefs/*.json   ├─▶ generate_ore_mod.py ─▶ minecraftMod/src/main/resources/
abilities.json       │                            textures, models, data, and
seabands.json        │                            the definitions the mod reads
tiers.json          ─┘
```

1. **Describe.** Only a name and three colours (shadow, base, highlight) are required.
2. **Generate.** The script reads vanilla's textures from the `client-extra` jar that ForgeGradle
   downloaded, works out which pixels are the material, and recolours them along the three-colour
   ramp. Where vanilla has no art to borrow (an anchor, a scythe), `orekit/shapes.py` paints it
   through the same ramp. It also writes models, loot tables, recipes, tags and worldgen.
3. **Register.** The mod reads the same definitions at startup and registers what it finds.

Both sides check each other. The generator refuses an unknown ability, block or sound, and the mod
reports at startup anything declared that it does not implement.

## Where the code is

| Part | Generator (`python_scripts/orekit/`) | Mod |
| --- | --- | --- |
| Ores and gear | `spec.py`, `emit.py`, `alloy.py`, `tiers.py` | `ore/` |
| Abilities | `abilities.py` | `ability/` |
| Terrain blocks | `blocks.py` | `block/` |
| Special weapons | `weapons.py` | `weapon/` |
| Vanilla overrides | `overrides.py` | `vanilla/` |
| Textures | `recolor.py`, `shapes.py`, `png.py`, `vanilla.py` | |

Every key, its default and its allowed values are in
[`ORE_MOD.md`](../../python_scripts/ORE_MOD.md). The separate 16x16 texture script,
`generate_ores.py`, has [`ORES.md`](../../python_scripts/ORES.md).

## Choosing a recolour

| Function | Use it for |
| --- | --- |
| `recolor_all` | a source that uses its whole range of brightness: gems, ingots |
| `recolor_terrain` | a source with little contrast, or most of it dark: ground, a rod, hearts |
| `recolor_matched` | a second texture that must match a first: a trident's model sheet |

A palette's three colours are not evenly spaced in brightness, and a ramp only helps if the texture
uses all of it. Look at the result: neither fault can be seen in the code.

## Pages

| Page | What is in it |
| --- | --- |
| [ores.md](ores.md) | What one ore JSON produces, the ores shipped, and why a deliberately ordinary one was added. |
| [smithing-templates.md](smithing-templates.md) | Gear that is upgraded in a smithing table instead of crafted, as netherite is. |
| [abilities.md](abilities.md) | What an ore's gear does beyond being gear: one catalog, checked by both sides. |
| [ocean-line.md](ocean-line.md) | Drowned mithril to abyssal aquamarine: the two water ores as one chain. |
| [terrain-blocks.md](terrain-blocks.md) | Ground and stone that belong to no ore: one JSON each, and why ground is recoloured differently. |
| [vanilla-overrides.md](vanilla-overrides.md) | Changing the stats and drops of things the base game already has, and what cannot be changed from data. |
| [bugs-fixed.md](bugs-fixed.md) | Faults in the generated data, each with how it showed and what caused it. |
