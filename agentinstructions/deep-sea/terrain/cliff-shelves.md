# Overhangs and cliff shelves

[agentinstructions](../../README.md) / [deep-sea](../README.md) / terrain / cliff-shelves

Rock ledges growing out of the cliffs between zones, and the 16-block limit on any feature.

Slabs of rock growing out of the cliff faces, so a wall is something to
explore rather than something to swim past. Every biome gets them, and they
are made of whatever that biome's wall is made of.

This is the mod's **first custom Java feature**:
`worldgen/OverhangFeature.java`, with `OverhangConfiguration` for the codec
and `WorldgenContent` for the `ForgeRegistries.FEATURES` registration. The
tuning stays in JSON - `configured_feature/overhang.json` and
`placed_feature/overhang.json` - so density and size are editable without a
rebuild.

## Why it could not be JSON

A density function only ever sees one column. A shelf has to know where the
wall is, which way it faces, and how far the ground falls in front of it, and
none of that is a per-column question. The only way to get an overhang out of
noise is to push the shape into the global terrain, which [the depth-zone rule](depth-zones.md)
forbids. So the shape is Java and the terrain is
untouched.

## How it works

1. Placement drops it on the seabed (`in_square` + `heightmap OCEAN_FLOOR_WG`),
   seven tries a chunk.
2. It sweeps the **eight** compass directions five blocks out and takes the
   steepest fall. Under `min_drop` (7) it gives up - that is what keeps the
   plateaus flat, and it rejects about 94% of tries.
3. It walks the steepest direction out to `reach` (12), recording the floor at
   every step, and collects the **rungs**: columns that still have ground
   dropping four or more blocks three steps in front of them. One rung is
   picked at random.
4. The shelf is anchored one block proud of that rung and built as a *tongue* -
   full radius outward over the drop, narrower across (`stretch` 1.6), barely
   any of it back into the wall. The rim wobbles on three to five lobes at a
   random phase so no two are the same stamp, the thickness tapers at the
   edge, and the whole thing droops `tilt` (0.3) blocks per block of reach.

Picking among rungs rather than off the rim is what puts shelves all the way
down a hundred-block riser instead of stacking them under the lip. On a small
local cliff only the rim qualifies, which is the right answer there.

## It matches the biome without being told

It **copies the rock it grows out of**: the anchor column's top block for the
shelf's upper surface, and a block from four down - past the surface rule's
skin - for the body. One configured feature therefore serves every biome, and
there is no per-biome table to fall out of step. Measured over 660 chunks,
what it actually built:

| biome | what it came out as |
|---|---|
| coral reef | sand over sea stone |
| mangrove jungle | mud over sea dirt |
| graveyard | soul soil over sea stone |
| poison vents | basalt over smooth basalt |
| volcanic shallows | magma over basalt |
| normal / shallow / deep | sea dirt over sea stone |

Where a riser face is bare `minecraft:stone` - which it often is, because
`above_preliminary_surface` gates the biome painting off partway down a steep
wall - the shelf comes out stone too. That is still the matching block: it
matches the wall it is growing from.

**Ores are screened out.** This runs at `LOCAL_MODIFICATIONS`, before *this*
chunk's ore step, but the neighbouring chunks a shelf reads from are already
finished, ores and all. Before the screen, about one shelf in two hundred came
out capped in coal. Screened by tag *and* by name, because vanilla's ores are
in `forge:ores` and this mod's come out of the generator without it.

## The chunk budget - do not break this

`FEATURES` may only touch the chunk being generated and the eight around it,
and **a heightmap read past that line warns just as loudly as a write does**
(`WorldGenRegion.getHeight` calls `warnIfReadOutsideWriteZone`). From an
origin placed anywhere in the centre chunk there are at least **sixteen
blocks** of room in every direction, so `reach + radius` has to stay inside
sixteen. `MAX_REACH` (14) and `MAX_RADIUS` (12) are the codec's caps and they
exist for that reason alone.

Two things keep it honest. The window is read off the region itself with
`isWithinWriteZone` - which answers the same question `ensureCanWrite` does
but **does not log when the answer is no** - rather than hardcoding the one
chunk the generation pyramid currently gives. And where a shelf would cross
the line it is *shrunk*, and abandoned below radius 3, because clipping it
would leave a slab ending in a flat face along a chunk boundary, which is
worse than no shelf.

It is also **additive only**: it turns water and air into rock and nothing
else. That protects the ore veins and carved passages already in place, and it
is the other half of the rule from [the flooding freeze](../investigations/flooding-freeze.md) - an air pocket below the
waterline sets the sea flowing at generation time and stops the generating
thread. Blocks go down with flag 2, no neighbour update, for the same reason.

## Measured, over 660 chunks

| | |
|---|---|
| tries | 7,770 |
| shelves | 410 (5%, **0.62 a chunk**) |
| blocks | 65,105 (**158 a shelf**) |
| rejected as flat | 7,335 |
| no rung on a face that passed | **0** |
| no rock to copy | 24 |
| too tight for the chunk window | **0** |
| `far chunk` / `unsafe terrain read` warnings | **0** |

Overhanging rock on a chunk that contains a riser: **266 blocks**, against 82
on a flat one - three to six times the concentration depending on the world,
across every transect measured. **The facades between the depth zones are
where they land**, which is what they were for.

## The dials

`count` in the placed feature is the density knob and needs no rebuild: 5 read
sparse at about 0.3 shelves a chunk, 10 read busy at 1.0-1.6, 7 is what is in
there now. `min_drop` is the other one - it decides what counts as a cliff,
and the risers clear it by a factor of five, so there is a lot of room to move
it before they stop qualifying.

## Not verified

No one has looked at one. The numbers say they are being built, in the right
places, out of the right blocks - but nobody has swum up to a wall and seen
whether a 158-block shelf reads as a rock ledge or as a lump.
