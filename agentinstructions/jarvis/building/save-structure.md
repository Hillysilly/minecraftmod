# `save_structure`

[agentinstructions](../../README.md) / [jarvis](../README.md) / [building](README.md) / save-structure

Saving a build as a vanilla structure template, and why structure blocks are banned.

**`save_structure`** (creativejarvis, in `JarvisBuild.saveStructure`) saves a
box as a vanilla structure template, exactly like a structure block's SAVE:
`StructureTemplateManager.getOrCreate`, then `fillFromWorld`, then `save`.
- **Where:** `<world>/generated/jarvis/structure/<owner>/<name>.nbt`, as id
  `jarvis:<owner lowercased>/<name>`. Keying by owner keeps the network rule
  for files: one Jarvis can't overwrite another player's saves.
- **Using it:** `/place template jarvis:dev/house x y z`, a structure block,
  or copy the file into `data/<ns>/structure/` for worldgen.
- **Options:** `include_entities`, and `skip_air` (adds air to the ignore
  list, so placing the template doesn't clear what's there).
- **Limits:** at most 160 a side, within 128 blocks, loaded chunks only (through
  `JarvisSenses.box`, which now takes a longest side). Names are
  `[a-z0-9_]{1,32}`.
- **Why the prompt bans structure blocks.** Before the tool was live, Jarvis
  "saved" the user's bunker (about x -120..-57, y 44..79, z -400..-293 in
  `New World (2)`) as `minecraft:bunker_1..6`. It placed structure blocks
  and powered them with redstone through `run_command`. A redstone-triggered
  SAVE calls `saveStructure(false)`, which keeps the template in memory only,
  so no file was written and it is lost when the game closes. Jarvis then
  told the user the old folder name, `generated/minecraft/structures`; in
  26.2 it is `structure`. The prompt now says to always use `save_structure`
  in one piece and never structure blocks.
- **Status:** it compiles against the dev classpath. Not yet run in game.
- **Isolating before saving.** At the user's request the bridge prompt has a
  SAVING A STRUCTURE section:
  - Before saving, clear the land out of the box: build with a box of air,
    with `replace` set to the terrain block ids.
  - Trees are cleared only with a small box around each one, because the
    build's own frame logs and flower-box leaves share those ids.
  - Design dirt, paths and flowers stay, and so does the foundation.
  - Check with `get_blocks` or a screenshot, then save with a tight box.
  - Afterwards, ask the player whether to put the land back with `undo_build`.
    Undo keeps only 8 steps, so a long isolation can't all be undone.
