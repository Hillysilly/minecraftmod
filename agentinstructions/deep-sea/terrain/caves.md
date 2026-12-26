# Caves

[agentinstructions](../../README.md) / [deep-sea](../README.md) / terrain / caves

Worm caves, ravines and rare cheese caverns: which mechanism makes each, and how they were tuned.

## How it is now

Worm caves and ravines are carvers (`worm_cave` below y=210,
`upper_cave` from 90 to 265, `ravine`). `upper_cave` spans the shelf riser on
purpose: a carver walks a path and hollows around it, so where the path crosses
the cliff between the normal and shallow floors it simply opens, and the carved
cells fill with water rather than air. That is where the cave mouths in the
cliff face come from - no separate feature puts them there. Cheese
caverns are a density subtraction, `cheese_caves.json`, and deliberately rare -
about 3% of the rock under the floor, rising to about 6% above y=140 - the
offset carries a `y_clamped_gradient` so the upper half of the dimension is
more broken up than the deep. Two things keep them honest: they are
only evaluated twelve blocks below the floor, so the seabed stays a seabed, and
the threshold is **set from the measured distribution of the noise**, not
guessed. `cave_cheese` sits at -0.555 for its first percentile, so an offset of
0.55 carves about the rarest one per cent of cells. An earlier guess of 0.78
was past the tail of the field and carved nothing at all.

## How it got there (19 Sep 2026)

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
