# Plan: starfish, clams, anemones on the sea floor

[agentinstructions](../README.md) / [mobs](README.md) / sea-floor-creatures-plan

Why decoration should be blocks and not mobs, and the order to build it in.

Starfish and clams have since been built this way for the coral reef: see
[the shallow ocean](../deep-sea/biomes/shallow-ocean.md).

The question was whether populating the sea floor with small creatures is too
performance-heavy. **Summary: as mobs, yes at any real density. As blocks, it is
a non-event.**

Where a mob's cost goes, and what the decorative case can dodge:

| cost | avoidable for a starfish? |
| --- | --- |
| pathfinding / navigation — the big one | **yes**, give it no movement goals |
| goal evaluation and target scans | **yes**, no target goals |
| `pushEntities` AABB scan, every mob every tick | no |
| `move()` / block collision | no |
| entity tracker and position packets | no |
| chunk entity storage and NBT save | no |
| client-side render and animation | partly |

A stationary mob with an empty goal selector is far cheaper than a fish. What
cannot be dodged is the per-entity floor, which is small individually and
unforgiving in aggregate: a player loads a few hundred chunks, and even 10
creatures per chunk is thousands of permanent entities. `pushEntities` is
quadratic-ish within a cluster, which is exactly the shape of a reef.

There is also a knock-on specific to this mod: **the typhoon spirit sweeps
`getEntitiesOfClass` every tick** for its gale. Hundreds of nearby decorative
entities make that existing scan more expensive. Decorative mobs do not only add
their own cost, they tax code already here.

A static block, by contrast, is not ticked, not collision-scanned, not tracked,
not sent to clients individually; it is a palette index and part of a baked chunk
mesh. Ten thousand of them is nothing.

**Plan, in order of preference:**

1. **Pure scenery → blocks, full stop.** A starfish that never does anything
   gains nothing from being an entity. The generator's worldgen emitter already
   scatters ore features; a decorative-block scatter is a natural sibling, and
   `shapes.py` can paint the textures. **`blockdefs/` now covers the first half
   of this** (see [terrain blocks](../ore-templating/terrain-blocks.md)) — a plain block, registered from JSON, with no Java. What it
   does not yet have is a scatter: a terrain block has no worldgen field, so
   these are crafted rather than found. A `worldgen` block on the schema,
   reusing the ore feature emitter, is the remaining piece.
2. **If they should react → blocks that become mobs when disturbed.** Low
   difficulty; vanilla does versions of it already (turtle eggs, frogspawn, TNT).
   On interact or on being hit: remove the block, spawn the entity. The real cost
   is maintaining two representations, which is cheaper here than usual since one
   generator paints both. Neat symmetry: have the mob settle back into a block
   after being left alone, so entity count is bounded by how much the player is
   currently disturbing.
3. **Genuinely wandering creatures** — only if wanted, kept few, in an ambient
   category so they despawn, with no pathfinding goals.

Watch **server tick time**, not FPS: this is a server-side cost that shows up as
lag long before it shows up as a frame rate.
