# Hillysilly Mod — progress log

A running record of what the mod is, what has been built, what broke along the
way, and what is worth doing next.

**Target:** Minecraft 26.2, Forge 65.1.0
**Layout:** `python_scripts/` is the generator, `minecraftMod/` is the mod.

| | |
| --- | --- |
| generator | ~7,740 lines of Python, no dependencies |
| mod | ~12,790 lines of Java across 104 files |
| generated resources | 1,478 files, tracked in `orekit-manifest.json` |
| content | 15 materials · 3 weapon classes · 6 abilities · 2 effects · 2 special weapons · 1 eel rod · 1 armour-stand ritual · 3 terrain blocks · 12 mobs · 12 trophies · 17 cuts of meat · 4 depth bands · 3 vanilla overrides |
| recipes in game | 1,861 (vanilla plus this mod's) |

---

## 1. The idea

**Progression is tied to exploration.** (The direction since 2026-11-01, and
the thing to balance everything else against.) The world is divided into
rings around the origin. Ring `i` is every column with
`2500 i <= r < 2500 (i + 1)`, where `r` is the horizontal distance from 0,0.
Ring 0 is the spawn disc, rings 1 to 10 are the ten rings a player works out
through, and ring 10 runs on to the world border. Further out means better
structures and stronger mobs, so each ring should need what the one before
it gave you: its ores, its loot, its gear. A new ore, mob or structure should
be placed in a ring on purpose, not added everywhere.

| ring | distance from 0,0 | hostile mob health |
| --- | --- | --- |
| 0 | 0 - 2,500 | x1 |
| 1 | 2,500 - 5,000 | x4 |
| 2 | 5,000 - 7,500 | x9 |
| 5 | 12,500 - 15,000 | x36 |
| 9 | 22,500 - 25,000 | x100 |
| 10 | 25,000 and beyond | x121 |

Every dimension counts its rings from its own 0,0, the Nether included (no
x8): entering the Nether far out in the Overworld lands you at a lower Nether
coordinate, so in a lower Nether ring, and that is intended.

What exists so far: hostile mob health (§2.29), ores gated by ring (§2.30),
and vanilla structures moved outward (§2.31):

| from ring | r >= | structures |
| --- | --- | --- |
| 1 | 2,500 | every Nether structure: fortress, bastion remnant, nether fossil, Nether ruined portal |
| 2 | 5,000 | ancient city, trial chambers |
| 3 | 7,500 | stronghold (on vanilla's circles, inner ones dropped), ocean monument, woodland mansion |

Nights also get longer further out (§2.32): in ring `i` the time looks like
`t^(i+1) / (t^(i+1) + (1-t)^(i+1))`, with `t` measured from midnight.
§6.4 says how easily vanilla's ores, structures and spawns can be bent to the
rings.

**How it is built: whatever is simplest to build and to change.** Content that is naturally a
table of numbers and colours — an ore, a tier, a special weapon, a terrain
block — is described in JSON, and one Python script turns it into every
texture, model, loot table, recipe, tag and worldgen file it needs; the mod
reads those definitions at startup and registers whatever it finds. Everything
else is written in Java: the mobs, the Deep Sea's terrain features, the
boulder structures, abilities with real behaviour.

The project started out as "content is data; behaviour is code", with the aim
that adding anything should mean a JSON file and no Java. That is no longer the
rule (changed 2026-09-27). The mod has outgrown being fully data-driven, and
pushing a new system through the generator when it would be simpler in Java —
a schema, a generator module and a loader, for something with one or two
instances — costs more than it saves. When adding something new, pick
whichever is easier to implement and to change later. The generator is still
the right tool when a thing will have many variants that differ only in their
numbers, and the systems already built on it keep working exactly as below.

Nothing is drawn by hand where vanilla has art to borrow. The generator reads
Minecraft's own textures out of the `client-extra` jar ForgeGradle already
downloaded, works out which pixels are "the material" from the assets
themselves, and recolours them through a shadow → base → highlight ramp. Mojang's
pixel art survives; only the hue is yours. Where vanilla has no art to borrow —
an anchor, a dragon's hide — the generator paints from scratch through the same
ramp, so it still belongs to the same world.

```
oredefs/*.json      ─┐
weapondefs/*.json    │
blockdefs/*.json     │
vanilladefs/*.json   ├─▶ generate_ore_mod.py ─▶ minecraftMod/src/main/resources/
abilities.json       │                            textures, models, data, and
seabands.json        │                            the definitions the mod reads
tiers.json          ─┘
```

---

## 2. What has been built

### 2.1 Ores — the original system

One JSON per ore. Only a name and three colours are required; everything else
defaults. Each ore produces an ore block, a deepslate variant, a storage block, a
drop item, a raw item, eight tools and four armour pieces — plus models, loot
tables, recipes, mining-level tags, gear tags and worldgen.

Fourteen shipped: `abyssal_aquamarine`, `benium`, `bobium`, `chudite`,
`cindrium`, `drowned_mithril`, `emberglass`, `enderite`, `glimmerite`,
`hillysillium`, `starsteel`, `stevium`, `sunken_silver`, `voidsteel`.

`sunken_silver` is the first one aimed *below* iron rather than above it, and it
was worth adding for exactly that reason: it is the only test the schema has had
of a deliberately unremarkable material. Every earlier ore was an endgame metal,
so nothing had ever exercised the low end of the numbers — and the ore turned out
to need no new fields at all, which is the answer that was wanted.

| | sunken silver | vanilla iron |
| --- | --- | --- |
| tool durability | 225 | 250 |
| mining speed | 5.5 | 6.0 |
| attack bonus | +1.5 | +2.0 |
| tool enchantability | 12 | 14 |
| armour multiplier | 13 | 15 |
| armour defence (h/c/l/b) | 2 / 5 / 4 / 2 | 2 / 6 / 5 / 2 |
| armour enchantability | 8 | 9 |

**Mining level stays at iron.** Dropping it to stone would lock the tools out of
diamond, gold and redstone, which is not a *slight* downgrade - it would move the
material into a different tier entirely. The worse-ness is in what the numbers
say, not in what the tool is allowed to touch.

It is a plain ore on purpose: no smithing template, no trident, no abilities.
The name is thematic with the ocean line but it is not part of that progression,
which starts at diamond and runs to abyssal aquamarine.

Supporting systems from the same era: mining tiers past netherite (`tiers.json`,
no Java changes needed to add one), alloy recipes for materials with no ore,
dimension-aware ores (nether/end), the Deep Sea dimension and its key, the
Survey Staff, and extended armour that lifts vanilla's hard 80% damage-reduction
ceiling.

### 2.2 Smithing templates

`smithing` in an ore definition gives it netherite's shape: weaker gear goes in a
smithing table with a template and this ore's drop and comes out upgraded,
keeping its enchantments. The crafting recipe goes away, exactly as vanilla has
none for a netherite pickaxe.

- `base`, `base_tool`, `base_armor` — what the upgrade starts from. Either a
  vanilla material (`diamond`) or **another ore in the pack** (`voidsteel`),
  which is how the pack chains its own materials. Resolved in a second pass over
  every definition, since only that pass has seen them all.
- `template.block` — the block in the middle of vanilla's duplication recipe.
- `template.craft` — a shapeless recipe for the *first* template, since
  duplication can only copy one you already have.
- `template.texture` — which of the 19 vanilla template frames to recolour.
- `replaces_crafting` — whether the crafting recipe is taken away.

The mod registers a real `SmithingTemplateItem` per template, with tooltip lines
generated into the language file.

### 2.3 Tridents

`tool.trident` adds a sixth tool. **Only ever obtained by smithing** — vanilla
ships no trident recipe either — so it requires `smithing` with a template. It
joins `minecraft:enchantable/trident`, `enchantable/durability` and
`breaks_decorated_pots`, so Loyalty, Riptide, Channeling and Impaling all apply.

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

### 2.4 Abilities

The framework for "what an ore's gear does beyond being gear".

`abilities.json` is the single declaration both sides read. An ore may only name
an id it lists and only set the parameters that id declares. **Neither side can
drift from it quietly:** the generator refuses an ore naming an unknown ability,
and the mod reports at startup anything the catalog declares that
`Abilities.java` does not implement. Adding one is two edits — a catalog entry
and a factory of the same name — and nothing else changes.

| ability | trigger | does |
| --- | --- | --- |
| `set_effect` | worn | a potion effect while enough of the set is on |
| `set_attribute` | worn | an attribute modifier while enough of the set is on |
| `ignite_on_hit` | melee_hit | sets what this ore's weapon hits on fire |
| `reflect_damage` | hurt | returns a share of melee damage to whoever dealt it |
| `harpoon` | trident | the thrown trident sticks in what it hits, on a line you reel |
| `harpoon_teleport` | trident | the same line, but it pulls *you* behind the target |

Trigger = the gear an ability rides on, which decides both what the ore must
have and which hooks get called. Asking for a set bonus on an ore with no armour
is an error, not a silent no-op. Every ability puts a line on the tooltip of the
gear that carries it, with the wording coming from the catalog.

Runtime notes: `AbilityEvents` is handed the registered ores once after
registries freeze and indexes only gear that actually carries an ability, so an
ore without abilities costs nothing. Set bonuses tick server-side only, for
players. Effects are re-granted each tick so they lapse on their own; attribute
modifiers are toggled, which is why the tick fires even at zero pieces.

### 2.5 The harpoons

Both share one mechanism in `Abilities.java` (`attach` / `release`); each supplies
only the part in between.

- Throw sticks in the target; the projectile leaves the world and the item comes
  back carrying the target's **UUID** (not network id — the line should survive
  a relog).
- The slot shows a **rope** (`harpoon`) or an **ender pearl** (`harpoon_teleport`)
  while the line is out. That is declared by the ability as an `item_swap`, not
  special-cased in the generator: the generator recolours the named vanilla
  sprite, writes it a model, and turns the item definition into a
  `minecraft:has_component` condition. Any ability can do the same.
- Right click reels the target to you, or warps you behind it, trident in hand.
- While tethered the stack carries **no attribute modifiers** — it swings for
  bare-handed damage, because it is a rope.
- The line returns to the slot it was thrown from, not the first free one.
- **Riptide disables both**, because vanilla never throws a trident that can
  riptide. The tooltip says so instead of leaving you to work it out.

### 2.6 The ocean progression

The two water ores are a chain and the only gear with tridents:

```
diamond gear    ──smith──▶ Drowned Mithril ──smith──▶ Abyssal Aquamarine
vanilla trident ──────────▶  reels them in  ──────────▶  puts you behind them
```

Both sets give **Water Breathing** worn, which is what makes this the line you
take into the Deep Sea. Abyssal adds Dolphin's Grace at two pieces and 10%
movement speed at four. The trident chain fell out of the existing base rule
rather than needing anything new.

### 2.7 Special weapons — `weapondefs/`

One-off arms answering to no tier. One JSON each, no Java.

**The Anchor**: 15 damage on the tooltip, one swing every 2.5 seconds (vanilla's
mace manages 0.6/sec), plus 1.5 extra knockback. `attack_speed` is written as
swings per second the way a player reads it, not vanilla's stored offset from 4.0.

Vanilla has no anchor to recolour, so the sprite is **painted**: `orekit/shapes.py`
returns the set of solid pixels and the shading is derived from the silhouette —
open sky above a pixel makes it a highlight, open air below makes it a shadow —
before going through the usual ramp. Adding a shape is one function.

### 2.8 The Ruyi Jingu Bang — a weapon that resizes

The Monkey King's staff, which Journey to the West has him take from the Dragon
King's undersea palace, where it had been the pillar that settled the seas. It
fits this mod better than it has any right to.

Its **length** is a whole number of blocks the player changes in the hand — one
to twelve, right click to grow and sneak to shrink — and its three numbers all
follow from it: damage and reach proportional to it, speed inverse. It comes
out of the ground at twelve and rests at four if put back to its default.

| length | damage | reach | speed | dps | |
| --- | --- | --- | --- | --- | --- |
| 1 | 4.0 | 1 | 2.50 | 10.0 | the clamp bites |
| 3 | 12.0 | 3 | **1.60** | 19.2 | a sword's swing rate |
| 4 | 16.0 | 4 | 1.20 | 19.2 | its resting length |
| 8 | 32.0 | 8 | 0.60 | 19.2 | |
| 12 | 48.0 | 12 | 0.40 | 19.2 | |

The damage is set from one calibration point: at 1.6 attacks a second - a
diamond sword's rate, which the staff reaches at length 3 - it hits for 12. A
diamond sword is 7 at that speed and a netherite one 8.

**Damage per second comes out flat, which is deliberate but worth saying out
loud.** Growing it is a *trade*, not an upgrade: long reaches what you cannot
otherwise touch and lands heavier single blows, short kills a small thing before
it kills you. Only length 1 is genuinely weaker, because the speed clamp bites
there. If growing should instead *be* an upgrade, that is one number —
`damage_per_block` — and nothing else changes.

**It also stands in the world, at full height, and judges you.**
`"placed": true` gives the staff a block form, which is how it is meant to be
met - in Journey to the West it is not crafted, it is *pulled*. It stands
twelve blocks tall, its maximum, and that forced it to be a *column* of blocks:
a block model's elements are confined to -16..32, so nothing over three blocks
tall can be drawn as one block however it is shaped. The item model escapes
that by scaling its transform; a block in the world has no equivalent. Three
models - base, shaft, tip - and a `part` property picking between them. A
fourth, the whole staff squeezed into one block with both flourishes scaled to
42% so they do not pass through each other, is what the inventory shows.

Placement is all or nothing: the twelve blocks are checked before any are
placed, so the item does nothing rather than leaving a stump, and every segment
but the base needs the same block under it, so the rest falls when one goes.
The block uses bedrock's strength numbers, so mining it is impossible rather
than slow, and the only way it ever moves is left-clicking it: carry the new
**Worthiness** effect and the whole column comes out of the ground into your
hand at its longest; do not, and it throws you back and up, takes 10 health,
and says *"You are not worthy."* above the hotbar - `sendSystemMessage(.., true)`,
the overlay slot the build limit already talks in, because a chat line is the
wrong register for a refusal. Creative is let through untouched so it can be
built with, and there is no recipe and no loot table - not for the block and
not for the staff either. The staff cannot be crafted at all: the only one that
will ever exist is the one standing in the world, and the only way to hold it
is to be worthy of it. A recipe would undo the whole design, because a staff
you can make from nine gold blocks is a good weapon and a staff you have to
find and be judged by is the one from the story. Until something generates
that encounter, the placed block is creative-only.

Worthiness is a plain marker - no attributes, no ticking - and **nothing grants
it yet**. Deliberate rather than unfinished: whatever earns the right to pull
the staff belongs to the encounter that places it, and that encounter does not
exist.

Two traps, both cheap to hit again. **The block atlas stitches `textures/block`
and nothing else**, so a block model pointing at an `item/` texture renders as
the missing-texture chequer - the staff's sheet is written twice, once under
each prefix. And **static fields initialise in source order**: `PLACED` sits
above `ENTRIES` because `registerAll()` fills the first while building the
second, and below it the list is still null when the first placed weapon is
reached. That one took the mod down in its own constructor with an
`ExceptionInInitializerError` naming neither field.

**Sword enchantments needed one tag, and the reason they were missing is a
direction.** The staff is in `minecraft:swords`, which pulls it through
`enchantable/melee_weapon` into `sharp_weapon` (Sharpness, Smite, Bane),
`fire_aspect`, `sweeping` and `durability`. The default weapon tags had put it
directly in `enchantable/weapon` instead - but Sharpness asks for
`#enchantable/sharp_weapon`, and `weapon` *contains* `sharp_weapon` rather than
the reverse. Membership runs inward, not outward, so being in the outer tag
granted nothing from the inner one and the staff was enchantable in name only.
The anchor keeps the defaults deliberately: they are the tags vanilla puts the
mace in, and the mace takes no Sharpness either.

**The attributes are rewritten onto the stack**, not computed when asked.
Attributes reach the game through the `ATTRIBUTE_MODIFIERS` component, which the
client already syncs and the tooltip already reads, so rewriting it once per
click means nothing else has to know the item is unusual. Computing on demand
would mean overriding several things and then keeping the tooltip in step by
hand.

`ENTITY_INTERACTION_RANGE` has a base of 3, so the modifier is `reach - 3`.
Writing the wanted reach straight in would have added three to all of it, and
the mistake would have read as a tuning problem rather than a bug.

**It is drawn in 3D, and the model changes with the length.**
`minecraft:component` is a registered *select* property, so the client picks
one of twelve models straight off the number already on the stack - no code, no
packets, nothing to keep in step. The geometry is the same in all twelve and
only the display scale differs, because a model's elements are confined to
-16..32 - three blocks - and a twelve-block staff does not fit in that however
it is drawn; scaling the transform is the only way to be longer than the box
the model lives in. The rod is built along x and turned 45 degrees about z so
it lies on the same diagonal a sword sprite does, which is what lets vanilla's
own handheld transforms hold it correctly.

The inventory deliberately does *not* grow: an outer select on
`minecraft:display_context` keeps the flat sprite and a constant scale for
`gui`, `ground` and `fixed`, since a twelve-block staff at three times size
would overflow a slot and the tooltip already gives the number. Only the hands
grow.

**None of that is verified in game.** Item model definitions are client assets,
so `runGameTestServer` never reads them - it can say the JSON parses and
nothing more. The geometry was projected and looked at and the scales checked
against the 4.0 transform clamp, but this is squarely in the §5 gap.

It is also the first `weapondefs` entry to prove that schema generalises past
the anchor that shaped it, which was an open question until it shipped. What
it cost the schema is three keys — `scaling`, `placed` and a `texture.shape`
— and nothing the anchor already used had to change.

### 2.9 Vanilla overrides — `vanilladefs/`

Changing things the base game already has. Each JSON names exactly one of `item`
or `block`, because the two reach the game by completely different roads.

- **Gear stats** are components, which no data pack can touch, so the mod applies
  them through `GatherComponentsEvent` as each item is built. Existing modifiers
  are **edited, not replaced** — a chestplate's armour and toughness share one
  component, so building a fresh one from only what the JSON mentions would
  silently delete the rest.
- **Block drops** *are* data: a loot table written into `data/minecraft/` at the
  path vanilla's own lives at, and the later file wins.

**Not possible from data:** block hardness and the XP an ore drops. Both live in
block code and need an AT or mixin. A definition naming a block without `drops`
is rejected with a message saying exactly that.

The mod reads the values back as the server starts and logs what it found, since
a listener registered too late does nothing at all while the item quietly keeps
its vanilla numbers — a failure with no symptom.

### 2.10 Terrain blocks — `blockdefs/`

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

### 2.11 Mobs

Twelve, all in the Deep Sea, which not long ago was water and nothing else.
This is the hand-built half of the project: behaviour is code, and each has a
model written by hand because no vanilla mob is the right shape.

They are deliberately not twelve variations on "swims at you and bites". Each
one is built around a mechanic nothing else in the mod has, and several of them
exist to fill a *category* that was missing rather than a gap in the difficulty
curve - a hazard you route around, a predator that waits, an enemy that takes
control instead of health, a threat that only exists in groups, a fight against
a timer, and finally something that is not a threat at all.

| mob | health | what makes it itself |
| --- | --- | --- |
| **Sea Dragon** | 70–210 | Sizes 1×–3× rolled on spawn, health scaling with size. Serpent: one sine wave travelling a chain of nested segments. Fast enough to run you down. |
| **Merfolk** | 24 | **Neutral like piglins** — ignores you until hit, then it and every merfolk that saw it remembers for 20–40s. Shoals of 2–4. |
| **Deepshell Tortoise** | 200 | **Only hurt from underneath** - an angle off the plastron, so anywhere under the shell counts. Bites with its head rather than its whole body. |
| **Typhoon Spirit** | 30 | **Circles** at 7 blocks instead of holding station, **pushes you away** with a constant gale, and throws water balls that **move you rather than burn you**. A blaze fight inverted. Double damage from fire. |
| **Electric Eel** | 18 | A bite **arcs through the water** to everything else nearby at half strength. Nothing conducts through air. Standing apart is the counter. |
| **Shark** | 40 | **Hunts the wounded.** Targets whoever is already bleeding, and below half their health comes 35% faster and bites 60% harder. |
| **Crab** | 14 | **Walks sideways**, pinches for Slowness, spawns in groups of 2-4, and scuttles off below a quarter health. |
| **Jellyfish** | 8 | A **hazard, not an enemy.** No target, no path, no goals whatsoever - it drifts on a sine wave and poisons whatever touches it. Also by far the cheapest thing in the mod; see §6.1. |
| **Anglerfish** | 22 | **Waits.** Holds station in the dark with a lit lure, follow range of only 10 so it never notices anything far off, then closes the gap in one 12-tick burst. The mod's first ambush predator. |
| **Barracuda** | 12 | **Dangerous only in numbers.** Checks for 3 of its own within 8 blocks before it will attack anything; caught alone mid-fight it breaks off and runs. Spawns in shoals of 3-5. |
| **Hermit Crab** | 16 | **A fight against a clock.** One hit and it withdraws into its shell, where it is flatly invulnerable for 70 ticks. Hitting harder shortens the fight; hitting faster does not. |
| **Coelacanth** | 10 | **Harmless.** No attack attribute, no target goals, no combat code at all. It exists so that not every silhouette in the dark is a monster. |

Supporting: `WaterBall` (a `ThrowableItemProjectile` wearing a painted orb, so
vanilla's thrown-item renderer draws it — no second renderer needed), and the
mod's **first client-side code** in `client/HillysillyClient.java`, dist-guarded,
registering layers and renderers.

**Spawn categories are load-bearing.** Most of these are `MONSTER`, but the
jellyfish is `WATER_AMBIENT` and the coelacanth `WATER_CREATURE`, and that is
not cosmetic: each category has its own spawn cap, so a sea full of harmless
drifting things cannot crowd out the monsters that make the dimension worth
being careful in.

All mob textures are generated: scale fields, two-band sheets (skin above,
scales below), painted swirls, lightning forks struck over dark hide, and faces
painted into the exact coordinates the head cube claims.

**The giant squid was removed**, which is why the count is twelve and not
thirteen. It was neither giant nor meaningfully different from vanilla's squid,
a bad combination for a mob whose whole justification was filling a category
nothing else filled - "takes control rather than health" is a category still
open, and the squid is not what fills it. Removing it took four Java files and
its entries in `EntityContent`, `HillysillyClient` and the mod class; the
generator's manifest pruned its eighteen generated files by itself, which is
exactly what that mechanism exists for. Its trophy (`kraken_beak`), its meat
(`calamari`) and the two `shapes.py` shapes that existed only for those went
with it.

### 2.12 Mob trophies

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

### 2.13 Meat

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
argument sunken silver makes about being deliberately unremarkable (§2.1).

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

### 2.14 Depth bands — `seabands.json`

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
the set bonuses are (§2.4), so swimming up out of it simply stops the renewal
and the effect lapses on its own. Ambient, no particles, no icon: this is a
property of where you are, not something that was done to you.

Two sides, and the split is forced: fog lives in `client/SeaFog` because there
is nowhere else for it to live, and the darkness lives in `sea/SeaBandEvents`
because a mob effect has to come from the server. `ViewportEvent.RenderFog` is
cancellable, and on this event bus a listener cancels by **returning true** —
Forge applies the new plane distances only if the event was cancelled, so a
listener that sets them and returns false silently does nothing.

### 2.15 The anglerfish lights the abyss

The lure is now a real light source, which is what the abyss band was waiting
for: sight is cut to six blocks down there, so the light arrives before the
fish does. That is the whole ambush, and it only works because the two features
landed together.

Minecraft has no dynamic lighting, so an entity that lights its surroundings has
to put a real block in the world and take it away again. That is cheap when it
happens rarely and ruinous when it happens every tick, because each change
relights the chunk — which is why the light is tied to **lurking** rather than
to being alive. A holding fish changes block seldom; a lunging one changes every
tick and would drag a relight behind it.

Going dark during the lunge turned out to be the better mechanic anyway. You see
a light in the dark, you swim towards it, and the light goes out.

Three rules keep a block-placing mob from being a menace:

- **Only ever light empty water or air.** Anything else is someone's block.
- **Only remove a light that is still ours.** Removing whatever happens to be at
  a remembered position is how a mob ends up eating a player's chest.
- **Put it out on the way out** — `remove()` covers death, despawn, chunk
  unload and commands alike, and a lit block missed by any of them would stay
  lit for the life of the world.

The position is deliberately not saved to NBT. On reload the fish lights its
lure again on the first tick, so losing the field costs nothing.

### 2.16 Impaling

All twelve mobs are in `minecraft:sensitive_to_impaling`, so an Impaling
trident does its bonus damage to them. This needed **no code** — the enchantment
is fully data-driven and adds its damage against anything in that entity tag.
The generator writes it from the mob definitions themselves, and tag files merge,
so vanilla's squid and guardians stay on the list.

---

### 2.17 Typhoon Spirit — every dial, and where it lives

Kept as a worked example of how a mob's tuning is spread across this project.
Nothing here is data-driven: a mob is behaviour first, so these are constants in
Java, except the last block, which is the generator's.

**`entity/TyphoonSpirit.java` — how it fights**

| constant | value | what it does |
| --- | --- | --- |
| `ORBIT_RADIUS` | `7.0` | how far out it circles. Outside a sword, inside a bow |
| `GALE_RANGE` | `4.5` | how far the push-away reaches |
| `GALE_FORCE` | `0.06` | how hard the gale shoves, per tick, falling off with distance |
| `CircleAndShootGoal.COOLDOWN` | `45` | ticks between shots |
| angle step | `0.045F` | how fast it walks round its target |
| reverse chance | `nextInt(120)` | how often it changes direction, per tick |
| station height | `1.8 + sin(angle * 1.7) * 0.8` | how it bobs while circling |
| lead | `getDeltaMovement().scale(3.0)` | how far ahead of a moving target it aims |
| `ball.shoot(..., 1.1F, 2.0F)` | | launch speed, then inaccuracy |
| fire multiplier | `amount *= 2.0F` | its one weakness |
| `FlyingMoveControl(this, 20, true)` | | max turn, and hovers in place |
| splash chance | `nextInt(6)` | how often the vortex throws a gout clear |
| vortex spin | `tickCount * 0.35F` | particle helix rate; 2 arms, 3 steps each |

Attributes: health `30.0`, movement `0.5`, flying `0.7`, follow range `28.0`,
xp `12`.

**`entity/WaterBall.java` — what it throws**

| constant | value | what it does |
| --- | --- | --- |
| `PUSH` | `0.55` | the shove along the ball's heading. **Was `1.15`, which launched people** |
| `LIFT` | `0.18` | how much of the shove is upward. Was `0.45` |
| `DAMAGE` | `3.0F` | almost incidental; the point is the shove |
| `getDefaultGravity()` | `0.01` | nearly none - it is thrown, not lobbed |
| `launchSpeed` | set on `shoot` | restored each tick underwater, so water drag cannot stall it |

The two knockback numbers are the ones to reach for if it still feels wrong.
Note the **gale is separate** from the ball: if being pushed around near the
spirit is the complaint rather than being hit, that is `GALE_FORCE`.

**`entity/EntityContent.java` — the entity type**

`sized(1.2F, 2.4F)`, `eyeHeight(1.6F)`, `clientTrackingRange(10)`, category
`MONSTER`, placement `NO_RESTRICTIONS` (it flies, so nothing about the floor
applies).

**`entity/TyphoonSpiritModel.java` — how it looks turning**

| constant | value | what it does |
| --- | --- | --- |
| `BAND_SPEED` | `{0.22, -0.15, 0.09}` | spin rate per band. Signs alternate so they churn rather than drill |
| band widths | `10 / 16 / 22` | narrow at the bottom, wide at the top |
| band heights | `6 / -1 / -8` | how they stack |
| core | `8 x 8 x 8` at `texOffs(0, 0)` | the cube the face is painted into |

**`python_scripts/orekit/emit.py`, the `TYPHOON` dict — how it is drawn**

`colors` (the three the swirl is painted from), `texture_size` `(128, 128)`,
`head_uv` and `head_size` (must match the core cube above - the face is painted
into the faces it claims), `face: "menacing"`, `egg_template`, `drop`
(`minecraft:prismarine_crystals`), `biome`, `weight` `10`, `impaling: True`.

Change a colour there and the whole thing - vortex, spawn egg, face - is
repainted on the next run.

---

### 2.18 What the client is allowed to know

A renderer runs on the client and reads a client-side copy of the entity. Most
of what it needs is replicated for free — position, health, rotation, whether it
is in water — but **AI state is not**. `getTarget()` in particular exists only
on the server, and a client entity asked for one always answers "none", with no
error and no warning.

That is a trap this project walked into three separate times before it was
noticed, because it fails silently and only in a place headless testing cannot
reach:

| mob | flag | what it meant |
| --- | --- | --- |
| Sea Dragon | `jawOpen` | the jaw was shut in every frame anyone ever saw |
| Shark | `isFrenzied` | the faster tail stroke for wounded prey never played |
| Crab | `hasTarget` | the raised claws — its only warning — never came up |

All three now publish the flag through `SynchedEntityData`, set once per tick
in `customServerAiStep` - `DATA_HUNTING`, `DATA_FRENZIED` and `DATA_ANGRY` -
which is the same pattern the newer mobs were written with from the start:
`DATA_LURKING` on the anglerfish, `DATA_BOLD` on the barracuda and
`DATA_WITHDRAWN` on the hermit crab. Six synched flags, and every one of them
is a model asking a question only the server can answer.

**The rule:** if a model reads it, either derive it from something already
replicated (tick count, health, delta movement) or sync it explicitly. Never
read AI state in `extractRenderState`.

---

### 2.19 The electric eel rod, and hearts vanilla will not give you

A fishing rod that bites back. Casting, reeling and catching fish are vanilla's
and untouched - `ElectricEelRod extends FishingRodItem` and overrides nothing.
What it adds is at the other end of the line: while the bobber has something
alive on it, that something is **Electrocuted**, and each jolt costs a point of
the rod's 160 durability. Every 15 ticks, 70 ticks of effect - longer than the
gap, so a held catch stays lit and letting go is not an escape.

The shock is watched for on the angler's tick rather than from inside the
bobber, and that is the interesting bit. `FishingRodItem.use` spawns vanilla's
own `FishingHook`; there is nothing of ours inside it to ask. But
`Player.fishing` is public and `FishingHook.getHookedIn()` is public, and
between them the feature needs no custom entity at all.

**Electrocuted is built as a poison, not a stun**: -20% movement speed and a
point of damage every 20 ticks. Stunning is unpleasant to be on the receiving
end of and invisible to everyone else; a drain that slows you and shows in your
hearts says the same thing, keeps the fight moving, and can be reacted to.

**The jolt is paced off the victim's tick count, and had to be.** The first
version did what vanilla's poison does - `shouldApplyEffectTickThisTick`
returning `duration % interval == 0` - and the rod did nothing at all in play.
That test works for an effect applied once and starves completely for one that
is refreshed: the rod re-applies this every 15 ticks with a 70-tick duration,
so the remaining duration only ever walked 70 down to 56 and never reached a
multiple of the interval. The damage began the moment the rod was put away and
the duration was finally allowed to run out, which is a very strange-looking
symptom for a very simple cause. `tickCount` cannot be reset by a refresh, so
pacing off it is immune to how often, and by how many sources, the effect is
re-applied.

The interval is also floored at 11 rather than at 1. A hit sets
`invulnerableTime` to 20, and while that is above 10 a second hit of the same
size is discarded outright, so a higher amplifier below that floor would be a
faster effect that did strictly less damage.

**The yellow hearts were the hard part.** Vanilla has exactly three heart
colours and no way to add a fourth - `Hud.HeartType` is package private,
`forPlayer` is private, and it reads a fixed list of effects. So the mod does
not replace the health bar, it draws over it: a gold heart blitted on each red
one from a layer added directly above `ForgeLayeredDraw.HEALTH_BAR`, which
leaves the ordinary HUD completely alone whenever the effect is off.

Drawing over means computing the layout twice and agreeing to the pixel, so the
loop mirrors `Hud.extractHearts` line for line. Two details there look like
noise and are not. The low-health shake comes out of a random reseeded every
frame from `Hud.tickCount` - access-transformed for this and nothing else,
because seeding differently makes the overlay shake *against* the hearts rather
than with them. And **the seed constant has to be an `int`**: vanilla
multiplies its tick count by 312871 as an int and widens only the result, so
the product wraps after about six minutes of world time, and a `long` would not
wrap and would part company for the rest of the session.

Two texture lessons, both the same lesson. The rod's sprite and the heart
sprites are vanilla's recoloured through **`recolor_terrain`, not
`recolor_all`** - five sixths of vanilla's rod sits in the bottom third of the
luminance range, so normalising against its own extremes drops the whole shaft
into shadow and leaves a black rod with one bright line; a vanilla heart is
three colours and two of them are within twenty levels of each other, so
normalising flattens it onto the dark end entirely. Both were drawn wrong
first and looked it.

The two effect icons use opposite techniques on purpose. Worthiness is a swirl
drawn as a **distance field**, because the per-pixel angle test breaks a spiral
into dashes at eighteen pixels - the arm's angular width has to shrink as the
radius grows and the rounding will not cooperate. Electrocuted is a bolt drawn
**by hand as a pixel mask**, because a distance field down a polyline rounds
every corner and a bolt is nothing but corners. Both get their dark rim
*outside* the glyph rather than inside: inside would eat a fifth of it.

One path fact worth keeping: vanilla's **gui** atlas has two directory sources,
`gui/sprites` with no prefix and `mob_effect` with the prefix `mob_effect/`,
and a directory source scans every namespace. So a mod's effect icon and its
custom HUD sprites are stitched with no atlas file of its own, as long as they
sit under those two directories.

---

### 2.20 Weapon classes — scythe, dagger, boomerang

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
electrocuted effect's interval runs into (§2.19), reached from the other side.

Its damage per second lands within 2% of a sword's, which is the trade rather
than a failure to tell them apart — the same argument the staff makes about flat
dps (§2.8). What a dagger gives up is the single blow: worse against armour,
worse on a crit, worse for anything decided by one hit. What it buys is uptime.
The armour synergies these were built for are what will make that a choice.

**The boomerang is thrown, and that is nearly all of it.** In the hand it is a
poor club — 1.0 damage, below a shovel — because a club that was also a fine
sword would make the throw a formality. Right click sends it out for sixteen
ticks, turns it, and steers it home. It **pierces**: it damages everything it
passes through and carries on, so a throw down a line of mobs hits all of them,
and each target is remembered for one flight so the return leg does not hit the
same animal twice. A block turns it round early.

`BoomerangProjectile` is a `ThrowableItemProjectile` for the reason the water
ball is — vanilla's thrown-item renderer draws whatever stack the entity is
carrying, so the painted sprite is the whole of its appearance — and it needed
exactly one thing more. A ball has no orientation to be wrong about and a
boomerang does: billboarded and still, it reads as a photograph of a boomerang
held up to face you. So `BoomerangRenderer` is that renderer with a rotation
about the camera's own axis. The spin comes off `tickCount`, which is already
replicated, so nothing had to be synced for it — the safe half of the rule three
mobs broke (§2.18).

Three details are load-bearing and none of them is obvious.

**Throwing takes the stack, not a copy of the item.** The whole ItemStack leaves
the inventory and becomes the projectile, exactly as a thrown trident does, so
enchantments, damage and a custom name ride along and come back. It also means
there is nothing to duplicate: while it is in the air there is one boomerang and
it is the entity. The slot it left is recorded at the only moment anything knows
it, so unlike the harpoon this does not have to infer the slot from the hole the
throw left — and the remembered slot is still only a *preference*, because a
player can fill it mid-flight and overwriting that would destroy what they put
there.

**It is a 3D model now, and the billboard was why that mattered.** The note
above - that a `ThrowableItemProjectile` needs no model because vanilla's
thrown-item renderer draws whatever stack the entity carries - is true and was
hiding something. `ThrownItemRenderer.submit` calls
`poseStack.mulPose(camera.orientation)` before it draws, so it turns whatever
it is given to face the viewer. A flat sprite has to be billboarded and a model
must not be, which means **giving the boomerang a model changes nothing until
the billboard goes**: it would have been turned into the screen plane and drawn
as a picture of itself, exactly as the sprite was.

So the renderer no longer billboards. The model lies in its own horizontal
plane and turns about y - the axis through its middle - so it foreshortens to a
bar from the side and opens to its full shape from above, which is what a
thrown boomerang does. A 20 degree tilt keeps it off dead flat, because a
two-unit-thick plate seen from the height it was thrown at is a line. The spin
is still a pure function of the tick count, so nothing had to be synced for it.

The model itself is three cuboids: **a model element may carry exactly one
rotation, about one axis, at one of five fixed angles**, so a smooth arc is not
available however it is written. Three boxes with the outer two turned 22.5
degrees is a 135 degree V, which is about what a boomerang is and as close to
the sprite's crescent as the format allows. The middle box takes the wood band,
so the bound grip the sprite argued for survives into the model.

It needed a texture of its own, and the reason is worth keeping. The staff
reuses its own 16x16 sprite, cutting a UV rect out of the left half for the
shaft and the right half for the gold. A boomerang's sprite cannot do that: it
is a thin crescent on a diagonal, so nearly every rectangle inside it is mostly
transparent and a face cut from one comes out full of holes. So
`<ore>_boomerang_sheet.png` is a *sheet* rather than a sprite - two horizontal
bands, metal over wood, each shaded down its own height so a face takes its
light from the texture. **Any rectangle inside a band is that material**, which
is the property a sprite does not have.

**The slot shows the model too, and the select that used to avoid that is
gone.** It began as a `display_context` select keeping the flat sprite for
`gui`, on the argument the trident makes (§2.3): seven flat tools and one small
3D one is a hotbar that looks like a mistake. The difference is that a trident
in a sixteen-pixel slot is a grey smear and a boomerang is not - it is a
compact shape that survives being small - so the select was buying consistency
at the price of an inventory icon that did not match the thing being thrown.
One model now, with a `gui` transform that brings the flat face round to be
looked at: 75 degrees about x, because a plate lying flat presents two units of
edge to a slot and nothing else, and 30 of yaw so the thickness still reads.

**The flight was then rebuilt as two straight legs, because the arc was the
problem rather than the tuning.** It used to fly out for a fixed sixteen ticks
and then blend a share of the bearing home into its heading each tick, which
is a prettier curve on paper and failed three ways at once in play.

*It orbited.* A heading that is always part-way towards the player is a heading
that circles him, and the catch radius could not save it: 1.5 blocks against a
speed of 1.05 is barely a tick of margin, so a boomerang coming back slightly
off-centre stepped from one side of the player to the other in a single tick
without ever being inside the radius, turned round, and did it again.
**A catch radius has to be wider than one tick of travel**, and it is now
derived from the speed rather than written down beside it.

*It climbed.* The blend ran against whatever the velocity happened to be, so
any vertical component it picked up - a graze off a block, the face-normal push
that used to be applied on one - was never washed out, only slowly turned. And
it homed on the owner's *eye*, so a throw aimed slightly down spent its whole
return leg rising to head height. It aims at chest height now, which is where a
hand is.

*It went too far.* Sixteen ticks at 1.05 is near seventeen blocks, by which
point the return leg is most of the throw and you have lost track of where the
thing went.

So: **the end of the outbound leg is worked out once, at the throw** - eye
position plus ten blocks of look direction - the outbound leg is a straight
line to it, and the return leg aims straight at the owner. Aiming straight has
none of the three failures: it converges by construction, it cannot inherit a
drift because the old heading is not an input to the new one, and it still
reads as a turn because the turn takes the two or three ticks the boomerang
needs to swing round. Hitting a block now does nothing to the velocity at all -
turning it round is enough, since the next tick aims at the owner, which is
away from the wall by definition.

The target is server-side only and needs no syncing, which falls out of the
same split as before: a straight leg is one the client flies correctly by
simply keeping the velocity it was handed, so the only thing it has to be told
is still the single bit saying the leg is over.

**Two faults came before that, and the first was a clean example of §2.18.** The steering ran server-side only, so the client had nothing to curve
with: it dead-reckoned a straight line from the last velocity it had been told
about and was then dragged back by every position packet, which is a boomerang
that stutters and snaps rather than one that arcs. The steering runs on both
sides now. What the client cannot work out is *when* it turns - the outbound
count is the server's and a block hit turns it round early - so that one bit is
a synched flag and everything else is arithmetic over things the client already
has: its own velocity, and its owner, which `Projectile.recreateFromPacket`
sets from the spawn packet.

The second was a line that did nothing it looked like. Hitting a block scaled
the velocity by -0.5 to step off the face - but `tick` rebuilds the velocity
from `heading` at the top of the next tick and `heading` normalises whatever it
finds, so **the half was thrown away and only the reversal survived**, at full
speed, and pointing away from the owner if it was already coming home. That is
a boomerang that bounces off a wall and grinds along it. It is a push along the
face's own normal now, which is a direction rather than a scaling and so
survives the normalise.

**Speed is reset every tick rather than accumulated**, which quietly solves the
problem the water ball had to solve by hand. `applyInertia` is private and takes
a fifth of the speed off anything underwater, so a projectile that does not put
its own speed back stalls three blocks from the thrower. Setting the heading's
length each tick means neither air drag nor water drag can build up — and the
steering needs a fresh heading every tick anyway, so it costs nothing.

**Not discarding is the whole of piercing.** `ThrowableProjectile` leaves
discarding to its subclasses — a snowball does its own — so `onHitEntity` simply
damages and returns, and the velocity is never touched. Every way this entity
can *end* is in one method instead, because every one of them has to put the
stack somewhere: a boomerang that went out and never came back has eaten itself.

**Enchantments and abilities both had to be argued for.** A scythe and a dagger
join `minecraft:swords`, which is what carries a melee weapon into
`enchantable/melee_weapon` and from there into `sharp_weapon`, `fire_aspect`,
`sweeping` and `durability`. Membership runs inward and not outward — the
mistake that cost the staff a debug cycle (§2.8) — so naming them into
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

**Smithing chains only as far back as the pack itself goes.** There is no
diamond scythe to upgrade, so an ore whose smithing base is a vanilla material
crafts all three however thoroughly the rest of its set is smithed, and an ore
whose base is another ore smiths whichever of the three that ore has. Drowned
mithril (base: diamond) crafts its scythe and smiths its sword; abyssal
aquamarine (base: drowned mithril) smiths both. It is the trident's rule minus
the one case vanilla covers for it, and `resolve_bases` answers it in the same
second pass that already resolves the bases.

**One tag per class, holding every ore's version of it.** `hillysillymod:scythes`,
`daggers` and `boomerangs` are written and nothing reads them yet. They exist
because the thing that will read them — armour that knows what you are holding —
needs a way to ask "is this a scythe?" that is not a string match on the end of
an item id, and a tag is that question asked once in the generator instead of
everywhere else.

**Three sprites, and none of the first drafts survived being looked at.** The
scythe's blade came straight off the top of the snath and was a hoe; given a
curve it was still one pixel wide and read as a walking cane, because a blade
the same width as its own handle is one bent rod and not two objects. The
boomerang's arms met at a right angle and read as a checkmark, then as a filled
triangle once they were thickened. The dagger was close on the first
try and only wanted a longer blade, which is the exception that says what the
rule is measuring: length is the only thing that says "dagger" at sixteen
pixels, and it was the one shape whose single distinguishing feature was in the
first draft.

**Two of the three were then drawn again from reference sprites, and both were
worse than they looked.** The corrected drafts had each survived being rendered
and looked at on their own; what they had never been is compared against
something drawn by somebody who had done it before. `references/` now holds
the two, and neither correction was a matter of taste.

The scythe's blade was arcing *back over the snath* and down towards the grip.
That is a shape — it is a breaking wave. A real blade leaves the top of the
snath going away from the hand and hooks down on the far side, so all of it is
out where the swing is and its concave face is the one towards the handle,
which is where a cutting edge belongs. It was also swept at nearly three
pixels of radius, and a blade as thick as the fist holding it is a club. It is
1.5 falling to a point now, the same weight of line vanilla gives an axe head.

**And then the tail was still wrong, which took playing it to see.** The
correction was drawn with `_sweep`, in three pieces, with the tail's centre
line pinned to x 13.5 so it covered exactly two columns all the way down - a
real fix for a real problem, a swept disc on a drifting centre steps its edge
in and out by a pixel the whole way. What none of that addressed is that **two
columns is the width of the snath.** Nine rows of dead-straight two-pixel bar
hanging off a small hook is a bent pipe, and in the hand it is a droopy one.

Which is the first draft's fault exactly - *"a blade the same width as its own
handle is one bent rod and not two objects"* - fixed once in the curve and then
walked straight back into in the taper. The lesson it actually teaches is about
the tool: **`_sweep` cannot draw a blade at all.** It narrows evenly along its
length and puts the same width either side of its spine, so what it produces is
a tapering rod. That is right for a claw's finger and wrong for anything with
an edge, and no amount of tuning the numbers gets there.

So `shapes.py` gained a second primitive. `_blade` fills the region **between
two arcs** about one centre - a back at a fixed radius and a cutting edge that
starts closer in and closes on the back as the angle runs out. That is what a
blade is, so the width is a consequence of the shape rather than a number
dialled in, and the heel comes out three or four pixels deep against the
snath's two. The difference between them is what makes it two objects rather
than one bent one. A `taper` above 2 keeps the width most of the way and then
comes to a point, which is what makes it read as heavy at the heel.

Twelve of them were rendered and looked at, and **this time flat and turned 45
degrees** into the pose `minecraft:item/handheld` actually holds it in. The
second attempt would have been caught by that view and was not, because it was
only ever checked square-on. Three intermediate drafts are worth naming for
what they got wrong: growing the blade's thickness inward from the arc filled
the hollow and made a solid wedge; a long thin arc of even width was a rainbow;
and starting the arc well past vertical let the heel's own thickness reach back
over the snath, which reads as an axe.

The boomerang was two tapering arms meeting at an elbow, and every fix for
that had been a fix for the *corner*. The reference does not have a corner: it
is one circular arc, radius 6.6 carrying 161 degrees, which is deeper than
anything guessing had produced and cannot break at a join because there is no
join. **What actually told it from a talon was not the curve.** Rendering it
with and without proved that — an even crescent of one colour has nothing in
it to fix the eye and reads as a claw at any curvature. What the reference does
is bind the bend: a band of a second material, a tenth of the length either
side of the crown, with a line across it every other pixel so it is cord and
not a knot of wood. That reverses the argument this file used to make, that a
boomerang is one piece of material and a handle would be a lie. True of the
object, wrong about the sprite.

**It is the one shape here that does not lie on the tool diagonal.** An arc
that deep has an extreme on every side of itself, so turned the full 45 degrees
those extremes land on the sprite's own axes and the crescent reads as a corner
bracket. Five leans were rendered and 25 degrees is what is left: as far as it
goes before the top arm flattens onto the top edge, and far enough not to sit
in a hotbar looking like a bracket. The diagonal rule is there because a tool
drawn the other way round becomes the player's forearm, and a shape symmetric
about its own axis cannot be the wrong way round.

**The grips were all three a shade light, and that one was measurable.** The
reference's snath is dark, and the rim light had been running these bright for
the same reason it ran the trident's handle dark (§2.3): nearly every pixel of
a two-wide stroke has open air above it, so it lands near the top of the ramp.
Vanilla's own sword handle — the art this grip's palette is taken from — averages
0.43 of that ramp; the painted ones came out at 0.48 to 0.54. So `paint` now
drops a grip pixel by the difference, and only a grip pixel: the metal has no
vanilla version to disagree with. It is one number for all three, which is why
the dagger changed too although nothing was wrong with its shape.

**And half the ores had the wrong wood entirely, which the tone fix uncovered
rather than caused.** `_handle_palette` read its three colours once, off an
iron sword, and cached them for the whole run. Five of vanilla's six tool
templates do share that olive brown — but **netherite does not**: Mojang
redrew the grip for it in a dark maroon. Seven of the fourteen ores are
netherite-templated, so each of those had an olive scythe, dagger and
boomerang hanging beside five maroon-handled tools, which is the exact mismatch
that method exists to prevent. The fix is to cache per template instead of
once, and the split is worth stating because it is not obvious: the *mask*
still comes from the three materials whose handles are byte-identical, because
comparing them is how a handle is found at all, and only the *colours* come
from the template the ore's other five tools are actually drawn from.

It was invisible at the size these were being checked at. Rendered one sprite
at a time against a plain background the grip looks like wood either way; it
only announces itself in a row of one ore's whole tool set, which is the size
the question "does this sit beside the sword" is actually asked at.

---

### 2.21 Turtle armour, and a ritual instead of a recipe

Turtle Mithril is the first material in the mod that **cannot be crafted at
all**. You put one piece of drowned mithril armour on an armour stand, right
click it three times with an **ancient scute** - the Deepshell Tortoise's
trophy (§2.12), and the piece visibly takes on shell as you go - then once with
acid glue, and five minutes later it is turtle armour.

| step | what it takes |
| --- | --- |
| 1-3 | an ancient scute each, on a stand holding exactly one drowned mithril piece |
| 4 | acid glue: a slime ball and a jellyfish's venom sac (§2.12) |
| then | 6,000 ticks, and the piece is Turtle Mithril |

Set against drowned mithril, which is what it upgrades from: 24 points of
defence against 21, toughness 4.0 against 2.0, knockback resistance 0.2 against
0.1, durability multiplier 52 against 45 - and enchantability 15 against 18,
because shell is not mithril. It keeps Water Breathing at two pieces, which is
what keeps it in the ocean line (§2.6), adds Resistance at four, and **costs
15% movement speed** at four. The shell's weight is the trade, the way the
staff's length is (§2.8) and the dagger's single blow is (§2.20).

**The material itself is data and cost nothing.** `starsteel` had already
proved an ore-less material works, so this is an ore definition with
`ore.enabled: false` and an `alloy` recipe, and the whole armour pipeline -
four items, two layer textures, the equipment asset, the repair tag, the
language file - came out of it unchanged. What it needed was one new field,
`armor.crafted`, to *withhold* the four shaped recipes every other set gets:
smithing already suppresses them when it replaces them, and this is the case
where nothing generated replaces them, because the source is Java. The alloy
recipe is still there and still worth having - drowned mithril, an ancient
scute and glue make one Turtle Mithril, which is the repair material and
nothing else. A material whose armour can be repaired but not built.

**The scute replaced vanilla's Turtle Shell, and it is a better answer twice
over.** Thematically it is the plate off the animal whose armour this is
becoming, and it ties the set to a mob in this mod's own dimension rather than
to overworld turtles. Mechanically it is the more useful half: see below.

**The three part-shelled looks are equipment assets, not items.** This is the
part that could have been expensive and was not. `minecraft:equippable` is a
data component, and the `asset_id` inside it is what decides which equipment
asset a worn piece is drawn from - `HumanoidArmorLayer` reads
`itemStack.get(DataComponents.EQUIPPABLE)` and nothing else. So it is per
*stack*, the client is already sent it, and advancing the look is one component
rewrite with no new items, no renderer and no packets. The alternative was
three stages times four slots: twelve items to register, name, keep out of the
creative tab and keep out of every recipe, all twelve being the same four items
in a different coat.

Rebuilding that component is done field by field from the old one rather than
through its builder, deliberately. `Equippable` is an eleven-field record
carrying the equip sound, whether the piece takes damage when its wearer is
hurt, whether it can be sheared; building a fresh one from only what is changing
would silently drop the rest, which is the mistake §2.9 had to be careful of
with armour's own attribute component. Written out, a field Mojang adds is a
compile error here rather than a loss in play.

**The art is two recolours of one vanilla layer, picked between by a mask.**
Painting plates a flat colour reads as a sticker: an armour layer carries all
of its form in Mojang's own light and shade, and a plate has to inherit that or
the shoulder stops being a shoulder where the plate covers it. So the shell
pixels are the *same* vanilla texture recoloured through the turtle palette,
and the mask decides which of the two each pixel comes from.

The mask is chosen **by rank, not by threshold**. Keeping every pixel whose
noise value is under some number means tuning that number per layer, because
`humanoid` has 699 opaque pixels and `humanoid_leggings` 272 and the noise does
not know that. Sorting the opaque pixels by noise and taking the first quarter,
half and three quarters gives exact coverage on any layer and makes the stages
**nested** - everything shelled at stage one is still shelled at stage two, so
shells accumulate rather than move about.

Two numbers there took a second look. The noise is coarse, nine pixels, for the
reason §2.13 found with the meat: a fine period wraps several times across a
small texture and what survives is speckle rather than plates. And the last
stage covers **three quarters, not all of it** - drawn to full coverage the
third shell is indistinguishable from the finished armour, which is wrong twice
over, because it promises the ritual is over before the glue has gone on and it
makes the five minutes invisible. The quarter of mithril still showing at the
seams is what the glue closes.

**And then ranking on the noise alone turned out to be the wrong ordering, in a
way only playing it showed.** Noise decides where a plate goes and knows nothing
whatever about the armour it is going onto, so the quarter left bare came out
clumped on the helmet's face and the middle of the chest - which are the
brightest pixels Mojang drew. The leftover was therefore the *highlights*: two
light-blue blobs on a green field, which read as holes in the texture rather
than as plating not yet finished. Measured, the leftover included the single
brightest pixel in the layer.

So **brightness is now half the ordering** and noise the other half
(`SHELL_NOISE_WEIGHT`, 0.45). The shell covers what stands out first and the
last mithril showing is down in the shade, where a gap between plates would
be; the noise still decides the plates' shape. The leftover's brightest pixel
went from 1.00 of the layer's range to 0.62 on the body and 0.38 on the
leggings, and the stage stopped looking broken. **A mask derived from noise
alone is a mask that does not know what it is masking** - which is the same
lesson §2.10 learned about normalising ground textures, reached from the other
side.

**Two things about the state, and both are the same lesson twice.**

The shell count and the deadline live on the **ItemStack**, not on the armour
stand. Forge's `getPersistentData()` was the obvious home - it saves with the
entity, and the stand is where the ritual happens - and it is **not
replicated**, so a client asking a stand how many shells are on it hears
nothing. That is §2.18 exactly: the server would have advanced the ritual and
no player's screen would ever have shown it. On the stack, the same packet that
already sends the stand its equipment carries both, so the worn look and the
tooltip follow for free - and the progress belongs to the *piece*, so a
two-shell chestplate is still a two-shell chestplate in a chest.

The deadline is an **absolute game time** rather than a countdown, which is
also a design choice and not just the shorter code. A countdown can only be
decremented while the stand is loaded, so a player who walked out of render
distance would be pausing their own ritual with no way of knowing it. Game time
carries on, so five minutes is five minutes wherever they are spent. It is also
what lets the tooltip name a time at all: the client subtracts the deadline from
its own clock, and nothing has to be re-sent each tick to say "3:41 left".

**There is no per-entity tick event in this Forge**, which is the one part
with no comfortable answer. `TickEvent` has Server, Client, Level, Player and
Render and nothing else, so an armour stand cannot be ticked.

The first answer was a set of stand ids per dimension, kept up to date from
`EntityJoinLevelEvent` and `EntityLeaveLevelEvent`, so that the level tick had
only a handful of UUIDs to resolve rather than a sweep - the cost §6.1
complains about for the typhoon spirit's gale. It was cheaper and **it did not
work.** A glued piece sat on its stand past its deadline for ever; the piece
itself was perfectly correct, so breaking the stand handed back something whose
tooltip said the glue had set, which is a maddening way for it to fail. A stand
that left the set without a matching join was gone from it permanently, and
`onTrackingEnd` fires in more cases than chunk unload.

So it is a sweep after all, and the lesson is the trade rather than the bug:
**bookkeeping that can silently lose an entry is worse than the scan it was
avoiding.** An `EntityType` is its own `EntityTypeTest`, so asking a level for
its armour stands goes through the entity lookup's type index rather than
walking everything, and it happens once a second rather than once a tick. That
is a different order of thing from a per-tick box scan, and it has no state of
its own to be wrong. Three listeners and a map went away with it, and a glued
piece is now found wherever it ends up - including one carried off a broken
stand and put on another.

**Vanilla's Turtle Shell is a helmet, and that is the mechanical reason the
scute is better.** `ArmorStand.interact` picks the slot it is about to touch
from `getEquipmentSlotForItem(itemStack)` - the *item's* own slot - and
`minecraft:turtle_helmet` is a helmet, so a turtle shell in hand pointed at the
head slot however carefully you aimed at the boots. Built that way, this had to
hand clicks *back* to vanilla whenever the ritual had no answer for one, or it
would have quietly taken away a thing a player could do with an armour stand
before the feature existed. An ancient scute is a plain item with no stand
behaviour at all, so there is nothing to fight: both ingredients can be taken
every time, and every click that is not a step forward is spent on saying why.
One branch and one special case went away with the swap.

**The stand must still hold exactly one armour piece**, because the scute
removed the collision and not the ambiguity: a click carries no slot of its
own, only a local hit vector whose vanilla thresholds are private, so there is
still no reading "which piece did you mean" off it. It is what makes the ritual
one piece at a time anyway. An empty hand is the one thing still handed back to
vanilla, except while something on the stand is setting - off the stand nothing
is watching the deadline.

**Every refusal is a line above the hotbar**, the slot the Jingu Bang refuses
in (§2.8) and for the same reason: a refusal is about what you just tried to
do, and chat is where lasting things are said.

**The tooltip is load-bearing rather than decorative.** Three clicks, a fourth
item and a five-minute wait is not something anyone guesses, and the one state
that looks finished and is not is a fully shelled piece with no glue on it. So
the stack says how many shells are on it, what the next step is, and how long
is left - "Turtle shells fitted: 2/3", "Shelled - apply acid glue to bond it",
"Glue setting: 3:41". Both lines come off components the client already has.

**Two decisions that are arguable and should be easy to find.** Enchantments
and a custom name cross over, because the ritual is an upgrade and vanilla's
own upgrade keeps both; **damage does not**, because the shell is new material
bonded over the old and a piece that came out of five minutes still half broken
is a strange reward. And if the stand is destroyed mid-cure the piece drops
with its deadline intact and finishes the moment it is put on a stand again -
which by then is instantly, since the five minutes have passed.

**Where the names live.** The ritual is behaviour and so it is Java, but every
*name* in it is data: the generator writes `/hillysilly_shelling/index.json`
with the base material, the result, how many shells, which two items, the
bonding ticks and the three stage assets, and the mod reads it. Two sides each
writing the names down separately drift the moment one is renamed - the same
bargain the ability catalog and the trophy index make - and the startup log
prints what it found, because a ritual that quietly turned itself off is a
feature with no symptom.

### 2.22 The nanotech suit — a suit that pours out of its reactor

Creative-only, no recipe (2026-10-01), at the bottom of vanilla's Colored Blocks tab (the user's choice) rather than the mod's own tab. One chest-slot item, `nanotech_suit`,
which is the arc reactor: worn and stowed it draws as a lit 2×2 disc in a
silver ring on the chest and gives 3 armour. Press **V** (rebindable,
"Deploy/Stow Nanotech Suit" under Gameplay) and the suit floods outward
from the reactor over the whole body in 36 ticks; press again and it drains
back in. The mod's first keybind and its first packet.

| | Stowed | Deployed |
|---|---|---|
| Armour | 3 | 30 |
| Toughness | — | 16 |
| Knockback resistance | — | 0.4 |
| Attack damage | — | +4 |
| Movement speed | — | +15% |
| Protection | — | IV on every piece: 16 points, 64% less damage |
| Aqua Affinity | — | yes (`submerged_mining_speed` ×5) |
| Respiration | — | III (`oxygen_bonus` +3) |

The item is not enchantable and stays that way. The three enchantments are
built in, and like the other stats they fill in with the suit. Aqua Affinity
and Respiration are attributes in vanilla, so they are two more entries in
`DEPLOYED` with vanilla's exact amounts. Protection is not an attribute.
`onHurt` (a `LivingHurtEvent`) adds the suit's 16 points to whatever
protection the wearer already has, keeps vanilla's cap of 20, and skips what
vanilla's Protection skips: damage that bypasses enchantments, effects or
invulnerability. It runs ahead of armour for the absorption reason
`ExtendedArmor` gives. Vanilla applies protection after armour, so this order
is slightly kinder than a real enchanted set.

While the suit is deployed nothing else can be worn on the head, legs or feet.
Every server tick, whatever is in those slots goes back to the inventory (or
the ground if it is full), with an action-bar message. A tick-check catches
every way of equipping (inventory screen, right-click, dispenser, command)
without hooking each one. Deploying clears the slots the same way.

**State on the stack, stats on the wearer.** The key sends one empty
serverbound message (`hillysillymod:nanotech`), and the server flips a
`nanotech_state` component holding whether the suit is deployed and the game
time it last turned round. The change reaches every nearby client in the
equipment packet the turtle ritual already relies on (§2.21). Clients draw the
animation from that game time and their own clock, so all of them show the
same frame. Turning round halfway starts from wherever the front had got to. A
deployed suit that leaves the chest slot is stowed on its next inventory tick.

The item's own modifiers are the reactor's 3 armour and never change. The rest
of the table above (`NanotechSuit.DEPLOYED`) goes on the wearer as transient
modifiers scaled by fill progress. A player tick applies them on **both
sides** from the shared clock, so the armour bar climbs as the suit pours out
and drains as it goes back in, in step with the animation rather than a packet
behind it. A modifier is only touched when its amount changes, and all of them
come off the moment the suit leaves the chest slot. The tooltip lists them in
vanilla's modifier wording, because vanilla's own lines show only the item's.

*History:* the first version swapped the stack's whole
`attribute_modifiers` on toggle, so the stats jumped at the key press. Ramping
them that way would have changed a worn item's components every tick, and
vanilla plays the equip sound on every such change. Stacks from that version
still carry 30 armour on the item; `inventoryTick` puts the item's own
modifiers back.

**The flood fill: a second skin.** `textures/entity/nanotech_suit.png` is a
64×64 player skin in the standard wide-arm layout, and `client/NanotechShell`
draws it exactly as vanilla draws a skin. There is one tile per pixel, 1,632 on
the base layer, on the player's own boxes. The overlay layer adds a tile for
each opaque pixel, half a pixel out on the head and a quarter elsewhere. Fully
deployed, the suit is simply the wearer's skin swapped for that file, so any
Iron Man skin can be dropped in.

Because the base tiles lie exactly on the real skin, they use a depth-biased
render type (`entityCutoutZOffset`) so the two don't flicker through each
other. The wearer's own overlay layer (hat, jacket, sleeves, trousers) would
sit a quarter pixel over the suit, so `RenderAvatarEvent.Pre` turns each part
of it off once the fill reaches that part. The chest always counts as reached,
for the reactor. In first person, once the fill reaches the arm,
`RenderArmEvent` redraws vanilla's arm without its sleeve, puts the suit's arm
over it and cancels vanilla's own draw.

Dijkstra runs over the base tiles that touch (centres within 1.5 px, diagonals
included) in the rest pose, starting from the four reactor pixels. Each overlay
tile takes the distance of the base tile beneath it. That shortest distance
across the surface is the order the suit fills in. A front sweeps outward at a
steady rate, and every tile it passes grows in from a speck, lifted off the
body and glowing pale cyan at full light, then settles and cools to its own
colour. Distances reach about 22 px: chest first, then arms and head, legs
last.

*History:* the first version was an armour-style shell inflated a pixel all
round, with 10 tiles stretched over 8 skin pixels. The user asked for the skin
to read exactly like a vanilla skin. The shipped
texture is a Mark 85-style suit painted by
`python_scripts/paint_nanotech_suit.py`, a standalone script that is not
part of the generator. Its `--preview` flag writes a front/back view. Tiles over
an opaque pixel of `nanotech_suit_glow.png` (eyes, reactor, palm repulsors,
boot jets) are drawn at full light. The arms are always drawn wide, as the
layout is, which covers a slim wearer's own arms. A transparent base pixel
leaves a hole in the suit. The texture is read
once, when the suit is first drawn, so a swapped file needs a restart, not
F3+T. Iron Man mods online (threetag's IronMan, Forged Reactor, Iron Man Neo)
are all-rights-reserved or unlicensed, so none of their art was copied. The
tiles are coloured quads over a white texture, drawn by
`submitCustomGeometry` through a layer on the player and mannequin
renderers, plus `RenderArmEvent` for the arm in first person, which vanilla
draws without layers.

Because the distances are measured in the rest pose, the fill follows the body
as it is built rather than as it is posed: a raised arm still fills from the
chest outward. Some of the first tiles to fill are hidden ones, such as the inside of
the arm, where it meets the side of the body, and the underside of the head,
and that is how the front gets across the armpit and up the neck.

**Flight and the unibeam (2026-10-01).** While the suit is deployed the wearer
has creative-style flight. A server player tick sets `mayfly`, and a
persistent-data flag records that the suit gave it, so stowing or removing the
suit takes flight away only from survival and adventure players. Holding
**R** fires the unibeam, which is vanilla's beacon beam tinted yellow
(`0xFFD21F`, radius 0.06 core and 0.11 glow). It runs from the arc reactor (0.45
below the eyes, 0.3 in front) to wherever the crosshair lands, at the first
block or 48 blocks out. Every living thing the beam touches, within 0.25 of its
line, takes 5 damage per tick of the `hillysillymod:nanotech_laser` type,
which is 100 per second. It started at 1 per tick (20 per second), and the user
asked for five times that. Two details make that number real:

- **Invulnerability frames.** The target's `invulnerableTime` is cleared before
  each hit. Otherwise vanilla discards any hit within ten ticks of the last one
  unless it is bigger, which cuts a steady beam to 10 per second.
- **Knockback.** The damage type is added to `minecraft:no_knockback`, so twenty
  hits a second don't push the target out of the beam.

Armour and Protection still reduce the damage as for any other type, so 100
per second is what an unarmoured target takes.

The beam is a small entity, `nanotech_laser`, which is not saved and cannot be
summoned. This Forge has no hook for drawing into the world, and the wearer's
own body isn't drawn in first person, but an entity is drawn by every client,
including the wearer's. The entity carries only its owner's id. Server and
clients each work the beam's path out from the owner: the server once a tick to
deal damage, and each client every frame to draw it, so it follows the
wearer's aim with no lag. The client sends the key's state only when it
changes (`Laser(boolean)` on the `nanotech` channel, now protocol version 2).
The beam stops when the key comes up, a screen opens, or the suit is stowed or
removed. Sparks and small flames mark where it lands. The damage type, the tag
and the death messages are written by the generator (`emit_nanotech`).

**Repulsors (2026-10-02).** Each hand has its own beam, held on its own key:
**G** for the right hand and **Z** for the left (both unbound in vanilla). Each
does a quarter of the unibeam's damage: 1.25 per tick, 25 per second. The hand
beams are thinner (0.035 core and 0.07 glow) and touch within 0.2 of the line.

- **One entity, three emitters.** `NanotechLaser.Emitter` (`CHEST`,
  `RIGHT_HAND`, `LEFT_HAND`) is a synced field on the same beam entity. The
  server keeps one beam per player per emitter, and the `Laser` message
  carries the emitter, so the channel is now protocol version 3.
- **Where a hand beam starts.** At the palm of an arm pointed at the
  crosshair: the shoulder pivot (5 px to the side, turned with the body, 4 px
  below the eyes), then 0.7 blocks along the line of sight. Like the unibeam,
  it ends where the crosshair lands.
- **The raised arm.** The arm comes up through a Forge custom arm pose,
  `HILLYSILLYMOD_REPULSOR`, which is vanilla's drawn-bow aim done one-handed.
  `RenderAvatarEvent.Pre` sets it on the render state's `rightArmPose` or
  `leftArmPose` before the model is posed. Every client can tell which hand is
  firing, because the hand's beam is an entity owned by the wearer and kept at
  the palm, so the event looks for those within 3 blocks.
- **Empty hand only.** A hand beam fires only while that hand holds nothing
  (`NanotechSuit.canFire`). It goes by the physical hand, so a left-handed
  player's right hand is their off hand. The server checks when the key goes
  down and on every tick, so picking something up mid-beam stops it, and the
  client checks too so it doesn't ask.
- **Not done:** first person. The first-person arm isn't raised, so the beam
  comes from low on that side of the screen.

**Shoulder missiles (2026-10-02).** Pressing **J** (unbound in vanilla)
fires a micro-missile (`NanotechMissile`) at the crosshair, from the right
shoulder and the left in turn. It needs the suit deployed and has a cooldown
of 10 ticks, which the server keeps.

- **Flight.** It is built on vanilla's fireball base
  (`AbstractHurtingProjectile`): it flies straight, starting at 1.2 blocks per
  tick and accelerating by 0.15, and hits on contact. It doesn't set anything
  on fire and draws its own flame-and-smoke trail.
- **Blast.** An end crystal's, at the user's request: power 6 with
  `ExplosionInteraction.BLOCK`, which breaks blocks whatever the TNT or
  mob-griefing gamerules say. It is credited to the wearer. If it hits nothing
  it goes off after 10 seconds.
- **Self-damage.** A blast that size close by badly hurts the wearer, suit or
  not.
- **Look.** Drawn as boxes in the suit's colours (`NanotechMissileRenderer`,
  reusing `NanotechBlade.box`): a silver body with a red band, nose and fins,
  and a lit exhaust. It is turned the way vanilla turns an arrow.
- **Channel.** Now protocol version 5.

**Arm blade (2026-10-02).** Pressing **H** (unbound in vanilla) forms a
nanotech blade on the main-hand arm, or retracts it. It isn't an item: it is
drawn as part of the arm (`client/NanotechBlade`), so it follows every swing.

- **Look.** A dark red mount round the wrist with a silver band. Out of it
  runs a blade 1 px thick and 3 px wide, red down the middle with silver
  edges, extending 20 px past the root inside the fist (about 1.25 blocks)
  and narrowing over its last 6 px to a stepped silver point. It grows out
  over 10 ticks, with the leading 2 px in the hot nanite colour at full
  light, and retracts the same way.
- **Stats.** While out, scaled by how far it has grown and applied like the
  suit's own bonuses (`BLADE_BONUSES`): +16 attack damage on top of the
  suit's +4 (it was +8; the user asked for +16), attack speed -2.4 (a fist's 4 down to a sword's 1.6), and +1 reach.
- **Rules.** It forms only with the suit deployed and the main hand empty, and
  retracts on the next tick if either stops being true. A suit that leaves the
  chest slot drops it.
- **State.** A second component, `nanotech_blade`, uses the same `State` shape
  as the suit, timed by `BLADE_TICKS`. `State.turned` is the shared
  "go back the other way from wherever it had got to" logic. The channel is
  now protocol version 4.
- **First person.** The main arm is the one vanilla draws with an empty hand,
  so `RenderArmEvent` adds the blade to it. There the blade is drawn 1.5×
  longer, wider and thicker (`NanotechBlade.FIRST_PERSON`), because the
  true-size blade read as small at the edge of the screen; the wrist mount
  stays true size so it still fits the arm. It replaces vanilla's arm only
  where the suit covers it; a blade on its own is drawn on top.

**Thrusters (2026-10-02).** While a suit wearer flies, flames (and now and
then smoke) jet downward from both palms and both boot soles. Every client
spawns them for every player it can see, so nothing is sent.

- **Who counts as flying.** A client only knows its own player's abilities, so
  another wearer counts as flying when airborne, not in water and not riding.
  That also lights the jets on a fall.
- **Where the jets sit.** The palms are 0.375 blocks out and 0.75 up; the
  soles are 0.12 out at the feet. Both are turned by the body's yaw and scaled
  with the player.
- **Trails.** Each flame is placed somewhere along the tick's movement, so fast
  flight leaves a continuous trail rather than a dotted one.
- **Not followed:** walking arm swing and other poses. The jets assume
  creative flight's upright, arms-down stance.

**The first version drew nothing in third person.** The layer read
`state.chestEquipment`, but vanilla fills that field only through
`HumanoidArmorLayer.shouldRender`, which requires an equippable *asset*. The
suit has none on purpose, so vanilla draws nothing over it, and the field was
therefore always empty. First person worked because it reads the player's own
slot. The layer now asks the entity (`AvatarRenderState.id` → level) for its
chest item. Any future armour piece without a vanilla asset will hit the same
trap.

**Verified:** compiles; the server starts with the item, component and channel
registered; the client boots to the title screen with the key and layers
registered and no asset warnings; an offline run of `NanotechShell` builds
1,632 base tiles (exactly the skin's pixels) with every one reachable from the
reactor and a 16-pixel core that matches the painted reactor and ring. With flight and the unibeam added, a full recompile is clean, the server
loads the damage type and tag with no new errors, and the client boots. The
user saw the fill in first person, which is what led to the third-person fix
above. **Not verified:** the third-person suit after that fix, the painted
texture on the body, flight, and the beam in any respect: its look, its aim,
or 100 damage per second actually landing. Other armour worn on the head, legs
or feet is still drawn and pokes through the suit.

### 2.23 The deep-ocean golems, rebuilt

The rock golem and the lava golem share `StoneGolemModel`; the lava golem is
the same mesh drawn 1.5 times bigger with a deeper hunch. Until 2026-10-02 the
mesh was close to vanilla's iron golem in parts, and the user said it read as
"a bent over iron golem". It is now shaped after Minecraft Dungeons' redstone
golem, with the mass all up top:

- a chest (20 × 12 × 14 px) far wider and deeper than the waist under it;
- pauldrons riding higher than the head;
- a small head sunk into the top front of the chest;
- thick arms with fists bigger than the head, hanging to just above the floor;
- short, stubby legs.

The torso still leans from the hips, but the arms are counter-rotated by the
hunch so they hang straight down, and the attack lifts both arms together
(now to -2.0 rad) and drops them.

| | Health | Hitbox | Shadow |
|---|---|---|---|
| Rock golem | 200 (was 100) | 2.0 × 2.0 (was 1.4 × 1.9) | 1.0 |
| Lava golem | 300 (was 160) | 2.8 × 2.9 (was 2.0 × 2.8) | 1.5 |

The hitboxes widened to the 34 px shoulder span, so players don't stand
inside the pauldrons.

The skin is the generator's rock noise (`_rock_sheet`, with lava veins on the
lava golem). It has no layout, so the new boxes only needed a bigger sheet:
`texture_size` went from 64×48 to 128×64 in `DEEP_MOBS`, and the UVs are laid
out not to overlap.

A first pass put the head out in front of the lean, where it read as a
separate floating block. An offline front-and-side silhouette render of the
posed mesh caught that before play, and the head moved back onto the chest.
**Not verified in play:** the look in game, and whether the bigger hitboxes
fit through the vents they spawn in.

### 2.24 Jarvis — a Claude for every suit, run from this machine

Added 2026-10-03. A player wearing the nanotech suit's arc reactor (§2.22),
with the suit deployed or stowed, can type `jarvis, ...` in chat and their own
Jarvis answers. The mod does not call Claude itself. `jarvis/Jarvis.java`
posts the line to `minecraftMod/jarvis/jarvis_bridge.py` on
`127.0.0.1:8765`, and that dependency-free Python script runs `claude -p`
headless. Going through Claude Code means the host's own login is used and
no API key is needed. It also means Jarvis only exists where the bridge runs:
elsewhere the connection is refused at once and the player sees "Jarvis is
offline". Without the reactor, "jarvis" is an ordinary chat word.

**One Jarvis per player.** The conversation is private. The line addressed
to Jarvis is cancelled out of public chat and echoed to its speaker, and the
answer goes to them alone. The bridge keeps a Claude session per player UUID
in `jarvis_sessions.json`, resumed message to message and across restarts
(`--fresh` forgets them all). A player has one question in flight at a time,
because two `--resume` runs on one session would fork it. Different players
run at once. The request is asynchronous and the reply handed back to the
server thread, since a reply takes seconds.

**The network, and how it is enforced.** What a Jarvis can act on is its
owner's *network*. Today that is the owner's own suit, through two MCP tools:
`get_suit`, and `set_suit {deployed}`, which deploys or stows it. The mod
serves them itself (`jarvis/JarvisMcp`, the JDK's `HttpServer` on
`127.0.0.1:8766/mcp`), and the boundary is enforced in the mod, not asked of
Claude:

- Each question opens a session in `JarvisNetwork`: 32 random bytes bound to
  the asker's UUID. The token travels to the bridge, which puts it in that
  one Claude run's MCP config as `Authorization: Bearer ...`.
- The MCP server resolves the owner from the token alone. No tool takes a
  player argument, so nothing typed in chat (and chat *is* the prompt) can
  point a Jarvis at someone else's suit.
- The token closes when the answer returns, and has no time limit of its own
  (2026-10-03, at the user's request: Jarvis had a 150 s reply limit, the
  bridge a 140 s run limit, tokens 180 s and tool calls 30 s; all are gone).
  The only waits left are the 2-3 s connection checks that report an offline
  bridge or mod, and the screenshot's guard against a frame the graphics
  driver never returns. A shot whose player logs out fails at once instead
  of being waited on for ever. With no token, a
  dead one or a forged one the request gets 403. 403 rather than 401, because
  a 401 sends MCP clients looking for OAuth. Any request with an `Origin`
  header is refused too, which stops a browser page reaching the loopback
  port.
- Claude gets no built-in tools (`--tools ""`), only these
  (`--allowedTools mcp__minecraft__get_suit,mcp__minecraft__set_suit`,
  `--strict-mcp-config`).
- Anything added to a network later must be looked up from the owner the
  token gives, and must check it belongs to them.

**Creative Jarvis: `run_command`.** `/gamerule creativejarvis true` (off by
default) adds a third tool, `run_command {command}`, which runs one Minecraft
command through the owner's own command source. `@s` and `~ ~ ~` are the
owner, and the command has exactly the owner's permission level, so on a
server a non-op's Jarvis can do no more than that player could type. That is
this tool's boundary instead of the network: a command can name other
players, but never past what its owner could already do. Setting the rule
takes an operator. The owner sees `Jarvis ran: /...` for every command, ops
get the usual `[Player: ...]` notice, and the server log records each one.
The output is captured with a `CommandSource` that collects every line and
handed back to Claude (cut at 2,000 characters), with success taken from the
command's result callback. The tool appears in `tools/list` only while the
rule is on, and the rule is checked again on each call.

The rule is registered (`jarvis/JarvisRules`) in the **minecraft**
namespace. Gamerules are a registry in 26.x, and `/gamerule` names a rule by
`Identifier.toShortString()`: just the path for minecraft's own,
`namespace:path` for anyone else's. So under the mod's namespace it would
have to be typed `/gamerule hillysillymod:creativejarvis`. Its name and
description are in the lang file through the generator (`emit.py`, beside the
nanotech suit's).

**Jarvis Max: seeing the world.** `/gamerule jarvismax true` (off by default,
independent of creativejarvis) adds the two tools that cost far more tokens
(`jarvis/JarvisSenses`). `where_am_i`, the owner's position, facing and
state, is always offered, since nothing else can be aimed without it.

- `get_blocks {x1..z2}` returns a box as text (`jarvis/BlockGrid`): a palette
  giving each block id one character, then one grid per y level. Rows run
  north to south and columns west to east, so the block at row r, column c is
  at `(x1 + c, y, z1 + r)`. All-air layers collapse to one line. The limits
  are 32,768 blocks, 96 along a side, every corner within 128 blocks of the
  owner, and loaded chunks only (it never loads one). A 32-cube runs about
  23,000 characters. With more block kinds than its 79 symbols it refuses
  instead of producing garbage. `BlockGrid` has no Minecraft dependency and
  was checked on its own: positions read back correctly, 100 kinds are
  refused, and a 32-cube's size was measured.
- `take_screenshot {x, y, z, look_x?, look_y?, look_z?}`. A server cannot
  render, so the owner's own client takes the picture (`jarvis/JarvisVision`
  for the packets, `client/JarvisCamera` for the capture). The server sends
  a `Shot` on the `hillysillymod:jarvis` channel. The client puts an
  invisible client-only `Marker` at the spot, makes it the camera (first
  person, HUD hidden), waits 10 ticks so the chunk sections around the new
  viewpoint get drawn, reads back `gameRenderer.mainRenderTarget()`, puts
  the view, camera mode and HUD back, scales the frame to 768 px wide, and
  sends the PNG back in 28 KB `Part`s, because serverbound payloads are
  capped near 32 KB. The server only accepts parts from the player the shot
  was asked of. The camera must be within 64 blocks of the owner (the
  client checks again at 72), since a client can only draw what it has
  loaded. The player sees their view jump there for about half a second.
  The picture goes back to Claude as an MCP image item. A stand-in MCP
  server returning a solid #FF8C00 PNG confirmed that headless Claude Code
  passes the image through: Jarvis answered "flat orange, about #FF8800".

**Fight assist.** The `fightassist` tool is always offered, with no gamerule.
The server (`jarvis/JarvisCombat`) picks one target within 24 blocks and in
line of sight. Other players come first (not creative, not spectators, not
teammates); failing that, the nearest `Enemy` or any mob whose target is the
owner. Jarvis then says `Locked on: <name>.` and the target's entity id goes
to the owner's client on the `hillysillymod:jarvis_fight` channel. For 100
ticks (5 s) `client/FightAssistClient` does two things:

- Every frame (`RenderTickEvent.Pre`, after the mouse has turned the player)
  it sets the player's yaw and pitch, and the previous-frame copies, onto the
  middle of the target's body, so the aim tracks smoothly and the mouse
  cannot pull it off.
- Every tick it swings through `gameMode.attack`, the same call a click
  makes. It does so only when the crosshair's own ray is on the target, the
  target is within the player's interaction range (3 blocks in survival),
  the cooldown is full and no menu is open.

So every hit is a real, full-strength, in-reach hit, and the server checks
reach as for any other. It stops early if the target dies, leaves 32 blocks
or the player dies. It does not move the player, so "3-block hits" means
hits at reach whenever the player's own footwork brings the target into it.
The bridge prompt tells Claude to call it first, without checking anything.
Against a stand-in MCP server, both "analyze his fight pattern" and "lock onto
that zombie" made Claude call `fightassist` first, about 3.3 s after the
question on the default model and 2-2.6 s on Sonnet. As first built, players
won over mobs, so "that zombie" still locked on to a nearby player.

*Named targets*, added the same day: `fightassist` takes an optional
`target`. It can be a player's name, a mob's name tag, or a kind of mob,
matched ignoring case, spaces, underscores and plurals. Matches rank as an
exact player name, then a name tag, then the kind, then part of a kind or the
start of a player's name, with the nearest winning a tie. A named target
beats the players-first rule and may be a teammate or a passive mob, since
the owner asked. A name with nothing in sight locks on to **nothing**: falling
back to the usual choice could turn "that zombie" into the friend standing
beside them. Claude filled `target` in correctly every time against a
stand-in: none for "analyze his fight pattern", `Notch`, `zombie`,
`cave spider`, and `Bob` for "the creeper named Bob". **Not verified in
play:** the aiming and hitting, and the matching against real entities.

**Push to talk.** Hold **B** (`key.hillysillymod.jarvis_talk`, rebindable)
while wearing the reactor, with no menu open, speak, and let go.
`client/JarvisVoiceClient` opens OpenAL's capture device (the game already
ships LWJGL OpenAL, so the client needs nothing new) only while the key is
down. It records 16 kHz mono 16-bit PCM, drained every tick, capped at 30 s
per clip, and ignores taps under 0.3 s. The HUD light pulses fast (0.5 s) at
full strength while the mic is live, and the action bar says it is
listening. The clip goes to the server in 28 KB parts on
`hillysillymod:jarvis_voice` (`jarvis/JarvisVoice`, one assembly per
player). `Jarvis.hear` checks the reactor again and posts it to the
bridge's `/transcribe`. The text then goes through the same `ask` as a typed
line, echoed as `You → Jarvis (voice): ...` and sent with `voice: true`, so
the bridge prefixes it with a note that speech recognition may have misheard.

