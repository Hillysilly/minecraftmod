# Bugs to fix

I think something broke the depth of the world, everything seems to be shallow sea depth, revert it back to when everything was more jaged

THere is also some chuncks that just don't load, it might be a certain biome?

In the graveyard biome, don't make the floor bones, just put skeletons

Even less jaged

all of these bugs are better, but not fixed

  
# Fixed bugs

My game froze when I ented the deep sea dimension, check that chunk/biome loading is optimized
I believe this issue is caused by the biome generation or the clam/sea stars

It occured after the shallow ocean was implemented, check deep sea.md

What additional debug information is useful,

---

# Investigation, 19 Sep 2026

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
  came back afterwards on purpose and without the lava: see *Caves* below.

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

Console commands throw on the dedicated server here (see the bottom), so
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

# Caves, 19 Sep 2026

Separate from the freeze, and a shape complaint rather than a performance one:
too many caves, and the wrong kind. Wanted worm caves and ravines; not wanted
the big rounded cheese caverns or the sheets.

Both of the unwanted shapes came from the same place, and it was not the
carvers - it was the terrain itself. `final_density` subtracted a density
function called `cave_entrances`, which is `|noise| - threshold`. The absolute
value of a smooth 3D noise sits near zero on the *surfaces* where that noise
crosses zero, so what it carves is sheets; and near the seafloor, where the
threshold opened up to 0.16, those sheets fattened into rounded blobs. Sheets
and cheese, from one line. It is gone, and `final_density` is now just the
interpolated terrain.

Caves are carvers now, which is the tool that actually walks a path and hollows
around it:

| carver | from | probability | y |
|---|---|---|---|
| `hillysillymod:worm_cave` | vanilla `minecraft:cave` | 0.11 | -56 to 210 |
| `hillysillymod:ravine` | vanilla `minecraft:canyon` | 0.03 | 0 to 200 |

Two changes from the vanilla configs they are copied from:

* **`lava_level` is pinned to the bottom of the world.** Vanilla puts it at
  `above_bottom: 8`, which is y=-56 here, and a carver below its lava level
  places lava instead of the aquifer substance. At `above_bottom: 0` the only
  block underneath it is bedrock, which no carver may replace, so no lava is
  ever placed and the cascade above cannot come back through this door.
* **The `y` ranges are widened and the probabilities raised to match.**
  Vanilla's are written for a world whose surface is at 63; ours is anywhere
  from 18 in the basin to 285 on a volcano, so a carver rolled at a fixed depth
  is usually buried. These are the two numbers to turn if there are still too
  many caves, or not enough.

They also carve this dimension's own floor, which vanilla's tag does not cover:
`hillysillymod:carver_replaceables` is `#minecraft:overworld_carver_replaceables`
plus sea stone, sea dirt, scoria, blackstone, basalt, smooth basalt, soul soil
and magma. Our own tag rather than an addition to the vanilla one, so nothing
changes for the overworld. Bone block is deliberately left out - it is a
surface patch in the graveyard and nothing else.

# Terrain, 20 Sep 2026

Three reports after the cave change, measured with a throwaway `BiomeProbe`
class (added, run, removed) that samples the biome source and the chunk
generator directly - no chunks generated, 63,000 samples in about a second.

## Only ever seeing one deep-ocean biome

Not a bug in the split - all nine biomes generate. The problem was **size and
share**, and both were bad:

* **Bands were enormous.** A 12,000-block transect crossed 19 of them,
  averaging 630 blocks and running to **2,416** at the widest. At swimming
  speed that is eight minutes in one biome. `temperature.json` was on vanilla's
  `xz_scale: 0.25`, which is written for a world you cross on a horse or
  through a portal. It is **0.8** now.
* **The shares were lopsided.** The basin was cut at -0.35 / 0.15 / 0.55, which
  are round numbers against a field that is a bell centred on zero, so the
  graveyard was getting the cold tail and nothing else: **4.9%** of the
  dimension against the poison vents at 23.7%.

The cuts are the field's own quartiles now, measured over 42,000 samples of the
basin - **-0.249, 0.008, 0.265**. The result:

| | before | after |
|---|---|---|
| graveyard | 4.9% | 16.7% |
| deep_sea | 26.3% | 16.6% |
| poison_vents | 23.7% | 16.7% |
| hydrothermal_vents | 11.9% | 16.7% |

The shelf is cut on the same percentiles, because raising the frequency moved
those too and the coral reef had dropped to 3%. It is back to about a fifth of
the flat shelf, where it was.

**These numbers are tied to each other.** The quartiles come from
`temperature.json`'s `xz_scale`; change the frequency and they move. Re-measure
rather than guess.

## Magma islands above the waterline

