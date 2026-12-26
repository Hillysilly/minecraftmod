# Biome flavour blocks

[agentinstructions](../../README.md) / [deep-sea](../README.md) / biomes / flavour-blocks

Sixteen decorative blocks, one or two per biome. Creative only: none of them generate.

Sixteen decorative blocks, one or two per biome, in the mod's creative tab.
**None of them generate.** They are `blockdefs` and nothing more: a blockdef
writes a block, its item, models, loot table and name, and touches no
worldgen. The blocks that actually appear in the world are placed by the
surface rules in `noise_settings/deep_sea.json`, and none of these are named
there. Checked, not assumed - a grep for each of the sixteen across the whole
`worldgen/` tree finds nothing.

| biome | blocks |
|---|---|
| abyss | Abyssal Slate, Anglerlight Calcite |
| deep ocean | Pressure Shale |
| graveyard | Ossuary Chalk, Grave Silt |
| hydrothermal vents | Cinder Crust, Blacksmoker Glass |
| poison vents | Brimstone Crust |
| normal ocean | Driftstone |
| coral reef | Bleached Reefrock, Sunlit Sandstone |
| mangrove jungle | Tanglepeat, Brackish Clay |
| island chain | Castaway Granite |
| volcanic shallows | Pumice, Ashfall Tuff |

Each is a vanilla template recoloured, and the template is chosen for its
*grain* rather than its colour - prismarine's cells for dead coral, rooted
dirt's roots for a mangrove floor, diorite's speckle for pumice's froth,
tuff's banding for rock that has been squeezed. Each definition carries a
`_why` saying which and why.

## Measured

Every one registers (21 terrain blocks now, up from 5), the server boots with
zero registry errors, and a client loads the whole mod with **0 missing
textures or models**.

Mean luminance runs from 37 (Blacksmoker Glass) to 186 (Sunlit Sandstone) with
nothing near-black - the check that matters after the abyssal aquamarine
leggings, where a palette whose shadow and base were both effectively black
turned 58 of 104 pixels into the same colour.

## Not verified

Nobody has put two of them side by side. They are legible and distinct by the
numbers, but whether Pressure Shale and Ashfall Tuff read as different rocks
in a wall, or Abyssal Slate reads as anything at all in a biome with a render
distance of four chunks, is a question for a creative world.
