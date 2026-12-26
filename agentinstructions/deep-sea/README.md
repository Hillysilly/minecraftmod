# The Deep Sea

[agentinstructions](../README.md) / deep-sea

A dimension that is water from the bedrock to the build height, in four depth zones, each harder to survive.

## Design

```
 y 383  build height
 y 320  sea level ─────────────── spawn island at 0,0; volcanoes break the surface
 y 250  shallow ocean             reef, mangrove, islands, volcanic, plain shelf
 y 100  normal ocean              one biome so far
 y   0  deep ocean                graveyard, deep sea, poison vents, hydrothermal vents
 y -50  abyss                     kept for the boss
```

Four systems, each its own group of pages:

- **Terrain.** One noise field, `zone`, decides both the height of the floor and the biome, so the
  two cannot disagree. Density functions set the floors. Everything that needs to know about more
  than one column (shelves, vents, craters) is a Java feature on top, and only adds rock.
- **Biomes.** Each belongs to one zone. Their shares are measured percentiles of the noise.
- **Depth.** [Crushing depth](depth/crushing-depth.md) decides how deep your armour lets
  you go; [depth bands](depth/depth-bands.md) decide how far you can see. Both read
  `python_scripts/seabands.json`.
- **Inhabitants.** See [mobs](../mobs/README.md).

You get there and back with the Deep Sea Key, which always arrives on
[the spawn island](terrain/spawn-island.md).

## Rules

1. **No feature or biome may move a floor off its level.** Islands and volcanoes in the shallow
   zone are the only exception. Read [the depth zones](terrain/depth-zones.md) first.
2. **Never leave air below the waterline.** The sea flows into it and stops the server thread:
   [the freeze](investigations/flooding-freeze.md).
3. **A feature may touch only its own chunk and the eight round it,** for reads as well as writes.
4. **An ore's y range must hold rock** in the zones where it should be found.
5. **Measure noise before cutting it.** Guessed thresholds have been wrong every time.
6. **Terrain changes only show in new chunks.** Test in a new world.

## Where the code is

`dimension/`, `sea/` (bands, crushing, depth meter), `worldgen/` (features and density functions),
`deep/`, `reef/`, `fluid/`, and `client/SeaFog`. The JSON is in
`src/main/resources/data/hillysillymod/worldgen/`, part of it written by `emit.py`.

In the code but not written up here yet: fissures (`FissureFeature`), undercuts and boulders
(`UndercutFeature`, `BoulderStructure`), brimstone patches and giant coral. Their class comments
explain them.

## Pages

| Page | What is in it |
| --- | --- |
| [todo.md](todo.md) | The user's own short notes, kept as written. Some are done; check against the other pages first. |
| [terrain/depth-zones.md](terrain/depth-zones.md) | Four fixed floor heights, which biomes belong to each, how the staircase is built, and what not to break. |
| [terrain/caves.md](terrain/caves.md) | Worm caves, ravines and rare cheese caverns: which mechanism makes each, and how they were tuned. |
| [terrain/cliff-shelves.md](terrain/cliff-shelves.md) | Rock ledges growing out of the cliffs between zones, and the 16-block limit on any feature. |
| [terrain/slabs-and-spikes.md](terrain/slabs-and-spikes.md) | Rock for the flat seabed, proof that it leaves the floors alone, and why none stand on the spawn island. |
| [terrain/vents.md](terrain/vents.md) | Hydrothermal and poison vents: flush patches with a raised lip, and exactly one poison core each. |
| [terrain/abyssal-lava.md](terrain/abyssal-lava.md) | Dark lava that never turns to obsidian, a burn that works under water, and two textures no server could check. |
| [terrain/volcanoes.md](terrain/volcanoes.md) | Cones that break the surface with lava at the top, and the one feature that removes terrain. |
| [terrain/spawn-island.md](terrain/spawn-island.md) | The grass island at 0,0, the density function it needed, and the key that always arrives there. |
| [depth/crushing-depth.md](depth/crushing-depth.md) | How deep each armour lets you go, the damage below that, and why each tier reaches the next one's ore. |
| [depth/depth-bands.md](depth/depth-bands.md) | Sight, fog and darkness by height, chosen from the player's own y on every frame. |
| [depth/depth-meter.md](depth/depth-meter.md) | The instrument that reads out the sea floor's y and how far down it is. |
| [biomes/plan.md](biomes/plan.md) | The original brief, biome by biome, with what is DONE and what is FUTURE. Kept as written. |
| [biomes/shallow-ocean.md](biomes/shallow-ocean.md) | The five shelf biomes against the plan: what is the same, what is different and why. |
| [biomes/biome-ratios.md](biomes/biome-ratios.md) | How the shelf and the deep ocean are divided up, and why every cut is a measured percentile. |
| [biomes/flavour-blocks.md](biomes/flavour-blocks.md) | Sixteen decorative blocks, one or two per biome. Creative only: none of them generate. |
| [biomes/mob-spawning.md](biomes/mob-spawning.md) | Every mob spawns everywhere for now, from one switch, with two depth limits. |
| [investigations/flooding-freeze.md](investigations/flooding-freeze.md) | The sea was flooding its own air pockets, one chunk at a time, on the server thread. |
| [investigations/missing-chunks.md](investigations/missing-chunks.md) | A view-distance ceiling sent from the server threw away chunks the client was still being sent. |
| [investigations/jagged-divides.md](investigations/jagged-divides.md) | Two terrain reports from before the floors were terraced, with what was measured. |
