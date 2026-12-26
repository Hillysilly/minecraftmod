# Hillysilly Mod

A Minecraft Forge mod where ores are **data, not code**. You describe an ore in a
JSON file; a Python script recolours vanilla textures and writes every resource
the game needs; the mod reads the definitions at startup and registers whatever
it finds. Adding an ore never means touching Java.

Each ore gets an ore block, a deepslate version, a storage block, a drop item, a
raw item, five tools and four armour pieces — plus models, loot tables, recipes,
mining-level tags and world generation. Ask, and it also gets a trident and a
smithing template that upgrades a weaker tier's gear into its own.

```
Projects/
├── agentinstructions/          design and working notes, one directory per feature
├── python_scripts/             the generator
│   ├── oredefs/                ◀── you edit these
│   ├── weapondefs/             ◀── and these, for one-off weapons
│   ├── vanilladefs/            ◀── and these, to retune vanilla's own
│   ├── generate_ore_mod.py     ◀── you run this
│   ├── abilities.json          every ability the mod implements
│   ├── tiers.json              mining tiers past netherite
│   ├── orekit/                 the generator's modules
│   └── ORE_MOD.md              full JSON schema reference
└── minecraftMod/               the mod (Forge 65.1.0, Minecraft 26.2)
```

How each feature is designed, what is tested and what is planned is in
[`agentinstructions/`](agentinstructions/README.md).

## Quick start

Everything runs from `python_scripts/`:

```bash
cd python_scripts
python generate_ore_mod.py          # oredefs/ -> ../minecraftMod
cd ../minecraftMod
gradlew build                       # jar lands in build/libs/
```

To play with it: `gradlew runClient`.

Python 3.9+ with no dependencies — the PNG codec is hand-rolled on `zlib`, so
there is nothing to install.

## Adding an ore

**1. Write a JSON file in `python_scripts/oredefs/`.** Only a name and three
colours are required:

```json
{
  "name": "moonsilver",
  "colors": {
    "highlight": "#e8f4ff",
    "base": "#9ec4e0",
    "shadow": "#4a6b85"
  }
}
```

**2. Run the generator.**

```bash
python generate_ore_mod.py
```

**3. Build.** `gradlew build` in `minecraftMod`.

That is the whole loop. The name drives everything: `moonsilver_ore`,
`deepslate_moonsilver_ore`, `moonsilver_block`, `moonsilver_pickaxe`,
`moonsilver_chestplate`, and so on.

Deleting a JSON and re-running removes everything it generated — the script
tracks what it wrote and cleans up files no longer claimed.

## Sunken Silver — an ore that is meant to be unremarkable

Every ore in this pack until now was an endgame metal, which meant the schema had
never once been asked for something *worse* than vanilla. `sunken_silver` is that
test, and it needed no new fields — just smaller numbers.

It is tarnished, sea-darkened silver: pale and faintly green rather than iron's
warm grey, so the ore, ingot and raw drop are all distinguishable from iron at a
glance in an inventory.

| | sunken silver | vanilla iron |
| --- | --- | --- |
| tool durability | 225 | 250 |
| mining speed | 5.5 | 6.0 |
| attack bonus | +1.5 | +2.0 |
| tool enchantability | 12 | 14 |
| armour multiplier | 13 | 15 |
| armour defence (h/c/l/b) | 2 / 5 / 4 / 2 | 2 / 6 / 5 / 2 |
| armour enchantability | 8 | 9 |

**The mining level stays at iron**, deliberately. Dropping it to stone would lock
the tools out of diamond, gold and redstone, which is not a slight downgrade — it
would move the material into a different tier altogether. The disadvantage is in
what the numbers say, not in what the tool is allowed to touch.

It is a plain ore otherwise: no smithing template, no trident, no abilities. It
generates across the Overworld from y −48 to 72, a little more freely than iron,
since a material that is worse than iron and rarer than iron would have no reason
to exist.

The name is thematic with the ocean line but it is **not** part of that
progression, which starts at diamond and runs through drowned mithril to abyssal
aquamarine.

## The Survey Staff

A blue stick in the creative tab, for checking that ores really generate:

- **Left click** clears a 20×20×20 cube of rock, soil and fluid to air, leaving
  ore blocks floating in place so you can see a vein instead of guessing.
- **Right click** counts every ore in a 100×100×100 cube around you and prints
  the tally in chat, this mod's ores in green. The fastest way to confirm an
  ore's `veins_per_chunk` and height band match its JSON.

It only counts loaded chunks and never forces new ones to generate, so fly
around first, then survey.

## Ores past the Overworld

`worldgen.dimension` is `overworld`, `nether` or `end`. It picks the biome tag,
the blocks the ore may replace, and a sensible default height band — Nether ores
sit in netherrack via `base_stone_nether`, End ores match `end_stone` directly,
since vanilla has no End ore to copy.

An ore's texture background follows its dimension automatically, and
`textures.ore_rock` overrides it. That is what makes an End ore possible at all:
the blob shape comes from a vanilla ore, the surrounding stone from somewhere
else entirely.

