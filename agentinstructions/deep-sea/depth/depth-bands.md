# Depth bands (`seabands.json`)

[agentinstructions](../../README.md) / [deep-sea](../README.md) / depth / depth-bands

Sight, fog and darkness by height, chosen from the player's own y on every frame.

The Deep Sea was one column of water from the bedrock to the sky, identical at
every height. These split it into four, so that going down is going somewhere.

| band | y | sight | night vision | |
| --- | --- | --- | --- | --- |
| **The Abyss** | 0–75 | 0.5–6 | no | plus the warden's darkness |
| **The Deep** | 75–150 | 2–18 | no | three times the abyss |
| **The Open Water** | 150–300 | 12–96 | yes | further than an overworld ocean |
| **The Shallows** | 300–384 | 20–160 | yes | |

Numbers are tentative by design — the whole point of the file is that they are
one edit away. `fog_start` is where the water begins to close in, `fog_end`
where it becomes opaque, and `blend` (5) is how many blocks a boundary takes to
cross.

**They are not biomes, and cannot be.** "Make them biomes" is the obvious first
idea and it fails twice over. Minecraft's flat generator takes one fixed biome
for the whole world and has no way to vary it by height; getting biomes to
change with depth means replacing the generator, which costs the clean water
column that makes the dimension what it is. And fog *distance* is not a biome
property anyway — a biome picks the water's colour, and how far you can see
through it is decided by the client at render time, which is the one place a
biome cannot reach. So a band is chosen from the player's own y, every frame.

**Boundaries fade over five blocks.** A hard switch at a single y is visible as
a snap - the water changes colour and reach between one block and the next, in
the middle of a swim - so `blend` mixes the two bands across a window centred on
the boundary. Across the abyss/deep line at y 75, sight runs 6.0 below 72.5,
12.0 exactly on the line, and 18.0 above 77.5.

Three details make it continuous rather than merely gradual. The height is a
**double, not a block y**, because rounding would step five times instead of
once and be a worse snap than the one it replaces. The mix factor **never
exceeds a half**: past the boundary the roles swap and the other band becomes
the one you are in, so the two halves of the window meet at the same value. And
the **flags do not interpolate** - half way across, `night_vision` would have to
be both true and false at once, so it and `darkness` come from the band you are
actually in, which is always the one with the greater share. The generator
refuses a blend wider than the thinnest band, since that would reach past a
neighbour into the band beyond.

**Night vision is a fog question, not a brightness one.** Vanilla already widens
underwater fog when you drink night vision, which is why "the deep should not
care about it" needed doing rather than just happening. Where `night_vision` is
false the band's `fog_end` is set outright; where it is true the band takes
`max(its own, whatever vanilla computed)`, so a potion can still push the open
water back but cannot buy its way out of the dark. The potion still brightens
what is within reach either way — it is the water that ends where it ends.

**The abyss also gets the real darkness effect**, re-granted every tick the way
the set bonuses are (see [abilities](../../ore-templating/abilities.md)), so swimming up out of it simply stops the renewal
and the effect lapses on its own. Ambient, no particles, no icon: this is a
property of where you are, not something that was done to you.

Two sides, and the split is forced: fog lives in `client/SeaFog` because there
is nowhere else for it to live, and the darkness lives in `sea/SeaBandEvents`
because a mob effect has to come from the server. `ViewportEvent.RenderFog` is
cancellable, and on this event bus a listener cancels by **returning true** —
Forge applies the new plane distances only if the event was cancelled, so a
listener that sets them and returns false silently does nothing.
