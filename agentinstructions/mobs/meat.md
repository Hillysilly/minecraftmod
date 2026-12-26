# Meat

[agentinstructions](../README.md) / [mobs](README.md) / meat

Seventeen cuts, raw and cooked: the numbers, which mobs have none, and drawing food at 16 pixels.

Nine of the twelve mobs drop a cut you can eat, raw and — for eight of them —
cooked: seventeen items. Declared beside the mob as a `meat` block, the same
way its trophy is.

| | raw → cooked | | | raw → cooked |
| --- | --- | --- | --- | --- |
| Sea Dragon | 4 → **10** | | Barracuda | 2 → 6 |
| Deepshell Tortoise | 3 → 8 | | Anglerfish | 2 → 5 |
| Shark | 3 → 8 | | Hermit Crab | 2 → 5 |
| Electric Eel | 2 → 6 | | Coelacanth | **1**, no cooked form |
| Crab | 2 → 6 | | | |

Vanilla for scale: raw cod 2, cooked cod 5, steak 8. A cooked dragon flank beats
a steak; everything else sits inside the range vanilla already uses.

**Three mobs have no meat, each for a different reason.** The merfolk are
people — the mod already treats them apart, they are its only neutral mob. The
typhoon spirit is weather with a face. The jellyfish is water held in a bag, and
already drops the one part of it that is anything. Stating this matters because
"which ones did you miss" is the first question the list invites.

**The coelacanth is edible and not worth eating.** One hunger, no cooked form
and no recipe to make one, because a real coelacanth is oil, wax and urea and
cooking does not help. The numbers say so rather than a tooltip — the same
argument sunken silver makes about being deliberately unremarkable (see [ores](../ore-templating/ores.md)).

**One shape, two palettes.** Raw and cooked share a silhouette and differ only
in colour, which is how vanilla draws its own: cooked cod is the same fish as
raw cod, browner. Four shapes cover the nine cuts - `flank` for the dragon and
tortoise, `steak` for the shark, `fillet` for the four plain fish and
`crab_leg` for the two crabs. The shark has its own because
shark is sold in steaks rather than fillets, and one round slice among four
slabs is worth more than a fifth palette. **Cooked crab is scarlet rather than
brown**, because a crab does not brown, and the standard cooked palette there
was the one place the set looked generated rather than cooked.

**At sixteen pixels, a pattern is noise.** The surfaces took three goes and the
first two failed the same way. First a sine of x and y - every cut wearing
regular diagonal stripes, which read as corduroy and made them look like each
other besides. Then chevron flakes, which is what a fillet genuinely does: it
broke into a mass of rounded cells, because a period of two or three wraps two
or three times across a sixteen-pixel sprite and what survives is texture noise
rather than structure.

What works is what vanilla's own food does - a few *large* patches and one or
two deliberate lines. Soft value noise at a scale of three or four pixels, then
one intentional feature each: a seam along the fillet, marbled fat over a
threshold on the flank, the vertebra in the steak, stepped plate edges on the
crab leg. `mottle` in `shapes.py` is the primitive all of it needed, and none
of the three attempts could be told apart from the code - only from looking.

**One shape, many sprites.** `paint()` now takes a seed and the meat passes each
cut's own id, which drives both the noise and the outline - a fillet's length,
height, bend and which end is thick all vary with it. Four cuts share `fillet`,
and without this they are one item in four colours however well each is shaded.
Deriving it from the id rather than a counter means a cut does not change when
another is added beside it.

**Killed by fire, it drops cooked** — the courtesy vanilla does a pig that walks
into lava — and only for the cuts that have a cooked form, which falls out of
the data rather than being special-cased. Each cooked form also gets all three
vanilla recipes: furnace, smoker and campfire.

**Three mobs stopped dropping fish.** The shark and barracuda dropped
`minecraft:cod` and the coelacanth a tropical fish; those were always stand-ins
for meat of their own. Having the real thing, they drop no stand-in, so `drop`
is optional now and those three carry a trophy and a cut and nothing else.

**A food has a schema where a trophy does not**, which is why they are separate
systems rather than one. A trophy is a name; a cut is two numbers, and
`FoodContent` refuses one with nutrition at or below zero — an edible item that
does nothing looks like a bug to whoever eats it and gives no hint where to look.