```json
"textures": { "ore_template": "diamond", "ore_rock": "end_stone" },
"ore": { "deepslate_variant": false },
"worldgen": { "dimension": "end", "min_y": 0, "max_y": 72 }
```

## Ores that are not mined

`worldgen.naturally_spawns` controls whether an ore generates. Turn it off and
the ore block still exists but never appears in the world.

Going further, `ore.enabled: false` removes the ore block entirely — the material
has no ore, only a recipe. Add an `alloy` block and it becomes craftable:

```json
"ore": { "enabled": false },
"alloy": {
  "ingredients": [
    { "item": "hillysillymod:glimmerite", "count": 4 },
    { "item": "minecraft:amethyst_shard", "count": 1 }
  ],
  "count": 1
}
```

Minecraft has no alloy furnace, so this becomes a shapeless crafting recipe —
the same shape vanilla uses to make a netherite ingot out of scrap and gold.
Ingredients must fit one crafting grid, so nine items total at most.

## Gear you upgrade instead of craft

`smithing` gives an ore netherite's shape: weaker gear goes into a smithing
table with a template and this ore's drop, and comes out upgraded, **keeping
the enchantments it already had**. The crafting recipe goes away, exactly as
vanilla has none for a netherite pickaxe.

```json
"smithing": {
  "base": "voidsteel",
  "template": {
    "block": "minecraft:end_stone",
    "craft": [
      { "item": "minecraft:ender_eye", "count": 1 },
      { "item": "minecraft:end_stone", "count": 4 },
      { "item": "hillysillymod:voidsteel", "count": 4 }
    ]
  }
}
```

`base` is either vanilla gear — `diamond` upgrades a diamond pickaxe — or
another ore in this pack, which is how a pack chains its own materials. The two
halves can differ: `base_tool` and `base_armor` override it separately, and
`"tools": false` leaves the tools craftable while only the armour is smithed.
Enderite upgrades a whole voidsteel set; Emberglass upgrades enderite armour
and leaves its tools alone.

The template is an item of its own, recoloured from a vanilla smithing template
the same way everything else here is. `template.block` sets the block in the
middle of vanilla's duplication recipe — eight diamonds around it and the
template itself — and `template.craft` is the shapeless recipe that makes the
first one, since duplication can only copy a template you already have.

Turning the template off (`"template": { "enabled": false }`) gives upgrades
that need nothing but the gear and the material.

### Tridents

```json
"tool": { "trident": true }
```

A sixth tool, recoloured from vanilla's trident sprite. It is **only ever
obtained by smithing** — vanilla has no trident recipe either — so it requires
`smithing` with a template, and the generator refuses a definition that asks for
one without. The upgrade starts from a plain `minecraft:trident`, or from the
`base_tool` ore's trident when that ore has one, so tridents chain up the tiers
like everything else.

It throws, comes back with Loyalty and calls lightning with Channeling: it joins
`minecraft:enchantable/trident`, `enchantable/durability` and
`breaks_decorated_pots`, the three tags vanilla names its own trident in. Damage
is the ore's `attack_damage_bonus` over a 5.0 baseline, which puts a
diamond-grade ore on vanilla's 8.0 exactly.

One caveat: the 3D trident model's texture is hardcoded in the client renderers,
so a generated trident uses a flat handheld model instead. It is the ore's
colour in the inventory and in hand; a trident in *flight* is still drawn in
vanilla teal.

## Abilities and set bonuses

An ore's gear can do more than be gear. Behaviour lives in Java, so a definition
names an ability and tunes it:

```json
"abilities": [
  { "ability": "set_effect", "effect": "minecraft:water_breathing" },
  { "ability": "set_effect", "effect": "minecraft:dolphins_grace", "pieces": 2 },
  { "ability": "set_attribute",
    "attribute": "minecraft:movement_speed",
    "amount": 0.1,
    "operation": "add_multiplied_total" }
]
```

That is Abyssal Aquamarine as shipped: a full set breathes underwater and moves
10% faster, two pieces are enough for Dolphin's Grace. Emberglass burns what its
weapons hit and sends three tenths of any melee damage back at whoever dealt it.
Each ability puts a line on the tooltip of the gear that carries it, so a set
bonus is something a player can read rather than stumble on.

| ability | trigger | does |
| --- | --- | --- |
| `set_effect` | `worn` | a potion effect while enough of the set is on |
| `set_attribute` | `worn` | an attribute modifier while enough of the set is on |
| `ignite_on_hit` | `melee_hit` | sets what this ore's weapon hits on fire |
| `reflect_damage` | `hurt` | returns a share of melee damage to whoever dealt it |
| `harpoon` | `trident` | the thrown trident sticks in what it hits, on a line you reel in |
| `harpoon_teleport` | `trident` | the same, but the line pulls you behind the target instead |

Both set abilities take `pieces` (default 4, a full set), so one ability covers
"wear the lot" and "wear any two".

### The ocean line

The two water ores are a chain, and the only gear in the pack with tridents:

```
diamond gear ──smith──▶ Drowned Mithril ──smith──▶ Abyssal Aquamarine
vanilla trident ─────▶  reels them in    ─────▶    puts you behind them
```

