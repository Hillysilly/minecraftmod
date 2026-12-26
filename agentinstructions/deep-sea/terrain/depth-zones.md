# The depth zones: read this before touching terrain

[agentinstructions](../../README.md) / [deep-sea](../README.md) / terrain / depth-zones

Four fixed floor heights, which biomes belong to each, how the staircase is built, and what not to break.

## The four floors

**The seafloor sits at four fixed heights. This is the shape of the dimension
and it outranks everything else written about it.** Biome terrain, features,
surface rules - none of them may move a seafloor off its level.

| zone | seafloor | biomes |
|---|---|---|
| abyss | **y = -50** | `abyss` |
| deep ocean | **y = 0** | `graveyard`, `deep_sea`, `poison_vents`, `hydrothermal_vents` |
| normal ocean | **y = 100** | `normal_ocean` |
| shallow ocean | **y = 250** | `coral_reef`, `mangrove_jungle`, `shallow_ocean`, `island_chain`, `volcanic_shallows` |

**A biome may only generate in its own zone**, horizontally *and* vertically. A
coral reef at y=100 is a bug, not a variation - and so is a graveyard at y=300.
A zone's biomes own the water from their own floor up to the floor of the zone
above; everything higher is `open_water`, which is deliberately plain. That is
what stops a vent field tinting the sea red three hundred blocks over itself.

**The floors carry about ten blocks of deviation**, so a plateau reads as a
seabed rather than a table top. Measured mean deviation is 4.4 blocks with
peaks around 20.

**The transitions are steep, and ragged in plan view** - spurs, inlets and the
occasional stack left standing off the wall. Measured riser widths, median over
28,000 blocks of transect:

| step | drop | width | slope |
|---|---|---|---|
| abyss to deep | 50 | 5 blocks | 10 |
| deep to normal | 100 | 12 blocks | 8 |
| normal to shallow | 150 | 15 blocks | 10 |

A few risers run wider where the noise gradient is locally shallow; that is
variation, not a fault.

## How it is built, and what not to break

* `density_function/deep_sea/zone.json` is the one number that decides
  everything. It is continentalness, jittered by two high-frequency fields.
  **The biome source reads it as `continents` and the floor is splined over
  it**, which is why a column can never be in one zone for terrain and another
  for biome.
* The jitter is on the *coordinate*, not the height. On a plateau the spline
  is flat, so jittering the input changes nothing and the floor stays exactly
  on its level; only at a boundary does the spline have slope for the jitter
  to act on, and there it moves the edge sideways by up to forty blocks. That
  is where the jaggedness comes from. **Do not make the plateaus jagged
  instead - that is the mistake this replaced.**
* `floor_height.json` is a staircase: four flats with zero derivatives and
  three risers, half-widths 0.004 / 0.0145 / 0.0165. Riser width is what sets
  the slope, and it is **measured, not calculated** - the zone field moves
  about 0.0024 per block once the jitter is in it, not the 0.001 the plain
  continentalness gradient suggests.
* The jitter has to stay *smaller* than the risers. When it was thirty times
  wider, every column near a boundary was flung right across the riser, so the
  ground came out as patches of one plateau interleaved with patches of the
  next and a sheer wall between every pair - lots of flat faces, no slope.
* The zone cuts in `DEEP_SEA_CLIMATE` (`orekit/emit.py`) are the **exact
  midpoints of those three risers**, to four decimals. Change a riser and you
  must change the cut, or biomes will straddle cliffs.
* Anything that adds height - `floor_variation`, `relief`, `hill_height`,
  `island_height` - has to stay small enough that a plateau still reads as its
  level. Variation is +/-4 and relief about +/-4.

**Ore y ranges have to follow the zone floors.** This is the trap the
terracing set. An ore rolled into open water finds no rock to replace and is
simply lost, so a range written for the old terrain wastes most of its rolls
now. Abyssal aquamarine and drowned mithril ran to y=100 and y=250 against a
deep ocean floor at y=0, and read in play as "not spawning any more"; both are
-64 to 24 now. And an ore that should be everywhere needs
`#hillysillymod:is_deep_sea` (every biome), **not** `#hillysillymod:is_deep_ocean`
(only the four on the y=0 floor) - that one had sunken silver pinned to the
deep ocean floor when it is meant to be dimension-wide.

**The one sanctioned exception:** islands and volcanoes stand up off the
shallow plateau, because that is what `island_chain` and `volcanic_shallows`
are. They are gated to the shallow zone by `shallow_mask` and reach about 26
and 34 blocks. Nothing else may lift a floor.

**Overhangs are the other way round, and that is why they are allowed.** The
shelves on the riser faces are a *feature*, not terrain: they add rock on top
of a floor the density functions have already decided, and they never
subtract. A floor stays exactly where the spline put it whether or not a shelf
grows out of the wall above it. See [cliff shelves](cliff-shelves.md) for
the one constraint that section does impose - a sixteen-block budget that
comes from the chunk the feature is allowed to touch.

## The sea level is the build height

`sea_level` is **320**, which is the top of the dimension, so it is water from
the bedrock to the ceiling and there is no sky in it. Water over each floor:

| zone | floor | water above it |
|---|---|---|
| shallow ocean | 250 | 70 |
| normal ocean | 100 | 220 |
| deep ocean | 0 | 320 |
| abyss | -50 | 370 |

**Volcanoes break the surface; nothing else does.** The floor clamps at 380
now and `volcano_height` reaches up to 125 blocks off the shallow plateau, so
a volcano summit lands around y=375 - fifty-odd blocks of rock standing out of
the water. Islands still do not: they reach about 30, topping out near y=280.

Getting there needed the **dimension itself to be taller**. It was `min_y -64,
height 384`, which puts the ceiling at y=319 - one block *under* the sea level
of 320, with nowhere at all for anything to stand up into. Every attempt to
grow the cones stopped dead at y=318 until that moved to `height 448`
(ceiling y=383). **The noise settings and the dimension type both carry the
number and both have to agree.**

The shallow-ocean plan also asks for island chains with trees and animals on
them. Islands are still submerged banks; only the volcanoes were raised,
because only the volcanoes were asked for. The same lever works for islands -
`island_height`'s spline - if that changes.
