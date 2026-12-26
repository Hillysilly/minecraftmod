# Vents

[agentinstructions](../../README.md) / [deep-sea](../README.md) / terrain / vents

Hydrothermal and poison vents: flush patches with a raised lip, and exactly one poison core each.

Hydrothermal and poison vents, as the request describes them: a rounded patch set
into the seabed, ringed by a lip one block above it.

| | hydrothermal | poison |
|---|---|---|
| patch | scorching magma | basalt |
| rim, one y up | scoria | sulfur |
| core | none | **exactly one** poison core |
| radius | 2-4 | 2-3 |
| per chunk | 1-2 | about 1 |

One feature, `worldgen/VentFeature.java`, two configurations. The only
structural difference between the two is whether the config has a `core` at
all, which is why it is an `Optional<BlockState>` and not a count.

## What this replaced

The old `hydrothermal_vent` and `poison_vent` were hand-written
`block_column` stacks, which built **chimneys**. That was the wrong read of
the plan's "in the ground": these sit flush and the raised ring is what you
see from a distance. The configured-feature ids are unchanged, so the biome
lists and placed features did not move.

## Why it could not be JSON

The patch is paved at each column's *own* floor and the ring is laid one above
each column's own floor, so a vent follows the seabed's four blocks of roll.
`minecraft:disk` works off a single centre height, so on rolling ground it
buries one side and leaves the other floating. That is a heightmap lookup per
column, which is the same reason the overhangs are Java.

## One core per vent

The plan says "poison vents each have a poison core" and the request says the
patch is made of cores; the singular wins, because every core is a
`PoisonCoreBlockEntity` - a ticking timer that hands out Poison IV in a
radius. Twenty in a five-block circle would be twenty timers stacking the same
effect on the same player. So the patch is paved in basalt and one core goes
in the middle.

Getting that to be exactly true took two fixes, both found by counting:

* **`skull_litter` was eating cores.** It ran after `poison_vent` in the same
  decoration step, and its placement filter asks for
  `matching_fluids: water` at the target. `PoisonCoreBlock.getFluidState`
  returns a **water source on purpose** - it is a permanently submerged block -
  so the filter matched the core's own position and `simple_block` replaced it
  with a skeleton skull. Features in one step run in biome list order, so the
  fix is to list the vent **last**: `["skull_litter", "poison_vent"]`. Two
  cores in a hundred and fifteen were being lost before this.
* **Two vents could share a column.** `count: 2` + `in_square` rolls two
  columns in the chunk and they collide about one time in two hundred and
  fifty-six; the second vent's core simply overwrote the first's, so 116 vents
  produced 115 cores. `VentFeature` now refuses a centre column that already
  holds a block entity.

Measured after both: **155 poison vents -> 155 cores at 155 distinct
positions, 155 of 155 still there in the finished chunk.**

## Density - the hydrothermal floor was a lava lake

The old count was `2-5` a chunk, which was right for a chimney (a
`block_column` is a few blocks) and very wrong for a radius 2-4 patch (about
thirty). With `scorching_magma_patch` still scattering disks on top of it,
**112 of a hydrothermal chunk's 256 floor columns came out scorching magma** -
44% of the ground, at four damage a step. That is not a vent field.

Two changes, both reversible in one line:

* hydrothermal vent count `2-5` -> `1-2`
* `scorching_magma_patch` **unwired** from the `hydrothermal_vents` biome. It
  is a bare disk of scorching magma, which is what a vent now is minus the
  rim. The configured and placed feature files are still there, so putting it
  back is one entry in the biome's feature list.

Result: **46 magma blocks a hydrothermal chunk, about 18% of the floor.**

## Measured

| | |
|---|---|
| vents built | 379 (224 hydrothermal, 155 poison) |
| too tight for the chunk window | **0** |
| nothing to pave | **0** |
| `far chunk` / `unsafe terrain read` warnings | **0** |
| poison cores | 155 for 155 vents, all surviving |
| scorching magma per hydrothermal chunk | 46 of 256 |

The vent biomes are a narrow band and guessing coordinates found none at all,
so the probe asked the biome source directly - `getNoiseBiome` only evaluates
density functions and never generates a chunk - and then generated the chunks
it pointed at.

**A warning for the next probe**: reading a block to check it is still there
*generates the chunk it is in*, which runs the feature again and grows the
counters being read. The first version of this measurement talked itself into
a false mismatch that way. Snapshot before touching the world.

## Shared with the overhangs

`Window` came out of `OverhangFeature` into its own file, because both
features have to look at the ground around them and both are bounded by the
same thing: the one chunk either side that `FEATURES` may touch, for reads as
well as writes. A vent needs at most seven blocks of the sixteen available, so
the cap never binds - `0 too tight` over every run.

## Not verified

Nobody has stood next to one. The counts say they are built, in the right
biomes, out of the right blocks, with exactly one core each - but no one has
seen whether a radius-3 patch with a one-block lip reads as a vent.
