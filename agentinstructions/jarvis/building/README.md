# Jarvis builds

[agentinstructions](../../README.md) / [jarvis](../README.md) / building

How Jarvis designs and places structures: one checked build call, a way to measure the result, and a guide.

## Design

Jarvis does not place blocks one command at a time. Four tools work together:

1. `start_build` hands over the building guide (scale, passes, depth rules).
2. `build` places a whole list of operations in one call, checked before anything is placed,
   and `undo_build` takes it back.
3. `analyze_build` measures the result: rooms, openings, flat walls, floating ground.
4. `save_structure` writes the finished piece as a vanilla structure template.

The guide is a resource, `src/main/resources/hillysilly_jarvis/build_guide.md`: to change how
Jarvis builds, edit that file and rebuild. The code is `JarvisBuild`, `BuildAnalysis`,
`BlockGrid` and `JarvisSenses` in `jarvis/`. `BuildAnalysis` and `BlockGrid` contain no
Minecraft, so they can be tested with plain `javac`.

## Pages

| Page | What is in it |
| --- | --- |
| [build-tool.md](build-tool.md) | The operations, materials and limits of a build, undo, and block states in `get_blocks`. |
| [analysis-and-stamps.md](analysis-and-stamps.md) | Four pieces for detail: building in passes, measuring rooms and openings, reusable stamps, and decorating. |
| [depth.md](depth.md) | Why builds came out flat, the guide that fixes it, and how `analyze_build` measures it. |
| [save-structure.md](save-structure.md) | Saving a build as a vanilla structure template, and why structure blocks are banned. |