The bridge transcribes with faster-whisper if it can import it, and
otherwise with Windows' own offline recogniser (System.Speech `en-US`,
through PowerShell, which needs nothing installed). The Windows engine
**throws** at the end of a WAV instead of returning null, so the script
catches that. Measured on Windows TTS speech at 16 kHz: "Jarvis, deploy the
suit and tell me what time it is" came back as "Jarvis deployed a suit and
tell me what time it is" in 1.6 s, and silence came back empty. A harder
sentence came back as "lock onto that **salty** ... screen shot of
**lighthouse**" (zombie, my house), which is why Whisper is the upgrade:
`py -3.10 -m pip install faster-whisper`, then run the bridge with
`py -3.10` (the msys Python has no pip).

Found while testing it: Python's `HTTPServer` sets `allow_reuse_address`,
and on Windows that let a test bridge bind 8765 **beside** the user's
running one. Requests then went to either, and the old one answered the new
endpoint with 404. The bridge now binds exclusively (`SO_EXCLUSIVEADDRUSE`)
and refuses to start with "another Jarvis bridge is probably already
running". `--port` exists for testing beside a live one. **Not verified in
play:** the microphone capture itself.

**The suit interface.** **U** (`key.hillysillymod.jarvis_suit`), while
wearing the reactor, opens `client/JarvisSuitScreen`: a dark panel with a
cyan edge and the HUD core sprite by the title. It has four settings:

