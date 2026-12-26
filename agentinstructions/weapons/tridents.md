# Ore tridents

[agentinstructions](../README.md) / [weapons](README.md) / tridents

The sixth tool: smithing only, drawn in 3D in the ore's own colour, and what recolouring it taught.

## What it is

`tool.trident` adds a sixth tool. **Only ever obtained by smithing** — vanilla
ships no trident recipe either — so it requires `smithing` with a template. It
joins `minecraft:enchantable/trident`, `enchantable/durability` and
`breaks_decorated_pots`, so Loyalty, Riptide, Channeling and Impaling all apply.

## Drawing it in 3D

**It is drawn in 3D, in its own colour**, which was a documented dead end for
most of this project's life. Vanilla draws a trident twice — a flat sprite in
the slot, a real model in the hands and in flight — and both halves hardcoded
their texture, so a recoloured trident went teal the moment you picked it up.

The way in is that a special model's *type* is a registered id rather than a
fixed list: `SpecialModelRenderers.ID_MAPPER` is a `LateBoundIdMapper`, built
to take entries after the codec that reads it. So the mod registers
`hillysillymod:trident`, which is vanilla's renderer with the texture as a
record field instead of a constant — same geometry, same glint pass, same
extents. From there the item definition is ordinary JSON in the same shape as
vanilla's own. The mapper is private, so this is the **third entry in the
access transformer** - after the armour cap and the HUD's tick count - each
of them one field widened with a comment saying which feature needs it.

The thrown trident is a separate problem with a blunter answer: it is an
entity, there is no hook for its texture at all, and `OreTridentRenderer`
replaces the renderer for `EntityTypes.TRIDENT` outright. Replacing a vanilla
renderer deserves unease, so it is a transcription rather than a
reinterpretation — the same two rotations and the same two passes, with
exactly one new line choosing the texture, and anything that is not one of
this mod's tridents falling through to vanilla's. Which texture comes from the
item's *id* rather than a table the generator would also have to write:
`hillysillymod:<ore>_trident` wears `hillysillymod:entity/trident/<ore>`, so
one naming rule keeps both sides in step by construction.

## The texture that never loaded

**And for all that, the texture never loaded.** The whole of the above was
right and the trident wore the missing-texture chequer anyway, in the hand and
in flight, for as long as the feature existed - which looked exactly like the
recolouring being wrong, and sent the next section chasing a palette that was
fine.

The field is a **file path**, not a logical texture id, and it is the only one
in this generator that is. Everything else names something a loader expands:
`hillysillymod:item/foo` finds `textures/item/foo.png` by itself, and an
equipment asset's layer names a bare id because the equipment loader adds both
ends. A special model's texture goes straight to `submitModel` as the
identifier it is, and vanilla's own constant says the shape that has to be:

```java
TridentModel.TEXTURE =
    Identifier.withDefaultNamespace("textures/entity/trident/trident.png")
```

Written `hillysillymod:entity/trident/<ore>` it resolved to nothing at all. It
is `hillysillymod:textures/entity/trident/<ore>.png` now. **Two conventions
that look identical and differ in what expands them is the kind of thing only
the vanilla constant settles** - and it was sitting there the whole time.

## Recolouring the sheet

**Recolouring that sheet is where the real lesson was.** The first attempt
used `recolor_all` and produced a bright head on a black stick. Two causes,
and the second is general enough to be worth the whole detour.

Normalising each image against its own extremes breaks a *pair*: the sprite
spans luminance 55-255 and the model sheet only 102-227, because vanilla never
draws this object dark. Stretch that narrow band across the whole palette and
the handle - only slightly darker than the head - lands near the bottom of the
ramp. So the sheet is now normalised against the **sprite's** range instead of
its own.

The larger cause is that **a palette's three colours are not evenly spaced in
brightness.** Abyssal aquamarine runs shadow 5, base 29, highlight 215, so the
entire lower half of its ramp is nearly black. That is correct for a sixteen
pixel sprite - the dark end is for crevices, and nearly every pixel sits near
the highlight - and a trap for a model seen at arm's length, where a broad
flat area like a handle sits mid-ramp by rights. Drowned mithril, whose base
is much lighter, looked fine the whole time, which is precisely why this
needed measuring on both rather than eyeballing on one.

`recolor_matched` therefore places pixels **by brightness, not by position
along the ramp**: it interpolates a target luminance across the palette's own
range and bisects the ramp for the position that yields it. Against vanilla,
whose handle sits at 0.75 of its head's brightness, `recolor_all` gave 0.54
and this gives 0.65-0.67.