A volcano that breaks the surface was skinned with magma block all the way up,
so the island it makes is a griddle. The surface rule now checks `y_above 256`:
above the waterline the lava has met air and cooled, so it is basalt over
smooth basalt, and magma stays below the water where the heat belongs.

## The jagged divides between depths

The drop from the shelf into the basin lives in the `floor_height` spline - 185
down to 60 across a quarter of the continentalness range - and it was a clean
ramp. What used to break it up was the density-field cave carve, which went
when the cheese caves and sheets went: it was one mechanism doing both jobs.

Jaggedness is back on the floor rather than in the rock. New
`density_function/deep_sea/floor_jag.json`, added inside `floor_height`'s
existing `flat_cache` - the same place vanilla keeps its own jaggedness term -
and made of vanilla's `jagged` noise, which is what the mountain peaks are cut
with:

* A spline over `shelf_shape` decides **where**: zero on the flat shelf, zero
  on the flat basin, full in the middle where the floor is falling away.
* Two noise scales decide **how much**: `xz_scale 1500` at amplitude 34 cuts
  the divide into spurs and bays about forty blocks across, and `xz_scale 4200`
  at amplitude 22 breaks the faces of those into ledges. One scale alone reads
  as rolling hills - the first attempt used only the coarse one and measured
  barely rougher than flat ground.
* `half_negative` keeps the spikes pointing up: positives pass through,
  negatives are halved, so the divide gains towers more than it gains holes.

Measured, as mean height change between samples four blocks apart:

| | before | after |
|---|---|---|
| flat shelf (y>190) | 1.0 blocks | 1.2 |
| **the divide (120-190)** | **2.2** | **3.4, worst 18** |
| basin (y<120) | 1.6 | 2.2 |

A sample run across one divide: `121 131 135 122 123 134 125 131 139 130 122
127 135 139 140 139 123 121 137 139 153` - ten to sixteen block steps with
reversals, which is spurs and gullies rather than a hillside.

`preliminary_surface_level`'s upper bound went from `floor_height + 16` to
`+ 24` along the way. The jaggedness is inside `floor_height` so it did not
need raising for that, but the reef cove noise doubles `relief` inside a reef
and 16 was already marginal there.

# Chunks that stop loading, 20 Sep 2026

**Mine, and a bad one.** Symptom: entering the Deep Sea is fine, then after
moving around, chunks stop arriving and leave holes that do not heal.

The draw ceiling was the cause. The first version sent
`ClientboundSetChunkCacheRadiusPacket` from the server, which looked tidy - it
touches no settings and needs nothing given back. What it actually does is
resize the **client's chunk storage**, and the server went on sending at its
own view distance. So every chunk past the ceiling arrived, failed
`ClientChunkCache`'s range check and was thrown away:

```
[Render thread/WARN] ClientChunkCache: Ignoring chunk since it is not in the
view range: -17, -4
```

**2,577 of them in one session.** The server then believed the client had
those chunks and never sent them again, so the holes only healed by travelling
far enough to be re-tracked.

## Fixed

The ceiling writes `Options.renderDistance` again, which is where it started
and where it should have stayed. The client's storage is sized from what the
*server* says, and with the option written the server only ever sends less:

* **Single-player.** `IntegratedServer.tickServer` copies the client's render
  distance onto the player list every tick, so the server follows the ceiling
  down and broadcasts the matching radius itself. Storage and sends agree.
  (This is also why the server-side `PlayerList.setViewDistance` route cannot
  work here - the integrated server overwrites it on the next tick.)
* **A real server.** The client asks for less than it is offered, which is the
  ordinary case for anyone playing below the server's view distance. Storage
  stays sized to the server's radius and nothing is dropped.

The known cost of writing the option is that it flips the graphics preset to
Custom as a side effect, so the preset is saved and restored alongside the
distance - after it, because applying a preset re-applies every value in it.
One edge remains: killing the game outright while in the dimension can persist
the clamped distance, since Minecraft saves options on shutdown. Quitting to
the title first restores it.

## Still on the table

**Compress the dimension vertically.** The visual depth comes from the fog
bands, not the block count. Moving `sea_level` from 256 to about 128 and
scaling the floor splines and the bands to match would take the water column
from 20 sections to 12 and halve the client's work. Only worth doing if the
draw ceiling turns out not to be enough.

## Open: console commands throw on the dedicated server

Every command typed into the server console - `list`, `stop`, anything - fails
with `An unexpected error occurred while trying to execute that command`, and
the stack trace is swallowed because the log4j `DebugFile` appender throws
`AppenderLoggingException: Could not initialize class io.netty.channel.*.Native`
while trying to render it. The command sometimes half-runs first (`stop` saves
the world and then reports the error).

Not a Deep Sea problem, but it means no `/debug start`, no `/forceload` and no
`/locate` while chasing one. `jstack` on the running JVM turned out to be the
better tool anyway, and is what finally answered this.