- model: Claude Code's default, Opus, Sonnet or Haiku;
- fight-assist time: 1-30 s, default 5;
- push to talk: on or off;
- HUD light: on or off.

Each change is saved at once, so Done only closes the screen.
`jarvis/JarvisSettings` is a record whose constructor clamps every value,
whoever sent it. Settings belong to the player, so they live on the
player's machine in `config/hillysillymod-jarvis.json` and follow them
between worlds. They go to the server on `ClientPlayerNetworkEvent.LoggingIn`
and on every change, over `hillysillymod:jarvis_settings`. The server keeps
them in memory while the player is online and uses two of them:

- the model, sent to the bridge as `model` with each question;
- the fight time, in `JarvisCombat.lockOn`.

The bridge passes the model on only if it is `opus`, `sonnet` or `haiku`.
A player's pick beats the bridge's own `--model`, which beats Claude Code's
default. That order was checked with a fake `claude`, and a model of
`--tools default` was ignored. Push to talk and the HUD light never leave
the client.

During this build a plain `./gradlew classes` re-ran `processResources` and
left assets at 335/1388. A second plain `classes` restored them (see the
build-output hazard: the counts must be checked after every build).
**Not verified in play:** the screen's look and its widgets.

**Ports.** The MCP server takes the first free port from 8766 to 8775 and
sends its URL with each question. Two worlds on one machine (found when a
running client held 8766 and a test server could not bind) then each get
their own, and tokens never cross between them.