Everything of Drowned Mithril's is smithed from the diamond equivalent, and
everything of Abyssal Aquamarine's from the Mithril one — tools, armour and the
trident alike, each behind its own template. The tridents follow the same line:
a vanilla trident becomes a Mithril one, and a Mithril one becomes an Abyssal
one, because `smithing.base_tool` carries the trident over whenever the base ore
has one of its own.

Both sets give **Water Breathing** while worn, which is what makes the line the
one you take into the Deep Sea. Abyssal adds Dolphin's Grace at two pieces and
ten percent movement speed at four.

The two tridents are where they differ. Mithril's **harpoons and reels**: the
throw sticks in what it hits and the right click hauls the target to you.
Abyssal's **harpoons and teleports**: the same throw, but the right click puts
you behind the target instead, trident in hand. One shows a rope in the slot
while its line is out, the other an ender pearl.

### The harpoon

```json
"tool": { "trident": true },
"abilities": [ { "ability": "harpoon" } ]
```

Drowned Mithril's trident, the first of the ocean line. Throw it and it does not
come back — it sticks
in whatever it hit, and what returns to your hand is the line attached to it.
**The slot shows a rope** while the line is out, recoloured from vanilla's lead,
and it hits like one: the stack carries no attribute modifiers while tethered,
so a swing lands for bare-handed damage until you let go.
Right click to reel: the target is yanked towards you and the harpoon comes
loose in the same motion. `pull`, `lift` and `max_distance` tune the yank and how
far the line stretches before it snaps.

**Riptide turns the harpoon off.** Vanilla never throws a trident that can
riptide: `TridentItem.releaseUsing` spawns the projectile only in the branch
where the spin-attack strength is zero, and on dry land `use` refuses to charge
at all. No throw means nothing to stick in anything, so a Riptide harpoon simply
riptides. That is the same trade Riptide already makes with Loyalty and
Channeling in vanilla, and the trident's tooltip says so rather than leaving the
player to find out — the catalog carries the line as a `note`, which any ability
can use for something it only has to say about some items.

Reeling is unaffected by any of it: the right click is taken before the item's
own use runs, so a line that is already out reels in whether or not the trident
could otherwise riptide, and on dry land where Riptide would refuse to charge.

`harpoon_teleport` is the same line pulled from the other end: right click and
**you** arrive behind the target instead, trident in hand, and the slot shows an
ender pearl rather than a rope. Abyssal Aquamarine carries it, one step up the
ocean line from the Mithril trident it is smithed out of. The two harpoons share
their whole mechanism and cannot both go on one ore, since they would dress the
same trident two different ways.

The rope in the slot is not special-cased anywhere in the generator. The ability
declares an `item_swap` in the catalog — a component, and the vanilla texture to
stand in while it is set — and the generator recolours the sprite, writes it a
model, and turns the item's definition into a `has_component` condition between
the two. The mod puts the harpooned entity's id in that component, and the
client's model follows on its own. Any ability can do the same.

**The catalog is the contract.** `python_scripts/abilities.json` declares
every ability that exists, what it hangs off, and what it may be given. Naming
one that is not there fails to generate, with the list of ones that are; a
parameter out of its declared range fails the same way. The catalog is copied
into the mod, which checks the other direction at startup and names anything it
declares that `Abilities.java` does not implement. Neither half can drift from
the other in silence.

`python generate_ore_mod.py --list-abilities` prints the lot.

**Adding one is two edits**: an entry in `abilities.json`, and a factory of the
same name in `ability/Abilities.java`. Ore definitions can use it on the next
run — no other file changes. A whole new *kind* of ability, one that hangs off
something no existing ability does, is one more: a default method on `Ability`
and a dispatch in `AbilityEvents`. `ORE_MOD.md` walks through both.

## Changing what vanilla already has

`python_scripts/vanilladefs/` holds one JSON per thing you want different
about the base game. Each names exactly one of `item` or `block`, and which one
decides what the rest of the file may say — because the two reach the game by
completely different roads.

**Gear stats.** An item's numbers are components, which no data pack can touch,
so these are applied by the mod as the game builds each item:

```json
{ "item": "minecraft:diamond_chestplate", "armor": 9, "toughness": 3.0, "durability": 900 }
{ "item": "minecraft:iron_sword", "attack_damage": 6.0, "attack_speed": 1.8, "enchantment_value": 16 }
```

| key | meaning |
| --- | --- |
| `attack_damage` | the modifier — the tooltip adds the one point every hand has |
| `attack_speed` | **swings per second**, as a player reads it: a diamond sword is 1.6 |
| `knockback` | extra knockback on hit |
| `armor` · `toughness` · `knockback_resistance` | the armour numbers |
| `durability` | uses before breaking |
| `enchantment_value` | how well it takes enchantments |

**Existing modifiers are edited, not replaced.** A chestplate's armour and its
toughness live in one component together, so building a fresh one out of only
what a definition mentions would quietly delete everything it did not. The
original list is walked and the named amounts swapped instead, keeping every
slot group, id and display rule the item already had — and still working when a
later version adds a modifier nobody here has heard of. The flip side: a stat an
item does not already have cannot be added, because where it would go is not
something this can guess. That is reported rather than ignored.

