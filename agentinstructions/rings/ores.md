# Ore rings

[agentinstructions](../README.md) / [rings](README.md) / ores

A `rings` list in an ore's JSON keeps it to those rings. Built; no ore uses it yet.

Added 2026-11-01 (`worldgen/InRings`, `orekit/spec.py`, `orekit/emit.py`).
An ore's `worldgen` takes an optional `rings` list:

```json
"worldgen": { "min_y": -64, "max_y": -32, "rings": [3, 4, 5] }
```

With no list, the ore generates everywhere, as before. With one, the
generator adds a `hillysillymod:in_rings` placement filter to the ore's
placed feature, straight after `minecraft:in_square` (before that, the
position is still the chunk corner, the same reason as `away_from_spawn`).
The filter asks `Rings.of` for the position's ring, so ores and mob health
can never disagree about where a ring starts. The biome modifiers do not
change: the ore is still offered to its biomes, and the filter drops the
veins outside its rings. The generator rejects an empty list, a ring outside
0-10, a repeated ring and anything that is not a list of whole numbers.
`RING_LAST` in `spec.py` must match `Rings.LAST`. Nothing about the filter
is ore-specific, so vanilla's placed features can use it too (see [bending vanilla](bending-vanilla.md)).

**No ore has rings yet.** Choosing which ore lives in which ring is the
balancing work, and it has not been done. Only newly generated chunks
follow the rings, so an existing world keeps the ore it already has.

**Verified headless:** tungsten was given `"rings": [1]` for the test and
then put back. In the same 64x64 patch, from y -64 to -35, in fresh chunks,
`fill ... air replace` counted 0 tungsten in ring 0, 135 in ring 1 and 0 in
ring 2, while deepslate iron ore (the control) was present in all three
(36 / 52 / 79). The generator's bad-input errors were each checked once.
With tungsten restored, a regenerate leaves no `in_rings` in any placed
feature. The copies in `hillysilly_ores/` now carry `"rings": null`, which the
mod never reads.
