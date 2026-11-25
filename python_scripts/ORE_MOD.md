# Hillysilly Mod — data-driven ores

Describe an ore in one JSON file, run one script, and the mod gains an ore block
(and its deepslate form), a storage block, a drop item, a raw item, five tools
and four armour pieces — textures, models, loot, recipes, tags and worldgen
included. The mod itself hard-codes no ores; it reads the definitions at startup
and registers whatever it finds.

```
oredefs/*.json ──▶ generate_ore_mod.py ──▶ minecraftMod/src/main/resources/
   you edit these      recolours vanilla        textures, models, data, and
                       textures, writes         /hillysilly_ores/*.json which
                       every resource file      the mod reads at startup
```

## Adding an ore

1. Drop a JSON file in `oredefs/`.
2. Run `python generate_ore_mod.py`.
3. Build the mod (`gradlew build` in `../minecraftMod`).

Deleting a definition and re-running removes everything it generated — the
script tracks what it wrote in `minecraftMod/orekit-manifest.json` and cleans up
files that are no longer claimed.

```
python generate_ore_mod.py                     # oredefs/ -> ../minecraftMod
python generate_ore_mod.py --check             # validate definitions, write nothing
python generate_ore_mod.py --preview out/ores.png   # contact sheet of every texture
python generate_ore_mod.py --list-templates    # what a definition may name
```