**Block drops.** These *are* data, so they need no code at all — the generator
writes a loot table into `data/minecraft/`, at the path vanilla's own lives at,
and the later file wins:

```json
{
  "block": "minecraft:diamond_ore",
  "drops": { "item": "minecraft:diamond", "min": 1, "max": 3, "fortune": true, "silk_touch": true }
}
```

`silk_touch` keeps the usual "the block itself if the tool says so" branch;
`fortune` applies vanilla's ore-drops bonus formula.

### What is not here, and why

**Block hardness and the experience an ore drops cannot be changed from data.**
Both live in the block's own code — hardness in the properties it was
constructed with, experience in `DropExperienceBlock`'s own field — and nothing
short of an access transformer or a mixin reaches them. This mod has neither, so
a definition naming a block without `drops` is an error that says so rather than
accepting the file and silently doing nothing.

### Proof it worked

Overrides are applied to a lazily-built component map, and a listener that
registers too late simply does nothing while the item keeps its vanilla numbers
— a failure with no symptom. So the mod reads the values back as the server
starts and says what it found:

```
Retuned minecraft:diamond_chestplate: armor 9.0, armor_toughness 3.0, durability 900
Retuned minecraft:iron_sword: attack_damage 6.0, attack_speed -2.2
```

That is the registry's own answer after everything has settled. The attack speed
prints as the attribute stores it — the difference from a bare hand's 4.0 — which
is the number the definition's 1.8 became.

## Special weapons

An ore's gear is a set — nine items sharing one material's numbers. A special
weapon is the opposite: one item with its own, answering to no tier. One JSON in
`python_scripts/weapondefs/` each, and no Java.

The shipped one is the **Anchor**: fifteen damage on the tooltip and one swing
every two and a half seconds. Vanilla's heaviest weapon, the mace, swings 0.6
times a second; this is slower still, and hits about half again as hard as a
netherite axe. It adds a point and a half of knockback, because an anchor should.

```json
{
  "name": "anchor",
  "colors": { "highlight": "#c9d6dd", "base": "#5a6a75", "shadow": "#20282e" },
  "texture": { "shape": "anchor" },
  "durability": 900,
  "damage": 14.0,
  "attack_speed": 0.4,
  "knockback": 1.5,
  "repair": "minecraft:iron_ingot",
  "recipe": {
    "pattern": [" C ", "#I#", "# #"],
    "key": { "C": "minecraft:iron_chain", "I": "minecraft:iron_block", "#": "minecraft:iron_ingot" }
  }
}
```

`attack_speed` is swings per second, the way a player reads it — a diamond sword
is 1.6 — rather than vanilla's stored difference from a bare hand's 4.0.

Vanilla has no anchor to recolour, so the sprite is **painted**: a shape in
`orekit/shapes.py` returns the pixels that are solid, and the shading is worked
out from the silhouette — open sky above a pixel makes it a highlight, open air
below makes it a shadow — before going through the same colour ramp as
everything else. Adding a shape is one function. A weapon that *can* borrow
vanilla art says `"texture": { "template": "iron_sword" }` instead.

Recipes are checked against the jar being built against, so a renamed vanilla id
fails at generation rather than quietly at load:

```
error: anchor: the recipe names minecraft:chain, which Minecraft 26.2 does not have
```

## The Sea Dragon

The Deep Sea used to be water and nothing else. Now something lives in it.

A serpent that swims on the dolphin's smooth controls rather than a land mob's
step-turn-step, hits for nine, and runs you down over thirty blocks to do it -
four blocks long at its smallest and twelve at its largest. It is fast: faster
than you swim, and faster than most things that live down there.
It spawns nowhere but the dimension the Deep Sea Key opens: the biome modifier
offers it to `minecraft:deep_ocean`, which is the biome the Deep Sea is made of
*and* one the overworld has, so the entity's own spawn rule checks the dimension
and keeps it on its side of the key. It drops two to five Abyssal Aquamarine —
the ore that shares its water — and there is a spawn egg for looking at one
without making the trip.

**They come in sizes.** A dragon rolls one when it spawns, anywhere from the
size above to three times it, and carries the health to match — seventy at the
smallest, two hundred and ten at the largest. The roll is squared, so small ones
are the common case and a full-sized one is something you remember meeting.

None of that is hand-rolled rendering. Vanilla's `minecraft:scale` attribute is
syncable, so the client draws the animal at its size without being told anything
else, and `LivingEntity` runs the hitbox through
`getDefaultDimensions(pose).scale(getScale())`, so a three-times dragon is
three times as hard to miss rather than a huge model you can only hit in the
middle. It saves with the entity's other attributes, so a dragon is the same
size next time you meet it.

Health follows size linearly — three times the dragon is three times the health,
not twenty-seven times it, which is what scaling by volume would have given.
Damage does not scale; a big one is a wall, not a different weapon.

