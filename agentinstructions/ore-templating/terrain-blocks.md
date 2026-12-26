# Terrain blocks (`blockdefs/`)

[agentinstructions](../README.md) / [ore-templating](README.md) / terrain-blocks

Ground and stone that belong to no ore: one JSON each, and why ground is recoloured differently.

Ground and stone belonging to no ore. One JSON each, no Java. The smallest
schema here: a name, three colours and the vanilla block whose grain it borrows.

Three shipped, and they are a family the way vanilla's are: **sea stone** breaks
into **sea cobblestone**, which smelts back into sea stone, and **sea dirt** is
the silt under both. The two crafted ones are eight of the vanilla block around
one prismarine shard, so the set is reachable without touching worldgen.

**Ground cannot be normalised.** Every other texture in this mod is stretched to
fill its palette — darkest pixel to the shadow colour, brightest to the
highlight — which is right for a gem and wrong for rock. Vanilla's terrain
textures differ enormously in contrast and *that difference is the art*:
`stone` spans 39 levels of luminance and reads as smooth, `cobblestone` spans 99
and reads as loose lumps. Stretch both and the distinction is gone; worse, the
flatter the source the louder the damage, and normalised stone turns its subtle
grain into bright streaks vanilla stone does not have.

So `recolor_terrain` anchors the ramp to a **fixed** span rather than the
texture's own: the mean pixel sits mid-palette and `REFERENCE_SPAN` (110, about
the most contrasty ground vanilla draws) covers the whole of it. Flat stays
flat, lumpy stays lumpy, in the new colours. It was worth looking at both
before choosing — the difference is obvious side by side and invisible in the
code.

**Three states, not two.** An ore gets away with one field for "needs a tool"
and "needs a tier", because every ore needs at least a stone pickaxe. Ground
does not: dirt drops for bare hands, stone needs a pickaxe of *any* tier, and
only something rarer needs a tier by name. Vanilla ships no `needs_wooden_tool`
tag precisely because that middle state is a property of the block rather than a
tag, so `requires_tool` is a flag here too. The contradictions are errors rather
than something the generator quietly picks a side of: a `harvest_level` with
`requires_tool: false`, or a block requiring a tool while naming `"tool":
"none"` — which nobody could ever collect.

Both cross-checks from elsewhere in the project are repeated here because they
keep paying. `sound` and `map_color` are closed lists, and the index carries
them so `BlockContent.checkVocabulary` can report at startup anything the
generator allows that the Java side has no `SoundType` for. And blocks
referring to each other resolve in a second pass once all are read, the way
smithing bases do — a `drops` naming a block that does not exist would otherwise
load without complaint and drop nothing.
