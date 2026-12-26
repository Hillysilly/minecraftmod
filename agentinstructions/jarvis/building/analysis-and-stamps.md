# Passes, `analyze_build`, stamps, `decorate`

[agentinstructions](../../README.md) / [jarvis](../README.md) / [building](README.md) / analysis-and-stamps

Four pieces for detail: building in passes, measuring rooms and openings, reusable stamps, and decorating.

## Why

Added 2026-11-01, the same day as [the build tool](build-tool.md). The user asked whether Jarvis
could detail parts of a build (lanterns, window overhangs, furniture,
interior against exterior) and chose four pieces, in this order, testing
each before the next.

## 1. Building in passes

**1. Building in passes** (the bridge's system prompt, a BUILDING section).
Plan, then shell, then structure (a contrasting frame, wall panels set back
one block), then exterior, then interior room by room, then review with
screenshots. It gives Minecraft-scale rules: rooms at least 5x5 inside,
ceilings 3-4, doors 2 high. To detail a part, zoom in: `get_blocks` only
that wall or room and change it with `layers` or a replace mask. It now
also says when to use the three tools below. The prompt goes through
`.format(player=...)`, so it must contain no literal braces. The check is
that importing the module and formatting the prompt succeeds; importing
does not touch `jarvis_sessions.json`.

## 2. `analyze_build`

**2. `analyze_build`** (under `jarvismax`; `jarvis/BuildAnalysis` plus
`JarvisSenses.analyze`). It reports a box as space rather than blocks:
- each room, with its extent and the floor levels you can stand on, and
  whether any floor spot is dark (block light under 8)
- every door and window, with position, size and the way it faces
- doors between rooms
- the outside walls on each side, with the plane they mostly lie in

The core has no Minecraft in it. The world comes in as four kinds: open
(no collision), solid, door (doors, fence gates) and window (the
`impermeable` tag, panes, bars).

How inside and outside are found: a flood fill from beyond the box through
open air. It does not pass a *gap*, which is open air with a roof within 4
above and walls on both sides along x or z at most 3 apart. That stops it
at doorways and unglazed windows, but still lets it down an open-sky alley.
Afterwards, a gap touching both outside and inside is an opening, and one
touching only outside (under the eaves) is outside. Rooms are the connected
pockets of inside air. A closed door splits rooms; an empty doorway does
not. Pockets under 8 blocks are only counted. A facade face is a solid
block in a vertical run of at least 3 with real outside air in the box
beyond it, so the ground at the box edge and terrain steps are not
reported as walls.

*Tested:* a standalone `javac` unit test on four synthetic scenes:
- a two-room house with eaves, an empty doorway, a glass window, an empty
  window and an interior door
- an open pavilion (no rooms)
- two houses with an open alley between them
- walls two blocks thick

All four came out right. Then in game on a house built with `build`, the
report matched it: both rooms, the interior door at its exact block, both
windows and the doorway with their facings, all four walls in their
planes, the torch-lit room counted as lit and 6 dark spots in the other.

## 3. Stamps

**3. Stamps** (in `build`). `stamps` defines named pieces with a palette and
`layers`, designed facing north. They are saved per owner in
`<world>/jarvis_stamps/<uuid>.json`, read on first use, and kept across
restarts. A call with stamps and no ops just saves them. The `stamp` op
places one with `at` (the lowest north-west corner of the placed piece,
whatever the turn), `rotate` 0/90/180/270 clockwise from above, and
`mirror` none/x/z.

Positions turn with `BlockPos.rotate`, and states with
`BlockState.mirror(...).rotate(...)`. That needed `build` to stop holding
`BlockInput`, which cannot give back its block-entity data. Materials now
produce a `Spec` (state, named properties, data), turned into a
`BlockInput` only when placed, so a turned chest keeps its loot table. A
stamp's palette falls back to the call's.

*Tested in game* on an asymmetric piece (two north stairs, a south chest
with a loot table, one air cell): placed at 0, 90 and 180 degrees and
mirrored across x, every block's position and facing matched the
transforms worked by hand. The loot table survived 90 and 180. After a
server restart, the stamp loaded from file and placed at 270 correctly. An
unknown stamp (the reply lists yours), a 45-degree turn and a bad name were
all refused.

## 4. `decorate`

**4. `decorate`** (an op in `build`): from, to, block,
`on` = floor / floor_edge / ceiling / wall, `chance`, `spacing`, and
`facing` (walls whose face looks those ways). It picks its spots when it is
placed, so it sees what earlier ops in the same call built. A spot is a
replaceable block against a sturdy face. The block is then fitted:
- torches, signs, hanging signs, banners, heads and coral fans swap to
  their wall form, found by id
- anything with a facing turns away from the wall, unless the build named
  a facing
- lanterns hang from a ceiling and stand on a floor
- a spot where the block cannot survive is skipped

A decorate op never leans on its own placements. The first version did, and
barrels chained out from the wall into the room. The result now reports
what each decorate op placed, and says why when it placed nothing.

*Tested in game,* building a room and decorating it in the same call:
- ceiling lanterns 3 apart came out as a clean grid with `hanging=true`
- south-wall torches became `wall_torch[facing=south]`, 4 apart
- barrels on floor_edge face out of their walls, and none since the fix
  stand loose in the room
- carpets went down at their chance
- an oak sign became `oak_wall_sign` facing out
- lanterns on a wall placed 0, correctly (a lantern cannot hang on a wall),
  with the message saying so

The `facing` filter is about which way a face looks, so the inside of the
west wall also counts as "east": the tool description says to use a strip
of air outside the wall for a facade.

After the `Spec` refactor, [the build tool](build-tool.md)'s whole regression test was rerun and
gave identical numbers.

**Not verified:** a real Jarvis doing any of this through the bridge, and
whether the passes guidance makes its builds better. The bridge must be
restarted to load the new prompt and allowlist (`analyze_build` added).