**The model is the one thing in this mod drawn by hand**, because no vanilla mob
is this shape. It is a chain rather than a collection: head, chest, middle, tail,
tip, each part a child of the one in front, so a turn near the head carries down
the whole length. The swim is one sine wave travelling that chain, each joint a
fixed phase behind the one ahead of it and swinging wider towards the tail. That
is the whole animation — it reads as a single animal moving through water because
the body is genuinely following itself. Fins sweep back off the chest, a crest of
spines runs the spine, horns and frills sit behind the jaw, and the jaw hangs
open only when it has decided about you.

**The texture is still generated.** Not recoloured from a vanilla mob — there was
none to borrow — but painted: a field of elliptical scales in a brick-offset grid,
each bright at the centre and dark at the rim where the next laps over it, lit
from above, with a slow diagonal wave so the sheet does not read as wallpaper.
Every pixel goes through the same shadow → base → highlight ramp an ore texture
does, so the dragon belongs to the same world as the gear. The eyes are the one
part that has to line up: the generator paints them into the faces the head cube
claims, which is why the model puts the head at texture offset `(0, 0)` and says
so in a comment.

This also gave the mod **its first client-side code**. Everything else here is
data the client picks up on its own; a mob's model geometry and renderer are code,
and code that touches rendering cannot load on a server at all — so
`client/HillysillyClient.java` exists, behind a dist check, and registers the
layer and the renderer. Nothing else in the mod needs it.

## The Merfolk

The Deep Sea's other people, and the ones who would rather you left.

**Neutral in the piglin sense**, which is a specific thing and not the same as
passive. A merfolk ignores you entirely until you hit one — and then it, and
every merfolk that saw it, remembers you for twenty to forty seconds. That is
vanilla's `NeutralMob` contract: an anger timer and a record of who it is angry
at, both saved with the entity, so logging out does not wipe the slate. Three
target goals turn it into behaviour — `HurtByTargetGoal` with `setAlertOthers`
starts the grudge and spreads it, a target goal filtered by `isAngryAt` is what
makes the anger mean anything, and `ResetUniversalAngerTargetGoal` is what
eventually lets it go.

They spawn in shoals of two to four, in the Deep Sea only, by the same dimension
check the dragon uses. They are a `WATER_CREATURE` rather than a monster, so
darkness has nothing to do with it. Twenty-four health, five damage, and a
handful of prismarine shards if you insist.

**The model is humanoid above and fish below**, built swimming rather than
standing: the torso lies along the direction of travel, head at the front, tail
trailing, because a merfolk posed upright would face one way and swim another.
The tail is the sea dragon's trick again — nested joints carrying one sine wave
a phase apart — and the arms drift on the same clock a half beat behind, so the
whole animal moves on one rhythm rather than two loops running side by side.

**The texture is two bands.** Skin across the top of the sheet, scales across
the bottom, and every cube takes its faces from whichever band it belongs in —
which is the whole reason for the split, since a merfolk is two materials and
one animal. The scale field is the same one the dragon wears, shared now rather
than written twice. The face is painted into the front of the head cube at the
coordinates the model says that cube claims, and the waist happens to cross the
band by a row, which turns out to be exactly where a waist should be.

## The Deepshell Tortoise

Five blocks across, three and a half high, two hundred health, and a shell that
turns everything.

**It can only be hurt from underneath.** Every blow carries a position, and a
blow only lands if that position is inside the space beneath the animal — its
footprint, out a little past the edge of the shell, and up as far as the belly.
Hit it anywhere else and the shell rings, you are shoved back a step, and
nothing happens. Which is the reason for the size: it stands on four pillars
tall enough to walk under, and the room under there is the fight.

The rule is a box rather than an angle on purpose. Angles would have let a
clever shot from forty blocks away count as "from below", and the point is to
make you walk under the animal, not to make you do trigonometry.

Damage with nowhere to have come from — the void, starvation, a command, anything
tagged as bypassing armour or invulnerability — goes straight through. A shell
stops blows, and those are not blows; making it proof against them would make it
unkillable in ways nobody asked for.

It is slow, immovable (full knockback resistance), hits for twelve, and walks
the floor of the Deep Sea rather than swimming it — the one thing down there
with its feet on the ground. It drops turtle scutes, and there is a spawn egg.

The model is a shell on four long legs with a plastron underneath, drawn from
the same two-band sheet the merfolk uses: scutes across the top, hide across the
bottom, with the cells enlarged because a tortoise's plates are few and big
where a fish's scales are many and small.

## The Typhoon Spirit

It borrows one idea from a blaze — a hovering thing that shoots at you — and
argues with the rest.

**It circles.** A blaze picks a spot and holds it, so you close the distance and
kill it with a sword. This one strafes around whatever it is fighting at a fixed
seven blocks, reversing direction now and then, firing single shots as it goes.
It is never where you last swung, and it is never in reach.

**It pushes you away.** A blaze punishes you for closing by setting you alight.
This will not let you close at all: a gale comes off the vortex and shoves
everything within four and a half blocks back out, falling off with distance so
the edge of it is somewhere you can fight from rather than a wall. It does no
damage. It just refuses you the range you want.

