# Blueprints and the Suit Assembly Station

[agentinstructions](../../README.md) / [armour](../README.md) / [nanotech](README.md) / crafting

The blueprint table, its five prints, the station that uses them up, and the recipes for the suit.

## The blueprint table (2026-10-11)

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

## The Suit Assembly Station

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

## Gold-titanium alloy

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
