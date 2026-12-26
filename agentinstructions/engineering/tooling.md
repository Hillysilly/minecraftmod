# Tooling built along the way

[agentinstructions](../README.md) / [engineering](README.md) / tooling

Checks and drawing helpers that caught real faults, and where each one is useful.

- **`shapes._blade`** — the region between two arcs, converging to a point.
  The second drawing primitive in the module and the answer to a fault
  `_sweep` could not be tuned out of: see [weapon classes](../weapons/weapon-classes/README.md). Anything with an edge wants
  this and anything tapering to a spike wants `_sweep`.
- **`modelview.py`** (scratch) — parses a hand-written model's `addBox`/`PartPose`
  calls, walks the parent chain and prints absolute part bounds, plus draws an
  orthographic elevation. Found the dragon's head faults and the eel's jaw.
- **UV fit check** — verifies every cube fits its sheet. Caught two overflows.
- **Vanilla item validation** — every `minecraft:` id the generator writes into a
  recipe or loot table is checked against the item list in the jar being built
  against. Caught the chain and scute renames.
- **Catalog cross-check** — the generator and the mod each refuse what the other
  does not know about, in both directions.
- **Asset reference check** (scratch) — walks every generated `models/`,
  `items/` and `blockstates/` file and resolves each `model`, `parent` and
  `textures` entry against the mod's own resources *and* the vanilla jar, so a
  typo in a model path fails at check time rather than as a missing-texture
  chequer in game. It also asserts the rule that cost a full debug cycle: a
  block model may only name a texture under `block/`, because that is all the
  block atlas stitches.