Three things found while testing, each worth keeping:

- **The prompt goes in on stdin, not argv.** As an argument, chat text
  starting with `--` would be parsed as one of `claude`'s own flags, `--tools
  default` included. Tested: `--tools default what did you do to my suit?`
  arrives as text.
- **`InetAddress.getLoopbackAddress()` bound `::1`.** The game JVM runs with
  `-Djava.net.preferIPv6Addresses=system`, so the server listened where the
  bridge's `127.0.0.1` URL never arrives. It binds `127.0.0.1` by name now.
- **A Jarvis whose tools fail to connect misbehaves.** Claude still knows the
  tools exist. Haiku claimed it had deployed the suit, Sonnet wrote fake tool
  calls out as text, and Opus deliberated past the 140 s timeout. The bridge
  now sends `initialize` with the token first, and if the mod does not accept
  it, runs Claude without tools and tells it the link is down.

**Status with every message** (2026-10-04). `jarvis/JarvisStatus` sends the
player's state with each question, typed or spoken. It covers health (and
absorption), food, armour points, level, the hotbar by slot (selected slot
marked), worn armour, the offhand, and the rest of the backpack totalled by
item, with durability %, enchanted status and custom names. The bridge puts
it in front of the message as a `[Status: ...]` line, and the system prompt
tells Jarvis to use it and not recite it. Tested through the bridge's real
HTTP path with a made-up status: asked about a warden at 6/20 health, Jarvis
said to eat the bread and golden apples first; asked "how many iron ingots",
he said twelve. It stays in the conversation, so each message costs a few
hundred more tokens.

The bridge now takes `--sessions <file>`. A test bridge started with
`--fresh` on the same folder deleted the user's live `jarvis_sessions.json`
(earlier test cleanups had too). It was rebuilt from Claude Code's saved
transcript and the world's player UUID, and tests now use their own file.

**The HUD light.** While the reactor is worn, `client/JarvisHud` draws a blue
circle in the top-left corner that breathes on a 2.4 s cycle: a core disc
(`hud/jarvis/core`) that brightens, with a soft glow (`hud/jarvis/glow`)
behind it that swells and fades. It is at full strength with the suit
deployed and dimmed to 45% with it stowed. The glow is scaled through the
pose, because whole-pixel blit sizes step and make the centre wobble. Both
sprites are 64 px and hand-made (outside the generator's manifest). The layer
is last in the pre-sleep stack, so F1 hides it and chat draws over it, and it
steps aside while F3 is open.

**Verified:** the bridge resumes per-player sessions. Against the real mod
server, no token, a forged token and a browser `Origin` all get 403, and GET
gets 405. Through the bridge, with a stand-in MCP server that mirrors
`JarvisMcp`'s replies: a valid token makes Claude call `set_suit` with the
right argument, while a forged token gets a Jarvis that says the link is
down and that another player's suit answers to their own Jarvis. A forged
token against the real mod server gets the same. Replies take 5-9 s on the
default model. With a *valid* token, minted by a throwaway env-var hook
that has since been removed: `initialize` and the notification answer
correctly, `tools/list` gains `run_command` the moment the console sets
`/gamerule creativejarvis true`, and Claude, through the real bridge,
picked `run_command` for "make it daytime" and reported the server's actual
answer ("no longer online", since the token's owner was made up).
`/gamerule creativejarvis` and `/gamerule jarvismax` work as typed from the
console, and the server boots with the new channel and no errors. **Not
verified:** any tool acting on a real player (the suit turning, a command
running and its output captured, a block map of a real world, and above all
the screenshot: the camera swap, whether 10 ticks is enough for the chunk
sections to draw, the readback and the parts arriving), the private chat
echo, and the HUD light's look.

---

### 2.25 The network hub and combat drones

Added 2026-10-04 (`hub/`). The user's choices: the player list is
**allies**; one block for now but **designed to grow into a multiblock that
other devices connect to**; drones fire **lasers**; "target entities" means
**hostile mobs**.

**The network is its own record, not a block.** `HubNetwork` holds an id, the
owner, a name, `allies` (UUID → name), `drones` (drone UUID → `DroneMode`)
and `hubs` (the `GlobalPos` of each hub that runs it). All of them are saved
together as `HubNetworks`, a `SavedData` in `data/hillysillymod/hub_networks.dat`,
with no data fixer (Forge allows `null` and leaves the format to us). Devices
join a network by its id, carried as the `hillysillymod:hub_network` item
component. That is what lets it grow: a multiblock controller, cables or new
devices change only how a device finds the id, never where the network lives.
The drone's mode lives on the network rather than on the drone, so the hub can
show and change a drone that is not loaded.

**Always active** (changed the same day at the user's request; it first went
offline when its last hub was broken). Nothing about a network lives in a
block or needs a chunk loaded: hubs are only where it is managed from.

**Storage.** A network keeps a count of stored drones (`stored_drones`, an
optional codec field). The hub screen has three buttons:

- Deposit: every drone item in the presser's inventory goes in, whether
  unlinked or linked to this network. Drones linked elsewhere stay.
- Deploy: one stored drone takes off above the presser, in "target entities".
- Take: one stored drone comes back as a linked item.

A flying drone whose chunk unloads goes back into storage by itself
(`onRemoval` with `UNLOADED_TO_CHUNK`), so drones are never left standing in
chunks nobody is in. It is also marked recalled, so the saved copy in that
chunk vanishes if it ever loads. `ServerStoppingEvent` stows every loaded
drone before the final save, so quitting a world puts the drones away, and
they are deployed again from the hub. This is the user's "when drones are
unloaded they go back in the network block".

**Three blocks** (split on 2026-10-04 at the user's request; it began as one
"network hub" doing everything):

| Block | Does | Notes |
|---|---|---|
| Network Controller | owns the network; name, owner, allies; a drone summary | still registered as `network_hub` (see below) |
| Network Drone Hub | links drone items; drone list, modes, forget; storage (deposit, deploy one, take one); recall all | `network_drone_hub` |
| Network Suit Station | opens the suit dock directly (Link / Unlink Jarvis) | `network_suit_station` |
| Network Orbital Laser | gives the network Jarvis's `orbital_strike`; no screen | `network_orbital_laser` |

The controller kept the id `network_hub` and only its name changed.
Forge's `MissingMappingsEvent` could remap a renamed id, but whether that
reaches block states already saved in chunk palettes is uncertain here, and
getting it wrong turns placed controllers into air.

**Devices connect by touching** (`NetworkPart`). A device holds no link. When
it is used, a breadth-first walk through face-adjacent `NetworkPart` blocks
(loaded chunks only, at most 256 blocks) looks for a controller and takes its
network. Nothing has to be kept in step as blocks are placed and broken, and
it is the seam for growth: a cable or a multiblock casing is one more
`NetworkPart`. A connected group should hold one network's controllers; with
more than one, the nearest found wins. One screen class serves both views
(`HubSync.View`); a refresh after an edit keeps the view already open.

**The controller** (`HubBlock`, `HubBlockEntity`):

- Placed fresh, it starts a network owned by the placer.
- Breaking it drops a hub item carrying the network id. The loot table uses
  `copy_components` from the block entity's `collectImplicitComponents`, the
  way a shulker box carries its contents. Placing that item brings the
  network back, but only for a member; anyone else gets a new network of
  their own.
- `preRemoveSideEffects` takes the hub off the network's list.
- Right-click (members only): the controller view of `client/HubScreen`.
  Linking drone items moved to the drone hub, and the suit dock to the suit
  station.

**The screen** shows the name and state, allies on the left and drones on
the right (four rows each, then "+N more"). The owner can rename the network
and add or remove allies; adding goes by name and only works for a player who
is online. Any member can set a drone's mode or forget it. The screen shows a
`HubSync.Snapshot` and sends one `Edit` per button. The server checks every
edit (owner-only for allies and the name) and answers with a fresh snapshot,
so the screen only ever shows what the server holds.

**The drone** (`CombatDrone`, a no-gravity flying `PathfinderMob`, 30 health,
6 armour):

- Every half second it picks the nearest valid target in sight within 20
  blocks. It never picks a network member, a member's pet (`OwnableEntity`),
  a drone of its own network, an armour stand, or a creative or spectator
  player.
- Modes: `ENTITIES` is any `Enemy` plus any mob targeting a member; `PLAYERS`
  is non-member players; `ALL` is everything living that is not on the
  network.
- It holds six blocks off and two above its target, and once a second, with
  a clear line, fires a hit-scan pulse of 5 damage. Each pulse clears the
  target's `invulnerableTime` first, as the unibeam does. Without that,
  vanilla drops any hit within half a second of the last, and the user's 60
  drones were landing about two shots a second between them. Its damage type
  is in `minecraft:no_knockback`, added in `emit.py` and by hand while the
  generator is blocked, or that many hits would knock targets out of range. The damage uses its own
  type, `hillysillymod:combat_drone`, with the owner as the cause, so a kill
  reads "shot down by Albert's combat drone".
- The beam is only drawn. A synced shot counter tells the renderer to lay a
  thin cyan beacon beam from the lens to the target for six ticks, the
  unibeam's drawing method without a beam entity.
- With no target it circles above its owner, each drone at its own point on
  the circle.
- It takes damage from anyone, its own network included, like any mob, with
  an iron golem's hurt and death sounds pitched up. It first shipped immune
  to members' hits, and the user found that made drones feel invincible.
  Its own shots still never aim at the network.
- A member right-clicking it cycles its mode; shift-right-click packs it into
  its item.
- Shot down, it drops its item, still linked. A drone missing from its
  network's list (forgotten at the hub, or its network gone) packs itself
  into an item on its next tick.

**Assets** are hand-made outside the generator's manifest, like Jarvis's HUD
sprites: textures, models, item definitions, the loot table, the damage type
and two recipes. The hub recipe is iron, redstone, an ender eye and a
diamond; the drone recipe is iron, redstone and a glass pane. The names and
the pickaxe tag go through `emit.py`. The hub drops for any tool, so the drop
does not depend on the generator having run.

**Verified** on a dedicated server: it boots with all of this registered and
no errors from the new data. `/summon hillysillymod:combat_drone` (unlinked)
packed itself into a `hillysillymod:combat_drone` item, which proves the AI
tick, the saved-data lookup and the item drop.

**Not verified:** anything with a player. That covers placing a hub, the
screen, linking and deploying, storage (deposit, deploy, take, stowing on
unload and on quitting), targeting and firing, the beam's look and the
model's look.

**Recall all** (hub screen, any member): every drone on the network comes
back at once as linked drone items, into the presser's inventory or at their
feet when it is full. Nothing flies back. Loaded drones are discarded on the
spot. An unloaded drone cannot be, so its UUID goes into the network's
`recalled` set (an optional codec field, so older saves still load). When it
next loads it vanishes without dropping anything. Without that set it would
find itself off the list and pack itself into a second item.

**Jarvis on the network: the suit dock and `drone_strike`.** The hub screen's
"Suit dock" button opens `SuitDockMenu`, the mod's first container: one slot
that takes only a nanotech suit, above the player inventory, drawn as
`client/SuitDockScreen` in the hub's colours. Its screen is bound in
`FMLClientSetupEvent`, so `HillysillyClient.register` now takes the mod bus
group. Pressing **Link** with a suit in the slot gives it the same
`hub_network` component a drone item carries, plus a "Jarvis linked to ..."
lore line. The link lives on the suit and follows it wherever it is worn.
**Unlink** takes it off. Both use vanilla's menu-button packet
(`clickMenuButton`, buttons 1 and 0). At first, placing the suit linked it
automatically and only Unlink existed; the user asked for a Link button, so
linking is now only ever explicit. The slot is not storage: the suit
returns to the player when the dock closes. Linking is optional.

`drone_strike {count?, mode?}` is a Jarvis tool (`hub/HubJarvis`). It reads
the network from the suit its player is wearing and checks they are still a
member, then takes drones out of storage and launches them in a ring around
the player: all stored drones by default, at most 16 a strike, mode
`entities` unless asked otherwise. It reports what it did, or why not (no
suit, not linked, not a member, storage empty). Against a stand-in, Claude
routed "drone strike this zombie" to `drone_strike {}`, "send in three
drones" to `{count: 3}`, "hit everything" to `{mode: all}`, and still sent
"analyze his fight pattern" to `fightassist`. A dedicated server boots with
the menu type registered and no errors.

`recall_drones` is the other direction. Every flying drone on the linked
network goes back into its storage at once, the same as the hub's Recall all
but into storage rather than an inventory, using `HubNetworks.stow`. A loaded
drone is discarded on the spot; an unloaded one vanishes when its chunk
loads. Both tools share `HubJarvis.linked` for the checks on the suit and on
membership. Claude routed "call off the drones" and "send the drones back to
the network" to it, and still sent "drone strike this zombie" to
`drone_strike`. **Not verified in play:** the dock screen, linking, a real
strike and a real recall.

**Orbital strike** (Jarvis only, `orbital_strike {target?}`). The Network
Orbital Laser module (`OrbitalLaserBlock` + block entity) records itself on
its network (`orbital_lasers`, an optional codec field), so Jarvis knows the
network has one with the module unloaded. Every 5 s while loaded it re-finds
its network and moves its entry if that has changed, and it removes the entry
when broken.

The tool aims at a named target (the `fightassist` matcher, within 96 blocks,
no line of sight needed) or, for "this"/"that", at what the player's
crosshair is on (an entity, else the block, within 96). It refuses network
members. It then fires an `OrbitalBeam`: an unsaved entity whose foot follows
the target for 100 ticks (5 s) and deals 25 a tick (500/s) to everything in a
7-wide round column up to 256 blocks. Each hit clears the iframes; damage
type `orbital_laser` is in `no_knockback`. Members, their pets and the
network's drones are never burned, and nor are armour stands or creative or
spectator players. Blocks are left alone. It is drawn as a red beacon beam
of radius 3.5 that grows in and dies away over 6 ticks.

**Verified** on a dedicated server: a summoned beam killed a 20-HP zombie
inside it within 2 s, a zombie 6 blocks out and an armour stand inside were
untouched, and the beam was gone at 5 s. Claude routed "orbital strike this"
to `{}`, "...that zombie" to `{target: zombie}` and "...Notch" to
`{target: Notch}`, and still sent "drone strike this zombie" to
`drone_strike`. **Not verified in play:** the look, and a strike through a
real linked suit.

Each drone floats its mode over its head like a name tag: green "Target
entities", gold "Target players", red "Target all", grey "Offline" while its
network has no hub. A name-tag name goes first. The mode is synced as
`SHOWN_MODE`, because the network that holds it exists only on the server.

**Generator blocked:** on 2026-10-04 the generator would not run, because the
user's new `oredefs/miassite.json` has `"shadow": "#76DE43ZA"`. The five lang
entries and the pickaxe-tag line were therefore added to the resources by
hand, exactly as `emit.py` writes them (sorted into place, nothing else
touched), so the next generator run reproduces the same files.

---

### 2.26 The blueprint table and its five prints

Added 2026-10-11 (`blueprint/`). The **Blueprint Table** is crafted from 3
paper, an iron block and 4 logs of any kind (`PPP / LIL / L L`). It is a
workstation with no storage, like the cartography table.
`BlueprintTableMenu` has an item slot (it only takes the five subjects), a
paper slot and a result slot. Taking the print uses one paper and leaves the
item where it is: a blueprint is a drawing of the thing, and drawing a dragon
egg should not cost the egg (my call, easily reversed). Both inputs go back
to the player when it closes, and shift-click routes paper and subjects to
their slots.

| Subject | Print |
|---|---|
| dragon egg | Egg Print |
| elytra | Flying Print |
| totem of undying | Totem Print |
| lava bucket | Fuel Print |
| `hillysillymod:titanium` (the ingot) | Ore Print |

The prints do nothing yet; they are items (stack of 16, uncommon) waiting
for a use.

The textures are hand-made by a script using the generator's own
`orekit.png`. Each print is a square blueprint sheet (dark border, drafting
grid, folded corner) with its subject's own vanilla sprite (the mod's ingot
for titanium; a drawn egg for the dragon egg, whose item is a block) shrunk
to 12 px nearest-neighbour and redrawn in white and pale blue, which keeps
its shading as linework. A first pass used vanilla's `filled_map` as the
sheet and coverage-shrunk silhouettes: in 26.2 that map is a tilted diamond,
and four of the five subjects became indistinguishable blobs. The table's top
is a blueprint pinned to dark oak with iron clamps; the sides are the
cartography table's. It is axe-mined (`mineable/axe.json`, hand-made, which
the generator does not own). The names go through `emit.py`; the generator
run changed only the lang file. **Verified** on a dedicated server: it places
and drops itself, with no recipe, loot or tag errors. **Not verified in
play:** the screen and taking a print.

**Suit Assembly Station** (`suit_assembly_station`, in `BlueprintContent`).
It is crafted from all five prints, a crafting table and three titanium
blocks:

```
Egg Print     Flying Print     Totem Print
Fuel Print    Crafting Table   Ore Print
Titanium Blk  Titanium Blk     Titanium Blk
```

The prints are used up. It crafts the nanotech suit's chain (added the same
day). It works like a crafting table, with a 3x3 grid and a result, but only
for its own recipes (`SuitAssemblyRecipes`, `SuitAssemblyMenu`, drawn in
titanium and gold by `client/SuitAssemblyScreen`):

| In the station's grid | Makes |
|---|---|
| 3 silver circuit + 3 gold-titanium alloy + 3 netherite ingot, any arrangement | 3 Nanobots |
| Nanobots ringed by 8 Drowned Mithril | Advanced Nanobots |
| Nether Star Reactor ringed by 8 Advanced Nanobots | Nanotech Suit |

The user's words were mapped to existing items: "mithril" is Drowned Mithril
(the base ingot; Turtle Mithril is the upgraded kind), "circuits" the Silver
Circuit, and "nether star core" the Nether Star Reactor. The suit had no
crafting recipe before, so this is now the only way to make it. The recipes
are Java rather than data-pack JSON: three recipes for one station did not
justify a recipe type and serializer. A shaped recipe fills the whole grid; a
shapeless one takes its items in any slots. Taking the result uses one of
everything in the grid, shift-click crafts as many as fit, and the grid
empties into the inventory on close. The nanobot sprites are hand-made swarms
of motes: silver with cyan glints, and gold-titanium around a red core. It is pickaxe-mined and
painted in the mod's own titanium palette (from `oredefs/titanium.json`:
dark grey, green highlight) with gold-titanium trim. Each side shows a
robotic arm, and the top carries a crafting grid. A first pass used
`alloy.py`'s grey-blue titanium tones, which do not match this mod's green
titanium.

**Gold-Titanium Alloy** (`gold_titanium_alloy`): a titanium ingot as the
base and a gold ingot as the addition on a smithing table, with no template,
as the tungsten alloy is tempered. It lives in `alloy.py` (`GOLD_TITANIUM`,
recoloured from vanilla's gold ingot to champagne gold) and is registered in
`OreContent` beside the other alloys. Before adding it I checked that no
gold-titanium alloy already existed, as the user asked. The generator run
produced 4 new files (the alloy's texture, model, item definition and
recipe) and changed 2 (lang, pickaxe tag). **Verified** on a server: the
station places and drops, the alloy item exists under its name, and there
are no data errors. **Not verified in play:** crafting either one.

---

### 2.27 Transformations — Super Saiyan to Ultra Instinct

Added 2026-10-31 (`transform/Transformation`, `transform/TransformationContent`,
`client/TransformationClient`). Four forms, lowest to highest: **Super
Saiyan**, **Super Saiyan 2**, **Super Saiyan Blue** and **Ultra Instinct**.
For now a form is only an aura; the buffs are to come, and
`Transformation.of(ServerPlayer)` is where they should read the form from.

Transforming takes a potion. Each form has an effect of the same name, which
does nothing by itself, and one key, **Transform** (Y), does the rest. The
key transforms you into the highest form whose effect you hold, or powers you
down if you are transformed. With no effect it says so on the action bar.
While you are transformed, the form follows your effects every tick. Drink a
higher potion and you go up to it. Let the highest run out and you drop to
the next one you still hold, or to base when none is left (milk does the
same). The first version had a key per form; the user asked for one key with
the highest form winning, the same day.

Each form has three potions: 10 minutes, 30 with redstone, 60 with a block
of redstone (the 30-minute one also takes the block). They brew in a chain,
and only the 10-minute potion moves up it, as with vanilla's long potions.
The ingredients were my choice, since the user named none:

| Brew | Ingredient | Makes |
|---|---|---|
| awkward potion | gold block | Super Saiyan |
| Super Saiyan | Enhanced Glowstone | Super Saiyan 2 |
| Super Saiyan 2 | diamond block | Super Saiyan Blue |
| Super Saiyan Blue | nether star | Ultra Instinct |

The potions share one display name per form, as vanilla's `long_swiftness`
is "swiftness"; their lang keys sit under `item.minecraft.potion.effect.*`
(and splash, lingering, tipped arrow), which is how vanilla builds them. The
four effect icons are painted by the same script as the aura: the flame,
small, in each form's colours, with an electric-blue bolt on Super Saiyan 2
to tell it from Super Saiyan's gold.

The key only asks. The server keeps the form per player and sends it to
everyone tracking them, and again to each player who starts tracking them
later, base included. Without the base case, someone who powered down out of
sight would still be drawn glowing when they came back. Every client then
draws the aura itself, so nothing is sent per tick.

The aura is a flame and particles. The flame is drawn the way vanilla draws
a burning mob: upright sheets turned to face the camera, from
`RenderAvatarEvent.Post` where the pose stack is at the player's feet. One
sheet, 2.0 by 3.2 blocks, stands behind the player at full strength, and a
fainter, smaller, mirrored one stands in front on a different frame, so the
two never flicker together. Both cycle through the 8 frames of
`textures/entity/transformation_aura.png` at 1.5 ticks a frame. The sheet is
white on clear and drawn through the charged creeper's pipeline (additive,
full bright, no culling), so a vertex colour turns it into each form's
colour and it glows in the dark. Super Saiyan 2 and Blue burn 12% bigger.

The sheet is painted by `python_scripts/paint_transformation_aura.py`
(pass a path to also get a gold preview with a player-sized block in it).
Each frame is 32x64: a body that hugs the player up to their shoulders, five
tongues that lick above the head and sway, and streaks rising inside it. The
edge is bright and the inside dim, so the player shows through. Every moving
term turns a whole number of times over the 8 frames, so the loop has no
seam. A first version, two swirl shells (the player mesh inflated and drawn
with `creeper_armor.png`), was replaced the same day because the user wanted
the aura shaped like fire.

The particles are coloured dust and mob-effect swirls in the same colours,
plus an accent per form: flame at the feet for Super Saiyan, electric sparks
for Super Saiyan 2, soul flame for Blue and end-rod glimmers for Ultra
Instinct. In your own first-person view they are thinned out and kept below
the eyes.

| Form | Aura | Accent |
|---|---|---|
| Super Saiyan | gold `#FFB300` | pale gold, flame |
| Super Saiyan 2 | gold `#FFC81E` | lightning sparks |
| Super Saiyan Blue | blue `#1E90FF` | cyan, soul flame |
| Ultra Instinct | silver `#B8C6FF` | white, end rod |

