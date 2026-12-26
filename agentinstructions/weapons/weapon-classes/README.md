# Weapon classes: scythe, dagger, boomerang

[agentinstructions](../../README.md) / [weapons](../README.md) / weapon-classes

Three more tools for every ore: how they are defined, their numbers, enchantments, smithing and tags.

## Design

Every ore's tool set grew from five to eight. These are not special weapons in
the `weapondefs/` sense — they answer to the ore's tier the way the sword does,
and every ore gets all three — so they live in the ore schema, as three booleans
on `tool` that default to **on**. That default is the difference between them
and the trident: a trident is a progression an ore opts into, and these are
simply what a tool set contains here.

**They are the first tools with no vanilla sprite to recolour.** Every name in
`TOOL_KINDS` is also a file in the jar — `diamond_pickaxe.png` — and the
recolour finds the head by subtracting the handle every material shares. There
is no `diamond_scythe`, so these are painted from `shapes.py` instead, the way
the anchor and the twelve trophies are. That is the whole reason `WEAPON_KINDS`
is a tuple of its own rather than three more entries in `TOOL_KINDS`; everything
downstream of the texture — models, names, the repair tag, the creative tab —
reads `ALL_TOOL_KINDS` and cannot tell the two apart.

**The handle is still vanilla's.** A painted weapon hangs in a hotbar beside
this ore's own sword and axe, and those have a wooden grip because Mojang drew
one. Inventing a brown would be a second answer to a question the jar has
already answered, so `recolor.palette_from` reads the three colours back off the
handle itself — the pixels byte-identical across iron, gold and diamond, which
is exactly what a handle is — and `shapes.paint` gained a second palette to put
them in. A shape declares its grip by returning `(mask, handle)`. The grip is
part of the silhouette either way, or the rim light finds open air along the
join and draws an edge through the middle of the object.

## Numbers

| | damage | speed | swings/sec | dps at diamond grade |
| --- | --- | --- | --- | --- |
| **dagger** | 1.5 | −2.0 | **2.0** | 11.0 |
| sword | 3.0 | −2.4 | 1.6 | 11.2 |
| **scythe** | 4.0 | −2.7 | 1.3 | 10.4 |
| axe | 5.0 | −3.0 | 1.0 | 9.0 |

The scythe is the middle of a range that already existed, on both numbers, which
is all "between a sword and an axe" can honestly mean.

**The dagger's speed is a fact rather than a taste.** 2.0 swings a second is the
fastest rate worth having, and the ceiling is structural: a hit sets
`invulnerableTime` to 20 and a second hit is discarded while that is above 10,
so swings closer together than ten ticks land inside the last one's
invulnerability and do nothing at all. Anything faster would read as "fast" on
the tooltip and be strictly worse in a fight. It is the same floor the
electrocuted effect's interval runs into (see [the electric eel rod](../eel-rod.md)), reached from the other side.

Its damage per second lands within 2% of a sword's, which is the trade rather
than a failure to tell them apart — the same argument the staff makes about flat
dps (see [the Jingu Bang](../jingu-bang.md)). What a dagger gives up is the single blow: worse against armour,
worse on a crit, worse for anything decided by one hit. What it buys is uptime.
The armour synergies these were built for are what will make that a choice.

## Enchantments and abilities

**Enchantments and abilities both had to be argued for.** A scythe and a dagger
join `minecraft:swords`, which is what carries a melee weapon into
`enchantable/melee_weapon` and from there into `sharp_weapon`, `fire_aspect`,
`sweeping` and `durability`. Membership runs inward and not outward — the
mistake that cost the staff a debug cycle (see [the Jingu Bang](../jingu-bang.md)) — so naming them into
`enchantable/weapon` would have granted them nothing at all. The boomerang is in
neither: it is not swung, so it is named directly into the two tags it actually
wants, the way the trident is.

And **a thrown boomerang runs this ore's melee abilities**, which is one
dispatch block in `AbilityEvents` beside the one the thrown trident already had.
Without it the emberglass boomerang would carry *"sets what it hits on fire"* on
its tooltip and keep the promise only when swung, which is the half nobody uses
it for. That also settled `MELEE_KINDS`: it is all eight, because the generator
writes the tooltips, and the two sides disagreeing about which items carry an
ability is how a tooltip starts lying.

## Smithing

**Smithing chains only as far back as the pack itself goes.** There is no
diamond scythe to upgrade, so an ore whose smithing base is a vanilla material
crafts all three however thoroughly the rest of its set is smithed, and an ore
whose base is another ore smiths whichever of the three that ore has. Drowned
mithril (base: diamond) crafts its scythe and smiths its sword; abyssal
aquamarine (base: drowned mithril) smiths both. It is the trident's rule minus
the one case vanilla covers for it, and `resolve_bases` answers it in the same
second pass that already resolves the bases.

## Tags

**One tag per class, holding every ore's version of it.** `hillysillymod:scythes`,
`daggers` and `boomerangs` are written and nothing reads them yet. They exist
because the thing that will read them — armour that knows what you are holding —
needs a way to ask "is this a scythe?" that is not a string match on the end of
an item id, and a tag is that question asked once in the generator instead of
everywhere else.

## Pages

| Page | What is in it |
| --- | --- |
| [boomerang.md](boomerang.md) | Thrown, piercing, and it comes home: the projectile, its 3D model, and why it flies in two straight legs. |
| [sprites.md](sprites.md) | How the painted sprites got to where they are, draft by draft, and what each failure taught. |