**Its water balls move you rather than burn you.** A fireball lights you and
leaves you to it; a water ball puts fires *out* — yours and the ground's — and
shoves, hard, along the ball's own heading rather than the line between you, so
a glancing hit slides you sideways. The damage is almost incidental. Fighting
one of these is about keeping your footing.

So the whole fight is a blaze fight inverted. A blaze is a stationary problem
you walk up to and trade with; this is a moving one that will not let you near,
throwing something that is trying to reposition you rather than hurt you. Melee
is the wrong tool. Reach is the right one.

Fire does double damage to it, which is the obvious lever and the only thing it
is soft to. Thirty health, and it drops prismarine crystals.

**The model is three slabs and a core.** A blaze is a bundle of rods orbiting a
head, and the eye reads it as sticks; this is a stack of flat bands widening
upward, each spinning at its own rate and *against* its neighbours — spun the
same way they look like a drill, spun against each other they churn. Three cubes
and a core do the whole job, because the shape is in the motion rather than in
the geometry.

The texture is painted as moving water rather than as cells of anything: streaks
dragged around a swirl centre, so a band cut from anywhere on the sheet has the
grain running across it. The water ball it throws is a painted orb, and it rides
vanilla's own thrown-item renderer — the projectile is a `ThrowableItemProjectile`
wearing that sprite, which spares the mod a second bespoke renderer entirely.

## The Electric Eel

A thin length of muscle with a grudge and a current.

**Water conducts, and that is the whole animal.** A bite is not just a bite: the
charge it lets go arcs on to everything else within four and a half blocks that
is *also in the water*, at half strength. A shoal of anything, a player and their
pets, two players together — they all take it at once. Standing apart is the
counter, which is an odd thing to have to think about underwater and is exactly
the point.

Nothing conducts through air. An eel out of the water arcs to nobody, and
anything that has got itself clear of the water is out of circuit: the bite
lands and stops there. The arc also skips whatever was bitten rather than
double-dipping, so the danger of an eel is never the one it has hold of.

Eighteen health, fast, drops copper — which is what you conduct with.

**The model is the sea dragon's chain, tuned the other way.** A dragon is heavy
and sweeps; an eel is light and whips. The wave runs twice as fast, swings twice
as far, and puts a wider phase between joints, which packs more than one full S
into the animal at any moment. Same four nested parts, three different numbers,
completely different creature.

The texture is dark scales with lightning struck over the top — forks walked
down the sheet a pixel at a time, so wherever a segment takes its faces from,
some of it is lit.

## Impaling

Every sea creature this mod adds is now **sensitive to impaling**, so a trident
enchanted with it does its extra damage to all of them.

This needed no code. Impaling is entirely data in this version: the enchantment
adds its damage against anything in `minecraft:sensitive_to_impaling`, so
joining that tag is the whole of it. The generator writes the tag from the mob
definitions themselves — each carries an `impaling` flag — and tag files merge,
so vanilla's own list of squid and guardians is kept rather than replaced.

## Real animals: the Shark and the Crab

Two mobs taken from life rather than invented, each built around the one thing
that actually distinguishes the animal.

### Shark — it can tell when you are hurt

Below half health you stop being a problem and start being prey. A shark that
has decided you are wounded comes **35% faster** and bites **60% harder**, and
its targeting prefers whoever is already bleeding over whoever is nearest. So the
fight has a cliff in the middle of it: the thing you were handling comfortably
changes gear the moment you drop below half.

That makes it the opposite of the sea dragon as a threat. A dragon is a flat wall
of damage you either out-heal or do not; a shark is an animal watching your
health bar and waiting. 40 health, drops cod.

The model moves from the tail only — two joints, not the serpent's four, because
a shark is stiff through the body and is driven rather than swimming. A frenzied
one beats its tail **faster rather than wider**, which is what reads as urgency.
The caudal fin is asymmetric on purpose; a symmetric one reads as a dolphin.

### Crab — sideways, and in numbers

Three things make it a crab rather than a small hostile mob:

- **It walks sideways.** The model is turned a quarter circle against the
  direction of travel. An entity always moves along its own facing, so a crab
  that is to move sideways has to be *drawn* sideways. One constant, and it is
  the entire read of the animal — nothing else here moves across its own shoulder.
- **It pinches.** A hit is only 3 damage but applies Slowness II for three
  seconds, so a group of them pins you in place while something larger arrives.
- **It knows when it is losing.** Past a quarter health it stops fighting and
  scuttles away from whatever is beating it. `AvoidEntityGoal` would have made it
  flee every player on sight; what is wanted is much narrower, so the goal is
  written.

They spawn in groups of two to four. One crab is a nuisance. Four crabs and a
shark is a problem, and the Deep Sea now has both.

The legs run as two alternating tripods, and the claws come up only when it has a
target — a crab that is not threatening you keeps them tucked.

## Six more, each for a category that was missing

The Deep Sea had seven inhabitants and, underneath, all seven were the same
thing: something that sees you, swims over, and bites. These six are not that.
Each fills a category the mod did not have at all.

### Jellyfish - a hazard, not an enemy

