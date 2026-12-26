# Slanted slabs and spikes

[agentinstructions](../../README.md) / [deep-sea](../README.md) / terrain / slabs-and-spikes

Rock for the flat seabed, proof that it leaves the floors alone, and why none stand on the spawn island.

The shelves only ever appeared on cliff faces, because
`OverhangFeature` needs a drop to hang over and most of the dimension is flat.
These are the flat-ground answer, and they run in **every seabed biome at
every depth**.

| | slanted slab | spike |
|---|---|---|
| shape | ellipse, 50-150 blocks of area, 1-3 thick | tapering spire |
| angle | tilted 30-70 degrees off horizontal | leans up to 0.22 per block |
| size | half-axes about 4 to 10 | radius 2-4, height 7-13 |
| rate | about one every other chunk | about one in six chunks |

The slab numbers are the request's exactly. A tilted ellipse is the right shape
for open seabed for the same reason a shelf is wrong there: a ledge needs a
wall to grow out of, and an ellipse stood on its edge does not - half of it is
buried and holds up the half that is not.

## The terrain is not touched, and here is the proof

Everything in this package writes through one method, `Terrain.lay`, which
returns without doing anything unless the target block is water or air.
**Neither feature can lower a column or remove a block** - that is a property
of a five-line method, not a hope. The buried half of a slab costs a few reads
and places nothing.

Measured by generating the same seed twice, once with these two features wired
in and once without, and comparing all 9,216 columns across 12 biomes:

| zone | target floor | median without | median with | shift |
|---|---|---|---|---|
| abyss | -50 | -46 | -45 | +1 |
| deep | 0 | 5 | 5 | **0** |
| normal | 100 | 101 | 101 | **0** |
| shallow | 250 | 251 | 251 | **0** |

**The four floors are exactly where they were.** 91% of columns are identical,
7.9% are raised by a slab or a spike standing on them, and the mean lift where
raised is about 4 blocks.

### The 1% that came out lower, and why it is not damage

About one column in a hundred is 1-11 blocks *lower* in the run with the
features. They cannot have caused it - see above - and the cause is worth
knowing because it applies to adding **any** feature to a biome:

> Minecraft seeds each feature from its index in the biome's flattened feature
> list. Inserting two features at `LOCAL_MODIFICATIONS` shifts the index of
> every feature after them, so the ores, the sand and gravel disks and the
> springs all get different seeds and land somewhere else.

A gravel disk that used to fill a hollow now fills a different one, and that
column reads 11 blocks lower. It is the same reason reordering a biome's
feature list changes a world. Nothing can be done about it and nothing needs
to be.

## Density, and how it was set

The first attempt used `count: 2` a chunk and buried **33.6% of the
seafloor**. That is not texture, that is paving, and it is exactly the failure
mode to watch for. `rarity_filter: 2` + `count: 1` - one slab every other
chunk - brings it to **10%**, which reads as scattered rock. `count` in
`placed_feature/slanted_slab.json` is the dial and needs no rebuild.

## Measured

| | |
|---|---|
| columns compared, same seed both ways | 9,216 over 12 biomes |
| seafloor unchanged | **91.0%** |
| raised by a slab or spike | 7.9% |
| zone floor medians moved | **0, 0, 0, +1** |
| biomes with slabs | **all 11 that own seabed** |
| tilt spread | even across 30-70 degrees |
| `far chunk` / `unsafe terrain read` warnings | **0** |

## A note on probing this

The first attempt at measuring terrain damage compared the finished heightmap
against `chunkGenerator.getBaseHeight`, on the theory that the difference is
what the features added. **It does not work.** `getBaseHeight` walks a column
in noise cells rather than blocks, so it disagrees with the real heightmap by
a few blocks as a matter of course - it reported carvers "lowering" 60% of
every biome, which is pure sampling error. The same seed generated twice is
the only clean comparison.

The probe also has to disable the watchdog (`max-tick-time=-1`) or be killed
for doing a tick's worth of work many times over. Put it back afterwards.

## Not verified

Nobody has looked at one. The numbers say slabs are being built at every depth
in every biome, at the angles asked for, leaving the floors where they were -
but whether a tilted ellipse of stone reads as a slab jutting out of the
seabed or as a lump is a question for `runClient`.

## Kept off the spawn island

The slanted slabs no longer generate within 190 blocks of the origin. Nothing
else changed: they are as common as they ever were everywhere else, and the
overhangs and the spikes are untouched.

### Why it was the slabs

Three mod features run on the island - `overhang`, `slanted_slab` and `spike`.
The slabs are the ones that paved it, and the reason is in their own design:
`SlantedSlabFeature` exists *because* `OverhangFeature` only fires where the
ground falls away, so it is the flat-ground answer, and an ellipse tipped
thirty to seventy degrees off horizontal and one to three blocks thick is
exactly a sheet. The island's deck is the flattest ground in the dimension, so
it got the most of them. The overhangs need a wall to grow out of and the deck
has none.

Terracing was ruled out first, because a terraced dome would also read as flat
sheets: the four fixed levels come from the `zone` spline, and `spawn_island`
is a `max` applied *outside* it, so the island's own profile is smooth.

### How

A new placement modifier, `hillysillymod:away_from_spawn`, which drops any
position within a radius of 0,0. Vanilla has nothing that reads a position's
distance from the origin - the same gap that made `SpawnDistance` necessary on
the density function side.

A placement modifier rather than a check inside the feature for two reasons:
"where may this be placed" is what the placement chain is for, and it makes the
exclusion one line of JSON. If the spikes want the same treatment later they
want this same modifier, not a second copy of a private constant.

It sits **after `minecraft:in_square`**, which is what scatters the position
within its chunk; before that the position is still the chunk corner and the
test would be up to sixteen blocks out.

The radius is a JSON field, not a constant, because the island's size lives in
`density_function/deep_sea/spawn_island.json` and the two have to agree. That
spline raises the floor out to a radius of 185 and contributes nothing past it,
so 190 covers the whole raised footprint: the above-water deck, which runs to
about 106 blocks, and the flank that drops from it to the shelf. Changing it is
a datapack edit, not a rebuild.

### Measured

A probe generated 1976 chunks in a disc of radius 400 around the origin and
recorded every slab placement.

| r | placements |
|---|---|
| 0-50 | 0 |
| 50-100 | 0 |
| 100-150 | 0 |
| 150-200 | 28 (all of them past 190) |
| 200-250 | 141 |
| 250-300 | 161 |
| 300-350 | 198 |
| 350-400 | 214 |

Nearest placement to the origin: **190.1 blocks**, against an exclusion of
190.0. Landing one tenth of a block outside the line is what says the filter is
doing the cutting rather than a gap that happened to be there.

Density outside the exclusion is flat - 1.82, 1.86, 1.94 and 2.00 placements
per thousand square blocks across the four outer annuli, pooling to 1.894 - so
nothing beyond the radius was thinned. At that density the 113,411 square
blocks inside the exclusion would have carried about **215 slabs**, which is
what is no longer standing on the island.

### Not verified

Nobody has stood on the island and looked. The count is right and the boundary
is right; whether a 190-block circle with no slabs in it reads as a clean
island or as a conspicuously bare ring is a question for a client.

The spikes still generate on the deck - they were not what was asked about, and
a spike is not a sheet. If they want to go too it is one line in
`placed_feature/spike.json`, the same line that is now in `slanted_slab.json`.
