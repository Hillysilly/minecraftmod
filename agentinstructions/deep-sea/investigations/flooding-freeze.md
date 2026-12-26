# The freeze on entering (19 Sep 2026)

[agentinstructions](../../README.md) / [deep-sea](../README.md) / investigations / flooding-freeze

The sea was flooding its own air pockets, one chunk at a time, on the server thread.

> The sea level of 256 and the floor heights here are from before the floors were terraced.

## The report

My game froze when I ented the deep sea dimension, check that chunk/biome loading is optimized
I believe this issue is caused by the biome generation or the clam/sea stars

It occured after the shallow ocean was implemented, check deep sea.md

What additional debug information is useful,

## The answer: the ocean was flooding its own air pockets

The thing that cracked it was the detail that **the mobs freeze**. A rendering
problem does not stop mobs; a blocked server thread does. With the game live
and frozen, `jstack` on the running JVM caught the server thread here:

```
FlowingFluid.tick
  FlowingFluid.spread
    FlowingFluid.spreadTo
      Level.setBlock
        Level.markAndNotifyBlock
          ServerLevel.updateNeighborsAt
            LiquidBlock.neighborChanged
              FluidInteractionRegistry.canInteract
                Level.getFluidState
                  Level.getChunkAt
                    ServerChunkCache.getChunk     <- BLOCKS, generating a chunk
                      BlockableEventLoop.managedBlock
```

Read from the bottom: **water is flowing, and a single block of flow is
generating an entire chunk, synchronously, on the server thread.**

Every block of spreading water fires a neighbour update. The update asks
`FluidInteractionRegistry.canInteract` whether the neighbour is something the
fluid reacts with, which needs that neighbour's fluid state, which needs its
chunk - and at the edge of the loaded area that chunk does not exist yet, so
the server thread stops and generates it. Which loads more water next to more
air, and so on. That is why it happens **on entering**: the loading frontier is
exactly where the unloaded neighbours are.

### Why there was flowing water at all

`sea_level` is 256 and the dimension is water from the seafloor up to it, all
of it source blocks, which are stable and never flow. Unless something digs a
hole in them. Three features did, in every biome:

| feature | what it leaves behind |
|---|---|
| `minecraft:amethyst_geode` | hollow - its `filling_provider` is literally `minecraft:air` |
| `minecraft:monster_room`, `minecraft:monster_room_deep` | a hollow room with a spawner |
| `minecraft:lake_lava_underground`, `lake_lava_surface` | a basin with air above the lava |

All three were inherited from the vanilla biome the Deep Sea was first copied
from, and then copied again into all five shallow biomes and all three
deep-ocean ones. On land they are fine. Two hundred blocks under an ocean each
one is a bubble the sea has to fill, a few hundred blocks of flow apiece, with
a neighbour update on every one of them.

This is also why it started when the shallow ocean landed, which is what the
note above says and what kept pointing the wrong way: before that there was
one biome and a flat floor, and the shallow ocean turned it into nine biomes
with a real seabed - nine copies of the feature list, and terrain for the
dungeons and geodes to actually generate in.

### Fixed

* Those five features removed from all nine biomes of the dimension -
  `coral_reef`, `mangrove_jungle`, `island_chain`, `shallow_ocean`,
  `volcanic_shallows`, `deep_sea`, `graveyard`, `hydrothermal_vents`,
  `poison_vents`.
* Vanilla's carvers taken off every biome. They do not make air - with
  `aquifers_enabled: false` a carved cell below sea level becomes water and no
  fluid tick is scheduled - but they place **lava** below their configured lava
  level, and lava meeting an ocean is the same cascade by another road. Caves
  came back afterwards on purpose and without the lava: see [caves](../terrain/caves.md).

**This only helps in a new world.** The air pockets in a world that already
generated are already there.

### Also removed, same family

