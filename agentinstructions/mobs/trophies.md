# Trophies

[agentinstructions](../README.md) / [mobs](README.md) / trophies

One item per mob that nothing else drops, and how the sprites are painted.

Every mob drops one item nothing else drops. Declared beside the mob as a
`trophy` block on its own dict; no Java beyond a name.

| mob | trophy | | mob | trophy |
| --- | --- | --- | --- | --- |
| Sea Dragon | Sea Dragon Scale | | Crab | Crab Claw |
| Merfolk | Merfolk Pearl | | Jellyfish | Venom Sac |
| Deepshell Tortoise | Ancient Scute | | Anglerfish | Anglerfish Lure |
| Typhoon Spirit | Typhoon Rod | | Barracuda | Barracuda Fin |
| Electric Eel | Eel Spine | | Hermit Crab | Hermit Shell |
| Shark | Shark Tooth | | Coelacanth | Fossil Scale |

**Added beside the old drop, not instead of it.** The ordinary drop is what the
animal is made of - a shark is fish, an eel is copper - and the dragon's is the
ore it shares a habitat with, which is load-bearing for the ocean progression.
Replacing it would have quietly cost the dragon its place in that chain. So the
loot table has two pools, and Looting applies only to the trophy: the other pool
is the animal's body, not a prize. A rare trophy is a roll range starting at
zero rather than a separate chance field, because the pool's roll count already
says it.

**Ten are painted, two are recoloured.** Only the typhoon rod and the
barracuda fin borrow a vanilla sprite - a rod and a thin membrane are two things
vanilla already draws well, and a painted one would be a worse copy. Everything
else is its own shape in `shapes.py`, which gained ten of them: `tooth`,
`claw`, `lure`, `scale`, `fossil`, `pearl`, `scute`, `spine`, `sac` and
`shell`, plus a swept-curve helper the tapering ones share. An eleventh,
`beak`, went with the squid.

**An outline turned out not to be enough.** `shapes.py` painted from a bare
silhouette: a set of solid pixels, with the shading derived from the mask by
lifting whatever has open sky above it. That carries a thing whose *shape* is
all it has - an anchor, a claw, a tooth - and it cannot carry a thing whose
*surface* is the point. A scale has a ridge down it, a fossil has growth rings,
a spiral shell is a spiral and nothing else, and none of that touches the
outline. The first attempts at those three came out as a pebble, a marble and a
plain brown lump.

So a shape may now return a dict of pixel -> tone adjustment instead of a set.
The keys are still the solid pixels, so `set(shape)` reads either kind, and the
values are *added* to the rim light rather than replacing it - a shape keeps its
edge for free and only describes what makes its own surface different. The six
older shapes needed no change at all.

**Nothing here survived first contact with looking at it.** The squid beak's
two mandibles merged into one mass and read as a boot; the lure's stalk was thick
and straight and read as a key; the shell's coil was struck about a point
outside the shell, so nearly every groove pixel fell off the edge; the fossil
was as tall as it was wide and read as a marble whatever was drawn on it. Each
was a one-line fix and none of them was visible in the code.

**The one thing here with no schema.** An ore has numbers, a weapon has a swing,
a terrain block has a hardness. A trophy has a name and a sprite, so
`/hillysilly_trophies/index.json` carries ids and nothing else and
`TrophyContent` registers a plain `Item` for each. There would be nothing to put
in a definition record but the name already in the list.

**It also paid off a debt.** Five mobs - sea dragon, merfolk, tortoise, typhoon
spirit, electric eel - predate `_mob_extras` and each kept a private copy of the
spawn-egg, loot-table and biome-modifier code, which is exactly what that helper
was written to stop. Adding a trophy meant editing that block once or six times,
so they are folded in; the only thing that had differed between them was how
many ordinary drops the mob gives, now `drop_rolls`. Two of the five passed a
palette the others did not have (`scales` for the merfolk, `shell` for the
tortoise), which was recovered by re-deriving each egg and checking it against
the one already on disk rather than by guessing.
