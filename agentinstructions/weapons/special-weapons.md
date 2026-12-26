# Special weapons (`weapondefs/`)

[agentinstructions](../README.md) / [weapons](README.md) / special-weapons

One-off weapons that answer to no tier, and the Anchor, the first of them.

One-off arms answering to no tier. One JSON each, no Java.

**The Anchor**: 15 damage on the tooltip, one swing every 2.5 seconds (vanilla's
mace manages 0.6/sec), plus 1.5 extra knockback. `attack_speed` is written as
swings per second the way a player reads it, not vanilla's stored offset from 4.0.

Vanilla has no anchor to recolour, so the sprite is **painted**: `orekit/shapes.py`
returns the set of solid pixels and the shading is derived from the silhouette —
open sky above a pixel makes it a highlight, open air below makes it a shadow —
before going through the usual ramp. Adding a shape is one function.