`BubbleColumnBlock.updateColumn` walks upward from a magma block or soul sand
with **no bound at all** while the block above it is water, rewriting every
block as it goes. In a vanilla ocean that is thirty blocks. Here it is the
whole 238 from the basin floor to sea level, every time the column ticks.

* `minecraft:underwater_magma` dropped from all nine biomes. It is an
  ocean-floor decoration in vanilla and a full-height whirlpool here.
* The graveyard's surface rule used soul sand for its patches, which does the
  same thing upward. It is bone block now - the same colour story without the
  physics.

The volcanic shallows still have a magma floor, because the plan asks for one
in as many words. Its floor sits at 205-280 so the columns are short, but if
that biome turns out to lag on its own, this is the reason.

## What it was not - all measured, all ruled out

Console commands throw on the dedicated server here ([details](../../engineering/build-and-run.md)), so
`/debug start` was unavailable. A throwaway `ChunkBench` class was added to the
mod, run, and removed: 25 chunks per dimension at coordinates nothing had
touched, timed by stage.

**Not worldgen.** A Deep Sea chunk generates *faster* than an overworld one:

| stage, 25 chunks | overworld | deep sea |
|---|---|---|
| biomes | 546 ms | 101 ms |
| noise | 1257 ms | 1204 ms |
| surface | 214 ms | 188 ms |
| carvers | 75 ms | 38 ms |
| features | 894 ms | 1070 ms |
| light | 1088 ms | 1115 ms |
| **total** | **115-261 ms/chunk** | **82-119 ms/chunk** |

**Not the biomes.** Biome selection is the cheapest stage down there and five
times cheaper than the overworld's.

**Not the clams and starfish.** 0 to 2.4 block entities per chunk, and only on
reef floor. A chest costs the same.

**Not the fog bands.** 26.2 uses fog distance as a shader uniform only - there
is no fog-based section culling in `LevelRenderer` - so `fog_end: 480` costs
nothing and lowering it would save nothing.

## Fixed along the way, while the cause was still unknown

These are all real and all worth keeping. None of them was the freeze.

* **The arrival stall.** `DeepSeaKeyItem.arrival()` called
  `destination.getChunk(...)` to find the ground height at the arrival
  coordinate - a blocking chunk generation on the server thread, at a
  coordinate that by definition has never been generated. **531-592 ms**
  measured. It asks `ChunkGenerator.getBaseHeight` now, which runs the density
  functions down one column and needs no chunk at all: **1 ms**. Same family of
  bug as the one above, found the same way.
* **A draw ceiling per depth band.** A Deep Sea chunk has 20 non-air sections
  out of 24 against an overworld chunk's 8-9, and water is transparent, so the
  client's occlusion walk never stops and it builds every section in the box -
  about 22,000 of them at render distance 16. Each band now carries a
  `render_distance` taken from its own sight distance (`seabands.json`), and
  `sea/SeaViewDistance.java` applies it with
  `ClientboundSetChunkCacheRadiusPacket`. It is a ceiling and never a floor, it
  does not touch the player's own settings, band changes settle for two seconds
  so treading water on a boundary does not thrash the renderer, and it repeats
  every five seconds because vanilla re-broadcasts the radius on dimension
  change. This is a frame-rate fix, not the freeze fix.
* **Density function caching.** `shelf_shape` was the one noise router input
  with no `flat_cache` on it, and `relief` was evaluating two
  `old_blended_noise` samples everywhere when the second is reef-only and was
  being multiplied by a zero mask outside it. `relief` selects on that mask
  with `range_choice` now. New file:
  `density_function/deep_sea/reef_gate.json`.

## Still on the table

**Compress the dimension vertically.** The visual depth comes from the fog
bands, not the block count. Moving `sea_level` from 256 to about 128 and
scaling the floor splines and the bands to match would take the water column
from 20 sections to 12 and halve the client's work. Only worth doing if the
draw ceiling turns out not to be enough.