**Verified:** it compiles, the generator added only the four key names, and
a dedicated server boots with the channel registered and no new errors.
**The buffs** (`Transformation.buffs`). Each level of form, Super Saiyan
being 1 and Ultra Instinct 4, gives +10% walking speed (of base), +5 hearts
and +3 attack damage, and they stack:

| Form | Speed | Hearts | Damage | Flight |
|---|---|---|---|---|
| Super Saiyan | +10% | +5 | +3 | no |
| Super Saiyan 2 | +20% | +10 | +6 | no |
| Super Saiyan Blue | +30% | +15 | +9 | creative |
| Ultra Instinct | +40% | +20 | +12 | creative |

They are transient attribute modifiers, replaced on every form change, so they
are never saved and cannot outlive the form through a logout or crash. Hearts
gained start empty (powering down clamps health to the new maximum), so
toggling the form heals nothing. Flight speed is vanilla's.

Flight is shared with the nanotech suit, which also grants it, so both now
follow one rule: each sets its persistent-data mark on **every** tick it
wants flight (the suit used to set it only when it granted), and the one that
stops wanting it takes flight back only if the other does not want it. So
stowing the suit mid-air in Blue keeps you flying, ending Blue with the suit
out does too, and whichever stops last lands you. The marks are saved with
the player, so flight left over from logging out in Blue is taken back on the
first tick after logging in. Losing flight in the air (a potion running out)
drops you, as in vanilla. **Not verified in play:** all of it; a headless
server boots clean with it.

**Unlocks** (`transform/SaiyanAwakening`). The user wants each level locked
behind an achievement, with brewing refused until it is earned; so far only
Super Saiyan's unlock is decided, and the rest are to come. The Saiyan
advancement tab (hand-made files in `data/hillysillymod/advancement/saiyan/`,
gold-block background) has a root earned by taming an animal ("Saiyan Blood")
and **Super Saiyan**, a challenge with an `impossible` criterion that only
code grants. The first time any tamed animal with an online owner dies, by
anything, the owner gets both advancements, the Super Saiyan effect for 10
minutes (a potion's worth) and is transformed on the spot with the sound.
After that, the potion is theirs to brew, and so is Super Saiyan 2's, which
the user put behind the same advancement. The lock: while a non-creative
player has a brewing stand open, a locked form's ingredient (gold block for
Super Saiyan, Enhanced Glowstone for Super Saiyan 2;
`TransformationContent.ingredient`) in its ingredient slot is
put back in their inventory with "You haven't unlocked Super Saiyan yet". It
is checked each tick, which covers every way of putting it there. It does not
cover a hopper feeding a stand, or a potion someone else brewed; a drink-time
lock would close that if wanted. Blue and Ultra Instinct are unlocked until
their advancements exist; each is one entry in `UNLOCKS`.

**Enhanced Glowstone** (`enhanced_glowstone`, uncommon): glowstone dust with a
diamond on each side (` D / DGD / D `, a hand-made recipe), the user's
replacement for the lightning rod as Super Saiyan 2's brewing ingredient.
Plain glowstone would have read as vanilla's strengthening, which these
potions do not have. Its sprite is vanilla's glowstone dust, 20% brighter,
with a few diamond glints and a small diamond gem at each side, in the
diamond sprite's own colours, painted by `paint_transformation_aura.py`.
**Verified** on a dedicated server: a brewing stand turned a Super Saiyan
potion and Enhanced Glowstone into `super_saiyan_2`, and the recipe loads. **Verified:** both
advancement files load on a dedicated server without errors. **Not verified
in play:** the awakening (it needs a player and their pet) and the lock.