| flag | meaning |
| --- | --- |
| `--defs DIR` | ore definition directory (default `oredefs`) |
| `--mod DIR` | mod project to write into (default `../minecraftMod`) |
| `--modid ID` | namespace to register under (default `hillysillymod`) |
| `--mc-jar PATH` | vanilla jar to take templates from (default: found in the mod's Gradle cache) |
| `--check` | validate and exit |
| `--preview PATH` | write a contact sheet of every 16×16 texture |
| `--tiers PATH` | mining tiers past netherite (default `tiers.json`) |
| `--list-templates` | print the vanilla templates a definition may name |
| `--list-abilities` | print the abilities a definition may name |
| `--weapons DIR` | special weapon definitions (default `weapondefs`) |
| `--vanilla DIR` | changes to vanilla (default `vanilladefs`) |
| `--abilities PATH` | the ability catalog (default `abilities.json`) |

## The smallest definition that works

Only `name` and `colors` are required; everything else has a default.

```json
{
  "name": "hillysillium",
  "colors": {
    "highlight": "#ffb3e6",
    "base": "#f062c0",
    "shadow": "#9b2d73"
  }
}
```

That alone gives you a diamond-shaped ore in pink, with diamond-grade tools and
armour. Every other key exists to move away from those defaults.

## Full schema

### Top level

| key | required | default | meaning |
| --- | --- | --- | --- |
| `name` | yes | — | lowercase id: `[a-z][a-z0-9_]*`. Everything is named after it |
| `colors` | yes | — | the three colours every texture is built from |
| `display_name` | no | title-cased `name` | what players see |
| `textures` | no | all diamond | which vanilla textures to borrow shapes from |
| `alloy` | no | off | a crafting recipe that makes this material from others |
| `abilities` | no | none | set bonuses and the like, named from the ability catalog |
| `smithing` | no | off | upgrade weaker gear into this ore's, netherite-style |
| `ore` | no | see below | the ore block and its drops |
| `storage_block` | no | see below | the 9-of-them block |
| `worldgen` | no | see below | where it spawns |
| `tool` | no | see below | the five tools |
| `armor` | no | see below | the four armour pieces |

### `colors`

| key | meaning |
| --- | --- |
| `highlight` | the lit edge of the material |
| `base` | its body |
| `shadow` | its shaded edge |

Accepts `#rgb`, `#rrggbb`, `#rrggbbaa` or `[r, g, b]`. These three drive *every*
texture the ore produces — see [How the textures are made](#how-the-textures-are-made).

### `textures` — which vanilla art to borrow

| key | default | choices |
| --- | --- | --- |
| `ore_template` | `diamond` | `coal` `iron` `copper` `gold` `redstone` `lapis` `emerald` `diamond` `nether_quartz` `nether_gold` `ancient_debris` |
| `ore_rock` | the dimension's rock | `stone` `deepslate` `netherrack` `end_stone` `blackstone` `basalt` `tuff` `granite` `diorite` `andesite` `calcite` `sandstone` |
| `storage_template` | `diamond` | `iron` `gold` `copper` `diamond` `emerald` `lapis` `redstone` `netherite` `coal` `amethyst` `raw_iron` `raw_gold` `raw_copper` |
| `item_template` | `diamond` | `diamond` `emerald` `amethyst` `quartz` `lapis` `coal` `redstone` `iron_ingot` `gold_ingot` `copper_ingot` `netherite_ingot` `raw_iron` `raw_gold` `raw_copper` `nugget` `shard` |
| `raw_template` | `raw_iron` | same list as `item_template` |
| `tool_template` | `diamond` | `wooden` `stone` `iron` `golden` `diamond` `netherite` |
| `armor_template` | `diamond` | `leather` `chainmail` `iron` `golden` `diamond` `netherite` |

The template decides the *shape*: a `diamond` ore template gives scattered gem
clusters, `redstone` gives a finer sprinkle, `gold` gives fat nuggets. Colour
never comes from the template.

`nether_quartz`, `nether_gold` and `ancient_debris` sit on netherrack and have no
deepslate form, so they require `"ore": { "deepslate_variant": false }`.

### `ore` — the block

| key | default | meaning |
| --- | --- | --- |
| `enabled` | `true` | make an ore block at all; `false` gives a material with no ore, crafted instead |
| `harvest_level` | `iron` | what you must mine it with: `none` `stone` `iron` `diamond` `netherite`, or any tier from `tiers.json` |
| `hardness` | `3.0` | how long it takes to break |
| `blast_resistance` | `3.0` | resistance to explosions |
| `deepslate_hardness` | `4.5` | hardness of the deepslate form |
| `deepslate_variant` | `true` | also make a deepslate version |
| `experience` | `{min: 3, max: 7}` | XP dropped, `0`–`10`. A bare number means a fixed amount |
| `drops` | `{min: 1, max: 1}` | how many items one block drops |
| `raw_item` | `true` | `true`: the ore drops `raw_<name>`, smelted into `<name>` (iron-like). `false`: it drops `<name>` directly (diamond-like) |

`netherite` is a harvest level vanilla does not have. Asking for it makes the
generator declare a `hillysillymod:needs_netherite_tool` block tag and add it to
every weaker tier's "incorrect for" tag, so only netherite-grade tools — vanilla
netherite, or an ore of your own with `"mining_level": "netherite"` — will drop it.

### `storage_block`

| key | default | meaning |
| --- | --- | --- |
| `enabled` | `true` | make a storage block at all |
| `hardness` | `5.0` | |
| `blast_resistance` | `6.0` | |
| `harvest_level` | same as the ore's | |

### `worldgen`

| key | default | meaning |
| --- | --- | --- |
| `naturally_spawns` | `true` (`false` with no ore block) | whether the ore generates in the world at all |
| `dimension` | `overworld` | `overworld`, `nether` or `end`: sets the default biomes, height band and replaceable blocks |
| `vein_size` | `8` | blocks per vein, 1–64 |
| `veins_per_chunk` | `2` | vein attempts per chunk |
| `min_y` / `max_y` | per dimension (`-64`/`16`, `10`/`117`, `0`/`72`) | the band it spawns in |
| `discard_chance_on_air_exposure` | `0.0` | 0–1; how often to skip a vein touching air, which keeps ore out of cave walls |
| `biomes` | `#minecraft:is_overworld` | a biome id, a list of them, or a `#tag` |
| `step` | `underground_ores` | or `underground_decoration` |
| `rings` | none: everywhere | exploration rings it generates in, e.g. `[3, 4, 5]`. Ring `i` is 2500·i to 2500·(i+1) blocks from 0,0, ring 10 runs on to the border, and every dimension (the Deep Sea and Nether included) counts from its own 0,0 |

### `tool`

| key | default | meaning |
| --- | --- | --- |
| `enabled` | `true` | make tools at all |
| `durability` | `1561` | uses before breaking |
| `mining_speed` | `8.0` | how fast it mines |
| `attack_damage_bonus` | `3.0` | added to each tool's base damage |
| `enchantment_value` | `10` | how well it takes enchantments |
| `mining_level` | `diamond` | what these tools can harvest: `wood` `stone` `copper` `iron` `gold` `diamond` `netherite`, or any tier from `tiers.json` |
| `trident` | `false` | also make a trident; needs `smithing` with a template, since a trident is never crafted |

Attack damage and speed baselines are vanilla's diamond values, so
`attack_damage_bonus` is what separates one ore's tools from another's — the
same way vanilla tiers differ.

### Tridents

`"tool": { "trident": true }` adds a sixth tool: a trident in the ore's colour,
recoloured from vanilla's own sprite like everything else here.

It is **only ever obtained by smithing**, exactly as vanilla gives the trident
no crafting recipe at all, so it requires `smithing` with a template — asking
for one without is an error. The upgrade starts from a plain
`minecraft:trident`, unless `smithing.base_tool` names an ore that has a trident
of its own, in which case the chain continues through that instead.

It throws, returns with Loyalty, spins with Riptide and calls lightning with
Channeling: the generator puts it in `minecraft:enchantable/trident`,
`enchantable/durability` and `breaks_decorated_pots`, which is where vanilla
names its own trident. Its damage is the ore's `attack_damage_bonus` on top of
a 5.0 baseline, so a diamond-grade ore lands on vanilla's 8.0 exactly, and its
durability, enchantment value and repair material are the ore's.

**One caveat.** A thrown trident, and a vanilla trident held in hand, are drawn
by a 3D model whose texture is hardcoded in `TridentSpecialRenderer` and
`ThrownTridentRenderer` — no data pack can point either at another texture.
A generated trident therefore uses a flat handheld model, like every other tool
in this mod: it carries the ore's colour in the inventory and in hand, but a
trident in *flight* is still drawn in vanilla teal. Fixing that would mean
client-side render code, which this mod does not have.

### `armor`

| key | default | meaning |
| --- | --- | --- |
| `enabled` | `true` | make armour at all |
| `durability_multiplier` | `33` | vanilla: iron 15, diamond 33, netherite 37 |
| `defense` | `{helmet: 3, chestplate: 8, leggings: 6, boots: 3}` | armour points per piece; not capped here, but see below |
| `toughness` | `2.0` | damage reduction against big hits |
| `knockback_resistance` | `0.0` | 0–1 |
| `enchantment_value` | `10` | |
| `equip_sound` | `diamond` | `leather` `chainmail` `iron` `gold` `diamond` `netherite` `turtle` `generic` |

Minecraft clamps a wearer's **total** armour to 30 points: `Attributes.ARMOR` is
a ranged attribute with a maximum of 30, and every value is sanitised against it.
For scale, a full vanilla netherite set is 20.

**This mod raises that ceiling**, which is what its first access-transformer
entry is for: `RangedAttribute.maxValue` is private and final, and
`AttributeCaps` rewrites it at startup to whatever `armorCap` says — 1024 by
default, and settable back to 30 to restore vanilla behaviour.
`armorToughnessCap` (vanilla 20) and `attackDamageCap` (vanilla 2048) work the
same way. So the numbers in a definition are felt rather than silently
discarded, and the generator still does not enforce anything: write what you
like.

`knockback_resistance` (max 1) is bounded by its own attribute and is left
alone, since a value above 1 means nothing anyway.

## How the textures are made

Nothing is drawn from scratch and no vanilla art is copied into this repo. The
generator reads Minecraft's own textures out of the `client-extra` jar that
ForgeGradle already downloaded into `minecraftMod/.gradle`, so the templates
always match the version being built against.

A vanilla texture supplies the shape and shading; the three colours supply the
hue. Each pixel's brightness is measured, normalised against the brightest and
darkest pixel of the region being recoloured, and looked up in a
shadow → base → highlight ramp. Mojang's pixel art survives intact — the glint
on a gem, the bevel on an ingot — in a colour that is yours.

Which pixels count as "the material" is worked out from the vanilla assets
rather than from hand-painted masks:

* **Ore blocks** — a pixel is ore if its colour appears nowhere in the
  surrounding rock's palette. Comparing against the whole palette rather than
  against the same pixel of `stone.png` matters: Mojang re-quantises the rock
  background when they draw an ore over it, so a straight pixel-by-pixel diff
  flags most of the texture as "changed". The rock is left exactly as vanilla
  drew it, so the new ore sits in stone and deepslate as if it belonged there.
* **Tools** — the wooden handle is byte-identical across the iron, diamond and
  golden versions of a tool, so the pixels that *differ* between those three are
  exactly the head. The handle stays wood-coloured; only the head is recoloured.
* **Items, storage blocks and armour** — every opaque pixel is material.
* **Terrain blocks** — every opaque pixel again, but *not* normalised: ground
  keeps the contrast the source already had. See
  [Ground keeps its own contrast](#ground-keeps-its-own-contrast).

Worn armour is handled too: both `humanoid` and `humanoid_leggings` equipment
layers are recoloured, so the armour looks right on the player, not just in the
inventory.

## `alloy` — materials you craft instead of mine

| key | default | meaning |
| --- | --- | --- |
| `enabled` | `true` if `ingredients` is present | make the recipe at all |
| `ingredients` | — | list of `{"item": id, "count": n}`, or bare item ids. Nine items total at most |
| `count` | `1` | how many this produces |

Minecraft has no alloy furnace, so this becomes a shapeless crafting recipe —
the same shape vanilla uses to make a netherite ingot from scrap and gold. An
ingredient asking for 4 of something is simply listed four times in the recipe,
which is how shapeless counting works.

Pair it with `"ore": { "enabled": false }` for a material with no ore block at
all: no ore texture, no worldgen, no smelting recipe, but still a storage block,
tools and armour. `starsteel` is the shipped example.

An ore with neither an ore block nor an alloy recipe is only reachable in
creative, and the generator warns about it.

## `smithing` — gear you upgrade instead of craft

Netherite's shape: put gear of a weaker material in a smithing table with a
template and this ore's drop, and it comes out upgraded — **keeping the
enchantments, the name and the damage it already had**. That is the whole
reason to smith gear rather than craft it.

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

Naming any part of `smithing` turns it on, the same way `alloy` works.

| key | default | meaning |
| --- | --- | --- |
| `enabled` | `true` if any other key is present | smith this ore's gear at all |
| `tools` | `tool.enabled` | upgrade the five tools |
| — | — | a trident, if `tool.trident` is set, is always upgraded and never crafted |
| `armor` | `armor.enabled` | upgrade the four armour pieces |
| `base` | `diamond` | what the upgrade starts from, for both halves of the set |
| `base_tool` | `base` | the tool half only: `wooden` `stone` `copper` `iron` `golden` `diamond` `netherite`, or another ore's name |
| `base_armor` | `base` | the armour half only: `leather` `chainmail` `copper` `iron` `golden` `diamond` `netherite`, or another ore's name |
| `replaces_crafting` | `true` | take the crafting recipe away, as vanilla does for netherite. `false` leaves both routes open |

A base is either **vanilla gear** (`diamond` upgrades a diamond pickaxe into
this ore's pickaxe) or **another ore in this pack** (`voidsteel` upgrades
`voidsteel_pickaxe`), which is how a pack chains its own materials — and how the
shipped example reads: voidsteel gear plus enderite becomes enderite gear.

The two lists are not the same. There is no leather pickaxe and no wooden
helmet, so a base is only valid for the half of the gear set vanilla makes it
in; naming one for the wrong half is an error, as is naming an ore whose own
`tool` or `armor` is disabled.

`tools` and `armor` are independent. Smithing only the armour leaves the tools
craftable as usual — `emberglass` does exactly that, upgrading enderite armour
and leaving its tools on the crafting table.

### `smithing.template`

The item the smithing table asks for in its leftmost slot.

| key | default | meaning |
| --- | --- | --- |
| `enabled` | `true` | `false` makes upgrades that need no template at all — just the gear and the material |
| `texture` | `netherite_upgrade` | which vanilla template's frame to recolour; the 18 armour-trim frames are also available |
| `block` | the dimension's rock | the block in the middle of the duplication recipe: `minecraft:stone`, `minecraft:netherrack` or `minecraft:end_stone` by default |
| `material` | `#c:gems/diamond` | the eight items around it |
| `count` | `2` | how many one duplication yields |
| `duplicate` | `true` | write the duplication recipe at all |
| `craft` | none | ingredients for a shapeless recipe that makes the *first* template, same shape as `alloy.ingredients` |

`duplicate` writes vanilla's own shape for copying a template — the template in
the centre, `block` beneath it, `material` filling the other seven slots:

```
# S #      #  the material (8 diamonds, by default)
# C #      S  the template itself
# # #      C  the block
```

That copies a template; it cannot make one. `craft` is what makes the first one,
so a definition with `duplicate` on and no `craft` gets a warning that the
template is creative-only. Give it a `craft` list, or leave `duplicate` off and
`craft` set, or turn the template off entirely.

An ore named `x` with smithing on produces `x_upgrade_smithing_template` — item,
texture, model and tooltip — plus one `minecraft:smithing_transform` recipe per
piece of gear being upgraded, and loses the crafting recipes those replace.

**No Java changes are needed to add one.** The mod registers a
`SmithingTemplateItem` for any ore whose definition asks for a template, and
reads its tooltip lines — what it applies to, what goes in each slot — out of
the language file the generator wrote.

## `abilities` — what an ore's gear does beyond being gear

A set bonus, a weapon that burns what it hits. Behaviour has to be written in
Java, so what a definition can do is *name* an ability and tune it:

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

That is the shipped `abyssal_aquamarine`: the full set breathes underwater and
moves 10% faster, and two pieces are enough for Dolphin's Grace. An ability with
nothing to set can be written as a bare string — `"abilities": ["ignite_on_hit"]`.

The same ability may appear more than once with different settings; twice with
*identical* settings is a copy-paste slip and is rejected.

### The catalog is the contract

`python_scripts/abilities.json` declares every ability that exists. It is the
one file both sides read, and neither can drift from it quietly:

* An ore naming an ability the catalog does not list **fails to generate**, with
  the list of ones that do exist.
* An ability the catalog lists that `Abilities.java` does not implement is
  **reported by name at startup** — the catalog is copied into the mod for
  exactly this check.
* A parameter the catalog does not declare, or one out of the range it declares,
  fails to generate. Defaults are filled in here, so the Java side reads
  fully-specified settings and never repeats a defaulting rule.

`python generate_ore_mod.py --list-abilities` prints the catalog: every id, what
it hangs off, and every parameter with its type, default and meaning.

### What ships

| ability | trigger | does |
| --- | --- | --- |
| `set_effect` | `worn` | a potion effect while enough of the set is on |
| `set_attribute` | `worn` | an attribute modifier while enough of the set is on |
| `ignite_on_hit` | `melee_hit` | sets what this ore's weapon hits on fire |
| `reflect_damage` | `hurt` | returns a share of melee damage to whoever dealt it |
| `harpoon` | `trident` | the thrown trident sticks in what it hits, on a line you reel in |
| `harpoon_teleport` | `trident` | the same, but the line pulls you behind the target instead |

Both set abilities take `pieces` (default `4`, a full set), so the same ability
covers "wear the lot" and "wear any two". `set_attribute` takes vanilla's own
operation names — `add_value`, `add_multiplied_base`, `add_multiplied_total`.

The **trigger** is the gear an ability rides on. It decides which hooks the mod
calls, and what the ore must actually have: `worn` and `hurt` need armour,
`melee_hit` needs tools, `trident` needs `tool.trident`. Asking for a set bonus
on an ore with `"armor": { "enabled": false }` is an error rather than a silent
no-op.

Every ability puts a line on the tooltip of the gear that carries it — *Full set
bonus: Water Breathing*, *Sets targets alight for 6s* — because a bonus nobody
can find out about is not much of a bonus.

### The harpoon

```json
"tool": { "trident": true },
"abilities": [ { "ability": "harpoon" } ]
```

Throw the trident and it does not come back: it sticks in whatever it hit, and
what returns to your hand is the line attached to it. Right click to reel —
the target is yanked towards you and the harpoon comes loose in the same motion.

| parameter | default | meaning |
| --- | --- | --- |
| `pull` | `1.2` | how hard the reel yanks, in blocks per tick |
| `lift` | `0.35` | upward kick added to the yank, so the target clears the ground |
| `max_distance` | `48.0` | the line snaps rather than reeling past this many blocks |

One pull, then the line is free. Reeling a mob to your feet and losing the
harpoon are the same motion; a line that stayed attached would be a leash, which
is a different thing.

The line breaks harmlessly if the target dies, despawns, or has gone to another
dimension — you get the trident back either way. The `trident` trigger needs
`tool.trident`, so asking for a harpoon on an ore with no trident is an error.

While the line is out the stack carries no attribute modifiers of its own, so a
swing lands for the holder's bare-handed damage at bare-handed speed - it is a
rope, and hits like one. The tooltip follows, rather than going on promising a
trident's nine. Letting go puts the item's own modifiers back, which is a `set`
of the prototype's value and not a `remove`: on a component the item itself
defines, removing records "this stack has none" rather than "this stack has the
usual ones", and the trident would come back permanently blunt.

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

**The slot shows a rope while the line is out**, which is the only way to see
that state at all. That is not special-cased in the generator: the ability
declares it in the catalog, and any ability may do the same.

```json
"item_swap": {
  "component": "hillysillymod:harpooned",
  "texture": "lead",
  "suffix": "tether"
}
```

The generator recolours vanilla's `lead` sprite into `<ore>_tether`, writes it a
model, and turns the gear's item definition into a
`minecraft:has_component` condition between the two. The mod registers that
component (`ability/AbilityComponents.java`), puts the harpooned entity's id in
it, and the client's model follows — components are network-synchronised, so
nothing else has to be sent. Startup checks that the component the catalog names
is one something actually registers, since a missing one would mean a swap that
silently never happens.

The id is a **UUID, not the entity's network id**: the line is meant to survive
logging out, and network ids are handed out afresh each session, so a saved one
would come back pointing at whatever inherited it.

### The other end of the line

`harpoon_teleport` sticks in what it hits exactly as `harpoon` does, and then
pulls the other way: right click and **you** arrive behind the target, trident in
hand. Behind means behind from the target's point of view — the opposite of the
way it is facing — so a harpoon thrown at something's back closes the distance
without ever entering its view. If that spot is inside a wall the arrival walks
in towards the target until it finds room, and failing that lands on the target
itself, which is somewhere a body demonstrably fits.

| parameter | default | meaning |
| --- | --- | --- |
| `distance` | `1.6` | how far behind the target to arrive, in blocks |
| `max_distance` | `48.0` | the line snaps rather than pulling you further |

It swaps the slot for an **ender pearl** rather than a lead — the line is a
pearl waiting to be spent, not a rope to haul on — and Riptide disables it for
the same reason it disables the other one. Abyssal Aquamarine carries it, one
step up the ocean line from the Drowned Mithril trident it is smithed out of —
diamond gear becomes Mithril, Mithril becomes Abyssal, and the trident goes with
the rest of the set at every step.

The two share their whole mechanism. Attaching and letting go are written once
in `Abilities.java`; each ability supplies only the part in between, which is
what the framework is for. They cannot both go on one ore — they would dress the
same trident in two different textures, and the generator says so rather than
letting one of them quietly win.

### Adding one

Two edits, and the two halves check each other.

**1. Declare it** in `abilities.json`:

```json
"vein_miner": {
  "trigger": "melee_hit",
  "summary": "what it does, one line",
  "tooltip": "Mines %s blocks at once",
  "tooltip_args": "the block count",
  "params": {
    "blocks": { "type": "int", "default": 8, "min": 2, "max": 64, "doc": "how many" }
  }
}
```

Parameter types are `id`, `int`, `number`, `bool` and `choice` (with `values`).
A parameter with no `default` is required. The `tooltip` is written into the
language file for you; its `%s` arguments are whatever the implementation
passes, which is what `tooltip_args` is there to write down.

**2. Implement it** in
`minecraftMod/src/main/java/com/hillysilly/hillysillymod/ability/Abilities.java`
— a factory from settings to behaviour, and one line in the `IMPLEMENTATIONS`
map under the same name:

```java
private static Ability veinMiner(AbilityParams params) {
    final int blocks = params.integer("blocks");
    return new Ability() {
        @Override
        public void onMeleeHit(LivingEntity attacker, LivingEntity target, float damage) { … }

        @Override
        public Component describe() {
            return line("vein_miner", blocks);
        }
    };
}
```

Nothing else changes. Ore definitions can name it on the next run.

A **new kind of trigger** is one edit more: a default method on `Ability`, a
dispatch in `AbilityEvents`, and the trigger name in `TRIGGERS` in
`orekit/abilities.py` paired with the gear it needs. The abilities themselves
never see an event. The harpoon is what that looks like in practice — it added
the `trident` trigger, the `onTridentHit` and `onUsed` hooks, and nothing else
had to change.

An ability that has to **remember something** between one interaction and the
next puts it on the item as a data component, registered in
`ability/AbilityComponents.java`. It then survives a relog, follows the item into
a chest, and — because components are synchronised — lets the item's own model
react to it. That last part is what `item_swap` is built on.

### How it runs

`AbilityEvents` is handed the registered ores once, after the registries are
frozen, and builds item-to-ore maps holding only the gear that actually carries
an ability. An ore without abilities costs nothing; a player wearing none is two
map lookups a tick. Set bonuses are ticked server side only — the client is told
about effects and attribute modifiers by the server, and running both sides would
grant everything twice. They are ticked for **players**, not for every mob
wearing the armour: a hook that ran on every entity in the world would cost far
more than it is worth. The `hurt` trigger has no such limit — it hangs off the
damage event, so a skeleton in reflecting armour reflects.

Effects are granted rather than toggled: re-applied every tick with a short
duration, so they lapse on their own when the armour comes off. Attribute
modifiers *are* toggled, so `onArmorTick` runs even at zero pieces — a modifier
has to be taken back, and the tick where the last piece came off is the one that
does it.

An ability that cannot be built — an unimplemented name, an effect id no mod
registered — is logged and left out. That costs one ability, not the ore, and
not the game.

## Mining tiers past netherite

Vanilla's ladder ends at netherite, and it only ships harvest tags up to
`needs_diamond_tool`. `tiers.json` extends it, weakest tier first:

```json
{ "tiers": ["enderite"] }
```

Two block tags define each tier above diamond:

| tag | holds |
| --- | --- |
| `needs_<tier>_tool` | blocks that require at least this tier |
| `incorrect_for_<tier>_tool` | what this tier's tools *cannot* harvest: the `needs` tags of every tier above it |

Declaring a tier makes the generator write both, add the new `needs` tag to every
weaker tier's "incorrect for" list — vanilla's own tags included, since those are
appendable — and leave the topmost tier's tag empty so it can mine anything.

**Adding a tier needs no Java changes.** The mod resolves an unrecognised tier
name to `hillysillymod:incorrect_for_<tier>_tool`, the tag the generator wrote.
Append `"celestium"` after `"enderite"` and it slots in above it.

The shipped example chains: diamond tools mine Voidsteel, whose tools are
netherite-tier and mine Enderite in the End, whose tools are enderite-tier and
mine Emberglass.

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
short of an access transformer or a mixin reaches them. The mod has three AT
entries already, so the objection is no longer that the door is shut — it is
that neither of these two has been wanted badly enough to open it further. A
definition naming a block without `drops` is therefore an error that says so,
rather than accepting the file and silently doing nothing.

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

An ore's gear is a set: nine items sharing one material's numbers. A special
weapon is the opposite — one item, its own numbers, answering to no tier. They
live in `python_scripts/weapondefs/`, one JSON each, and need no Java.

```json
{
  "name": "anchor",
  "display_name": "Anchor",
  "colors": { "highlight": "#c9d6dd", "base": "#5a6a75", "shadow": "#20282e" },
  "texture": { "shape": "anchor" },

  "durability": 900,
  "damage": 14.0,
  "attack_speed": 0.4,
  "knockback": 1.5,
  "enchantment_value": 8,
  "repair": "minecraft:iron_ingot",

  "recipe": {
    "pattern": [" C ", "#I#", "# #"],
    "key": {
      "C": "minecraft:iron_chain",
      "I": "minecraft:iron_block",
      "#": "minecraft:iron_ingot"
    }
  }
}
```

That is the shipped **Anchor**: fifteen damage on the tooltip and one swing every
two and a half seconds. Vanilla's heaviest weapon, the mace, is 0.6 swings a
second; this is slower still, and hits about half again as hard as a netherite
axe. It knocks things back an extra point and a half, because an anchor should.

| key | default | meaning |
| --- | --- | --- |
| `name` | — | lowercase id; the item is `<modid>:<name>` |
| `display_name` | title-cased `name` | what players see |
| `colors` | — | the three the sprite is painted from |
| `texture` | — | exactly one of `template` (recolour a vanilla item) or `shape` (paint one) |
| `durability` | `500` | uses before breaking |
| `damage` | `7.0` | the attack damage modifier — the tooltip adds the one point every hand has |
| `attack_speed` | `1.6` | **swings per second**, the way a player reads it: a diamond sword is 1.6, vanilla's mace 0.6 |
| `knockback` | `0.0` | extra knockback; left out of the tooltip entirely when zero |
| `enchantment_value` | `10` | how well it takes enchantments |
| `repair` | none | an item id or `#tag` that mends it on an anvil |
| `recipe` | none | a shaped `pattern` + `key`, or a shapeless `ingredients` list |
| `tags` | the four below | which vanilla item tags it joins |

`attack_speed` is the one number written differently from vanilla's own data.
Vanilla stores the *difference* from a bare hand's 4.0, so a mace is `-3.4`;
a definition here says `0.6` and the mod subtracts. Writing the number a player
sees beats writing the number the attribute wants.

By default a weapon joins `enchantable/weapon`, `enchantable/durability`,
`enchantable/fire_aspect` and `breaks_decorated_pots` — the tags vanilla puts
its own heavy weapon in, and the reason the thing can be enchanted at all.

### Sprites for things vanilla has no art for

`"texture": { "template": "iron_sword" }` recolours a vanilla item, exactly as an
ore's gear does. But vanilla has no anchor, so a weapon may instead name a
**shape** — a function in `orekit/shapes.py` that returns the set of pixels that
are solid:

```python
def _anchor():
    solid = set()
    disc(7.5, 2.0, 2.4, 1.2)      # the ring you shackle the chain to
    bar(7, 8, 3, 13)              # the shank
    bar(3, 12, 5, 6)              # the stock
    ...
```

Shading is not the shape's business. `paint()` derives it from the mask itself —
a pixel with open sky above it is a highlight, one with open air below it is a
shadow — and runs the result through the same shadow → base → highlight ramp as
every other texture here. A silhouette comes out looking drawn without anyone
drawing it. Adding a shape is one function and one line in `SHAPES`.

### Recipes are checked against the jar

The generator refuses a recipe naming a vanilla item the built-against version
does not have:

```
error: anchor: the recipe names minecraft:chain, which Minecraft 26.2 does not have
```

Ids get renamed between versions — a plain chain became an `iron_chain` — and a
data pack naming a missing one fails quietly at load, long after the mistake.
The jar lists every item it ships, so the generator asks it.

### `scaling` — a weapon the player resizes

The **Ruyi Jingu Bang**, the Monkey King's staff, which in Journey to the West
is taken from the Dragon King's undersea palace — it was the pillar that settled
the seas before it was a weapon, which is as good a reason as any for it to be
here.

Its length is a whole number of blocks the player changes in the hand, and its
three numbers all follow from it:

```
damage = damage_per_block x length      4.0 x 3 = 12
reach  = reach_per_block  x length      1.0 x 3 = 3
speed  = speed_constant / length        4.8 / 3 = 1.6, clamped to 0.35 .. 2.5
```

| length | damage | reach | speed | dps | |
| --- | --- | --- | --- | --- | --- |
| 1 | 4.0 | 1 | 2.50 | 10.0 | the clamp bites |
| 3 | 12.0 | 3 | **1.60** | 19.2 | a sword's swing rate |
| 4 | 16.0 | 4 | 1.20 | 19.2 | its resting length |
| 8 | 32.0 | 8 | 0.60 | 19.2 | |
| 12 | 48.0 | 12 | 0.40 | 19.2 | |

`damage_per_block` is set from a single calibration point: at 1.6 attacks a
second — a diamond sword's rate, which the staff reaches at length 3 — it hits
for 12. Everything else follows. For scale, a diamond sword is 7 damage at that
speed and a netherite one 8.

**Damage per second is flat, and that is deliberate.** Damage rises with length
while speed falls with it, so growing the staff is a *trade* — reach and per-hit
weight against swings — rather than an upgrade. Long is for hitting things you
cannot reach and for punching through armour; short is for killing something
small before it kills you. The one number that would turn it into a power ladder
is `damage_per_block`, which is why it sits at the top of the block.

Length 1 is the exception: the speed clamp bites there, so the smallest setting
really is weaker rather than merely different.

| key | default | meaning |
| --- | --- | --- |
| `min_length` / `max_length` | `1` / `12` | the stops |
| `length` | `min_length` | what it is in hand to begin with |
| `damage_per_block` | `2.5` | |
| `reach_per_block` | `1.0` | so reach *is* the length, in blocks |
| `speed_constant` | `4.8` | divided by the length |
| `min_speed` / `max_speed` | `0.35` / `2.5` | the clamp on the division |

A definition with `scaling` must **not** also set `damage` or `attack_speed`.
Both are derived, so writing them by hand tunes a number the game overwrites on
the first click, and the generator says so rather than letting it happen.

### `placed` — the staff in the ground, and Worthiness

`"placed": true` gives a weapon a block form. For the Jingu Bang that is the
point of it: in Journey to the West the staff is not crafted, it is *pulled*,
and only by the one it answers to.

It stands at its **full length** — twelve blocks — and it is a *column* of
blocks to get there rather than one block. That is forced, not chosen: a block
model's elements are confined to −16..32, so nothing over three blocks tall can
be drawn as a single block however it is shaped. The item model escapes that by
scaling its transform; a block in the world has no equivalent. So the generator
writes three models — `_base` with the lower flourish, `_shaft` plain, `_tip`
with the upper one — and a `part` property picks between them.

Placement is all or nothing. `getStateForPlacement` walks the twelve blocks up
front and returns null if any of them is occupied, so the item does nothing
rather than leaving a stump; `setPlacedBy` then fills the column. Every segment
but the base requires the same block beneath it, so taking one away drops the
rest the way sugar cane falls, and a creative player breaking the middle cannot
leave a length of staff hanging over the gap.

A fourth model, the one the *item* points at, is the whole staff squeezed into
a single block with both flourishes scaled to 42% so they do not pass through
one another. Without it the creative tab would show the base segment, which on
its own is a gold stub that says nothing about what it is part of.

The block is **indestructible** — bedrock's own strength numbers — so mining it
is not slow, it is impossible. The only way it ever moves is by left-clicking
it, which routes into `Block.attack` and asks one question:

| | |
| --- | --- |
| carries **Worthiness** | the whole column goes, the staff lands in your inventory at its longest, and a line says so |
| does not | thrown back and up, **10 damage**, and *"You are not worthy."* above the hotbar |

The message uses `ServerPlayer.sendSystemMessage(component, true)` — the
overlay flag — which is the slot the build limit already talks in. A chat line
would be the wrong register for a refusal.

Creative is let through untouched, so whoever is building with it can pick it
back up the ordinary way. The block has **no recipe and no loot table**, and
neither does the staff — `weapondefs/jingu_bang.json` omits `recipe`
deliberately and says so in a `_recipe` note. There is no way to make one. The
only Ruyi Jingu Bang that will ever exist is the one standing in the world,
and the only way to hold it is to be worthy of it; until something generates
that encounter, the placed block is creative-only.

That is the whole design, and a recipe would undo it. A staff you can craft
from nine gold blocks is a good weapon; a staff you have to find and be judged
by is the one from the story.

`hillysillymod:worthiness` is a plain marker — no attributes, no ticking
behaviour — and **nothing grants it yet**. That is deliberate rather than
unfinished: whatever earns the right to pull the staff belongs to the encounter
that places it, and that encounter does not exist. Until it does, the effect is
reachable by command and the staff is immovable to everyone else, which is the
correct behaviour for a thing that settled the seas.

Two traps this hit, both worth keeping:

- **The block atlas stitches `textures/block` and nothing else.** A block model
  pointing at an `item/` texture renders as the missing-texture chequer, so the
  staff's sheet is written twice, once under each prefix. That is the whole
  cost of the duplication and the reason for it.
- **Static fields initialise in source order.** `PLACED` is declared above
  `ENTRIES` because `registerAll()` fills the first while building the second;
  below it, the list is still null when the first placed weapon is reached and
  the mod dies in its constructor with an `ExceptionInInitializerError` that
  names neither field.

### Sword enchantments, and a tag chain that runs one way

The staff is in **`minecraft:swords`**, and that one tag is the whole of it:

```
swords → enchantable/melee_weapon → enchantable/sharp_weapon   Sharpness, Smite, Bane
                                  → enchantable/fire_aspect    Fire Aspect
       → enchantable/sweeping                                  Sweeping Edge
       → enchantable/durability                                Unbreaking, Mending
```

It did not get them from the default weapon tags, and the reason is worth
knowing because it looks like it should have worked. The defaults put an item
directly into `enchantable/weapon` — but Sharpness asks for
`#minecraft:enchantable/sharp_weapon`, and `weapon` *contains* `sharp_weapon`
rather than the other way round:

```json
"enchantable/weapon":       ["#minecraft:enchantable/sharp_weapon", "minecraft:mace"]
"enchantable/sharp_weapon": ["#minecraft:enchantable/melee_weapon", "#minecraft:axes"]
```

Membership runs inward, not outward. Being in the outer tag grants nothing from
the inner one, so the staff was enchantable in name and not in fact.

The anchor keeps the defaults on purpose: they are the tags vanilla puts the
**mace** in, and the mace does not take Sharpness either. A heavy blunt thing
and a staff want different lists.

### How the resizing actually works

Right click grows it a block, sneak and right click shrinks it. The length lives
on the stack as a data component, and the attributes are **rewritten onto the
stack** when it changes rather than computed when asked.

That is the decision worth knowing. Attributes reach the game through the
`ATTRIBUTE_MODIFIERS` component — which the client already syncs and the tooltip
already reads — so rewriting it once per click means nothing else has to know
this item is unusual. Computing the numbers on demand would mean overriding
several things and then keeping the displayed tooltip in step by hand.

One trap: `ENTITY_INTERACTION_RANGE` has a **base of 3**, so a staff meant to
reach four blocks adds one and a staff meant to reach one subtracts two. Writing
the wanted reach straight into the modifier would silently add three to all of
it.

### A 3D model that grows with it

The staff is a real model with `elements`, not a flat sprite, and there is a
separate one for every length. `minecraft:component` is a registered
**select** property, so the client picks the model straight off the number the
stack already carries — no code, no packets, nothing to keep in step:

```json
{ "type": "minecraft:select",
  "property": "minecraft:component",
  "component": "hillysillymod:length",
  "cases": [ { "when": 4, "model": { "type": "minecraft:model",
                                     "model": "hillysillymod:item/jingu_bang_4" } } ],
  "fallback": { "type": "minecraft:model", "model": "hillysillymod:item/jingu_bang_4" } }
```

Three things are worth knowing about how it is built.

**The geometry is identical at every length; only the display scale differs.**
A model's elements are confined to -16..32, which is three blocks, and a
twelve-block staff does not fit in that box however it is drawn. Scaling the
transform is the only way to be longer than the space the model lives in. At
the crafted length of four the scale is vanilla's own 0.85, and it runs from
0.21 at length 1 to 2.55 at length 12 — comfortably inside the 4.0 cap that
transforms are clamped to.

**The rod lies on the sword diagonal.** It is built along x and turned 45
degrees about z, which is exactly the diagonal a sword *sprite* is drawn on.
That is what lets vanilla's `handheld` transform numbers hold it correctly:
they were written for a blade drawn corner to corner, and a rod on that
diagonal is the same shape to them. A model with its own `elements` has no
parent to inherit those from, so they are written out per model.

**The inventory does not grow.** `gui`, `ground` and `fixed` keep a constant
scale and, through an outer select on `minecraft:display_context`, the flat
sprite:

```json
{ "type": "minecraft:select", "property": "minecraft:display_context",
  "cases": [ { "when": ["gui", "fixed", "ground"], "model": ... } ],
  "fallback": ...the length select... }
```

A twelve-block staff drawn at three times size would simply overflow a slot,
and the tooltip already says how long it is. Only the hands grow.

The 3D faces read from a sheet of their own: shaft on the left half, gold band
on the right. Both are shaded **across** their width and flat along their
length, because the long faces stretch one eight-pixel column over forty-odd
units — anything varying along that axis smears, and anything varying across it
becomes the highlight running down a cylinder.

> **Not verified in game.** Item model definitions are client assets, so a
> headless server never reads them: `runGameTestServer` cannot tell you whether
> this renders, only that the JSON parses. The geometry has been projected and
> looked at, and the scales checked against the clamp, but the transforms are
> the part that wants `runClient`.

## The electric eel rod

A fishing rod that bites back. Everything about casting, reeling and catching
fish is vanilla's and is left alone — `ElectricEelRod extends FishingRodItem`
and overrides nothing. What it adds happens at the other end of the line:
while the bobber has something alive on it, that something is
**Electrocuted**, and each jolt costs the rod a point of durability.

The shock is watched for on the *player's* tick rather than from inside the
bobber, and that is not laziness. `FishingRodItem.use` spawns vanilla's own
`FishingHook`; there is nothing of ours in it to ask. What there is, is
`Player.fishing` — public, and the line straight back to the hook — and
`FishingHook.getHookedIn()`, also public. Between them the whole feature needs
no custom entity at all.

| | |
| --- | --- |
| jolt every | 15 ticks, paced off the hook's own tick count |
| effect | Electrocuted, 70 ticks — longer than the gap, so a held catch stays lit and letting go is not an escape |
| cost | 1 durability per jolt, out of 160 |
| crafted from | vanilla's rod pattern with the eel's spine down the shaft |

The sprite is vanilla's `fishing_rod` and `fishing_rod_cast` recoloured, and
the item definition is written by hand rather than through `_item_model`'s
component swap: a rod's look follows `minecraft:fishing_rod/cast`, which is a
*select property*, not a data component.

Both sprites go through `recolor_terrain` rather than `recolor_all`. Five
sixths of vanilla's rod sits in the bottom third of the luminance range, so
normalising it against its own extremes drops the entire shaft into shadow and
leaves a black rod with one bright line. Anchoring to a fixed span puts the
wood mid-palette where it can be seen — the same argument the terrain blocks
made, for the same reason.

### Electrocuted, and four hearts vanilla will not give you

`hillysillymod:electrocuted` is built as a poison rather than as a stun:
−20% movement speed, and a point of damage every 20 ticks, halving per level
and floored at 11. The floor is not a taste call: a hit sets
`invulnerableTime` to 20, and while that is above 10 a second hit of the same
size is discarded outright, so anything under 11 ticks would be a faster
effect that did strictly less damage.

**The jolt is paced off the victim's tick count, not the effect's remaining
duration**, and that is the fix for a bug worth remembering. The obvious way,
and vanilla's own for poison, is `shouldApplyEffectTickThisTick` returning
`duration % interval == 0`. It works for an effect applied once and starves
completely for one that is refreshed: the rod re-applies this every 15 ticks
with a 70-tick duration, so the remaining duration only ever walked 70 down to
56 and never reached a multiple of the interval at all. The rod did nothing
while the line was live and started working the moment it was put away.
`tickCount` cannot be reset by a refresh, so pacing off it is immune to how
often — or by how many sources — the effect is re-applied.

Stunning is unpleasant to be on the receiving end of and
invisible to everyone else; a drain that slows you and shows in your own
hearts says the same thing, keeps the fight moving, and is something a player
can react to.

The hearts are the interesting part. Vanilla has exactly three heart colours
— poisoned, withered, frozen — and no way at all to add a fourth:
`Hud.HeartType` is package private, `forPlayer` is private, and it reads a
fixed list of effects. So `ElectricHearts` does not replace the health bar, it
**draws over it**: a gold heart blitted on top of each red one, added directly
above `ForgeLayeredDraw.HEALTH_BAR`, leaving the ordinary HUD untouched
whenever the effect is off.

The price of drawing over rather than replacing is that the layout has to be
computed twice and the copy has to agree with vanilla's to the pixel, so the
loop mirrors `Hud.extractHearts` line for line — including two details that
look like noise and are not:

- **The low-health shake** comes out of a random reseeded every frame from
  `Hud.tickCount`. That field is access-transformed for this and nothing else;
  seeding differently would make the overlay shake *against* the hearts
  underneath instead of with them.
- **`JITTER_SEED` is an `int`.** Vanilla multiplies its tick count by 312871 as
  an int and only widens the result to seed with, so the product wraps after
  about six minutes of world time. A `long` here would not wrap, and the two
  would part company for the rest of the session.

Absorption hearts are skipped: they are vanilla's own yellow already and are
not this effect's to recolour.

The heart sprites themselves are vanilla's recoloured, for the same reason the
geometry is copied — they have to line up with the containers underneath to
the pixel, and the surest way to match a shape is to start from it. They go
through `recolor_terrain` too, and more starkly than the rod: a vanilla heart
is three colours and two of them are within twenty levels of each other, so
normalising flattens the whole sprite onto the dark end.

## Effect icons

`emit_effects` writes the 18×18 icon beside each effect in the inventory.
Eighteen is vanilla's size and is not negotiable; the effect list blits it at
18 whatever it actually is.

Two icons, two different techniques, and the difference is the point:

- **Worthiness is a swirl**, drawn as a *distance field*. The obvious way —
  decide per pixel whether its angle is near `r × turns` — breaks the spiral
  into dashes, because the arm's angular width has to shrink as r grows to keep
  a constant thickness and the rounding does not cooperate at eighteen pixels.
  Walking the arm instead and keeping each pixel's distance to the nearest
  sample gives continuity for free, and the taper with it.
- **Electrocuted is a bolt**, drawn *by hand* as a pixel mask. A distance field
  down a polyline rounds every corner, and a bolt is nothing but corners. The
  upper stroke falls left, the middle juts right, and the lower stroke falls
  away from that jut — the offset between the two strokes is the whole read.

Both get a one-pixel rim of shadow *outside* the shape rather than inside it.
Inside would eat a fifth of an eighteen-pixel glyph; outside costs nothing and
is what keeps the icon legible against the pale strip behind the effect list.

Sprite paths matter here and are easy to get wrong. Vanilla's **gui** atlas has
two directory sources — `gui/sprites` with no prefix, and `mob_effect` with the
prefix `mob_effect/` — and a directory source scans *every* namespace. So
`assets/hillysillymod/textures/mob_effect/worthiness.png` is stitched as
`hillysillymod:mob_effect/worthiness` with no atlas file of our own, and the
electrocuted hearts land under `textures/gui/sprites/hud/heart/` for the same
reason.

## Terrain blocks

The smallest thing this generator makes. An ore brings a material and a set of
gear; a special weapon brings the numbers behind a swing. A terrain block is
just itself — sea stone is stone that happens to be blue. They live in
`python_scripts/blockdefs/`, one JSON each, and need no Java.

```json
{
  "name": "sea_stone",
  "display_name": "Sea Stone",
  "colors": { "highlight": "#a9c6d6", "base": "#5d7f91", "shadow": "#2b3f4e" },
  "template": "stone",

  "requires_tool": true,
  "hardness": 1.5,
  "blast_resistance": 6.0,
  "sound": "stone",
  "map_color": "color_light_blue",

  "drops": "hillysillymod:sea_cobblestone",
  "smelting": { "from": "hillysillymod:sea_cobblestone", "experience": 0.1 }
}
```

Three ship, and they are a set the way vanilla's are: **Sea Stone** breaks into
**Sea Cobblestone**, which smelts back into Sea Stone, and **Sea Dirt** is the
silt underneath. Sea cobblestone and sea dirt are each eight of the vanilla
block around one prismarine shard, so the whole family is reachable without
touching worldgen.

| key | default | meaning |
| --- | --- | --- |
| `name` | — | lowercase id; the block is `<modid>:<name>` |
| `display_name` | title-cased `name` | what players see |
| `colors` | — | the three the texture is painted from |
| `template` | — | the vanilla block whose grain it borrows — `stone`, `cobblestone`, `dirt`, `gravel`, `prismarine`, … |
| `contrast` | `1.0` | scales how much of the palette the grain uses; see below |
| `tool` | `pickaxe` | which tool breaks it faster — `pickaxe`, `shovel`, `axe`, `hoe`, `none` |
| `requires_tool` | `false` | whether the right tool is needed to get anything at all |
| `harvest_level` | `none` | the *tier* required, if any: `stone`, `iron`, `diamond`, `netherite`, or a custom one |
| `hardness` | `1.5` | how long it takes to break |
| `blast_resistance` | `6.0` | how well it survives explosions |
| `sound` | `stone` | break and step sounds |
| `map_color` | `stone` | the colour it shows as on a map |
| `drops` | itself | another block to drop instead, with silk touch giving this one back |
| `recipe` | none | a shaped `pattern` + `key`, or a shapeless `ingredients` list |
| `smelting` | none | `from`, plus optional `experience`, `time` and `blasting` |

### Why `requires_tool` is separate from `harvest_level`

An ore can get away with one field for both, because every ore needs at least a
stone pickaxe — so naming the tier also says a tool is needed. Ground cannot.
There are three states, not two:

| | dirt | stone | an ore |
| --- | --- | --- | --- |
| drops for bare hands | yes | no | no |
| needs a *tier* by name | no | no | yes |

Vanilla has no `needs_wooden_tool` tag precisely because the middle state is a
property of the block rather than a tag, so it is a flag here too. Naming a
`harvest_level` implies `requires_tool`; saying both, contradicting each other,
is an error rather than something the generator quietly picks a side of. So is
requiring a tool while setting `"tool": "none"`, which would be a block nobody
could ever collect.

### Ground keeps its own contrast

Every other texture here is normalised: the darkest pixel of the region becomes
the shadow colour, the brightest becomes the highlight, and every material
fills its whole palette. That is right for a gem, which should glint, and wrong
for ground.

Vanilla's terrain textures differ enormously in how contrasty they are, and the
difference *is* the art:

| texture | luminance span | reads as |
| --- | --- | --- |
| `stone` | 39 | smooth rock |
| `dirt` | 77 | loose soil |
| `cobblestone` | 99 | separate lumps |
| `coarse_dirt` | 108 | grit |

Stretching all four to fill the palette erases exactly that, and the flatter the
source the worse it gets — normalised stone turns its subtle grain into bright
streaks vanilla stone does not have. So `recolor_terrain` anchors the ramp to a
**fixed** span instead of the texture's own: the mean pixel sits mid-palette and
`REFERENCE_SPAN` (110, about the most contrasty ground vanilla draws) covers the
whole of it. Flat stays flat, lumpy stays lumpy. `contrast` scales that if a
definition wants to argue.

### The two sides check each other

`sound` and `map_color` are closed lists. The generator refuses a name outside
`orekit/blocks.py`'s, and the index it writes carries both lists so that
`BlockContent.checkVocabulary` can report, at startup, anything the generator
*allows* that the Java side has no `SoundType` or `MapColor` for. The same
contract the ability catalog keeps, for the same reason: adding a sound on one
side and forgetting the other would otherwise show up as a block that sounds
wrong, months later, if at all.

Blocks referring to each other are resolved in a second pass once every
definition has been read, the way smithing bases are — a `drops` or
`smelting.from` naming this mod's namespace has to be a block that exists:

```
error: blockdefs/sea_stone.json: "drops" names hillysillymod:sea_marble,
       which is not a block in blockdefs (known: sea_cobblestone, sea_dirt, sea_stone)
```

Nothing else would catch that. A loot table naming a block that does not exist
loads without complaint and drops nothing.

## Mob trophies

Every mob drops one item that nothing else in the game drops. They are declared
beside the mob in `orekit/emit.py` — a `trophy` block on the mob's own dict —
and need no Java beyond a name.

| mob | trophy | drawn from |
| --- | --- | --- |
| Sea Dragon | Sea Dragon Scale | painted — `scale` |
| Merfolk | Merfolk Pearl | painted — `pearl` |
| Deepshell Tortoise | Ancient Scute | painted — `scute` |
| Typhoon Spirit | Typhoon Rod | `breeze_rod`, recoloured |
| Electric Eel | Eel Spine | painted — `spine` |
| Shark | Shark Tooth | painted — `tooth` |
| Crab | Crab Claw | painted — `claw` |
| Jellyfish | Venom Sac | painted — `sac` |
| Anglerfish | Anglerfish Lure | painted — `lure` |
| Giant Squid | Kraken Beak | painted — `beak` |
| Barracuda | Barracuda Fin | `phantom_membrane`, recoloured |
| Hermit Crab | Hermit Shell | painted — `shell` |
| Coelacanth | Fossil Scale | painted — `fossil` |

Eleven of the thirteen are painted from scratch in `orekit/shapes.py`. Only the
typhoon rod and the barracuda fin are recoloured vanilla sprites, because a rod
and a thin membrane are two things vanilla already draws well and a painted one
would be a worse copy. Everything else is its own shape: a recoloured
`quartz` is a *cluster* of shards, which is fine as a mineral and wrong as a
tooth, since what makes a tooth read is that there is exactly one of it.

### Relief: when an outline is not enough

An outline carries a thing whose shape is all it has — an anchor, a claw, a
tooth. It cannot carry a thing whose **surface** is the point. A scale has a
ridge down it, a fossil has growth rings, a spiral shell is a spiral and nothing
else, and none of that touches the silhouette.

So a shape may return a dict of pixel → tone adjustment instead of a bare set.
The keys are still the solid pixels, so `set(shape)` reads either kind:

```python
drawn = SHAPES[shape]()
relief = drawn if isinstance(drawn, dict) else {}
solid = set(drawn)
```

The values are **added** to the rim light rather than replacing it, so a shape
still gets its edge for free and only has to describe what makes its own surface
different. The hermit shell is the clearest case — its coil is an Archimedean
spiral traced about a point inside the body and cut two pixels wide so it
survives at one sixteenth of a sprite:

```python
cx, cy = 8.6, 6.6
while theta < 12.4:
    r = 0.54 * theta
    ...
    relief[key] = -0.34
```

An earlier version struck that spiral about a point *outside* the shell, which
put nearly every groove pixel off the edge and left a plain brown lump. Looking
at the sprite is the only thing that catches that.

### Two pools, not one

A trophy is added beside what the mob already dropped rather than replacing it:

```
sea_dragon    sea_dragon_scale x2-4 (+looting)  |  abyssal_aquamarine x2-5
shark         shark_tooth x1-3 (+looting)       |  cod x1-3
jellyfish     venom_sac x0-1 (+looting)         |  slime_ball x1-3
```

The ordinary drop is what the animal is *made of* — a shark is fish, an eel is
copper — and the sea dragon's is the ore it shares a habitat with, which is
load-bearing for the ocean progression in [the smithing chain](#smithing--gear-you-upgrade-instead-of-craft).
Replacing it would have quietly cost the dragon its place in that chain. The
trophy is the reason to hunt a *particular* one.

Looting applies to the trophy pool only. The ordinary pool is the animal's body,
not a prize. A rare trophy is written as a roll range starting at zero
(`"count": (0, 1)`) rather than as a separate chance field — the pool's own roll
count already expresses it.

### No definition record

This is the only content here with no schema behind it. An ore has numbers, a
weapon has a swing, a terrain block has a hardness; a trophy has a name and a
sprite. So `/hillysilly_trophies/index.json` carries ids and nothing else, and
`TrophyContent` registers a plain `Item` for each — there would be nothing to
put in a definition but the name already in the list.

### The five that had grown their own copy

Adding this folded five mobs back into `_mob_extras`. The sea dragon, merfolk,
tortoise, typhoon spirit and electric eel all predate that helper and each kept
a private copy of the spawn-egg, loot-table and biome-modifier code; the only
thing that differed between them was how many ordinary drops the mob gives,
which is now `drop_rolls`. Giving every mob a trophy meant editing that block
either once or six times.

## Meat

Ten of the thirteen mobs drop a cut you can eat. Declared beside the mob as a
`meat` block on its own dict, the same way its trophy is.

| mob | raw | cooked | | |
| --- | --- | --- | --- | --- |
| Sea Dragon | Raw Dragon Flank | Cooked Dragon Flank | 4 → **10** | the best food in the pack |
| Deepshell Tortoise | Raw Tortoise Meat | Cooked Tortoise Meat | 3 → 8 | |
| Shark | Raw Shark | Cooked Shark | 3 → 8 | |
| Electric Eel | Raw Eel | Cooked Eel | 2 → 6 | |
| Crab | Raw Crab Leg | Cooked Crab Leg | 2 → 6 | goes scarlet, not brown |
| Giant Squid | Raw Calamari | Cooked Calamari | 2 → 6 | |
| Barracuda | Raw Barracuda | Cooked Barracuda | 2 → 6 | |
| Anglerfish | Raw Anglerfish | Cooked Anglerfish | 2 → 5 | |
| Hermit Crab | Raw Hermit Crab Tail | Cooked Hermit Crab Tail | 2 → 5 | also scarlet |
| Coelacanth | Raw Coelacanth | — | **1** | see below |

For scale, vanilla's own: raw cod 2, cooked cod 5, steak 8. So a cooked dragon
flank beats a steak and everything else sits inside the range vanilla uses.

### Three mobs have no meat, each for a different reason

Not an oversight, and worth stating because "which mobs did you miss" is the
first question the table invites:

- **Merfolk** are people. The mod already treats them differently everywhere
  else — they are the only neutral mob here — and this is the same line.
- **The typhoon spirit** is weather with a face. There is nothing to cut.
- **The jellyfish** is water held in a bag. It already drops a venom sac, which
  is the only part of it that is anything.

### The coelacanth is edible and not worth eating

One hunger, no cooked form, and no recipe to make one. A real coelacanth is oil,
wax and urea, and is not eaten by anyone who has a choice; cooking does not
help. The numbers say that rather than a tooltip — the same argument
[sunken silver](#ores--the-original-system) makes about being a deliberately
unremarkable material.

### One shape, two palettes

A cut's raw and cooked forms share a silhouette and differ only in colour, which
is how vanilla draws its own: cooked cod is the same fish as raw cod, browner. A
second silhouette would say the cooking changed its shape.

Five shapes cover all ten cuts:

| shape | cuts |
| --- | --- |
| `flank` | dragon, tortoise — a marbled haunch with the bone in |
| `steak` | shark — a cross-cut round with the vertebra in the middle |
| `fillet` | eel, anglerfish, barracuda, coelacanth |
| `crab_leg` | crab, hermit crab |
| `calamari` | giant squid |

Shark gets its own because shark is sold in steaks rather than fillets, and one
round slice among four slabs is worth more than a fifth palette.

**Cooked crab is scarlet, not brown.** A crab does not brown, it goes red, and
using the standard cooked palette there would have been the one place this set
looked generated rather than cooked.

### At sixteen pixels, a pattern is noise

Three attempts at the meat surfaces, and the first two were wrong in the same
way. Both are worth recording because the mistake is easy to repeat.

1. **A sine of x and y.** Every cut got `0.15 * sin(x * 1.5 + y * 0.5)` or some
   near relative, which is regular diagonal stripes — corduroy, on all four
   shapes at once. It also made them look like each other, since they were
   literally wearing the same pattern.
2. **Chevron flakes.** A real fillet comes apart in nested Vs, so that is what
   was drawn. It broke into a mass of rounded cells: at sixteen pixels a period
   of two or three wraps two or three times across the sprite, and what is left
   is texture noise rather than structure.

What works is what vanilla's own food does — **a handful of large patches and
one or two deliberate lines**:

- soft value noise at a scale of three to four pixels, so two or three patches
  cover the whole sprite;
- one intentional feature apiece: a seam along the fillet, marbled fat over the
  threshold on the flank, the vertebra in the steak, stepped plate edges on the
  crab leg, suckers on the tentacle;
- and a gentle gradient, so the cut has a top and a bottom.

`_mottle` in `orekit/shapes.py` is the primitive all of that needs: smooth value
noise, bilinear with a smoothstep, deterministic so a run does not rewrite every
texture.

### One shape, many sprites

`paint()` takes a **seed**, and the meat passes each cut's own id:

```python
shapes.paint(meat["shape"], palette, cut["id"])
```

The seed drives both the noise and the outline — a fillet's length, height,
bend and which end is the thick one all vary with it. Four cuts share `fillet`,
and without this they are one item in four colours however well each is shaded.
Being derived from the id rather than from a counter means a cut's sprite does
not change when another is added next to it.

### Cooking, and being cooked

Each cooked form gets all three of vanilla's recipes — furnace at 200 ticks,
smoker at 100, campfire at 600 — so a smoker is worth building for these like
anything else.

A mob killed by fire drops its meat already cooked, the courtesy vanilla does a
pig that walks into lava:

```json
{ "function": "minecraft:furnace_smelt",
  "conditions": [{ "condition": "minecraft:entity_properties", "entity": "this",
                   "predicate": { "flags": { "is_on_fire": true } } }] }
```

Only for cuts that have a cooked form. The coelacanth is excluded, which falls
out of the data rather than being special-cased.

### Three mobs stopped dropping fish

The shark and barracuda dropped `minecraft:cod`; the coelacanth dropped a
tropical fish. Those were always stand-ins for meat of their own, so having the
real thing they drop no stand-in — `drop` is optional now, and those three have
a trophy and a cut and nothing else.

### A food has a schema; a trophy does not

`/hillysilly_foods/index.json` carries numbers, where the trophies' index
carries only names, and that is the whole reason they are separate systems:

```json
{ "foods": [ { "id": "cooked_dragon_flank", "nutrition": 10, "saturation": 1.2 } ] }
```

`saturation` is the saturation **modifier**, not the saturation — vanilla
multiplies it by the nutrition, which is why steak is written `0.8` rather than
a number that looks like hunger. `FoodContent` builds a `FoodProperties` per
entry and refuses one with nutrition at or below zero: an edible item that does
nothing looks like a bug to whoever eats it and gives no hint where to look.

## Depth bands

`seabands.json` splits the Deep Sea by height into bands that decide how far you
can see. Listed from the floor up; each runs from the previous one's `max_y` to
its own, and the last has none and runs to the top of the dimension.

```json
{
  "bands": [
    { "name": "abyss", "max_y": 75,
      "fog_start": 0.5, "fog_end": 6.0, "fog_color": "#04070c",
      "night_vision": false, "darkness": true },
    { "name": "deep_sea", "max_y": 150,
      "fog_start": 2.0, "fog_end": 18.0, "fog_color": "#08202e",
      "night_vision": false, "darkness": false }
  ]
}
```

`blend` sits beside `bands` at the top level and is how many blocks a boundary
takes to cross — see below.

| key | default | meaning |
| --- | --- | --- |
| `name` | — | lowercase id |
| `display_name` | title-cased `name` | |
| `max_y` | — | exclusive ceiling. The topmost band must **not** set one |
| `fog_start` | `0.0` | where the water begins to close in, in blocks |
| `fog_end` | `64.0` | where it becomes opaque |
| `fog_color` | `#0a2030` | the colour it closes in to |
| `night_vision` | `true` | whether a potion may push `fog_end` further out |
| `darkness` | `false` | apply the warden's own darkness effect on top |

The generator checks that the bands tile the dimension exactly: no overlaps, no
gaps, none reaching past the top, and `fog_start` below `fog_end`. Getting any
of that wrong is a band that silently never applies.

### Boundaries fade

A hard switch at a single y is visible as a snap: the water changes colour and
reach between one block and the next, in the middle of a swim. So `blend` — five
blocks by default — mixes the two bands across a window centred on the boundary,
two and a half blocks either side:

```
fog_end across the abyss/deep boundary at y = 75

  y ≤ 72.5   6.0     the abyss, unmixed
  y = 74.0    9.6
  y = 75.0   12.0     exactly half and half
  y = 76.0   14.4
  y ≥ 77.5  18.0     the deep, unmixed
```

Three things make that work:

- **The height is a double, not a block y.** Rounding to the block would step
  five times instead of once, which is a worse snap than the one this replaces.
- **`t` never exceeds a half.** Past the boundary the roles swap and the other
  band becomes the one you are in, so the two halves of the window meet at the
  same value and the curve is continuous across the line rather than jumping at
  it.
- **The flags do not interpolate.** Half way across, `night_vision` would have
  to be both true and false at once, so it and `darkness` come from the band you
  are actually in. Since `t` never exceeds a half, that is always the band with
  the greater share.

The generator refuses a `blend` wider than the thinnest band, because a window
that wide would reach past its neighbour into the band beyond, which this does
not mix. Set it to `0` for a hard edge.

### Why these are not biomes

The obvious first idea, and it fails twice:

- Minecraft's flat generator takes **one fixed biome** for the whole world and
  cannot vary it by height. Biomes that changed with depth would mean replacing
  the generator, and with it the clean water column the dimension is made of.
- Fog **distance is not a biome property**. A biome picks the water's colour.
  How far you see through it is decided by the client at render time, which is
  the one place a biome cannot reach.

So a band is chosen from the player's own y, every frame, in
`client/SeaFog`.

### Night vision, and why it needed doing

Vanilla already widens underwater fog when you drink night vision. So "the deep
should not care about it" is a thing to implement, not a thing that happens by
itself:

```java
if (band.nightVision()) {
    event.setFarPlaneDistance(Math.max(band.fogEnd(), event.getFarPlaneDistance()));
} else {
    event.setFarPlaneDistance(band.fogEnd());
}
```

Up top a potion can still push the water back; down below the band's number is
final. Either way the potion still brightens what is within reach — it is the
water that ends where it ends.

**`ViewportEvent.RenderFog` is cancellable, and on this bus a listener cancels by
returning `true`.** Forge applies the new plane distances only if the event was
cancelled, so a listener that sets them and returns false does nothing at all,
silently.

### The anglerfish lights it

The lure places a real light block, because Minecraft has no dynamic lighting.
It is tied to **lurking**, not to being alive: each block change relights the
chunk, and a lunging fish changes block every tick. Going dark during the lunge
is the better mechanic anyway — you see a light in the dark, you swim towards
it, and the light goes out.

It only ever lights empty water or air, only removes a light still its own, and
puts it out in `remove()` so that death, despawn, chunk unload and commands are
all covered. The position is not saved: on reload the fish lights its lure again
on the first tick.

## The Sea Dragon

The Deep Sea used to be water and nothing else. Now something lives in it.

A serpent that swims on the dolphin's smooth controls rather than a land mob's
step-turn-step, hits for nine, and follows you thirty blocks to do it - four
blocks long at its smallest and twelve at its largest.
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

### One thing to know before writing another model

`state.yRot` on a living render state is **already** the head turned relative to
the body. The renderer computes it as `wrapDegrees(headRot - bodyRot)` and has
rotated the whole model by `bodyRot` before `setupAnim` is called.

Subtracting `bodyRot` again looks reasonable and is not: it is an absolute yaw
anywhere in -180..180, so the result swings through arbitrary angles as the
animal turns. On a mob whose body takes that value, the whole thing appears to
swim sideways at whatever it is chasing. Four of the five models here had it,
and all four are fixed; the typhoon spirit never did, because it was written
from the dolphin, which uses `state.yRot` straight.

Use `state.yRot` as it comes. `state.xRot` *is* absolute pitch and can be
applied directly, which is why it was never wrong.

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

By this point the Deep Sea had seven inhabitants and all seven were, underneath,
the same thing: something that sees you, swims over, and bites. The differences
were real but they were differences of *degree* - how fast, how hard, what
special case fires on a hit.

These six are not that. Each one is built around a category the mod did not have
at all, and several of them would be poor mobs on their own merits while being
valuable for what they make the water feel like.

### Jellyfish - a hazard rather than an enemy

It has no target, no path, and no goals whatsoever. `registerGoals()` is empty
and that is the whole design: it rises and sinks on a sine wave, drifts sideways
on another, and poisons whatever touches it. You do not fight one, you route
around it, and the cost of not noticing is a face full of poison somewhere you
cannot see far.

This is the first thing in the mod that hurts you without ever deciding to. It
is also, by a wide margin, the cheapest - pathfinding is where a mob's tick
budget goes and this one never asks for a path, which makes it the working proof
of the sea-floor argument in the progress log.

It spawns as `WATER_AMBIENT` rather than `MONSTER`, which matters: ambient mobs
have their own spawn cap, so a sea full of these cannot squeeze out the monsters.

### Anglerfish - the first thing that waits

Everything else here hunts. This one sits still in the dark with a lit lure over
its mouth and does nothing until you are close, then covers the distance in a
single 12-tick burst.

Two numbers carry it and they are deliberately lopsided: a follow range of
**10**, so it never notices anything far away, and a lunge that makes the short
trip violent. Give it a long follow range and it stops being an ambusher and
becomes a slow shark.

The lure is the tell and the trap at once. While it is lurking the fish is dead
still and only the rod twitches, which is the entire read of an ambush: the
moving thing is bait and the still thing is teeth. The palette is the darkest in
the mod everywhere except the two-by-two square the bulb unwraps onto, which
gets its own light palette painted over the top.

### Giant Squid - takes control rather than health

Its bite is ordinary. What follows it is not: it keeps hold, and while it has
hold it drags you in and downward once a tick while your own swimming counts for
about half. Six damage is a number off a wiki. Being carried away from the
surface with your air bar running down is a *situation*.

There are two ways out and both are deliberate. Wait it out, at the cost of
wherever it has taken you, or put **12 damage** into it - so fighting back is
faster than struggling. What you cannot do is simply swim away.

The drag writes the victim's velocity and sets `hurtMarked`, the same trick the
harpoon ability and the water ball already use: a player is authoritative over
their own position, so the server has to explicitly say that its motion was
overruled. It applies Mining Fatigue rather than Slowness, because Slowness is
what the crabs already do and would read as another pinch.

### Barracuda - dangerous only in numbers

Alone it will not start anything. It counts its own kind first, and with fewer
than **three** within **eight blocks** it simply swims past you. Get three
together and the same fish becomes fast, aggressive and willing; thin them out
and the survivors go back to ignoring you, and one caught alone mid-fight breaks
off and runs.

It is the only mob here whose threat is a property of the **group** rather than
of the individual, which is a genuinely different problem: the counter is not
better armour, it is reducing the count. It is also why they spawn in shoals of
three to five - a lone barracuda would be a mob that never does anything.

The count is a bounding-box query, so it runs every 20 ticks rather than every
tick, staggered by entity id so a shoal of six does not all run it at once. The
dorsal fin lays flat when it is alone and stands up when the shoal commits,
because a mob that silently becomes dangerous feels unfair.

### Hermit Crab - a fight against a clock

It carries a shell it can vanish into, and while it is in there nothing lands.
One hit sends it inside for **70 ticks**, flatly invulnerable, then it has to
come out and try again. The damage you can put into one is therefore fixed by
the clock: hit, wait, hit, wait. **Hitting harder shortens the fight and hitting
faster does not**, which is the reverse of every other mob in the mod.

The exception is drowning and the void, which do not care what you are hiding
inside - a mob that cannot be killed by falling out of the world is one that has
to be killed by hand eventually. That is done by overriding `isInvulnerableTo`
rather than cancelling in `hurtServer`: overriding stops the hit being processed
at all, where cancelling later still leaves the mob reacting to a hit it
supposedly never felt.

The model hangs everything soft - body, legs, claws, eye stalks - off one part,
so withdrawing is a single `visible = false`; the shell is a *sibling* of that
part rather than a child, so it can drop to the sand on its own while the animal
is gone. Hanging the shell off the body would have meant hiding the body took
the shell with it, which is the one thing that must not happen.

This is also the closest the mod gets to the block-that-is-really-a-mob idea:
withdrawn, what is on the sea floor is a shell sitting on the sand.

### Coelacanth - not a threat at all

No attack attribute, no target goals, no combat code anywhere in the class. It
swims, it keeps its distance, it flinches when hurt.

A place where every silhouette is hostile stops being frightening surprisingly
quickly: if every shape in the dark is a monster, no shape in the dark is a
question. This is the answer to that, and it is the only mob that does not check
the difficulty - peaceful mode removes the monsters, and this is exactly what
should be left behind.

The four lobed fins are the reason to model it rather than reskin a cod. They
sit on fleshy stalks well clear of the body and move in a slow diagonal gait,
like something walking that has not been told there is no floor, and that rather
than the colour is what makes it read as old.

### What the client is allowed to know

All six needed the same thing and it is worth stating once, because getting it
wrong is silent.

A renderer runs on the client, against a client-side copy of the entity. Most of
what it needs is replicated free - position, health, rotation - but **AI state is
not**. `getTarget()` exists only on the server, and a client entity asked for one
always answers "none", with no error.

Three older mobs had already walked into this: the sea dragon's jaw, the shark's
frenzy stroke and the crab's raised claws were all reading `getTarget()` in
`extractRenderState`, so none of those animations had ever played. All three now
publish the flag through `SynchedEntityData`, set once per tick in
`customServerAiStep` - the same pattern the six new mobs use.

The rule: if a model reads it, either derive it from something already
replicated - tick count, health, delta movement - or sync it explicitly.

## The Survey Staff

A blue stick in the creative tab, for verifying generation from inside the game:

- **Left click** clears a 20×20×20 cube of rock, soil and fluid to air, leaving
  ore blocks in place so a vein can be seen rather than guessed at.
- **Right click** counts every ore in a 100×100×100 cube and prints the tally,
  this mod's ores in green.

It reads only loaded chunks and never forces generation, so fly around the area
first and then survey. Blocks are cleared without neighbour updates, so fluids at
the edge do not immediately flow back in.

## The 3D trident

An ore trident is drawn with vanilla's own trident model, in the ore's colour.
This was a documented dead end for most of the project's life, and it is worth
saying exactly what unlocked it.

Vanilla draws a trident twice. In the slot it is a flat sprite; in the hands
and in flight it is a real model. Both halves of that hardcode their texture
— `TridentSpecialRenderer` passes `TridentModel.TEXTURE`, and
`ThrownTridentRenderer` passes `TRIDENT_LOCATION` — so a recoloured trident
came out teal the instant you picked it up. Until now the generator wrote a
flat handheld model for every pose instead, on the grounds that the right
colour and the wrong shape beats the right shape and the wrong colour.

**The way in is that a special model's type is a registered id, not a fixed
list.** `SpecialModelRenderers.ID_MAPPER` maps an `Identifier` to a codec and
is a `LateBoundIdMapper`, built to take entries after the codec that reads it.
So the mod registers `hillysillymod:trident` — vanilla's renderer with the
texture as a record field instead of a constant, and nothing else changed:
same geometry, same glint pass, same extents. The mapper is private, so this
is the third entry in the access transformer, after the armour cap and the
HUD's tick count, and the comment there says why.

From the generator's side it is then only JSON, with the same shape as
vanilla's `items/trident.json`:

| node | what it does |
| --- | --- |
| `select` on `display_context` | `gui`, `ground`, `fixed` and `on_shelf` keep the flat sprite — a trident model in a sixteen-pixel slot is a grey smear, which is why vanilla does the same |
| `condition` on `using_item` | winding up to throw swaps the base model, and carries vanilla's own two-axis flip |
| `special` × 2 | `hillysillymod:trident` with this ore's sheet, over `<ore>_trident_in_hand` / `_throwing` |

Those two base models are vanilla's, inherited rather than copied — they carry
transforms and a particle colour and nothing else, so only the particle is
overridden.

**The thrown trident is a separate problem** with a less gentle answer. It is
an entity, not an item model, and there is no hook for its texture at all, so
`OreTridentRenderer` replaces the renderer for `EntityTypes.TRIDENT` outright.
Replacing a vanilla renderer is worth being uneasy about, so it is a
transcription rather than a reinterpretation: the same two rotations, the same
submit and glint passes, the same state, and exactly one new line deciding
which texture goes in. Anything that is not one of this mod's tridents falls
through to vanilla's texture and is drawn precisely as before.

That last decision is made from the item's id rather than from a table the
generator would also have to write: an ore trident is
`hillysillymod:<ore>_trident` and its sheet is `hillysillymod:entity/trident/<ore>`,
so one naming rule keeps the two in step by construction.

### The sheet is a second texture, and recolouring it taught the ramp something

The 3D model is wrapped in `entity/trident/trident.png`, a different image
from the inventory icon, living outside every atlas because a model renderer
names it directly. Recolouring it with `recolor_all` produced **a bright head
on a black stick**, and the two reasons why are both worth keeping.

**First: normalising each image against its own extremes breaks a pair.** The
sprite spans luminance 55–255 and the model sheet only 102–227 — vanilla never
draws this object dark, because the model is lit in the world. Normalised
separately, that narrow band is stretched over the whole palette, so the
handle at 136 (a little darker than the head) lands at *t* 0.27 instead of
near the middle. The fix is `recolor_matched`, which normalises the model
sheet against the **sprite's** range, so the same material brightness reaches
the same palette colour in both.

**Second, and larger: a palette's three colours are not evenly spaced in
brightness.** Abyssal aquamarine runs shadow 5, base 29, highlight 215 — the
entire lower half of its ramp is nearly black. That is right for a
sixteen-pixel sprite, where the dark end is for crevices and almost every
pixel sits near the highlight. It is a trap for a model seen at arm's length,
where a broad flat area like a handle belongs mid-ramp by rights and comes out
black. Drowned mithril, whose base is much lighter, looked fine throughout —
which is exactly why this was worth measuring rather than eyeballing on one
ore.

So `recolor_matched` places pixels **by brightness, not by ramp position**: it
interpolates a target luminance across the palette's own range and then
bisects the ramp for the position that produces it. The recoloured image keeps
the source's brightness structure rather than its ramp coordinates, which is
what "the same object in another colour" should have meant. Measured against
vanilla, whose handle sits at 0.75 of its head's brightness: `recolor_all` gave
0.54, and this gives 0.65–0.67 across both ore tridents.

## Gear tags, and why enchanting depends on them

Generated tools and armour are added to the vanilla gear tags —
`minecraft:swords`, `pickaxes`, `axes`, `shovels`, `hoes`, `head_armor`,
`chest_armor`, `leg_armor`, `foot_armor`, plus `cluster_max_harvestables` for
pickaxes.

This is not cosmetic. Every `minecraft:enchantable/*` tag is defined in terms of
those base tags — `enchantable/mining` is literally
`#axes #pickaxes #shovels #hoes`, and `enchantable/durability` adds the four
armour tags — so an item outside them cannot be enchanted at all, no matter what
its enchantment value is. Setting `enchantment_value` in the JSON gets you the
*rate*; the tags are what make enchanting possible in the first place.

## What a single ore produces

For an ore named `x`, in `minecraftMod/src/main/resources`:

| | |
| --- | --- |
| textures | `x_ore`, `deepslate_x_ore`, `x_block`, `x`, `raw_x`, five tools, four armour pieces, two worn-armour layers |
| models | blockstates, block and item models, and the item definitions under `assets/.../items/` |
| loot | silk-touch-aware ore drops with Fortune, plus the storage block |
| recipes | smelting and blasting to the refined item, block ↔ 9 items, five tools, four armour pieces |
| tags | `mineable/pickaxe`, the `needs_*_tool` level, the vanilla gear tags (`swords`, `pickaxes`, `head_armor`, …), and `x_tool_materials` for crafting and repair |
| worldgen | a configured feature, a placed feature and a Forge biome modifier, targeting its dimension |
| recipes | smelting/blasting, block round-trip, tools, armour, and an alloy recipe if it has one |
| smithing | a template item with its own texture and model, one `smithing_transform` per upgraded piece, and the recipes that make and copy the template |
| trident | `x_trident`, if asked for: texture, model, its smithing recipe and the three vanilla tags that make it enchantable |
| abilities | nothing of its own - they are read from the definition at startup and hung off the gear that carries them |
| runtime | the normalised definition in `/hillysilly_ores/`, plus its entry in `index.json` |

## How the mod reads it

Registration has to happen while the mod class is loading — long before data
packs or any reloadable resource exist — so the definitions live at the
classpath root (`/hillysilly_ores`) rather than in a data pack, and are listed by
an `index.json` so the same code works from a built jar and from a dev run.
`OreDefinitions` reads them, `OreContent` registers a block, item, tool and
armour set for each, and a bad definition is logged and skipped rather than
crashing the game.

Because the generator normalises every definition before copying it, the JSON the
mod reads is always fully specified — the Java side never has to duplicate the
defaulting rules in `orekit/spec.py`.

## The code

| file | does |
| --- | --- |
| `generate_ore_mod.py` | the CLI |
| `tiers.json` | mining tiers past netherite, weakest first |
| `orekit/spec.py` | reads and validates definitions, fills in defaults |
| `orekit/tiers.py` | the mining ladder and the tags that define it |
| `orekit/abilities.py` | the ability catalog, and what an ore may ask of it |
| `orekit/weapons.py` | special weapons: one item, its own numbers |
| `orekit/blocks.py` | terrain blocks: ground and stone that belong to no ore |
| `orekit/bands.py` | depth bands of the Deep Sea, and how far you see in each |
| `seabands.json` | the bands themselves, floor first |
| `blockdefs/` | one JSON per terrain block |
| `orekit/shapes.py` | sprites painted from scratch, for what vanilla has no art for |
| `orekit/emit.py` (MOBS) | each mob's textures, spawn egg, trophy, meat and loot |
| `weapondefs/` | one JSON per special weapon |
| `orekit/overrides.py` | changes to vanilla items and block drops |
| `vanilladefs/` | one JSON per vanilla thing changed |
| `.../ability/AbilityComponents.java` | the item components abilities keep state in |
| `abilities.json` | every ability the mod implements, and its parameters |
| `orekit/vanilla.py` | finds the Minecraft jar, names the template textures |
| `orekit/recolor.py` | the masks and the colour ramp |
| `orekit/emit.py` | writes every texture, model, data and runtime file |
| `orekit/emit.py` (SEA_DRAGON) | paints the dragon hide, its egg, loot and spawns |
| `orekit/png.py` | stdlib PNG reader/writer |

Pure standard library, Python 3.9+ — the PNGs are decoded and encoded with
`zlib`, including the 4-bit palettised ones vanilla ships, so there is nothing
to install.

> `generate_ores.py` and `ores/` are the older standalone experiment that draws
> ore textures procedurally instead of recolouring vanilla. They are unrelated to
> the mod and still work on their own.