No target, no path, and `registerGoals()` is empty. It rises and sinks on a sine
wave, drifts on another, and poisons whatever touches it. You do not fight one,
you route around it. The first thing here that hurts you without ever deciding
to, and by a wide margin the cheapest thing in the mod - pathfinding is where a
tick budget goes and this never asks for a path.

It spawns as `WATER_AMBIENT`, which has its own spawn cap, so a sea full of them
cannot squeeze out the monsters.

### Anglerfish - the first thing that waits

It holds station in the dark with a lit lure over its mouth and does nothing
until you are close, then crosses the gap in one burst. A follow range of **ten**
is what makes it an ambusher rather than a slow shark; give it a long one and the
whole idea evaporates.

While it lurks the fish is dead still and only the rod twitches, which is the
entire read of an ambush: the moving thing is bait and the still thing is teeth.

### Giant Squid - takes control rather than health

The bite is ordinary; keeping hold is not. While it has you it hauls you in and
downward once a tick, and your own swimming counts for about half. Wait out the
ninety ticks, or put **twelve damage** into it and it lets go - so fighting back
is faster than struggling. What you cannot do is swim off.

Sixty health, and the only mob here that makes the air bar part of the fight.

### Barracuda - dangerous only in numbers

It counts its own kind before it commits: fewer than **three** within **eight
blocks** and it swims past you. Get three together and the same fish turns fast
and willing; thin them out and the survivors lose interest, and one caught alone
mid-fight runs. The counter is not better armour, it is reducing the count.

They spawn in shoals of three to five. The dorsal fin lays flat when it is alone
and stands up when the shoal commits, so the change of mind is visible.

### Hermit Crab - a fight against a clock

One hit and it withdraws into its shell, flatly invulnerable for **seventy
ticks**, then it has to come out again. The damage you can put into one is fixed
by the clock, so **hitting harder shortens the fight and hitting faster does
not** - the reverse of everything else in the mod. Drowning and the void still
reach it, because a mob that cannot be killed by falling out of the world has to
be killed by hand eventually.

Withdrawn, what is on the sea floor is a shell sitting on the sand.

### Coelacanth - not a threat at all

No attack attribute, no target goals, no combat code in the class. If every
shape in the dark is a monster then no shape in the dark is a question, and this
is the answer to that. It is the only mob that ignores the difficulty setting:
peaceful removes the monsters, and this is what should be left.

The four lobed fins sit on stalks clear of the body and move in a slow diagonal
gait, like something walking that has not been told there is no floor.

### One thing all six needed

A renderer runs on the client, and **AI state is not replicated**. `getTarget()`
exists only on the server; a client entity asked for one always answers "none",
silently.

Three older mobs had already walked into this - the sea dragon's jaw, the shark's
frenzy stroke and the crab's raised claws were all reading `getTarget()` in
`extractRenderState`, so none of those animations had ever played once. All three
now publish the flag through `SynchedEntityData`, set in `customServerAiStep`,
the same way the six new mobs do.

## Mining tiers past netherite

Vanilla's ladder ends at netherite. `python_scripts/tiers.json` extends it,
weakest first:

```json
{ "tiers": ["enderite"] }
```

That one line creates the block tags that define the tier: blocks asking for
`"harvest_level": "enderite"` go in `needs_enderite_tool`, every weaker tool —
netherite included — gets that tag added to its "incorrect for" list, and tools
with `"mining_level": "enderite"` can harvest anything.

**No Java changes are needed to add a tier.** The mod resolves an unrecognised
tier name to `hillysillymod:incorrect_for_<name>_tool`, the tag the generator
wrote. Add `"celestium"` after `"enderite"` and it slots in above it.

The shipped example chains: diamond tools → mine Voidsteel → netherite-tier
tools → mine Enderite in the End → enderite-tier tools → mine Emberglass.

## Tuning an ore

Every default can be overridden. A few of the knobs you are most likely to want:

```json
{
  "name": "moonsilver",
  "display_name": "Moonsilver",
  "colors": { "highlight": "#e8f4ff", "base": "#9ec4e0", "shadow": "#4a6b85" },

  "textures": {
    "ore_template": "gold",        // which vanilla ore's blob shape to borrow
    "item_template": "iron_ingot", // what the drop looks like
    "tool_template": "netherite",  // which tool art to recolour
    "armor_template": "diamond"
  },

  "ore": {
    "harvest_level": "iron",       // none / stone / iron / diamond / netherite
    "raw_item": true,              // true: drops raw ore, smelted into the item
    "experience": { "min": 2, "max": 5 }
  },

  "worldgen": {
    "vein_size": 8,
    "veins_per_chunk": 4,
    "min_y": -48,
    "max_y": 16
  },

  "tool": {
    "durability": 1800,
    "mining_speed": 9.0,
    "attack_damage_bonus": 3.5,
    "mining_level": "diamond"      // what these tools can harvest
  },

  "armor": {
    "durability_multiplier": 35,
    "defense": { "helmet": 3, "chestplate": 8, "leggings": 6, "boots": 3 },
    "toughness": 2.5
  }
}
```

**`ORE_MOD.md` documents every key, its default and its allowed values.** Run
`python generate_ore_mod.py --list-templates` to print the template names.