**Mobs transform too.** Any living entity that has one of the effects (from
a splash or lingering potion, a tipped arrow, a command) transforms by itself
into the highest it holds, on its own tick (`LivingTickEvent`), with the aura,
the sound, the speed and damage, and Ultra Instinct's dodge, but not flight
or the ki blast. Its health is **multiplied** rather than raised: ×5, ×10,
×20, and ×20 for Ultra Instinct (`MOB_HEALTH`, an `ADD_MULTIPLIED_TOTAL`
modifier), keeping the same fraction of its maximum through each change, so
a full-health mob that transforms is at full health after. A mob's modifiers
are permanent, so they are saved with it; its record is dropped when it
leaves the level and rebuilt on its first tick back (server side only: in a
single-player game the client's copy shares its UUID). Its aura is drawn from
`RenderLivingEvent.Post`; a mob's render state carries no entity id, so it is
matched to the transformed entity of its type standing where it is drawn,
which only looks at transformed entities. The flame is sized from the body's
box (a player's 0.6 by 1.8 gives the same 2.0 by 3.2 as before).
**Verified** on a dedicated server: a zombie summoned with Super Saiyan had
100 max health within 3 s, `/effect give` did the same to a plain one, adding
Super Saiyan 2 or Ultra Instinct took it to 200 or 400 at full health, and
clearing its effects put it back to 20 with base damage. (A first run looked
broken: a persistent zombie left from the previous test was the one
`@e[limit=1]` picked. Kill leftovers before testing.)

**Ki blast** (`transform/KiBeam`, held on K while transformed). It is the
nanotech unibeam underneath. `NanotechLaser` now exposes what made it the
suit's beam as methods (`stillFiring`, `from`, `damagePerTick`, `reach`,
`coreRadius`, `glowRadius`, `color`, `damageType`) and
`NanotechLaserRenderer` is generic over any subclass; `KiBeam` overrides them
and nothing else. It leaves both palms held together in front of the chest,
in the colour of the form it was fired in, and both arms are raised in the
repulsor pose while it fires. It grows with the form, from 0.15/0.29 core and
glow and 30 damage a second at Super Saiyan to 0.24/0.46 and 120 at Ultra
Instinct, against the unibeam's 0.06/0.11 and 100. Its damage type
`ki_blast` is in `no_knockback`, emitted by the generator. **Not verified in
play.**

**A broken build mid-work (2026-10-31):** while these were half-written,
`Transformation` already named `TransformationContent.KI_BEAM`, which did not
exist yet. A build from IntelliJ's Gradle daemon failed on it and left
`build/sourceSets/main` with no classes at all (and data at 601 of 671), and
the running game hit `ClassNotFoundException: JarvisSuitScreen$FightSlider`
the first time that class was needed. Finishing the code and a plain
`gradlew classes` restored everything. Lesson: a multi-file change leaves the
source uncompilable in between, and the user may build at any moment.

**Ultra Instinct's dodge** (`transform/UltraInstinct`), the first form power.
In Ultra Instinct, any hit with something behind it (a mob, a player, a
projectile, an explosion someone caused) is cancelled in `LivingAttackEvent`,
and the player sidesteps instead: pushed 0.9 across the line of the hit, to
whichever side has room (random when both do), 0.25 back and a little up,
with an end-rod-and-cloud afterimage and a whoosh. Damage with nothing behind
it (falling, fire, drowning, the void, starving) still lands, as does
anything that bypasses invulnerability. After a dodge the body needs 10 ticks
before the next, and a hit inside that window lands as usual: one attacker
can rarely touch you, but a crowd or rapid fire can. A cancelled projectile
hit bounces off as it does from any target that took no damage. **Not
verified in play:** all of it.

**The transform sound** (`sounds/transform.ogg`, the mod's first custom
sound, registered as `hillysillymod:transform` in `TransformationContent`
and listed in a hand-made `sounds.json`). It plays to everyone nearby on
transforming and on rising to a higher form, not on powering down, a little
higher in pitch each form up. The user asked for the energy sound pulled from
a video; that was not done (the anime's audio is copyrighted and ripping from
YouTube is against its terms), so the sound is synthesized instead by
`python_scripts/make_transform_sound.py`: 2.6 s, mono, a rumble and a
climbing buzz-chord hum swelling with a rising whine and thickening crackle,
a burst of noise and a falling boom at 1.5 s, then a decaying tail. Replacing
the `.ogg` with any other mono Ogg Vorbis file changes it with no code change.
The script needs numpy and soundfile, unlike the rest of the generator, and
the `python` on PATH here is MSYS's, which has no wheels for them; it was run
from a venv made with the Windows Python 3.10
(`%LOCALAPPDATA%\Programs\Python\Python310`). Its loudness was measured (it
builds to the burst and decays as intended) but nobody has listened to it.

**Verified** on a dedicated server, by piping console commands into
`runServer`: all the potion ids resolve, with their names ("Potion of Super
Saiyan Blue"); a brewing stand turned an awkward potion and a gold block into
`super_saiyan`, then that and a redstone block into `extended_super_saiyan`.
Doing this headless has a catch: a server with no players **pauses after 60
seconds empty**, and a stand does not brew while paused, so the commands have
to go in as soon as "Done" is logged.

**A Forge bug found on the way, not fixed:** in this Forge, a bottle in the
stand with no recipe for the current ingredient is **deleted** when the others
brew. `PotionBrewing.mix` was patched to return empty for "no recipe" (vanilla
returns the bottle unchanged), but `BrewingStandBlockEntity.doBrew` still
writes that result into every slot. Seen directly: a 30-minute Blue and an
SSJ2 potion sharing a stand with an awkward potion and a gold block both
vanished. It is not specific to these potions; any mixed stand loses bottles.
`ForgeEventFactory.onPotionAttemptBrew` (the Pre event, which could guard it)
exists but the stand never calls it, so the fix would be a mixin, which the mod
does not have yet. Until then, brew only bottles that the ingredient applies to.

The flame sheet was rendered and looked at before shipping. **Not verified
in play:** everything visible, so the flame's size, whether the front sheet
at 30% washes out the player, the flicker speed, and the particles. The
strengths are a first guess.

---

### 2.28 The ability bar

Added 2026-10-31 (`client/AbilityBar`), after the user saw the idea in
another mod. Every ability the player can use right now is listed top right,
five at a time, on five keys: **Ability Slot 1-5**, default R, G, H, J, K.
**Ctrl + scroll** moves along the list (the event is cancelled, so the hotbar
stays put), and holding Ctrl names each slot under the bar. A `<` or `>`
marks more to scroll to. The bar sits under vanilla's effect icons, which
are in the same corner: 25 pixels lower for a row of beneficial effects, 26
more for harmful.

Every ability that had its own key moved onto it, and those keys are gone:
the suit's deploy/stow (was V), unibeam (R), right and left repulsors (G, Z),
arm blade (H) and missile (J), and the transformation's transform (Y) and ki
blast (K). Jarvis kept his (B to talk, U for the suit screen), at the user's
request: he is talked to, not fired.

| Ability | On the bar while | Kind | Icon |
|---|---|---|---|
| Deploy/Stow Suit | wearing the suit | press | the suit |
| Unibeam | suit out | hold | beacon |
| Right / Left Repulsor | suit out | hold | blaze powder, marked R / L |
| Arm Blade | suit out | press | iron sword |
| Missile | suit out | press | firework rocket |
| Transform | holding a form's effect, or transformed | press | the potion of the form it goes to |
| Ki Blast | transformed | hold | fire charge |

A slot is outlined gold while its ability is on or firing (suit out, blade
out, transformed, beam held) and dimmed while it would not work (a repulsor
with something in that hand, the blade with the main hand full). A repulsor
is on the bar whenever the suit is out, not only with the hand empty, so
picking something up does not shuffle the slots. A held ability stops when
its key is let go, when its slot scrolls away from it, or when a screen
opens; only changes are sent, as the old keys did. The bar only asks: the
server still decides in `NanotechSuit` and `Transformation`. Adding an
ability is one entry in `ABILITIES`.

The suit's tooltip, which named the old keys, now points at the bar.
**Verified:** it compiles; the key and ability names are in the lang file.
**Not verified in play:** all of it. It is client-only, so a headless server
cannot load it. A first build failed on two 26.2 renames (`minecraft.screen`
is `minecraft.gui.screen()`; `options.hideGui` is gone, and F1 hides the
layer anyway) and, as ever, wiped the class output until the next good build.

### 2.29 Exploration rings: mob health

Added 2026-11-01 (`ring/Rings`, `ring/RingHealth`), the first piece of the
exploration progression in §1. Every hostile mob's max health is multiplied by
`(ring + 1)^2` for the ring it first appears in, in every dimension,
including the Deep Sea. `Rings` holds the ring maths (width 2500, last ring
10) and nothing else, so the ore filter, structure placement and spawn lists
in §6.4 can all read the same answer.

**Stamped once.** The multiplier is a permanent `ADD_MULTIPLIED_TOTAL`
attribute modifier (`hillysillymod:ring_health`), added on
`EntityJoinLevelEvent` if the mob does not already have it. Because it is
saved with the mob, a mob keeps the ring it was born in: one that wanders
from ring 2 into ring 3 keeps ring-2 health, and reloading never scales it
twice. Ring 0 gets a modifier of zero for the same reason: without the stamp,
a ring-0 mob that walked out and was reloaded would be scaled where it
stood. A fresh mob starts at full health. A mob saved before this existed is
scaled where it stands on its first load, keeping its health fraction. The
join event covers every way a mob arrives (natural spawns, spawners, eggs,
commands, structures), and a mob that changes dimension carries its
modifier with it.

**Stacking.** `ADD_MULTIPLIED_TOTAL` modifiers multiply each other, so a
transformed mob (§2.27) in ring 3 has 16 times its transformed health, and
the sea dragon's size, which sets the base value, multiplies too.

**Only hostile mobs**, meaning anything implementing vanilla's `Enemy`. Every
hostile mob in this mod extends `Monster`, so they all qualify. Passive and
neutral mobs (cows, wolves, iron golems, bees, merfolk), pets and combat
drones keep vanilla health (user, 2026-11-01). The first version scaled
every mob for a few minutes. Any non-hostile mob still carrying the stamp
from then has it removed when it next loads, keeping its health fraction.

**The health cap.** Vanilla clamps max health at 1024, and a ring-10 zombie
needs 2,420 (a ring-10 warden 60,500). `AttributeCaps` now lifts it as well,
from a new config value `maxHealthCap` (default 1,000,000).

**The Nether uses its own coordinates, on purpose** (user, 2026-11-01). Its
ring 1 starts 2,500 Nether blocks out, and a portal far out in the Overworld
leads to a lower Nether coordinate, so a lower Nether ring. There is no x8.

**Verified headless** (`runServer`, summoning NoAI mobs into forceloaded
chunks): zombies at r = 100, 2,600, 12,600 and 30,000 had 20 / 80 / 720 /
2,420 max health and the same current health; a zombified piglin at Nether
x 2,600 had 80; a shark at Deep Sea x 5,100 had 360 (40 x 9). After the
change to hostile mobs only, a cow and a zombie side by side in ring 1 had
10 and 80. The log shows `Set 'max_health' cap from 1024.0 to
1000000.0`. **Not verified in play:** how it feels, and whether a mob with
2,000 health is fun or just a sponge. Damage and armour are not scaled yet.
If health alone makes outer rings tedious rather than dangerous, damage is
the next dial, and it goes through the same hook. **Speed is never scaled**
(user, 2026-11-01): mobs further out are tougher, not faster.

### 2.30 Exploration rings: ores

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
is ore-specific, so vanilla's placed features can use it too (§6.4).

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

### 2.31 Exploration rings: vanilla structures

Added 2026-11-01 (`worldgen/RingSpreadPlacement`,
`worldgen/RingConcentricPlacement`, and overrides in
`data/minecraft/worldgen/structure_set/`). Which structure starts in which
ring is the table in §1: Nether structures from ring 1, ancient cities and
trial chambers from ring 2, strongholds, monuments and mansions from ring 3.
Strongholds, monuments and mansions came first; the rest followed the same
day, and their own verification is at the end of this section.

Vanilla places structures through a structure set's placement, which never
sees position. So there are two new placement types, each a subclass of
vanilla's with one extra field, `min_ring`:

| type | subclass of | used by |
| --- | --- | --- |
| `hillysillymod:ring_spread` | `random_spread` | `ocean_monuments`, `woodland_mansions`, `ancient_cities`, `trial_chambers`, `nether_complexes`, `nether_fossils`, `hillysillymod:nether_ruined_portals` |
| `hillysillymod:ring_concentric` | `concentric_rings` | `strongholds` |

The overrides are vanilla's files with the type swapped and `min_ring`
added. Every other number (salt, spacing, count, preferred
biomes) is vanilla's, so ring 3 and beyond have exactly the structures
vanilla would have put there, and the inner rings lose theirs. The ring is
taken at the centre of the structure's start chunk.

**Strongholds stay on vanilla's circles** (the user asked for that: remove
the ones inside r = 7,500, nothing else). With vanilla's numbers the first
circle (3 strongholds, about 1,400 - 2,700 out) and the second (6, about
4,500 - 5,800) are dropped, leaving 119 of 128. The third circle sits at
about 7,550 - 8,830, so the biome nudge can pull the odd one inside the
line, which is then dropped too.

**Why subclasses, not wrappers.** Vanilla computes stronghold positions only
for a placement that is `instanceof ConcentricRingsStructurePlacement`, and
`/locate`, eyes of ender and explorer maps only know how to search a
`ConcentricRings` or `RandomSpread` placement. For each candidate they ask
whether a structure actually starts in that chunk, which runs the overridden
`isPlacementChunk`. So a dropped candidate is skipped and they find the next
one out. The stronghold positions list itself is left alone, so nothing
mutates vanilla's state.

**Only new chunks.** In an existing world, a stronghold, monument or
mansion whose chunk has already generated stays, and `/locate` can still
find it.

**Verified headless** on a fresh world (seed 20261101, deleted afterwards):
`locate structure` from 0,0 found the nearest stronghold at (2688, 7024),
r = 7,521; monument at (5872, -5392), r = 7,972; mansion at (-3776, -8320),
r = 9,137. Locating from (4000, 0), (-3000, -3000) and (9000, 0) also only
ever returned structures at r >= 7,500 (from (9000, 0): a stronghold 842
away, a monument 1,036, a mansion 3,386). Vanilla's first stronghold circle
is always within 2,800 of the origin, so the nearest one being at 7,521
means the inner circles really are gone. No parse errors for the three
sets. **Not verified:** an eye of ender thrown in play, and a cartographer's
explorer map. Both use the same search as `/locate`, but have not been
watched.

**Ruined portals were split in two.** Vanilla keeps every ruined portal,
Overworld and Nether, in one set (`ruined_portals`), and a set has one
placement. Putting a ring on it would also have cleared Overworld portals
from ring 0. So the override of `ruined_portals` is vanilla's minus
`ruined_portal_nether`, still plain `random_spread`, and the Nether portal
has its own set, `hillysillymod:nether_ruined_portals`, with `ring_spread`
and `min_ring` 1. Both keep vanilla's salt, spacing and separation, so the
candidate positions are vanilla's. In the Nether, the Overworld portals
fail their biome check anyway, so only the new set builds there, exactly as
the one vanilla set did. Fortresses and bastions share `nether_complexes`,
and both are Nether-only, so that set just takes the ring.

**Verified headless** on a fresh world (same seed, deleted afterwards),
locating from 0,0 and from points on either side of each line:

| structure | from 0,0: nearest at | r |
| --- | --- | --- |
| ancient city | (-2272, 5392) | 5,851 |
| trial chambers | (-3664, -3488) | 5,058 |
| fortress | (1952, 1792) | 2,650 |
| bastion remnant | (-2112, -2048) | 2,942 |
| nether fossil | (-1792, 1760) | 2,512 |
| Nether ruined portal | (-1664, 2240) | 2,790 |
| Overworld ruined portal (control) | (80, -448) | 455 |

Located from inside ring 0 of the Nether (-1500, -1500), every Nether
structure found was past 2,500, and from just outside the lines (Overworld
6000,0; Nether 3000,0) each was a few hundred blocks away, so density past
the line is vanilla's. The Overworld ruined portal 455 blocks from spawn
shows the split left Overworld portals alone.

### 2.32 Exploration rings: longer nights

Added 2026-11-01 (`ring/RingTime`, `ring/RingNight`, one access transformer
line). The user's formula: with the day as `t` in [0, 1) and `n = ring + 1`,
the time it looks like is `t' = t^n / (t^n + (1-t)^n)`.

**`t` is measured from midnight** (vanilla tick 18000), which is my choice,
not the user's. The curve is flat at 0 and 1 and steep at 0.5, so whatever
sits at `t = 0` is where the sky lingers. From midnight, that is the dark,
and the day rushes past. From vanilla's tick 0 (sunrise) the flat parts would
sit at dawn and ring 1's nights would be *shorter* than vanilla's (31% of the
day against 42%). Midnight, noon and the length of a day are the same in
every ring, and the day count is kept, so moon phases change on the same
nights. Night here is vanilla's 13000 - 23000:

| ring | 0 | 1 | 2 | 3 | 5 | 10 |
| --- | --- | --- | --- | --- | --- | --- |
| share of the day that is night | 42% | 68% | 78% | 83% | 89% | 94% |
| sleeping wakes you at real tick | 0 | 2,785 | 3,827 | 4,362 | 4,904 | 5,401 |

**How, given one clock per dimension.** 26.2 moved time into world clocks,
timelines and environment attributes. The clock is never touched; what reads
it is:

- **The sky, per player.** Every tick, a player outside ring 0 (in a level on
  the Overworld clock) is sent their own `ClientboundSetTimePacket` with the
  Overworld clock at their ring's time and their ring's *rate* (the curve's
  slope, n at noon and 0 at midnight), so the client moves it at the right
  speed between packets. The client draws sun, moon, stars, sky colour,
  daylight and the clock item from that, with no client code. Vanilla sends
  the clock only on login, dimension change and time changes, so nothing
  overwrites it in between, and the next tick puts it back if something does.
  A player going back to ring 0 gets one packet with the real clock.
- **The world, by position, on the server.** `ServerLevel` has a public
  `setEnvironmentAttributes`, so on level load the system is rebuilt as
  vanilla builds it (dimension, biome, timelines, weather), with two
  positional layers around the timelines for every attribute an Overworld
  timeline drives. The first notes the value going in. The second, outside
  ring 0, samples the same timelines at the ring's time from that value. It
  does that through per-ring samplers that read a `ClockManager` showing the
  ring's time. Everything vanilla asks *with a position* then follows the
  ring: monsters burning, villager and baby-villager schedules, bees, cat
  gifts, eyeblossoms, creaking, turtle eggs, surface slimes, daylight
  detectors. Dimension-wide reads skip positional layers and get the real
  time, which keeps `Level.skyDarken`, `/time` and the like on the real clock.
- **Monster spawning.** `Monster.isDarkEnoughToSpawn` reads
  `Level.skyDarken`, one number per dimension. On
  `MobSpawnEvent.SpawnPlacementCheck`, for a MONSTER-category type in an
  outer ring whose ring darkness differs, the spawn rules are run again with
  `skyDarken` (now public through the access transformer) set to the ring's
  darkness and then put back. Rerunning the whole rule rather than only the
  darkness keeps every mob's own logic: slimes, drowned, this mod's mobs.
- **Beds.** `SleepingTimeCheckEvent`: in an outer ring, where the bed rule is
  `when_dark`, you may sleep if it looks dark where you are (ring darkness
  >= 4, vanilla's test). It is the same check that throws you out of bed in
  the morning. `SleepFinishedTimeEvent`: everyone wakes when it looks like
  sunrise to the sleeper furthest out; anyone further in wakes a little
  later in their morning.

Only the Overworld clock is warped, which covers the Overworld and the Deep
Sea (its dimension type uses the Overworld clock and timelines). The Nether
and End have no day. Still on the real clock, because they read
dimension-wide values: phantoms, village sieges, raids and anything else
that asks `isDarkOutside()` without a position.

**Verified headless** (fresh world, deleted afterwards): with the clock
stopped at real tick 3000 (9 am), a zombie on the surface at spawn burned
(20 -> 9) while one at x 8000 (ring 3, where 3000 looks like 20,754, night)
kept all 320 of its ring-3 health. At real 6000, noon in every ring, the
ring-3 zombie started burning (320 -> 309). The numbers in the table come
from the formulas, checked in Python. **Not verified:** everything that
needs a client or a player. That is the sky itself (whether the per-player
clock packet draws a smooth sky, and whether anything else on the client
fights it), spawning density in outer rings, and beds. Watch the sky on
walking across r = 2,500 at dusk: it should jump to ring 1's time.

### 2.33 Jarvis builds

Added 2026-11-01 (`jarvis/JarvisBuild`, changes to `JarvisSenses` and
`BlockGrid`, and two names in the bridge's `ALLOWED_TOOLS`). The user wants
structures for the rings, and wants Jarvis to design them, not schematics
downloaded from Planet Minecraft. Their reasons: you cannot tell whether a
download has an interior or how good it is, you have to isolate it from its
world, and a Jarvis that builds well is the better feature.

**`get_blocks` now reads states.** Each palette entry is the block in
`/setblock` syntax with only its non-default properties, e.g.
`oak_stairs[facing=east,half=top]` (`JarvisSenses.describe`). Before this it
gave the id alone, so a copied stair lost its facing. The palette is now one
entry per line, because states contain commas.

**`build`**, under `creativejarvis` like `run_command`, places a list of ops
in one call:

| op | fields |
| --- | --- |
| box | from, to, block, style: solid, hollow (inside cleared), outline, walls, frame |
| line | from, to, block |
| cylinder | base, radius, height, block, axis y/x/z, hollow |
| sphere | center, radius, block, hollow, half top/bottom (dome or bowl) |
| layers | from, layers: y levels bottom first, rows north to south, one character per block west to east, the layout `get_blocks` prints; `.` air, ` ` leave alone |

Every op can take `replace`: all, air, replaceable, or a list of blocks.
`origin` makes all coordinates relative. A block is any `/setblock` string,
block-entity data included (a chest with a `LootTable` works), or a palette
name, or a mix: `{"mix": {...weights}}` speckles by a hash of seed and
position, and adding `"clump": n` gives patches about n blocks across from
simplex noise. The seed defaults to 0, so a build is reproducible, and two
calls that overlap agree.

Placing follows `/fill`'s method: `BlockInput.place` with
`UPDATE_CLIENTS | UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS`, which fits stairs
and fences to their neighbours, applies block-entity data and keeps
containers from spilling. Then one pass of `updateNeighboursOnBlockSet`
over everything changed. Ops run in order, and each op's mask sees what
earlier ops built.

**Checked before anything is placed:** every block name, every op's shape,
and the limits. The limits are the owner having `/fill`'s permission
(gamemaster), at most `max_block_modifications` positions per call (the
gamerule `/fill` reads, 32768 by default), everything within 128 blocks of
the owner, loaded chunks only, and inside the world's height. Positions are
counted as a shape is listed, so an enormous sphere is refused before it is
built in memory. A JSON field of the wrong type is reported the same way. So
a call builds all of it or none.

**`undo_build`** puts back the last build, and the one before, up to 8 per
owner, kept in memory only (lost on restart). Container contents are not
restored.

The building core takes an `Owner` (id, name, level, position) and returns
an `Outcome` (tool result plus the grey chat line), so it needs no player
connection. That is how it was tested.

**Verified headless** through a temporary console command (deleted
afterwards) on a fresh world:

- One call with seven ops placed a hollow stone-brick room (clumped
  cracked/mossy mix), a plank floor, stairs, fences and a chest from
  `layers`, a diagonal gold line, a hollow stone cylinder, a glass dome and a
  `replace: air` moss border. The moss filled only the ring around the
  floor.
- `get_blocks` read back `chest[facing=south]`, and the chest's
  `LootTable` was `minecraft:chests/simple_dungeon`.
- Six bad calls were refused with nothing placed: an unknown block
  (`stone_brick`), an unknown op, a 100x4x100 box (over 32768), a box 190
  blocks away, an unknown layer character, and a malformed point.
- A 40x40 plane of `stone 1 : cobblestone 1 : andesite 2` came out
  23/25/52% speckled. Clumped, it came out 26/27/47% in patches about 4
  blocks across. The first clump scale gave 2-block patches, so the noise is
  now sampled at 1.5x the clump size.
- Two `undo_build` calls put back 3200 and 547 blocks, and a third said
  there was nothing left.

**Not verified:** a real Jarvis using it through the bridge, so neither the
tool description's teaching nor the MCP round trip has been tried. The
user's bridge must be restarted to pick up the new `ALLOWED_TOOLS`.

**Next, as discussed:** let Jarvis read example structures. A tool that
prints any structure template (Mojang's 1,212 included) in the same grid
format would let it study real proportions and material choices before
designing. After that, drafts saved as `.nbt` so a build can become a
worldgen structure.

### 2.34 Jarvis builds in detail: passes, analysis, stamps, decorating

Added 2026-11-01, the same day as §2.33. The user asked whether Jarvis
could detail parts of a build (lanterns, window overhangs, furniture,
interior against exterior) and chose four pieces, in this order, testing
each before the next.

**1. Building in passes** (the bridge's system prompt, a BUILDING section).
Plan, then shell, then structure (a contrasting frame, wall panels set back
one block), then exterior, then interior room by room, then review with
screenshots. It gives Minecraft-scale rules: rooms at least 5x5 inside,
ceilings 3-4, doors 2 high. To detail a part, zoom in: `get_blocks` only
that wall or room and change it with `layers` or a replace mask. It now
also says when to use the three tools below. The prompt goes through
`.format(player=...)`, so it must contain no literal braces. The check is
that importing the module and formatting the prompt succeeds; importing
does not touch `jarvis_sessions.json`.

**2. `analyze_build`** (under `jarvismax`; `jarvis/BuildAnalysis` plus
`JarvisSenses.analyze`). It reports a box as space rather than blocks:
- each room, with its extent and the floor levels you can stand on, and
  whether any floor spot is dark (block light under 8)
- every door and window, with position, size and the way it faces
- doors between rooms
- the outside walls on each side, with the plane they mostly lie in

The core has no Minecraft in it. The world comes in as four kinds: open
(no collision), solid, door (doors, fence gates) and window (the
`impermeable` tag, panes, bars).

How inside and outside are found: a flood fill from beyond the box through
open air. It does not pass a *gap*, which is open air with a roof within 4
above and walls on both sides along x or z at most 3 apart. That stops it
at doorways and unglazed windows, but still lets it down an open-sky alley.
Afterwards, a gap touching both outside and inside is an opening, and one
touching only outside (under the eaves) is outside. Rooms are the connected
pockets of inside air. A closed door splits rooms; an empty doorway does
not. Pockets under 8 blocks are only counted. A facade face is a solid
block in a vertical run of at least 3 with real outside air in the box
beyond it, so the ground at the box edge and terrain steps are not
reported as walls.

*Tested:* a standalone `javac` unit test on four synthetic scenes:
- a two-room house with eaves, an empty doorway, a glass window, an empty
  window and an interior door
- an open pavilion (no rooms)
- two houses with an open alley between them
- walls two blocks thick

All four came out right. Then in game on a house built with `build`, the
report matched it: both rooms, the interior door at its exact block, both
windows and the doorway with their facings, all four walls in their
planes, the torch-lit room counted as lit and 6 dark spots in the other.

**3. Stamps** (in `build`). `stamps` defines named pieces with a palette and
`layers`, designed facing north. They are saved per owner in
`<world>/jarvis_stamps/<uuid>.json`, read on first use, and kept across
restarts. A call with stamps and no ops just saves them. The `stamp` op
places one with `at` (the lowest north-west corner of the placed piece,
whatever the turn), `rotate` 0/90/180/270 clockwise from above, and
`mirror` none/x/z.

Positions turn with `BlockPos.rotate`, and states with
`BlockState.mirror(...).rotate(...)`. That needed `build` to stop holding
`BlockInput`, which cannot give back its block-entity data. Materials now
produce a `Spec` (state, named properties, data), turned into a
`BlockInput` only when placed, so a turned chest keeps its loot table. A
stamp's palette falls back to the call's.

*Tested in game* on an asymmetric piece (two north stairs, a south chest
with a loot table, one air cell): placed at 0, 90 and 180 degrees and
mirrored across x, every block's position and facing matched the
transforms worked by hand. The loot table survived 90 and 180. After a
server restart, the stamp loaded from file and placed at 270 correctly. An
unknown stamp (the reply lists yours), a 45-degree turn and a bad name were
all refused.

**4. `decorate`** (an op in `build`): from, to, block,
`on` = floor / floor_edge / ceiling / wall, `chance`, `spacing`, and
`facing` (walls whose face looks those ways). It picks its spots when it is
placed, so it sees what earlier ops in the same call built. A spot is a
replaceable block against a sturdy face. The block is then fitted:
- torches, signs, hanging signs, banners, heads and coral fans swap to
  their wall form, found by id
- anything with a facing turns away from the wall, unless the build named
  a facing
- lanterns hang from a ceiling and stand on a floor
- a spot where the block cannot survive is skipped

A decorate op never leans on its own placements. The first version did, and
barrels chained out from the wall into the room. The result now reports
what each decorate op placed, and says why when it placed nothing.

*Tested in game,* building a room and decorating it in the same call:
- ceiling lanterns 3 apart came out as a clean grid with `hanging=true`
- south-wall torches became `wall_torch[facing=south]`, 4 apart
- barrels on floor_edge face out of their walls, and none since the fix
  stand loose in the room
- carpets went down at their chance
- an oak sign became `oak_wall_sign` facing out
- lanterns on a wall placed 0, correctly (a lantern cannot hang on a wall),
  with the message saying so

The `facing` filter is about which way a face looks, so the inside of the
west wall also counts as "east": the tool description says to use a strip
of air outside the wall for a facade.

After the `Spec` refactor, §2.33's whole regression test was rerun and
gave identical numbers.

**Not verified:** a real Jarvis doing any of this through the bridge, and
whether the passes guidance makes its builds better. The bridge must be
restarted to load the new prompt and allowlist (`analyze_build` added).

---

### 2.35 Fake players (`/player`)

*Asked for 2026-11-01,* after it turned out that "the Theobald bot" (Carpet
PVP) is Carpet's fake players with fixed combat mechanics and no fighting
brain. The user wanted fake players themselves, rebuilt for 26.2. This is
Carpet's `/player` command written fresh for Forge, in `fakeplayer/`.

**Command** (operators only):
- `/player`: lists them. `/player NAME`: what one is doing.
- `/player NAME spawn [at POS [facing ROT [in DIM [in MODE]]]]`, or
  `spawn in MODE`. With no game mode given it joins like a new player does:
  its saved mode, else the server default. Saved data (inventory, health)
  loads if the name has played before, but it always appears where it was
  asked to.
- `/player NAME kill` and `/player NAME shadow` (a real player is kicked
  and a fake one takes their place; not allowed for a single-player host).
- `attack | use | jump | drop | dropStack | swapHands`, each
  `[once | continuous | interval N]`, plus `attack charged`.
- `stop`, `move [forward|backward|left|right]`,
  `sneak/unsneak/sprint/unsprint`, `hotbar 1-9`,
  `mount [anything]`, `dismount`.
- `look north|...|down`, `look at POS`, `look ROT`, `look upon ENTITY`,
  `turn left|right|back|ROT`.

**How it works.** The pieces:
- `FakePlayer` is a `ServerPlayer`.
- `FakeConnection` is a `Connection` with an unconnected netty
  `EmbeddedChannel`. Forge keeps networking state on channel attributes, so
  the channel can't be null; an access transformer opens `Connection.channel`.
- No packet is written. Each is handed to the player, then reported as sent,
  so vanilla's follow-ups (closing after a kick message) still run.
- Every click goes through the server's own packet handlers
  (`handleAttack`, `handleAnimate`, `handlePlayerAction`, `handlePlayerInput`,
  `handlePlayerCommand`, `handleSetCarriedItem`) or the same calls they make.
  So reach, cooldown, crits, sweeps, shields and sprint knockback are the real
  rules.
- The crosshair is the client's `pick` ported.
- Attacking an entity sends an attack and then a swing, like a client, and the
  swing resets the cooldown.
- Movement input copies the client's `applyInput`: 0.98 scaling,
  the item-use and sneak slowdowns, and square-corner diagonals.
- Sprinting copies the client's rules. Letting go of forward (a w-tap) or
  hitting a wall ends a sprint; letting go of sprint does not.
- Holding sprint re-sprints on the next tick, as it does for a real player.

Three things a client would do are done by the fake player:
- **It moves itself.** `isClientAuthoritative()` is false, so the server
  runs its physics, which also gives it fall damage. Its `tick()` calls
  `doTick()`, because a real player's is driven by its connection.
- **It confirms teleports** as soon as one is sent. Otherwise
  `awaitingPositionFromClient` would stay set and block every later
  use-on-block.
- **It takes its own knockback.** `Player.attack` sends the push to the
  victim's client and then resets the server's copy of its motion. The fake
  player keeps the motion packet sent to itself and applies it next tick.
  Without this, players could never knock it back (Carpet's old bug).

**Rules from Carpet:**
- `attack continuous` mines but doesn't repeat hits.
- `use` is tried before `attack` each tick.
- `use once` releases at once, so a bow needs `use continuous` and then `stop`.
- `jump once` jumps only from the ground.

**Changes from Carpet:**
- `attack charged` is new. It hits only when the cooldown is full and an
  entity is under the crosshair.
- `look upon` keeps tracking its target until another look or turn. It aims
  at the target's centre, level with its own eyes where it can.
- A fake player that dies leaves the game, as in Carpet, since there is no
  respawn screen. It is saved healed and fed, so the next spawn under that
  name isn't dead.
- Disconnects land a tick later, like a real client's. Vanilla's shutdown
  kicks everyone in an index loop over the player list, and an instant
  removal skipped every other fake player.
- Names are looked up online for skins. On an offline-mode server the UUID
  is still the offline one. A failed lookup only costs the skin; authlib logs
  a warning stack trace when the session server times out.

*Tested headlessly* (`ringtest` world, console commands):
- spawn and list worked
- dropped 10 blocks: landed at y=101 with 13 health
- `move forward` and `sprint` both moved it, sprint faster
- one full-charge diamond-sword hit from Bot2: Bot1 went 20 → 13 and was
  knocked 2 blocks back
- `look upon` + `move forward` + `attack charged` chased Bot1 down and
  killed it ("Bot1 was slain by Bot2"); Bot1 left the game
- mined dirt by hand with `attack continuous`
- placed cobblestone on a block face with `use`, before and after a `/tp`
- ate bread with `use continuous`: food 0 → 10
- `/kick`, `/kill` and `/player kill` all removed the player
- respawned Bot1 had full health
- shutdown with fake players online: no errors

**Not verified:**
- anything seen from a real client: skins, animations, whether rotation and
  movement look smooth to a watching player
- `shadow`, which needs a real player
- mounts, shields, bows and spears in fake hands
- sleeping: fake players count toward the sleep percentage, as in Carpet

**PvP fighting brain** (2026-11-01, "BUILD IT!"): `fakeplayer/FightBrain`.

```
/player NAME fight TARGET [easy|normal|hard]    one entity, until it dies (default normal)
/player NAME fight nearest [easy|normal|hard]   nearest survival/adventure player in 32, then the next
/player NAME fight stop                         (plain /player NAME stop also ends it)
```

The brain ticks before the `ActionPack` and only presses its keys: look,
move, strafe, sprint, jump, use and attack. So every hit, crit, block and bite
goes through the same server handlers as before. `ActionPack` gained `stop`,
`isRunning`, `crosshairEntity` and `forward`.

What it does:
- **Aim.** It turns at most so many degrees a tick toward where it saw the
  target, with a reaction delay; the target's position is that many ticks
  old. Its aim error wanders slowly rather than jittering. It swings only when
  the target is under its crosshair (easy also swings wildly sometimes).
- **Spacing.** It sprints in and holds a centre distance: 2.3 on easy, 2.7 on
  normal, 2.9 on hard. Normal and hard back off when closer than spacing −1.
  It strafes inside 6 blocks, switching every 8–28 ticks on hard, 20–50 on
  normal, and at once on hitting a wall. It hops 1-block obstacles and swims
  up in water or lava.
- **Hits.** It waits for its charge: 1.0 on hard, 0.9–1.0 on normal,
  0.55–1.0 on easy. A sprinting full-charge hit gets the extra knockback,
  followed by a w-tap (forward released 1–2 ticks on hard, 3 on normal).
- **Crits.** Inside reach, when the charge is ≤7 ticks from full, it may plan
  a crit: stop sprinting, jump, and hit while falling at ≥0.95 charge. These
  are vanilla's crit rules: fallDistance > 0, not on the ground, not
  sprinting. If it lands without a chance, it goes back to normal hits.
- **Jump reset.** Hard only: it jumps on the tick it is hit, 70% of the time.
- **Shield.** It needs a shield (`BLOCKS_ATTACKS`) in the off hand. It raises
  it when the target is within 4 blocks, facing it, charged (if a player) and
  not holding an axe, for longer than its reaction time, while its own charge
  is not near ready. It drops the shield to swing.
- **Eating.** It eats an (enchanted) golden apple at health ≤10 on hard, ≤8 on
  normal, ≤4 on easy, backing off while it eats, with a 60-tick cooldown. It
  eats other food at hunger ≤6 if the target is more than 6 blocks away.
- **Weapon.** The best damage × attack speed in the hotbar, re-checked every
  10 ticks; normal and hard switch to an axe against a raised shield. Food
  and shields never count as weapons.

*Tested headlessly.* The test ran from a copy of the project in the scratchpad
(its own build dir and world, flat, port 25599), because the user's dev client
was running. The copy had extra FIGHTLOG logging that is not in the real source.
- H1 hard vs E1 easy, bare swords: H won in 4 swings.
- H2 hard vs N2 normal: H won in 4 swings.
- H3 hard vs N3 normal, iron armour + shield + 2 golden apples: H won in 20
  swings (4 crits, 12 sprint hits, 17 shield raises). N3 ate at 3 HP and
  blocked one hit.
- N4 normal vs E4 easy: N won.
- H5 vs H6, both hard, full kit: H5 won after 26 swings (2 crits). Both ate,
  both blocked.
- `fight nearest hard` against two bots: it killed Prey2, retargeted and
  killed Prey1, then went idle ("fighting nobody yet").
- No missed swings were logged on hard. No errors.

*Not verified:* how it looks to a watching client, fighting a real player,
mobs as targets, and terrain other than flat ground (it has no pathfinding;
it walks straight at the target).

---

### 2.36 Jarvis builds with depth: `start_build` and the depth check

**Why.** The user found Jarvis's builds flat ("very 1D"). The skeleton was fine;
the detail was missing. In the 2026-11-01 timber-house session, all the depth
came from three corrections by the user ("add more 3d depth", "the logs on the
outside should protrude out by a block", "the top 2 floors... too bland"). Each
time Jarvis fixed only what was named. Its own screenshot reviews never caught
flatness, and the house was also built 5 blocks above the ground. The prompt
already said "set wall panels one block back", so more prompt text was not the
fix. Jarvis needed a way to measure flatness itself.

**`start_build`** (creativejarvis, in `JarvisBuild`) returns
`src/main/resources/hillysilly_jarvis/build_guide.md`, read fresh on every
call:
- the passes, with a check step after detailing
- scale
- depth rules: posts and beams stick out 1, a base course, recessed glass, no
  flat stretch over 4×4, with a plan and an elevation of one wall bay
- windows and doors, with at least two window treatments as stamps
- roofs: overhang, soffit, gable detail, no plain slope over about 10 blocks
- texture, surroundings, interior
- block-name pitfalls: `iron_chain`, `short_grass`

The bridge prompt's long building section shrank to a few lines: call
`start_build` first, follow it, and don't call a build finished while flat
patches remain. So ordinary chat no longer carries the guide. To change how
Jarvis builds, edit the `.md` file and rebuild.

**`analyze_build` now also reports**, in `BuildAnalysis` (still
Minecraft-free):
- **Depth per side.** It looks at the build straight on and finds the first
  surface in each column and row. It gives the main plane and how much of the
  surface is 1, 2, 3 or 4+ out or back; 4+ back is roof slopes and deep
  recesses. If under 10% of the wall stands out from the main plane, it says
  the side "will look flat". The wall share excludes the 4+ back surfaces, so
  a big roof doesn't skew it.
- **Flat patches.** Up to 4 per side: the largest rectangles of one plane with
  no door or window, at least 20 blocks and at least 4 each way. Each comes
  with corners and its main material. Rectangles 3 wide (chimneys, single
  beams) are deliberately not counted.
- **Ground.** What share of the footprint rests on the ground. If none of it
  does, it gives the gap and the lowest block.
- **Door drops.** Any outside door with more than a 1-block drop in front of
  it.

Natural blocks are looked past: dirt and sand tags, base stone, snow, ice,
gravel, clay, calcite, `*_ore`, and non-persistent leaves. So the land in the
box isn't scored as a wall. A new optional `Cells.natural`/`Cells.block` pair
feeds this; tests that don't give it still work.

*Tested standalone* (plain `javac` on `BuildAnalysis` plus a harness fed a dump
of real blocks; the region files were copied from the save and parsed in
Python):
- **The user's finished timber house** (`New World (2)`, around
  -13 72 -614): analysed in 0.6 s.
  - East and north sides: no flat patches.
  - West and south: one 6×4 spruce-plank panel each on the upper floor,
    plausibly the bland upper floors the user complained about.
  - 38% of the footprint on the ground; no door drops.
- **A plain 14×12 plank box:** every side flagged "will look flat", with
  12×7 and 14×4 flat patches.
- **The same box lifted 5:** "no part of the build rests on the ground… 5
  block(s) of air" and "a 6-block drop" at the door.
- **The whole mod** compiles with `javac` against the dev classpath.

**Not verified** (the dev client was running, so no gradle build):
- `start_build` loading its guide in game
- `natural()` on real block states
- whether Opus now details without being asked. That needs a real build after
  the bridge restarts.

**Floating blocks.** At the user's request the bridge prompt also says: at the
end, double check for floating blocks. Anything meant to rest on something
must be supported; only things meant to hang or overhang may float.
`analyze_build` doesn't detect stray floating blocks yet. That was offered,
not built.

**`save_structure`** (creativejarvis, in `JarvisBuild.saveStructure`) saves a
box as a vanilla structure template, exactly like a structure block's SAVE:
`StructureTemplateManager.getOrCreate`, then `fillFromWorld`, then `save`.
- **Where:** `<world>/generated/jarvis/structure/<owner>/<name>.nbt`, as id
  `jarvis:<owner lowercased>/<name>`. Keying by owner keeps the network rule
  for files: one Jarvis can't overwrite another player's saves.
- **Using it:** `/place template jarvis:dev/house x y z`, a structure block,
  or copy the file into `data/<ns>/structure/` for worldgen.
- **Options:** `include_entities`, and `skip_air` (adds air to the ignore
  list, so placing the template doesn't clear what's there).
- **Limits:** at most 160 a side, within 128 blocks, loaded chunks only (through
  `JarvisSenses.box`, which now takes a longest side). Names are
  `[a-z0-9_]{1,32}`.
- **Why the prompt bans structure blocks.** Before the tool was live, Jarvis
  "saved" the user's bunker (about x -120..-57, y 44..79, z -400..-293 in
  `New World (2)`) as `minecraft:bunker_1..6`. It placed structure blocks
  and powered them with redstone through `run_command`. A redstone-triggered
  SAVE calls `saveStructure(false)`, which keeps the template in memory only,
  so no file was written and it is lost when the game closes. Jarvis then
  told the user the old folder name, `generated/minecraft/structures`; in
  26.2 it is `structure`. The prompt now says to always use `save_structure`
  in one piece and never structure blocks.
- **Status:** it compiles against the dev classpath. Not yet run in game.
- **Isolating before saving.** At the user's request the bridge prompt has a
  SAVING A STRUCTURE section:
  - Before saving, clear the land out of the box: build with a box of air,
    with `replace` set to the terrain block ids.
  - Trees are cleared only with a small box around each one, because the
    build's own frame logs and flower-box leaves share those ids.
  - Design dirt, paths and flowers stay, and so does the foundation.
  - Check with `get_blocks` or a screenshot, then save with a tight box.
  - Afterwards, ask the player whether to put the land back with `undo_build`.
    Undo keeps only 8 steps, so a long isolation can't all be undone.

---

## 3. Bugs found and fixed

**Classes wiped by VS Code; game crashed on exit (2026-11-01).**
- **Symptom:** `NoClassDefFoundError: com/hillysilly/hillysillymod/hub/HubNetworks`
  from `CombatDrone.stowAll` on server stop, the same as the 2026-10-31 crash.
  `build/sourceSets/main` held 0 classes, every class dir with mtime 21:11:52.
- **Cause:** VS Code's Java extension (JDT). ForgeGradle's eclipse model gives
  it `build/sourceSets/main` as its output folder, the folder the game runs
  from. Source edits set off a full JDT rebuild. That scrubs the folder, then
  dies in Forge's `eventbus-validator` annotation processor, which needs javac
  (`IllegalArgumentException` at `Trees.instance`; see the JDT `.log`,
  21:11:53). The game is left with no classes.
- **Fix:** `build.gradle` now remaps the eclipse source and default outputs to
  `bin/...` in an `afterEvaluate` `whenMerged`. Checked with
  `gradlew eclipseClasspath` in a copy: output is `bin/sourceSets/main`. Then
  a plain `gradlew classes` restored 388 classes / 684 data / 1455 assets.
- **Still to do:** VS Code needs "Java: Reload Projects" (or a clean of the
  language-server workspace) before it uses the new folder.

Kept because the patterns repeat.

| bug | how it showed | cause |
| --- | --- | --- |
| **Client crash on launch** | `runClient` failed; headless server always passed | `@OnlyIn` on mod classes is forbidden in this Forge — it throws when the class is read, which only ever happens on a client |
| **Tortoise took damage from anywhere** | the shell blocked nothing | the belly box ran from the feet up *and* inflated outward, so anyone standing on the ground within 3.25 blocks was "underneath". Slack had to be an **inset** |
| **Mobs swam sideways** | dragons and eels rotated wrongly when attacking | `state.yRot` is **already** head-relative-to-body; subtracting `bodyRot` again applied an absolute yaw twice. Four of five models had it |
| **Dragon's head assembly** | head looked wrong | jaw floated a pixel below the snout; horns grew out of the neck join; frills half buried in the shoulders; head rode the body's top edge |
| **Eel's jaw floated ahead of its face** | caught before shipping | same mistake as the dragon's, hung off the head's front face instead of under it |
| **Water balls stalled underwater** | attack barely existed | `applyInertia()` is private and hardcodes 0.8 drag in water. Fixed by restoring launch speed each tick while submerged |
| **`minecraft:chain` / `minecraft:scute`** | data pack failed at load | both renamed in this version (`iron_chain`, `turtle_scute`) |
| **Vanilla override read-back crashed** | mod loading failed every launch | `Item.components()` is not bound during common setup; moved to server start |
| **UV overflow** | garbled texture, no error | a box unwraps to `2 × (depth + width)`; the merfolk's fluke and the typhoon's widest band both ran past the sheet |
| **Reeled trident came back blunt** (avoided) | — | `remove()` on a component the *item* defines records "has none" rather than reverting; must `set()` the prototype's value back |
| **Dragon head had no hitbox** | front of the animal could not be hit | the head hung 1.56 blocks in front of a box only 0.8 wide. Box widened to 2.2 and the model set back inside it |
| **Tortoise hit from too far, in every direction** | felt unfair | melee range is the mob's *own* bounding box inflated by the reach, so a 5-wide animal reached 3.3 blocks all round. Now a head-sized box out front: 2.78 blocks, forward only |
| **Tortoise too hard to damage** | had to stand almost exactly under it | the box rule allowed only 1.5 blocks from centre. Replaced with a 35-degree cone off the plastron: 2.67 blocks, i.e. anywhere under the shell |
| **Water ball launched people** | every hit became a long fall | `PUSH` 1.15 / `LIFT` 0.45 were about double what the fight wanted. Now 0.55 / 0.18 - see §2.17 |
| **Shark UV overflow** | caught before shipping | pectorals and caudal fin both ran off a 64x64 sheet; each part now has its own row on a 64x96 one |
| **Animation flags read a server-only target** | three mobs never played an animation they had code for | `getTarget()` is not replicated; a renderer asking a *client* entity always hears "none". Sea dragon jaw, shark frenzy and crab claws were all dead. Now synched — see §2.18 |
| **Anglerfish lure raked backwards** | caught before shipping | rotating a part that points up (-Y) by a *negative* xRot swings it towards +Z, which is behind the fish. The bulb has to hang in front of the mouth, so the sign flips |
| **Anglerfish was a black rectangle** | no visible form at all, a face floating on a void | the hide's brightness never left 0.15-0.45, the bottom half of the ramp. On the darkest palette in the mod that is shadow to base and nothing else. **A ramp is only useful if the texture actually uses it**, and nothing in the code says whether it does |
| **Shark sounded like a dolphin** | chirping, in an ambush predator | it borrowed `DOLPHIN_*`. Now silent when idle - a shark announces itself not at all, which suits the animal - and the guardian's for hurt and death |
| **Shark looked wrong** | fins nearly as large as the fish | proportion, not art: an 8x9 near-square body carrying an 8-tall dorsal, a 16-tall fluke and 9-long pectorals a side, a 21-block span on a body six wide. Now 6x9 with a 6-tall dorsal, an 11-tall fluke and 6-long pectorals raked back |
| **Hermit crab shell pose unreadable to the checker** | caught before shipping | the pose used a named constant, and `modelview.py` only parses numeric literals — it silently reported the shell at the origin. Poses now carry literals with the constant named in a comment |
| **Mod died in its own constructor** | `ExceptionInInitializerError` naming neither field | `PLACED` was declared *below* `ENTRIES`, and `registerAll()` fills the first while building the second, so the list was still null on the first placed weapon. **Static fields initialise in source order**, and a `DeferredRegister` holder is nothing but static fields |
| **Block model six units out of bounds** | caught before shipping | the staff's top cap landed at y 34 against a limit of 32, because the two ends' offsets were sign-flipped by hand. Now offset signed from the end and sorted into a box, so a mirrored shape cannot disagree with itself |
| **Both caps in one block passed through each other** | caught before shipping | the inventory model reused the full-size flourish twice — fourteen units each into a sixteen-unit block. Scaled to 42% |
| **Ore trident was a bright head on a black stick** | only on the dark ores; drowned mithril looked fine | two causes, and the second is the general one. The model sheet was normalised against its own 102-227 range rather than the sprite's 55-255, and more importantly **a palette's three colours are not evenly spaced in brightness** - abyssal aquamarine is shadow 5, base 29, highlight 215, so half its ramp is nearly black. Fine for a 16px sprite where the dark end is crevices; wrong for a handle, which sits mid-ramp by rights. `recolor_matched` places by luminance and bisects the ramp for it |
| **A recoloured sprite came out black** | the eel rod was a dark stick with one bright line | `recolor_all` normalises against the source's own extremes, and five sixths of vanilla's rod sits in the bottom third of the luminance range. Same failure on the hearts, where two of three colours are twenty levels apart. `recolor_terrain` in both cases — **the choice of recolour is about the source's contrast, not about whether it is terrain** |
| **The eel rod did nothing until you put it away** | no damage at all while something was hooked, then damage once the rod was stowed | the effect's damage used `duration % interval == 0`, and the rod refreshed the effect every 15 ticks with a 70-tick duration - so the remaining duration walked 70 to 56 forever and never hit a multiple. **A refreshed effect never ages**, so anything paced off its remaining duration stops happening exactly when the source is most active. Paced off the victim's `tickCount` instead |
| **Every boomerang recipe failed to load** | 12 recipes silently absent; the items existed and could not be made | the shaped-recipe key was written once for all eight tool kinds and always declared `#` for the stick. A boomerang has no stick, and a key naming a symbol the pattern never uses is a **load error**, not a harmless extra. Keys are now derived from the pattern's own characters. Caught by `runGameTestServer`, which is exactly the class of thing it can still catch |
| **The scythe read as a walking cane** | caught before shipping | the blade was swept at the same width as the snath it sits on, so the two read as one bent rod rather than a handle and a blade. **A silhouette needs a change of width to become two objects**, and nothing in the code says how wide a thing is next to what it is attached to |
| **The boomerang read as a checkmark, then as a triangle** | caught before shipping | two straight arms meeting at a right angle is a chevron; thickening them to fix it closed the gap between them and made it a filled wedge. What works is bowing both arms *outwards* and mirroring them about the diagonal the sprite is held on, so neither arm can read as the other one's handle |
| **The bolt icon was a blob** | caught before shipping | drawn as a distance field down a polyline, which rounds every corner; a bolt is nothing but corners. Hand-drawn as a pixel mask instead |
| **The scythe was a breaking wave** | looked right alone, wrong against a reference | the blade arced back over the snath and down towards the grip, at nearly three pixels of radius. A blade goes *away* from the hand and hooks down on the far side, so the concave face is the one towards the handle - which is where a cutting edge is - and it is 1.5 falling to a point, an axe head's weight of line. **A sprite that survives being looked at on its own has still never been compared with one drawn by somebody who had done it before** |
| **The scythe's tail stepped in and out by a pixel** | a wobbling ribbon rather than a blade | two causes. A `_sweep` narrows evenly along its length and a blade does not, so one sweep was a single pixel wide before it had finished turning; it is a hook and a point now. And a disc swept along a *drifting* centre line crosses pixel boundaries at its own pace - **held on a half pixel it covers exactly two columns and nothing else**, which is the whole fix and is invisible in the code either way |
| **The boomerang was a talon** | every fix made a different animal's claw | it was two arms meeting at an elbow, so every attempt fixed the *corner*. The reference has no corner: one circular arc, 161 degrees, which cannot break at a join because there is none. But the curve was never what was wrong - rendered with and without, **what tells a crescent from a claw is the binding at the bend**, not its curvature. An even crescent of one colour has nothing in it to fix the eye |
| **Turning the boomerang onto the tool diagonal made it a corner bracket** | caught while placing it | an arc of 161 degrees has an extreme on every side of itself, so at 45 degrees those land on the sprite's own axes and the shape hugs two edges. 25 is as far as it leans before the top arm flattens onto the top edge. The diagonal rule exists because a tool drawn the other way round becomes the player's forearm, and a shape symmetric about its own axis cannot be the wrong way round |
| **Half the ores' painted grips were the wrong brown** | an olive snath beside five maroon-handled tools | `_handle_palette` read its colours once off an iron sword and cached them for the run. Five of the six tool templates do share that olive; **netherite alone is a dark maroon**, Mojang having redrawn the grip for it, and seven of fourteen ores are netherite-templated. Cached per template now. The mask still comes from the three materials that agree - that is how a handle is *found* - and only the colours come from the ore's own template. Invisible one sprite at a time and obvious in a row of one ore's whole set |
| **No material could have armour without tools** | `tool.enabled: false` was rejected outright | the three weapon classes defaulted to *flatly* true rather than to `tool.enabled`, so the contradiction check fired on defaults nobody had written. Latent since §2.20 and impossible to hit until a material wanted armour and no tools - the turtle set was the first. **A default that ignores the switch above it turns an option into an error** |
| **Ore-less materials named an ore block in the language file** | nothing visible; an unused key | `emit_lang` wrote `<name>_ore` unconditionally while every line beside it was guarded. Harmless - a key nothing asks for translates nothing - and wrong in the way that stops a lang file being a list of what the mod contains. Starsteel had carried it since it shipped |
| **The ore trident wore the missing texture, always** | looked like the recolour being wrong | a special model's `texture` is a **file path**, not a logical id - vanilla's own constant is `textures/entity/trident/trident.png`, prefix and extension and all. Every other texture field in this generator names something a loader expands, so the short form was written here too and resolved to nothing. **Two conventions that look identical and differ in what expands them**, and the vanilla constant settles it |
| **A glued piece never finished on the stand** | it sat there past its deadline; breaking the stand gave back a piece that said the glue had set | the stands with something setting were held in a set kept up to date by join/leave events, and a stand that left it without a matching join was gone from it for ever - `onTrackingEnd` fires in more cases than chunk unload. Replaced with a type-indexed sweep once a second. **Bookkeeping that can silently lose an entry is worse than the scan it was avoiding** |
| **A 3D boomerang would have looked exactly like the sprite** | caught while building it | `ThrownItemRenderer.submit` calls `mulPose(camera.orientation)` before drawing, so it turns whatever it is given to face the viewer. A flat sprite has to be billboarded and a model must not be, so the model and the billboard had to change together or neither was worth doing |
| **The boomerang's flight stuttered instead of arcing** | visible on every throw | the steering ran server-side only, so the client dead-reckoned a straight line and was corrected by every position packet. §2.18 again: it runs on both sides now, with the one thing the client cannot derive - *when* it turns - as a synched flag |
| **The boomerang orbited the player instead of being caught** | it came back, went past, turned, and did it again | the catch radius was 1.5 against a speed of 1.05 - barely one tick of travel - so a boomerang slightly off-centre stepped from one side of the player to the other without ever being inside it. Compounded by a heading that blended towards the player each tick, which circles rather than converges. **A catch radius has to be wider than one tick of travel**; it is derived from the speed now |
| **The boomerang drifted upwards over a flight** | worse the longer the throw | two causes feeding each other. The homeward blend ran against the current velocity, so any vertical component picked up from a block graze or the old face-normal push was turned rather than removed; and it homed on the owner's *eye*, so a throw aimed down spent its return leg climbing. Straight legs and a chest-height target, and nothing touches the velocity on a block hit |
| **Bouncing off a wall made the boomerang grind along it** | — | `onHitBlock` scaled the velocity by -0.5 to step off the face, and `tick` rebuilds the velocity from a normalised heading, so the half was discarded and only the reversal survived - at full speed, away from the owner if it was already homeward. A push along the face normal survives the normalise because it is a direction and not a scaling |
| **The scythe was a bent pipe** | fine square-on, obviously wrong in a hand | the blade was drawn with `_sweep`, which puts the same width all the way along its spine - so it came out exactly as wide as the snath, nine rows of straight two-pixel bar off a small hook. **The first draft's fault, reintroduced**: fixed once in the curve and walked back into in the taper. `_sweep` cannot draw a blade at all; `_blade` fills the region between two arcs, so the width follows from the shape. Also the first sprite here checked in the pose `item/handheld` actually holds, which is the view that caught it |
| **Acid glue existed and could not be found** | registered, craftable, textured - and not in the creative tab | the tab named its one-off items one at a time as well as registering them one at a time, so there were two lists of the same five items and only one got the new entry. **Two lists of the same thing is one list too many**: they register through a single call that adds to the tab now, so the omission cannot recur. Found by playing it, and unreachable by every check that had passed |
| **The third shelling stage read as holes in the armour** | two light-blue blobs on a green field | the coverage mask was ranked on noise alone, and noise knows nothing about the armour it is masking - so the quarter left bare clumped onto the helmet's face and the centre of the chest, which are the brightest pixels Mojang drew. The leftover was the *highlights*, and it included the single brightest pixel in the layer. Ranked on brightness as well now, so the shell covers what stands out and the last mithril showing is in the shade. **A mask derived from noise alone does not know what it is masking** |
| **The last shelling stage looked exactly like the finished armour** | caught before shipping | the stage masks ran to full coverage, so three shells and bonded armour were the same picture. That promises the ritual is over before the glue has gone on and makes the five-minute wait invisible. Coverage is a quarter, a half and three quarters now, and the glue closes the seams |
| **All three painted grips were a shade light** | only visible beside the ore's own axe | the rim light lifts anything with open air above it, and nearly every pixel of a two-wide stroke qualifies, so a narrow grip lands near the top of its ramp. The same cause as the trident's handle (§2.3), from the other side. Measured rather than argued: vanilla's own sword handle averages 0.43 of the ramp its palette is taken from, the painted ones 0.48-0.54, so `paint` drops a grip pixel by the difference - **grips only, since the metal has no vanilla version to disagree with** |
| **The electrocuted hearts never drew** | no yellow hearts, ever; the client log said `Expected layer hillysillymod:electrocuted_hearts was not found in stack minecraft:vanilla_root` | `addAbove(HEALTH_BAR, LAYER, layer)` takes the *new* name first, so Forge went looking for our own layer to place the health bar against. The hearts also sit in the `hotbar` sub-stack, which the two-name overload never searches. Fixed 2026-10-03 with the four-argument form naming `HOTBAR_AND_DECOS`. **A HUD layer that fails to insert only logs a warning**, so after adding one, check `latest.log` for `Expected layer` |

---

## 4. Tooling built along the way

- **`shapes._blade`** — the region between two arcs, converging to a point.
  The second drawing primitive in the module and the answer to a fault
  `_sweep` could not be tuned out of: see §2.20. Anything with an edge wants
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

---

## 5. What is verified, and what is not

Every change has been run through: generator clean, `gradlew build` clean, and a
headless `runGameTestServer` confirming registration, data-pack load and recipe
counts. Textures have been rendered and looked at before shipping. Model
geometry has been measured.

**What that cannot reach:** a headless server has no renderer and no player. So
the following remain unexercised in play — every model in motion, every set
bonus firing, both harpoons attaching and reeling, the tortoise's belly rule, the
typhoon's gale and orbit, the eel's arc, the dragon's size roll, and every
tooltip. The `@OnlyIn` crash is proof of how wide that gap is: every server check
passed while the client was broken.

The newest work sits almost entirely inside that gap and is worth naming, since
none of it can be checked by anything already run: the twelve-block placed
staff and its four models, the flourished caps, the fog and its blend, the
anglerfish's lure light, the action-bar refusal, both effect icons, **the 3D
tridents** in the hand and in flight, and above all **the electrocuted
hearts** - a hand-copy of vanilla's heart layout drawn over vanilla's own,
where being one pixel out reads as a glitch and nothing headless can say
whether it is.

The three new weapon classes land here too, and unevenly. Their numbers are
arithmetic and their tags, recipes and smithing chains are all things a data
pack load will refuse if they are wrong - so the loading half is genuinely
checked. What is not is everything that happens after: whether a dagger at 2.0
swings a second actually feels like a dagger rather than a fast sword, whether
the scythe's reach reads as anything at all given it has none, and the entire
boomerang - the arc, the turn, the catch, the spin, whether piercing a line of
mobs is as good as it sounds, and whether the thing comes home to a player who
has kept running. Nothing headless can answer any of it.

**The client has now been run, on the ritual, and it found in minutes what
none of the checks below could.** This is the first entry in this file written
after playing something rather than before, and it went exactly as §5 has been
predicting: two faults, neither reachable by anything headless, both obvious the
moment a person looked. Acid glue was registered, craftable, textured, modelled
and **absent from the creative tab**, because the tab named its one-off items by
hand and nothing checked that list against the registrations. And the third
shelling stage left its bare mithril on the armour's brightest pixels, so it
read as a hole in the texture - a defect with no expression in any file, only in
the rendered result.

Both are fixed, and both fixes were to the *class* rather than the instance: the
one-off items now register through one call that also adds them to the tab, so
forgetting is no longer possible, and the mask is ranked on brightness as well
as noise. What is worth recording is the ratio. Every automated gate passed on
this feature - generator, build, gametest, asset references, language keys,
startup contract - and the first five minutes of play produced two bugs.

**The rest of the ritual is still almost entirely in this gap.** What is
genuinely checked is real but thin: the generator is clean,
the build is clean, the data pack loads, the recipe count went up by the two
recipes it should have, every equipment asset's texture reference resolves,
every language key the two Java classes ask for exists in the generated file,
and both halves of the runtime contract print at startup - the config found its
index and every item id in it resolved. That last one matters, because a
missing id turns the ritual off with nothing but a log line.

What none of that touches is the entire feature. Nobody has clicked an armour
stand. Not one of the three part-shelled looks has been seen on a stand, and
they are the only reason the equipment-asset trick was worth doing. The
interception has never had to share a stand with vanilla's own behaviour, which
is the part most likely to be wrong, since the rules about which clicks to take
were reasoned out from vanilla's source rather than tried. The five minutes have never elapsed. The
tooltip's clock has never been read. Whether a piece survives a chunk unload
mid-cure, whether it survives a relog, whether the stand's equipment actually
re-syncs when the component is rewritten - all of that is a `runClient` away
and unknowable until then.

The eel rod is the argument for closing this gap rather than living with it.
Every check in this list passed on it - generator clean, build clean, gametest
green, every reference resolving - while the feature did nothing whatsoever in
play.

`gradlew runClient` is the only thing that closes it.

---

## 6. Future plans

### 6.1 Sea-floor decoration — starfish, clams, anemones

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
   of this** (§2.10) — a plain block, registered from JSON, with no Java. What it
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

### 6.2 Carried over from earlier work

- **Run the client and actually play it.** Everything in §5 is waiting on this.
  It is the single highest-value next step.
- **Armour synergies for the weapon classes.** The reason the three were built.
  `hillysillymod:scythes`, `daggers` and `boomerangs` (§2.8b) already exist and
  hold every ore's version of each, so the question "is this a scythe?" is
  answerable without matching on item ids. What is missing is the ability that
  asks it: a `worn` ability with a weapon-class condition, so that a set can say
  *while you are holding a dagger* and mean it. That is one catalog entry and one
  factory, which is the shape the ability framework was built for - and the
  dagger in particular needs it, since its dps is deliberately a sword's and the
  synergy is what makes picking it a decision rather than a preference.
- **Abilities on special weapons.** `AbilityEvents` indexes ore gear only.
  Wiring the catalog to `weapondefs` is roughly twenty lines and would allow, say,
  an Anchor that staggers what it hits.
- **Enderite's trident.** Removed when the ocean line took over tridents; the
  item type can come back with one line if wanted. Note the items already lost
  from the existing save cannot be recovered.

### 6.3 Ideas not yet started

- **A procedurally animated spider mob** (user's TODO, 2026-11-01). Make a mob
  like https://github.com/TheCymaera/minecraft-spider ("maybe try and make a
  mob like this"). That project is a Paper plugin: a big spider whose legs are
  each solved with inverse kinematics and step to footholds on the real
  terrain, built from block displays. Not looked into yet. A Forge version
  would probably be an entity with a client-side IK leg renderer, and server
  logic that picks footholds for climbing walls and ceilings.
- **Ore hardness and XP overrides** — currently impossible from data. Both
  live in block code, so this needs an access transformer or a mixin. The
  door is already open: there are three AT entries now (§2.3), and the
  question is no longer whether to use one but whether these two are worth
  another.
- **A reason to go to the Deep Sea.** It now has twelve inhabitants and four
  depth bands (§2.14), and no structures, no floor worth mining and nowhere to
  arrive. Population was the easy half and it is done; the bands give
  descending a meaning it did not have, which is half of the other half. What
  is still missing is something to descend *to*. A boss, a ruin, or ore that
  only generates down there would give the dimension a point — and there is now
  a specific candidate: **the placed Jingu Bang has no source** (§2.8). It is
  built to be found standing in the world and pulled out by whoever is worthy,
  and nothing grants Worthiness either. Whatever encounter answers "why go
  down" can answer both at once.
- **Give the Deep Sea a floor.** Its flat generator is one layer of bedrock and
  water to the sky. Sea stone and sea dirt now exist (§2.10) and would make an
  obvious seabed — it is a two-line change to the `layers` list in
  `emit_deep_sea`. Deliberately not done yet: it changes an existing dimension's
  terrain, and only new chunks would get it, so it is worth deciding on purpose
  rather than as a side effect of adding the blocks.

### 6.4 Exploration rings: ores, and bending vanilla to the rings

**Ore rings** are built (§2.30). What is left is assigning rings to the ores.

**How easily vanilla bends to the rings.** Vanilla has no notion of distance
from the origin anywhere in worldgen (`SpawnDistance` exists for that reason),
so every ring hook below is a small piece of Java. Each one is short, though,
and all of them read `Rings.of`.

| what | vanilla's mechanism | how to gate it by ring | effort |
| --- | --- | --- | --- |
| scattered vanilla ores (diamond, gold, lapis, ...) | `data/minecraft/worldgen/placed_feature/ore_*.json` | override each file with `in_rings` added after `in_square`. About 20 files, one per variant (`ore_diamond`, `_large`, `_buried`, `_medium`) | easy: JSON only, since the filter exists |
| large ore veins (the copper and iron ribbons) | `ore_veins_enabled` and the noise router's `vein_*` functions in `noise_settings/overworld` | multiply `vein_toggle` by a `SpawnDistance` spline in an override of the overworld noise settings | medium. The override replaces the whole overworld noise settings file, which is brittle across updates and clashes with other worldgen mods |
| where structures appear | `structure_set` placement (`random_spread`, `concentric_rings`), which never sees position | built (§2.31): `hillysillymod:ring_spread` and `ring_concentric` with `min_ring`. Any other vanilla set is one copied JSON with the type swapped | easy now: JSON only |
| better structures further out | jigsaw pools and templates never see position | loot: a `hillysillymod:in_ring` loot condition plus global loot modifiers (the mod already has `AddItemModifier`), so a ring-6 chest gets ring-6 extras. Layout: a separate structure per tier, each with its own ring-gated set | loot easy. New layouts are content work, not plumbing |
| which mobs spawn | biome `spawners` and `forge:add_spawns`, per biome only | Forge's `LevelEvent.PotentialSpawns` gives the position and the editable weighted list, so mobs can be added or removed by ring. `MobSpawnEvent.PositionCheck` can veto | easy. Covers natural spawns. Spawners and structure-fixed spawns would need the join event |
| mob strength | none | done for hostile mobs' health (§2.29). Damage and armour use the same hook. Speed is never scaled, and passive mobs are left alone | trivial |
| biomes by distance | `multi_noise` climate parameters are density functions | feed `SpawnDistance` into a climate parameter so outer rings lean toward harsher biomes | hard, and it changes how the whole world looks. Only if wanted |

Caveats that apply to all of it:

- **Only new chunks.** Anything already generated keeps its ores and
  structures. Mob health is not affected, since it is applied at spawn.
- **Fixed placements.** Strongholds use `concentric_rings` (the first ring is
  1,280 - 2,816 blocks out), and the End's outer islands start about 1,000
  out. Both sit in rings 0 - 1 whatever is done, so the End only uses the
  rings if a player travels far across it.
- **The Nether counts from its own 0,0** (settled, §1), so a Nether ring is
  2,500 Nether blocks wide, not 2,500 Overworld blocks.
- **Other mods' worldgen** is not gated unless it is overridden the same way.
- **Finish the block-to-mob pattern.** The hermit crab is most of the way there
  behaviourally — a shell sitting on the sand that turns out to be occupied — but
  its shell is modelled rather than placed. Making it an actual block that hatches
  into the mob when disturbed is the §6.1 plan with a mob already written for it.
- **Sounds of its own.** Every mob borrows vanilla sounds (guardian, dolphin,
  turtle, copper bulb). Custom sounds are a resource-pack addition the generator
  could manage.
- **More terrain blocks.** `blockdefs/` has 22 vanilla templates available and
  three definitions using three of them. Sea sandstone, sea gravel or a
  prismarine-grained brick would cost a JSON each.
