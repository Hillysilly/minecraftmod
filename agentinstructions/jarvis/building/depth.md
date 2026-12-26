# Depth: `start_build` and the depth check

[agentinstructions](../../README.md) / [jarvis](../README.md) / [building](README.md) / depth

Why builds came out flat, the guide that fixes it, and how `analyze_build` measures it.

## Why

The user found Jarvis's builds flat ("very 1D"). The skeleton was fine;
the detail was missing. In the 2026-11-01 timber-house session, all the depth
came from three corrections by the user ("add more 3d depth", "the logs on the
outside should protrude out by a block", "the top 2 floors... too bland"). Each
time Jarvis fixed only what was named. Its own screenshot reviews never caught
flatness, and the house was also built 5 blocks above the ground. The prompt
already said "set wall panels one block back", so more prompt text was not the
fix. Jarvis needed a way to measure flatness itself.

## `start_build`

**`start_build`** (creativejarvis, in `JarvisBuild`) returns
`src/main/resources/hillysilly_jarvis/build_guide.md`, read fresh on every
call:
- the passes, with a check step after detailing
- scale
- depth rules: posts and beams stick out 1, a base course, recessed glass, no
  flat stretch over 4×4, with a plan and an elevation of one wall bay
- windows and doors, with at least two window treatments as stamps
- roofs: overhang, soffit, gable detail, no plain slope over about 10 blocks
- texture, surroundings, interior
- block-name pitfalls: `iron_chain`, `short_grass`

The bridge prompt's long building section shrank to a few lines: call
`start_build` first, follow it, and don't call a build finished while flat
patches remain. So ordinary chat no longer carries the guide. To change how
Jarvis builds, edit the `.md` file and rebuild.

## The depth check

**`analyze_build` now also reports**, in `BuildAnalysis` (still
Minecraft-free):
- **Depth per side.** It looks at the build straight on and finds the first
  surface in each column and row. It gives the main plane and how much of the
  surface is 1, 2, 3 or 4+ out or back; 4+ back is roof slopes and deep
  recesses. If under 10% of the wall stands out from the main plane, it says
  the side "will look flat". The wall share excludes the 4+ back surfaces, so
  a big roof doesn't skew it.
- **Flat patches.** Up to 4 per side: the largest rectangles of one plane with
  no door or window, at least 20 blocks and at least 4 each way. Each comes
  with corners and its main material. Rectangles 3 wide (chimneys, single
  beams) are deliberately not counted.
- **Ground.** What share of the footprint rests on the ground. If none of it
  does, it gives the gap and the lowest block.
- **Door drops.** Any outside door with more than a 1-block drop in front of
  it.

Natural blocks are looked past: dirt and sand tags, base stone, snow, ice,
gravel, clay, calcite, `*_ore`, and non-persistent leaves. So the land in the
box isn't scored as a wall. A new optional `Cells.natural`/`Cells.block` pair
feeds this; tests that don't give it still work.

## Tested

*Tested standalone* (plain `javac` on `BuildAnalysis` plus a harness fed a dump
of real blocks; the region files were copied from the save and parsed in
Python):
- **The user's finished timber house** (`New World (2)`, around
  -13 72 -614): analysed in 0.6 s.
  - East and north sides: no flat patches.
  - West and south: one 6×4 spruce-plank panel each on the upper floor,
    plausibly the bland upper floors the user complained about.
  - 38% of the footprint on the ground; no door drops.
- **A plain 14×12 plank box:** every side flagged "will look flat", with
  12×7 and 14×4 flat patches.
- **The same box lifted 5:** "no part of the build rests on the ground… 5
  block(s) of air" and "a 6-block drop" at the door.
- **The whole mod** compiles with `javac` against the dev classpath.

**Not verified** (the dev client was running, so no gradle build):
- `start_build` loading its guide in game
- `natural()` on real block states
- whether Opus now details without being asked. That needs a real build after
  the bridge restarts.

## Floating blocks

At the user's request the bridge prompt also says: at the
end, double check for floating blocks. Anything meant to rest on something
must be supported; only things meant to hang or overhang may float.
`analyze_build` doesn't detect stray floating blocks yet. That was offered,
not built.
