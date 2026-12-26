# The `build` tool

[agentinstructions](../../README.md) / [jarvis](../README.md) / [building](README.md) / build-tool

The operations, materials and limits of a build, undo, and block states in `get_blocks`.

Added 2026-11-01 (`jarvis/JarvisBuild`, changes to `JarvisSenses` and
`BlockGrid`, and two names in the bridge's `ALLOWED_TOOLS`). The user wants
structures for the rings, and wants Jarvis to design them, not schematics
downloaded from Planet Minecraft. Their reasons: you cannot tell whether a
download has an interior or how good it is, you have to isolate it from its
world, and a Jarvis that builds well is the better feature.

**`get_blocks` now reads states.** Each palette entry is the block in
`/setblock` syntax with only its non-default properties, e.g.
`oak_stairs[facing=east,half=top]` (`JarvisSenses.describe`). Before this it
gave the id alone, so a copied stair lost its facing. The palette is now one
entry per line, because states contain commas.

**`build`**, under `creativejarvis` like `run_command`, places a list of ops
in one call:

| op | fields |
| --- | --- |
| box | from, to, block, style: solid, hollow (inside cleared), outline, walls, frame |
| line | from, to, block |
| cylinder | base, radius, height, block, axis y/x/z, hollow |
| sphere | center, radius, block, hollow, half top/bottom (dome or bowl) |
| layers | from, layers: y levels bottom first, rows north to south, one character per block west to east, the layout `get_blocks` prints; `.` air, ` ` leave alone |

Every op can take `replace`: all, air, replaceable, or a list of blocks.
`origin` makes all coordinates relative. A block is any `/setblock` string,
block-entity data included (a chest with a `LootTable` works), or a palette
name, or a mix: `{"mix": {...weights}}` speckles by a hash of seed and
position, and adding `"clump": n` gives patches about n blocks across from
simplex noise. The seed defaults to 0, so a build is reproducible, and two
calls that overlap agree.

Placing follows `/fill`'s method: `BlockInput.place` with
`UPDATE_CLIENTS | UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS`, which fits stairs
and fences to their neighbours, applies block-entity data and keeps
containers from spilling. Then one pass of `updateNeighboursOnBlockSet`
over everything changed. Ops run in order, and each op's mask sees what
earlier ops built.

**Checked before anything is placed:** every block name, every op's shape,
and the limits. The limits are the owner having `/fill`'s permission
(gamemaster), at most `max_block_modifications` positions per call (the
gamerule `/fill` reads, 32768 by default), everything within 128 blocks of
the owner, loaded chunks only, and inside the world's height. Positions are
counted as a shape is listed, so an enormous sphere is refused before it is
built in memory. A JSON field of the wrong type is reported the same way. So
a call builds all of it or none.

**`undo_build`** puts back the last build, and the one before, up to 8 per
owner, kept in memory only (lost on restart). Container contents are not
restored.

The building core takes an `Owner` (id, name, level, position) and returns
an `Outcome` (tool result plus the grey chat line), so it needs no player
connection. That is how it was tested.

**Verified headless** through a temporary console command (deleted
afterwards) on a fresh world:

- One call with seven ops placed a hollow stone-brick room (clumped
  cracked/mossy mix), a plank floor, stairs, fences and a chest from
  `layers`, a diagonal gold line, a hollow stone cylinder, a glass dome and a
  `replace: air` moss border. The moss filled only the ring around the
  floor.
- `get_blocks` read back `chest[facing=south]`, and the chest's
  `LootTable` was `minecraft:chests/simple_dungeon`.
- Six bad calls were refused with nothing placed: an unknown block
  (`stone_brick`), an unknown op, a 100x4x100 box (over 32768), a box 190
  blocks away, an unknown layer character, and a malformed point.
- A 40x40 plane of `stone 1 : cobblestone 1 : andesite 2` came out
  23/25/52% speckled. Clumped, it came out 26/27/47% in patches about 4
  blocks across. The first clump scale gave 2-block patches, so the noise is
  now sampled at 1.5x the clump size.
- Two `undo_build` calls put back 3200 and 547 blocks, and a third said
  there was nothing left.

**Not verified:** a real Jarvis using it through the bridge, so neither the
tool description's teaching nor the MCP round trip has been tried. The
user's bridge must be restarted to pick up the new `ALLOWED_TOOLS`.

**Next, as discussed:** let Jarvis read example structures. A tool that
prints any structure template (Mojang's 1,212 included) in the same grid
format would let it study real proportions and material choices before
designing. After that, drafts saved as `.nbt` so a build can become a
worldgen structure.