Two things worth knowing up front:

- **`harvest_level` vs `mining_level`.** `harvest_level` is what you need to mine
  *this ore*. `mining_level` is what *this ore's tools* can mine. Setting
  `harvest_level` to `netherite` works even though vanilla has no such tier — the
  generator creates the tag and wires it into every weaker tool.
- **`raw_item`.** `true` behaves like iron (ore drops raw material, smelt it).
  `false` behaves like diamond (ore drops the item directly).

## Useful commands

```bash
python generate_ore_mod.py --check                # validate JSON, write nothing
python generate_ore_mod.py --preview out/ores.png # contact sheet of every texture
python generate_ore_mod.py --list-templates       # valid template names
python generate_ore_mod.py --list-abilities       # abilities and their settings
```

`--preview` is the fastest way to see whether your three colours look right
before launching the game.

## How the textures work

No art is drawn from scratch and no vanilla assets are copied into this repo.
The generator reads Minecraft's own textures out of the jar ForgeGradle already
downloaded into `minecraftMod/.gradle`, so templates always match the version you
are building against.

A vanilla texture provides the shape and shading; your three colours provide the
hue. Each pixel's brightness is normalised and looked up in a
shadow → base → highlight ramp, so Mojang's pixel art survives — the glint on a
gem, the bevel on an ingot — in your colour.

Which pixels get recoloured is derived from the vanilla assets themselves:

- **Ore blocks** — a pixel is ore if its colour appears nowhere in the surrounding
  rock's palette. The stone and deepslate backgrounds are left exactly as vanilla
  drew them, so new ores sit in the world as if they belonged.
- **Tools** — the wooden handle is identical across iron, diamond and golden
  tools, so the pixels that differ between them are the head. Handles stay wood.
- **Items, blocks and armour** — every opaque pixel is material.

Worn armour is recoloured too, not just the inventory icon.

### Armour past vanilla's ceiling

Minecraft has two armour limits, and the well-known one is not the binding one.
`Attributes.ARMOR` caps the attribute at 30, but `CombatRules` then clamps the
*effective* armour to 20 before dividing by 25 — a hard 80% ceiling on damage
reduction. Full diamond and 800 points of custom armour absorb identically, and
a Warden's 30-damage melee lands for exactly 3 hearts either way.

The mod lifts both. An access transformer unfinals `RangedAttribute.maxValue` so
the attribute cap can be raised, and a `LivingHurtEvent` listener applies a
second, saturating reduction using the armour vanilla discarded:

| armour (toughness 20) | vanilla | with the mod |
| --- | --- | --- |
| 20 | 5.6 hearts | 5.6 hearts |
| 60 | 3 hearts | 1.8 hearts |
| 120 | 3 hearts | 1.29 hearts |
| 400 | 3 hearts | 0.83 hearts |

It hooks `LivingHurtEvent` rather than `LivingDamageEvent` on purpose: absorption
hearts are consumed *before* `LivingDamageEvent` fires, so a listener there
leaves golden-apple hearts taking full damage. Hooking earlier covers absorption,
armour and health alike.

Four config keys tune it: `extendedArmor`, `extendedArmorMaxReduction` (0.8),
`extendedArmorScale` (40 — excess armour for half the benefit), and
`extendedArmorIgnoresBypass` (off). That last one is off because
`bypasses_armor` covers the Warden's sonic boom but also the void, starvation
and `/kill`; turn it on if you want armour to soak those too.

Generated gear also joins the vanilla gear tags (`minecraft:pickaxes`,
`head_armor`, and so on). That is what makes it enchantable: every
`minecraft:enchantable/*` tag is built out of those, so gear outside them cannot
be enchanted whatever its `enchantment_value` says.

## Where things live in the mod

| path | what |
| --- | --- |
| `src/main/java/com/hillysilly/hillysillymod/` | the mod |
| `.../ore/OreDefinitions.java` | reads the JSON at startup |
| `.../ore/OreContent.java` | registers blocks, items, tools, armour |
| `.../ability/Abilities.java` | every ability, and the table naming them |
| `.../ability/AbilityEvents.java` | the hooks abilities run on |
| `.../entity/SeaDragon.java` | the Deep Sea's hostile half |
| `.../entity/Merfolk.java` | its neutral half, angry only if you start it |
| `.../entity/Tortoise.java` | the shell that only opens from below |
| `.../entity/ElectricEel.java` | bites, and the water carries it |
| `.../entity/TyphoonSpirit.java` | circles, shoves, and throws water |
| `.../entity/WaterBall.java` | what it throws, and why it is not a fireball |
| `.../entity/SeaDragonModel.java` | geometry and swim, written by hand |
| `.../client/HillysillyClient.java` | the mod's only client-side code |
| `src/main/resources/hillysilly_ores/` | generated — the definitions the mod reads |
| `src/main/resources/assets/` · `data/` | generated — textures, models, loot, recipes, tags, worldgen |

Generated files are overwritten on every run; edit `oredefs/` instead.

A malformed definition is logged and skipped rather than crashing the game, so a
bad hand-edit costs you one ore, not the mod.
