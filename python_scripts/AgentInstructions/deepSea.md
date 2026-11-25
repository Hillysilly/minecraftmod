# THE DEPTH ZONES - read this before touching terrain

**The seafloor sits at four fixed heights. This is the shape of the dimension
and it outranks everything else in this file.** Biome terrain, features,
surface rules - none of them may move a seafloor off its level.

| zone | seafloor | biomes |
|---|---|---|
| abyss | **y = -50** | `abyss` |
| deep ocean | **y = 0** | `graveyard`, `deep_sea`, `poison_vents`, `hydrothermal_vents` |
| normal ocean | **y = 100** | `normal_ocean` |
| shallow ocean | **y = 250** | `coral_reef`, `mangrove_jungle`, `shallow_ocean`, `island_chain`, `volcanic_shallows` |

**A biome may only generate in its own zone**, horizontally *and* vertically. A
coral reef at y=100 is a bug, not a variation - and so is a graveyard at y=300.
A zone's biomes own the water from their own floor up to the floor of the zone
above; everything higher is `open_water`, which is deliberately plain. That is
what stops a vent field tinting the sea red three hundred blocks over itself.

**The floors carry about ten blocks of deviation**, so a plateau reads as a
seabed rather than a table top. Measured mean deviation is 4.4 blocks with
peaks around 20.

**The transitions are steep, and ragged in plan view** - spurs, inlets and the
occasional stack left standing off the wall. Measured riser widths, median over
28,000 blocks of transect:

| step | drop | width | slope |
|---|---|---|---|
| abyss to deep | 50 | 5 blocks | 10 |
| deep to normal | 100 | 12 blocks | 8 |
| normal to shallow | 150 | 15 blocks | 10 |

A few risers run wider where the noise gradient is locally shallow; that is
variation, not a fault.

## How it is built, and what not to break

* `density_function/deep_sea/zone.json` is the one number that decides
  everything. It is continentalness, jittered by two high-frequency fields.
  **The biome source reads it as `continents` and the floor is splined over
  it**, which is why a column can never be in one zone for terrain and another
  for biome.
* The jitter is on the *coordinate*, not the height. On a plateau the spline
  is flat, so jittering the input changes nothing and the floor stays exactly
  on its level; only at a boundary does the spline have slope for the jitter
  to act on, and there it moves the edge sideways by up to forty blocks. That
  is where the jaggedness comes from. **Do not make the plateaus jagged
  instead - that is the mistake this replaced.**
* `floor_height.json` is a staircase: four flats with zero derivatives and
  three risers, half-widths 0.004 / 0.0145 / 0.0165. Riser width is what sets
  the slope, and it is **measured, not calculated** - the zone field moves
  about 0.0024 per block once the jitter is in it, not the 0.001 the plain
  continentalness gradient suggests.
* The jitter has to stay *smaller* than the risers. When it was thirty times
  wider, every column near a boundary was flung right across the riser, so the
  ground came out as patches of one plateau interleaved with patches of the
  next and a sheer wall between every pair - lots of flat faces, no slope.
* The zone cuts in `DEEP_SEA_CLIMATE` (`orekit/emit.py`) are the **exact
  midpoints of those three risers**, to four decimals. Change a riser and you
  must change the cut, or biomes will straddle cliffs.
* Anything that adds height - `floor_variation`, `relief`, `hill_height`,
  `island_height` - has to stay small enough that a plateau still reads as its
  level. Variation is +/-4 and relief about +/-4.

**Ore y ranges have to follow the zone floors.** This is the trap the
terracing set. An ore rolled into open water finds no rock to replace and is
simply lost, so a range written for the old terrain wastes most of its rolls
now. Abyssal aquamarine and drowned mithril ran to y=100 and y=250 against a
deep ocean floor at y=0, and read in play as "not spawning any more"; both are
-64 to 24 now. And an ore that should be everywhere needs
`#hillysillymod:is_deep_sea` (every biome), **not** `#hillysillymod:is_deep_ocean`
(only the four on the y=0 floor) - that one had sunken silver pinned to the
deep ocean floor when it is meant to be dimension-wide.

**Caves.** Worm caves and ravines are carvers (`worm_cave` below y=210,
`upper_cave` from 90 to 265, `ravine`). `upper_cave` spans the shelf riser on
purpose: a carver walks a path and hollows around it, so where the path crosses
the cliff between the normal and shallow floors it simply opens, and the carved
cells fill with water rather than air. That is where the cave mouths in the
cliff face come from - no separate feature puts them there. Cheese
caverns are a density subtraction, `cheese_caves.json`, and deliberately rare -
about 3% of the rock under the floor, rising to about 6% above y=140 - the
offset carries a `y_clamped_gradient` so the upper half of the dimension is
more broken up than the deep. Two things keep them honest: they are
only evaluated twelve blocks below the floor, so the seabed stays a seabed, and
the threshold is **set from the measured distribution of the noise**, not
guessed. `cave_cheese` sits at -0.555 for its first percentile, so an offset of
0.55 carves about the rarest one per cent of cells. An earlier guess of 0.78
was past the tail of the field and carved nothing at all.

**The one sanctioned exception:** islands and volcanoes stand up off the
shallow plateau, because that is what `island_chain` and `volcanic_shallows`
are. They are gated to the shallow zone by `shallow_mask` and reach about 26
and 34 blocks. Nothing else may lift a floor.

**Overhangs are the other way round, and that is why they are allowed.** The
shelves on the riser faces are a *feature*, not terrain: they add rock on top
of a floor the density functions have already decided, and they never
subtract. A floor stays exactly where the spline put it whether or not a shelf
grows out of the wall above it. See "Overhangs and cliff shelves" below for
the one constraint that section does impose - a sixteen-block budget that
comes from the chunk the feature is allowed to touch.

## The sea level is the build height

`sea_level` is **320**, which is the top of the dimension, so it is water from
the bedrock to the ceiling and there is no sky in it. Water over each floor:

| zone | floor | water above it |
|---|---|---|
| shallow ocean | 250 | 70 |
| normal ocean | 100 | 220 |
| deep ocean | 0 | 320 |
| abyss | -50 | 370 |

**Volcanoes break the surface; nothing else does.** The floor clamps at 380
now and `volcano_height` reaches up to 125 blocks off the shallow plateau, so
a volcano summit lands around y=375 - fifty-odd blocks of rock standing out of
the water. Islands still do not: they reach about 30, topping out near y=280.

Getting there needed the **dimension itself to be taller**. It was `min_y -64,
height 384`, which puts the ceiling at y=319 - one block *under* the sea level
of 320, with nowhere at all for anything to stand up into. Every attempt to
grow the cones stopped dead at y=318 until that moved to `height 448`
(ceiling y=383). **The noise settings and the dimension type both carry the
number and both have to agree.**

The shallow-ocean plan also asks for island chains with trees and animals on
them. Islands are still submerged banks; only the volcanoes were raised,
because only the volcanoes were asked for. The same lever works for islands -
`island_height`'s spline - if that changes.

---

# The Progression Table
This section is for planning, don't impement anything in this section

Armor/Tools/weapons: Sunken silver --> Drowned Mithril -- > Aquamarine

Special brewing stand for potions that let players survive deeper


# The Depth Mechanic - DONE
As the player goes deeper, they will need better armor to withstand the crushing depths
Use a linear activaction function to compute this with slope 5 (5 block deeper --> +1 damage/second)
Abyssal aquamarine: Full armor can withstand up to y > -30
Turtle mithril can withstand up to y > 30
Drowned Mithril Can withsand up to y > 80
Sunken silver can withstand up to y > 175
With no special armor, the player can withstand up to y >250

Here are the finalized band distributions
Abyssal aquamarine ore only spawns at y < 75
Drowned Mithril ore only spawns at y < 200
Sunken silver spawns at all y levels








# The Depth Mechanic - what was built

## Same

The linear law, exactly as written: below the depth your armour is rated for,
the sea deals `(safe_y - y) / 5` damage a second, once a second. The four
ratings are the four given - sunken silver 175, drowned mithril 80, turtle
mithril 30, abyssal aquamarine -30 - and bare skin is 250, which is the shallow
shelf, so the dimension is hostile from the moment you leave the top of it.

The three finalized ore bands, also as written: aquamarine below y=75, drowned
mithril below y=200, sunken silver everywhere.

Numbers live in `seabands.json` under `crush`, validated by `orekit/bands.py`
and read by `sea/CrushTable.java`. The behaviour is `sea/CrushingDepth.java`.

## Different, and why

* **Partial sets interpolate.** The plan says "full armor can withstand up to
  y > -30" and gives nothing for three pieces. Each slot is worth a quarter of
  the distance from 250 to that material's depth, so a full set lands exactly
  on the published number and two pieces land half way. Four hard walls would
  make the first three pieces of a set worth nothing and mixing tiers - the
  natural thing to do while climbing - strictly pointless.
* **It is its own damage type**, `hillysillymod:crushing_depth`, rather than
  drowning or magic. It reads correctly in the death message, and anything that
  wants to tell it apart can.
* **It bypasses armour points.** Protection from the depth is what a material
  is *rated* for; letting armour reduce the damage as well would count the same
  thing twice, and a full set of diamond has no rating at all yet would shrug
  off most of it - a hole straight through the ladder. Enchantments and
  resistance still apply, which is the door the progression table's potions
  come in by.
* **The ore bands are dimension-wide, not zone-gated.** What keeps you off an
  ore is the crushing depth, not which seafloor you are over, so both
  aquamarine and drowned mithril moved from `#hillysillymod:is_deep_ocean` to
  `#hillysillymod:is_deep_sea`. Digging down under the shallow shelf to reach
  y=70 puts you at y=70, and the sea charges for that either way.
* **Creative and spectator are exempt.**

## The ladder, checked against itself

| you are wearing | safe to | which reaches |
|---|---|---|
| nothing | 250 | the shallow shelf floor (250) |
| sunken silver | 175 | drowned mithril ore (below 200) |
| drowned mithril | 80 | the normal ocean floor (100), and aquamarine ore (below 75) |
| turtle mithril | 30 | - |
| abyssal aquamarine | -30 | the deep ocean floor (0) |

Each tier just reaches the ore that makes the next, which is what makes it a
route. **The abyss floor at y=-50 is out of reach of everything**: full
aquamarine still takes 4 damage a second down there. That looks deliberate
given the progression table has "a special brewing stand for potions that let
players survive deeper" - the abyss is the Cthulhu arena and wants one more
step before it. Flagging it rather than quietly widening aquamarine.

## Not verified

Nothing has been stood in. The table loads, the damage type and its tag
resolve, and the arithmetic is the plan's - but no one has actually swum down
and been crushed.

# Overhangs and cliff shelves - DONE

Slabs of rock growing out of the cliff faces, so a wall is something to
explore rather than something to swim past. Every biome gets them, and they
are made of whatever that biome's wall is made of.

This is the mod's **first custom Java feature**:
`worldgen/OverhangFeature.java`, with `OverhangConfiguration` for the codec
and `WorldgenContent` for the `ForgeRegistries.FEATURES` registration. The
tuning stays in JSON - `configured_feature/overhang.json` and
`placed_feature/overhang.json` - so density and size are editable without a
rebuild.

## Why it could not be JSON

A density function only ever sees one column. A shelf has to know where the
wall is, which way it faces, and how far the ground falls in front of it, and
none of that is a per-column question. The only way to get an overhang out of
noise is to push the shape into the global terrain, which the depth-zone rule
at the top of this file forbids. So the shape is Java and the terrain is
untouched.

## How it works

1. Placement drops it on the seabed (`in_square` + `heightmap OCEAN_FLOOR_WG`),
   seven tries a chunk.
2. It sweeps the **eight** compass directions five blocks out and takes the
   steepest fall. Under `min_drop` (7) it gives up - that is what keeps the
   plateaus flat, and it rejects about 94% of tries.
3. It walks the steepest direction out to `reach` (12), recording the floor at
   every step, and collects the **rungs**: columns that still have ground
   dropping four or more blocks three steps in front of them. One rung is
   picked at random.
4. The shelf is anchored one block proud of that rung and built as a *tongue* -
   full radius outward over the drop, narrower across (`stretch` 1.6), barely
   any of it back into the wall. The rim wobbles on three to five lobes at a
   random phase so no two are the same stamp, the thickness tapers at the
   edge, and the whole thing droops `tilt` (0.3) blocks per block of reach.

Picking among rungs rather than off the rim is what puts shelves all the way
down a hundred-block riser instead of stacking them under the lip. On a small
local cliff only the rim qualifies, which is the right answer there.

## It matches the biome without being told

It **copies the rock it grows out of**: the anchor column's top block for the
shelf's upper surface, and a block from four down - past the surface rule's
skin - for the body. One configured feature therefore serves every biome, and
there is no per-biome table to fall out of step. Measured over 660 chunks,
what it actually built:

| biome | what it came out as |
|---|---|
| coral reef | sand over sea stone |
| mangrove jungle | mud over sea dirt |
| graveyard | soul soil over sea stone |
| poison vents | basalt over smooth basalt |
| volcanic shallows | magma over basalt |
| normal / shallow / deep | sea dirt over sea stone |

Where a riser face is bare `minecraft:stone` - which it often is, because
`above_preliminary_surface` gates the biome painting off partway down a steep
wall - the shelf comes out stone too. That is still the matching block: it
matches the wall it is growing from.

**Ores are screened out.** This runs at `LOCAL_MODIFICATIONS`, before *this*
chunk's ore step, but the neighbouring chunks a shelf reads from are already
finished, ores and all. Before the screen, about one shelf in two hundred came
out capped in coal. Screened by tag *and* by name, because vanilla's ores are
in `forge:ores` and this mod's come out of the generator without it.

## The chunk budget - do not break this

`FEATURES` may only touch the chunk being generated and the eight around it,
and **a heightmap read past that line warns just as loudly as a write does**
(`WorldGenRegion.getHeight` calls `warnIfReadOutsideWriteZone`). From an
origin placed anywhere in the centre chunk there are at least **sixteen
blocks** of room in every direction, so `reach + radius` has to stay inside
sixteen. `MAX_REACH` (14) and `MAX_RADIUS` (12) are the codec's caps and they
exist for that reason alone.

Two things keep it honest. The window is read off the region itself with
`isWithinWriteZone` - which answers the same question `ensureCanWrite` does
but **does not log when the answer is no** - rather than hardcoding the one
chunk the generation pyramid currently gives. And where a shelf would cross
the line it is *shrunk*, and abandoned below radius 3, because clipping it
would leave a slab ending in a flat face along a chunk boundary, which is
worse than no shelf.

It is also **additive only**: it turns water and air into rock and nothing
else. That protects the ore veins and carved passages already in place, and it
is the other half of the rule from `bugs.md` - an air pocket below the
waterline sets the sea flowing at generation time and stops the generating
thread. Blocks go down with flag 2, no neighbour update, for the same reason.

## Measured, over 660 chunks

| | |
|---|---|
| tries | 7,770 |
| shelves | 410 (5%, **0.62 a chunk**) |
| blocks | 65,105 (**158 a shelf**) |
| rejected as flat | 7,335 |
| no rung on a face that passed | **0** |
| no rock to copy | 24 |
| too tight for the chunk window | **0** |
| `far chunk` / `unsafe terrain read` warnings | **0** |

Overhanging rock on a chunk that contains a riser: **266 blocks**, against 82
on a flat one - three to six times the concentration depending on the world,
across every transect measured. **The facades between the depth zones are
where they land**, which is what they were for.

## The dials

`count` in the placed feature is the density knob and needs no rebuild: 5 read
sparse at about 0.3 shelves a chunk, 10 read busy at 1.0-1.6, 7 is what is in
there now. `min_drop` is the other one - it decides what counts as a cliff,
and the risers clear it by a factor of five, so there is a lot of room to move
it before they stop qualifying.

## Not verified

No one has looked at one. The numbers say they are being built, in the right
places, out of the right blocks - but nobody has swum up to a wall and seen
whether a 158-block shelf reads as a rock ledge or as a lump.

# Vents - DONE

Hydrothermal and poison vents, as `chat.md` describes them: a rounded patch set
into the seabed, ringed by a lip one block above it.

| | hydrothermal | poison |
|---|---|---|
| patch | scorching magma | basalt |
| rim, one y up | scoria | sulfur |
| core | none | **exactly one** poison core |
| radius | 2-4 | 2-3 |
| per chunk | 1-2 | about 1 |

One feature, `worldgen/VentFeature.java`, two configurations. The only
structural difference between the two is whether the config has a `core` at
all, which is why it is an `Optional<BlockState>` and not a count.

## What this replaced

The old `hydrothermal_vent` and `poison_vent` were hand-written
`block_column` stacks, which built **chimneys**. That was the wrong read of
the plan's "in the ground": these sit flush and the raised ring is what you
see from a distance. The configured-feature ids are unchanged, so the biome
lists and placed features did not move.

## Why it could not be JSON

The patch is paved at each column's *own* floor and the ring is laid one above
each column's own floor, so a vent follows the seabed's four blocks of roll.
`minecraft:disk` works off a single centre height, so on rolling ground it
buries one side and leaves the other floating. That is a heightmap lookup per
column, which is the same reason the overhangs are Java.

## One core per vent

The plan says "poison vents each have a poison core" and `chat.md` says the
patch is made of cores; the singular wins, because every core is a
`PoisonCoreBlockEntity` - a ticking timer that hands out Poison IV in a
radius. Twenty in a five-block circle would be twenty timers stacking the same
effect on the same player. So the patch is paved in basalt and one core goes
in the middle.

Getting that to be exactly true took two fixes, both found by counting:

* **`skull_litter` was eating cores.** It ran after `poison_vent` in the same
  decoration step, and its placement filter asks for
  `matching_fluids: water` at the target. `PoisonCoreBlock.getFluidState`
  returns a **water source on purpose** - it is a permanently submerged block -
  so the filter matched the core's own position and `simple_block` replaced it
  with a skeleton skull. Features in one step run in biome list order, so the
  fix is to list the vent **last**: `["skull_litter", "poison_vent"]`. Two
  cores in a hundred and fifteen were being lost before this.
* **Two vents could share a column.** `count: 2` + `in_square` rolls two
  columns in the chunk and they collide about one time in two hundred and
  fifty-six; the second vent's core simply overwrote the first's, so 116 vents
  produced 115 cores. `VentFeature` now refuses a centre column that already
  holds a block entity.

Measured after both: **155 poison vents -> 155 cores at 155 distinct
positions, 155 of 155 still there in the finished chunk.**

## Density - the hydrothermal floor was a lava lake

The old count was `2-5` a chunk, which was right for a chimney (a
`block_column` is a few blocks) and very wrong for a radius 2-4 patch (about
thirty). With `scorching_magma_patch` still scattering disks on top of it,
**112 of a hydrothermal chunk's 256 floor columns came out scorching magma** -
44% of the ground, at four damage a step. That is not a vent field.

Two changes, both reversible in one line:

* hydrothermal vent count `2-5` -> `1-2`
* `scorching_magma_patch` **unwired** from the `hydrothermal_vents` biome. It
  is a bare disk of scorching magma, which is what a vent now is minus the
  rim. The configured and placed feature files are still there, so putting it
  back is one entry in the biome's feature list.

Result: **46 magma blocks a hydrothermal chunk, about 18% of the floor.**

## Measured

| | |
|---|---|
| vents built | 379 (224 hydrothermal, 155 poison) |
| too tight for the chunk window | **0** |
| nothing to pave | **0** |
| `far chunk` / `unsafe terrain read` warnings | **0** |
| poison cores | 155 for 155 vents, all surviving |
| scorching magma per hydrothermal chunk | 46 of 256 |

The vent biomes are a narrow band and guessing coordinates found none at all,
so the probe asked the biome source directly - `getNoiseBiome` only evaluates
density functions and never generates a chunk - and then generated the chunks
it pointed at.

**A warning for the next probe**: reading a block to check it is still there
*generates the chunk it is in*, which runs the feature again and grows the
counters being read. The first version of this measurement talked itself into
a false mismatch that way. Snapshot before touching the world.

## Shared with the overhangs

`Window` came out of `OverhangFeature` into its own file, because both
features have to look at the ground around them and both are bounded by the
same thing: the one chunk either side that `FEATURES` may touch, for reads as
well as writes. A vent needs at most seven blocks of the sixteen available, so
the cap never binds - `0 too tight` over every run.

## Not verified

Nobody has stood next to one. The counts say they are built, in the right
biomes, out of the right blocks, with exactly one core each - but no one has
seen whether a radius-3 patch with a one-block lip reads as a vent.

# Abyssal lava and Heatwave - DONE

The lava pools at the bottom of the abyss are now **abyssal lava**: the same
shape and place, a much darker red, and it does not skin over to obsidian when
water touches it. Standing in it gives **Heatwave**, a burn that keeps burning
after you swim out.

## Where those pools came from - this is worth knowing

Nothing in this mod put them there. `NoiseBasedChunkGenerator` hard-codes it:

```java
FluidStatus lava = new FluidStatus(-54, Blocks.LAVA.defaultBlockState());
...
y < Math.min(-54, seaLevel) ? lava : sea
```

**Every chunk generator in the game fills open space below y=-54 with lava**,
whatever `default_fluid` says and whether or not aquifers are on. Ours says
water and has `aquifers_enabled: false`, and it makes no difference. The abyss
floor is y=-50 with about ten blocks of deviation, so every dip past -54 comes
out as a pool - and deep worm caves elsewhere in the dimension find lava for
the same reason.

There is no setting for it. Doing it properly means replacing the generator's
fluid picker, which is a mixin. Swapping the blocks afterwards is one pass over
eleven layers of a chunk and cannot break anything else, so that is what
`worldgen/AbyssalLavaFeature.java` does - at `RAW_GENERATION`, in **every**
biome in the dimension, with no biome filter, because a single missed block is
a pool that still turns to obsidian.

## Why it does not turn to obsidian

The conversion lives in `LiquidBlock` and is gated on
`this.fluid.is(FluidTags.LAVA)`, routed through Forge's
`FluidInteractionRegistry`. A fluid outside that tag with no interaction
registered for it is **never asked the question**.

> **Do not put `hillysillymod:abyssal_lava` in `#minecraft:lava`.** The whole
> behaviour hangs on its absence. Adding it for convenience somewhere - to get
> lava damage, or mob avoidance, or a bucket interaction - would skin over
> every pool in the abyss on the first block update.

What the tag would have bought is supplied directly instead: `pathType(LAVA)`
keeps mobs out of it, and the damage is the effect below.

## Heatwave, and why it is an effect

Being set alight is the obvious way to burn someone and it does not work here.
Water cancels fire ticks on the same tick they are set, and this dimension is
water from the bedrock to the ceiling - a lava golem was given burning feet
once and it was a visibly no-op move for exactly that reason.

An effect is the only thing that survives being submerged. So there are no
fire ticks anywhere in this: touching abyssal lava applies Heatwave for eight
seconds, refreshed while you stay in, and the effect does the damage -
**2.0 every 20 ticks, 2 damage a second**, regardless of what you are standing
in. Which makes it the better mechanic as well as the only workable one:
swimming out does not save you, it only stops it getting worse.

Two details carried over from `Electrocuted`, both of which are traps:

* The cadence is paced off the victim's `tickCount`, not the effect's
  remaining duration. Standing in the lava re-applies the effect every tick, so
  the duration never counts down and a `duration % interval` test would burn
  nobody until they climbed out.
* The interval floors at 11 ticks. A hit sets `invulnerableTime` to 20, and
  while that is above 10 a second hit of the same size is discarded, so
  anything faster would be a shorter interval that did strictly less damage.

Anything `fireImmune()` is skipped, by the block and by the effect both.

## What it looks like

Generated, not hand-drawn: `orekit` recolours vanilla's own `lava_still` and
`lava_flow` sheets through the same three-colour ramp every terrain block
uses, and copies the `.mcmeta` beside each verbatim so the animation timing is
untouched. Measured, vanilla against ours:

| | mean luminance | commonest colour |
|---|---|---|
| vanilla lava | 118 | `#d14f0c` |
| abyssal lava | 57 | `#5f1705` |

About half as bright, still plainly molten. The runtime tint is left white on
purpose - the sprites are already the right colour, and a tint multiplies, so
anything else would darken it twice.

## The bucket

`hillysillymod:abyssal_lava_bucket`, in the mod's creative tab, behaving as a
lava bucket does - one to a stack, leaving an empty bucket when poured.

The sprite is generated like everything else, but not the way an item normally
is. Running vanilla's `lava_bucket` through `recolor_all` would repaint the
iron as well, which reads as a *red bucket* rather than a bucket of something
red. So the fluid is masked off by hue - the bucket is drawn in neutral greys
and what is in it is not, so a pixel whose red leads its blue by 30 or more is
fluid. That picks 37 of the 146 opaque pixels, and it is the same set that
differs between vanilla's `bucket` and `lava_bucket`, which is the check that
says the threshold is right rather than merely plausible.

## Two broken textures, and why the server could not see them

Both of these shipped, and both were invisible to every check made at the
time, because **a dedicated server never loads a texture or a model**. It has
no atlas, no model bakery and no resource pack for assets at all. `runServer`
booting clean says nothing whatsoever about whether anything is drawable. The
only thing that can answer that is `runClient`, and the answer is in its log:
`MaterialBaker` warns `Missing textures in model ...` for every one it cannot
find, so the check is `grep -ci hillysillymod` over those warnings and expect
zero.

**Heatwave had no icon.** Every `MobEffect` needs
`textures/mob_effect/<name>.png`; the HUD and the inventory blit it directly
at 18x18. The generator draws the other two and simply had not been told about
the third. It now draws a three-armed shimmer - the same spiral as Worthiness
with half the turn - in abyssal lava's ember colours.

**Abyssal lava drew as the missing texture, and the reason is a 26.2 change
worth knowing about.** Fluid rendering now goes through
`FluidStateModelSet`, whose `bake` is:

```java
return Map.of(Fluids.WATER, waterModel, Fluids.FLOWING_WATER, waterModel,
              Fluids.LAVA, lavaModel, Fluids.FLOWING_LAVA, lavaModel);
```

A hard-coded map of the four vanilla fluids. **Every other fluid in the game
resolves to `missingModel`.** `IClientFluidTypeExtensions.getStillTexture()`
and `getFlowingTexture()` - the obvious hooks, and the ones every tutorial for
older versions names - are not consulted for world rendering at all, and
Forge's `getModel` hook defaults to returning the vanilla model unchanged. So
a correctly registered fluid with correctly named textures renders black and
magenta and nothing anywhere complains.

The supported route is `ModelEvent.BakeFluidModels`, which hands over the
`MaterialBaker` the vanilla models are baked with and a map to add to - see
`client/AbyssalLavaModel.java`. **Both fluids have to be registered**: the
source and the flowing fluid are separate `Fluid` instances and the map is
keyed by instance, so doing only the source leaves every flowing edge missing.

The block model was wrong too, in a much smaller way: it was `{}`, and
vanilla's `lava.json` is `{"textures": {"particle": "block/lava_still"}}` -
the sprite the game splashes and drips with.

Confirmed in a client: `still=hillysillymod:block/abyssal_lava_still
flow=hillysillymod:block/abyssal_lava_flow`, and zero missing textures across
the whole mod.

## Measured

Over 40 abyss chunks:

| | |
|---|---|
| vanilla lava left below y=-54 | **0** |
| abyssal lava | 9,956 blocks |
| obsidian | **0** |
| water placed against it, neighbour update forced, 140 ticks | **still abyssal lava** |
| contact handed out Heatwave | **yes** |
| submerged entity lost health to it | **yes** |

**Not measured: the damage rate.** A headless server ticks no entities - no
player means no chunk is in the entity-ticking range, and forceloading did not
promote it either - so the probe drove `entityInside` and `tick()` by hand.
With `tickCount` stuck at zero the cadence check fires every tick, so the
zombie died in 140 ticks rather than taking the ~14 damage the design implies.
The mechanism is confirmed; the rate is arithmetic.

**Verified since**: the sprites resolve, the fluid model bakes against real
sprites rather than `missingno`, and the client loads the whole mod with zero
missing textures or models. **Still not verified**: whether a pool of it
actually *looks* right - the colour in situ, the fog from inside it, how the
rim reads against scoria. Nobody has stood in one.

# Slanted slabs and spikes - DONE

The shelves only ever appeared on cliff faces, because
`OverhangFeature` needs a drop to hang over and most of the dimension is flat.
These are the flat-ground answer, and they run in **every seabed biome at
every depth**.

| | slanted slab | spike |
|---|---|---|
| shape | ellipse, 50-150 blocks of area, 1-3 thick | tapering spire |
| angle | tilted 30-70 degrees off horizontal | leans up to 0.22 per block |
| size | half-axes about 4 to 10 | radius 2-4, height 7-13 |
| rate | about one every other chunk | about one in six chunks |

The slab numbers are `chat.md`'s exactly. A tilted ellipse is the right shape
for open seabed for the same reason a shelf is wrong there: a ledge needs a
wall to grow out of, and an ellipse stood on its edge does not - half of it is
buried and holds up the half that is not.

## The terrain is not touched, and here is the proof

Everything in this package writes through one method, `Terrain.lay`, which
returns without doing anything unless the target block is water or air.
**Neither feature can lower a column or remove a block** - that is a property
of a five-line method, not a hope. The buried half of a slab costs a few reads
and places nothing.

Measured by generating the same seed twice, once with these two features wired
in and once without, and comparing all 9,216 columns across 12 biomes:

| zone | target floor | median without | median with | shift |
|---|---|---|---|---|
| abyss | -50 | -46 | -45 | +1 |
| deep | 0 | 5 | 5 | **0** |
| normal | 100 | 101 | 101 | **0** |
| shallow | 250 | 251 | 251 | **0** |

**The four floors are exactly where they were.** 91% of columns are identical,
7.9% are raised by a slab or a spike standing on them, and the mean lift where
raised is about 4 blocks.

### The 1% that came out lower, and why it is not damage

About one column in a hundred is 1-11 blocks *lower* in the run with the
features. They cannot have caused it - see above - and the cause is worth
knowing because it applies to adding **any** feature to a biome:

> Minecraft seeds each feature from its index in the biome's flattened feature
> list. Inserting two features at `LOCAL_MODIFICATIONS` shifts the index of
> every feature after them, so the ores, the sand and gravel disks and the
> springs all get different seeds and land somewhere else.

A gravel disk that used to fill a hollow now fills a different one, and that
column reads 11 blocks lower. It is the same reason reordering a biome's
feature list changes a world. Nothing can be done about it and nothing needs
to be.

## Density, and how it was set

The first attempt used `count: 2` a chunk and buried **33.6% of the
seafloor**. That is not texture, that is paving, and it is exactly the failure
mode to watch for. `rarity_filter: 2` + `count: 1` - one slab every other
chunk - brings it to **10%**, which reads as scattered rock. `count` in
`placed_feature/slanted_slab.json` is the dial and needs no rebuild.

## Measured

| | |
|---|---|
| columns compared, same seed both ways | 9,216 over 12 biomes |
| seafloor unchanged | **91.0%** |
| raised by a slab or spike | 7.9% |
| zone floor medians moved | **0, 0, 0, +1** |
| biomes with slabs | **all 11 that own seabed** |
| tilt spread | even across 30-70 degrees |
| `far chunk` / `unsafe terrain read` warnings | **0** |

## A note on probing this

The first attempt at measuring terrain damage compared the finished heightmap
against `chunkGenerator.getBaseHeight`, on the theory that the difference is
what the features added. **It does not work.** `getBaseHeight` walks a column
in noise cells rather than blocks, so it disagrees with the real heightmap by
a few blocks as a matter of course - it reported carvers "lowering" 60% of
every biome, which is pure sampling error. The same seed generated twice is
the only clean comparison.

The probe also has to disable the watchdog (`max-tick-time=-1`) or be killed
for doing a tick's worth of work many times over. Put it back afterwards.

## Not verified

Nobody has looked at one. The numbers say slabs are being built at every depth
in every biome, at the angles asked for, leaving the floors where they were -
but whether a tilted ellipse of stone reads as a slab jutting out of the
seabed or as a lump is a question for `runClient`.

# Depth Meter - DONE

`hillysillymod:depth_meter`. Right click and the action bar tells you how deep
the sea is under you.

```
E P E      E  redstone block
E I E      P  eye of ender
E C E      I  observer
           C  copper ingot
```

## What it says, and why two numbers

> Seafloor at y 0, 43 blocks below you

The **y** is the number that matters, because every rung of the armour ladder
is written as one - sunken silver reaches 175, drowned mithril 80, aquamarine
-30. Without a way to read a y off the world those numbers are something a
player learns by dying at them, which is why this lives in `sea/` beside
`CrushTable` rather than with the survey staff: it is the readout for the
crushing-depth mechanic, not a debug tool.

The **distance** is there because "depth" on its own is ambiguous in a
dimension three hundred blocks deep, and because it is the number that decides
whether the swim down is worth starting.

Three other cases it handles: standing on the floor, the floor being *above*
you (in a cave, or under an overhang), and no floor at all.

Said on the action bar rather than in chat, because this is a thing you check
repeatedly on the way down and chat would fill up with it.

## One thing to know about the reading

It uses the `OCEAN_FLOOR` heightmap - the highest non-fluid block - not
`OCEAN_FLOOR_WG`, which is only maintained while a chunk is being generated
and would be stale by the time anybody is holding this.

That means **it reads the top of whatever solid thing is under you**, so
standing over a slanted slab or a spike it reports the top of that rather than
the seabed beneath it. That is the right answer for "how far is the fall" and
the wrong one for "what zone am I over", and it is worth knowing which question
is being answered. Moving to the zone floor would mean sampling the density
functions, which is a much more expensive call to make on every right click.

## Verified

* Recipe loads: the server boots with zero recipe parse failures of its own.
  (One unrelated failure is pre-existing - see the note below.)
* Sprite and model resolve: a client loads the whole mod with **0 missing**
  textures or models. Checked on a client and not only a server, because a
  server loads neither and that is how two broken textures shipped earlier.
* Recoloured from `heart_of_the_sea`, which is already a round instrument face
  that catches the light, taken to the copper and redstone it is built from.

## Not verified

Nobody has crafted one and clicked it. The arithmetic is four comparisons and
the strings are in `en_us.json`, but the readout has not been seen on screen.

# Shelf ratios, volcanic stone and surface volcanoes - DONE

The rest of `chat.md`: the shallow shelf's biome ratios, a rock to replace
magma in the volcano, and volcanoes that stand out of the sea with lava in
them.

## Biome ratios

Target was coral, mangrove, islands and plain shelf at about 22% each and
volcanic at about 10%. Measured over 210,000 samples of the shelf:

| biome | share |
|---|---|
| mangrove jungle | 24.0% |
| coral reef | 23.6% |
| island chain | 21.2% |
| shallow ocean | 21.2% |
| volcanic shallows | **10.1%** |

Erosion splits the shelf three ways - islands, volcanic, and everything else -
and temperature splits "everything else" into thirds. Every cut is a measured
percentile of the field, held in `emit.py` as `ISLAND_EROSION`,
`VOLCANIC_EROSION`, `SHELF_COLD` and `SHELF_WARM`.

**The humidity split is gone.** The old shelf used temperature *and* humidity
to separate mangrove from plain shelf, which made the ratio of those two
impossible to steer directly. Three temperature bands are controllable, and
they read as a gradient - cold shelf, mangrove, warm reef - rather than a
patchwork, which is the same argument the deep ocean's four biomes are built
on.

> **Two things move with `ISLAND_EROSION` and `VOLCANIC_EROSION`**:
> `island_height.json` and `volcano_height.json` are splined over the same
> erosion field and their ramps have to start and stop at the same numbers.
> Change a cut without moving them and islands get volcanic relief, or
> volcanoes get none. The old `-0.48` island cut turned out to be about the
> 8th percentile, which is why islands were scarce.

### Measure over a big enough box

The first measurements used an 18km box and the shares swung by six points
between seeds - island chain read 22.5% once and 15.4% the next time with the
same cuts. These fields have wavelengths in the hundreds of blocks and a small
window has real regional bias. **80km, about 200,000 shelf samples**, is where
it settled down. A disagreement between two runs is not necessarily a bug in
the cuts.

## Volcanic stone

`hillysillymod:volcanic_stone` - plain stone recoloured to a dusty red,
lighter than scoria and without its speckles. Scoria is gilded blackstone with
the gold turned red and the speckles are its whole character; this is the rock
the cone is *built* of rather than the showpiece in it, so it wants an even
grain. It replaces `magma_block` as the volcanic surface, which is what
`chat.md` asked for, and it is the surface both above and below the waterline
- a volcano does not change material where the sea happens to reach.

## The volcanoes

Terrain, not a feature: a cone is a hundred blocks tall and several hundred
across, and a feature may only touch one chunk either way.

`volcano_height` is `volcanic_band(erosion)` times `cone(volcano_shape)`. The
band says *where* volcanoes are allowed and the shape says where inside that
they actually stand - splining height straight over erosion cannot work,
because the volcanic band is the gap between the island band and the flat
band, so it is an annulus in plan view and gives ridges rather than cones.

`volcano_shape` reads **the mod's own noise**, `hillysillymod:volcano`. Every
vanilla noise was already spoken for: ridge shapes the islands, surface the
floor variation, jagged the zone edges, cave_\* the caves, and vegetation is
the biome source's humidity channel. Reusing ridge in particular would have
stood the volcanoes exactly where the islands are.

### Two measurement mistakes worth not repeating

**The cone spline was written against a guessed field range.** The first
version put full height at shape 0.82 - which measurement later put at the
99.8th percentile, so it was never reached and the tallest volcano in the
world came out 30 blocks proud of a 250 shelf. Percentiles of the actual field
(p90 0.39, p97 0.56, p99 0.68) are what the spline is keyed to now. The same
mistake the cheese caves made.

**Two fields multiplied together rarely approach either one's maximum.** A
column needs a high shape *and* a mid-band erosion at the same time. The first
band was narrow enough that most tall cones were being thrown away at the
multiply.

## The crater

`worldgen/CraterFeature.java`. A bowl cut into the summit, magma filling it,
one block of lava on top - `chat.md`'s shape exactly.

**It is the only thing in this mod that removes terrain.** It is allowed to
because of where it is: a crater is only ever cut above sea level, so the air
it leaves is ordinary open air and not the below-waterline air pocket that
froze the dimension once already. Three gates, all load-bearing: the summit
must stand four blocks clear of the sea, the column must be a local maximum so
the pit lands on the peak and not the flank, and **the rim must be solid rock
all the way round at the lava's own level** - if one column of that ring is
water or air the sea can reach in, and the feature gives up rather than pour
lava beside it. That last check is what makes "lava in places that don't touch
water" true rather than hoped for.

The pool needed its own depth (`POOL_DEPTH`) to exist at all. Without it the
bowl's deepest column and the lava plane are the same block, so every pool
column is its own surface: measured that way first, at 278 lava and **0
magma**.

## Measured

| | |
|---|---|
| shelf shares | 24.0 / 23.6 / 21.2 / 21.2 / **10.1** |
| highest ground | **y=377** (sea level 320) |
| volcanic columns above water | 3.6% |
| crater contents | 43 magma, 46 lava |
| **lava touching water** | **0** |
| client resource load | 0 missing textures or models |

## Not verified

Nobody has sailed up to one. The numbers say the cones clear the water, the
craters are cut and filled, and no lava block anywhere has water beside it -
but whether a volcano reads as a volcano, and whether fifty blocks of rock out
of the sea looks right in a dimension with no sky anywhere else, needs eyes.

**Existing worlds will not match.** The dimension's height changed, so a Deep
Sea generated before this will have a different ceiling from the one the game
now expects. Regenerate rather than load an old one.

# Mob spawning - DONE (deliberately broad)

**All nineteen** of the mod's mobs now spawn anywhere in the dimension, so
they can be found and looked at. The biomes are meant to be narrowed later -
this is the wide setting, not the finished one.

## One switch

`MOB_SPAWN_BIOMES` in `emit.py` is `#hillysillymod:is_deep_sea`, which is
every biome in the dimension. Narrowing a mob is either a change to that
constant or a per-mob `biome` key that overrides it.

Spawning is by `forge:add_spawns` biome modifier, one per mob. That is also
what keeps these mobs out of the overworld: **a biome modifier has no way to
name a dimension**, so the only handle is that it names biomes which exist
nowhere else.

### What this fixed on the way

Seven of the nineteen - the graveyard's four and the vent fields' three - had
no biome modifier at all. Their spawn entries were written by hand into
`graveyard.json` and `hydrothermal_vents.json`, which is why they could only
ever appear in those two biomes and why they did not answer to the same switch
as everything else. They have modifiers now, and the hand-written entries are
gone so nothing is declared twice. Weights and pack sizes are carried over
unchanged.

Four mod mobs were also duplicated between a modifier and a hand-written entry
(crab and hermit crab in the reef, jellyfish and barracuda in the mangroves).
Those would have spawned at roughly double weight in those biomes. The
hand-written copies are gone too.

## The two depth limits

| mob | spawns at |
|---|---|
| sea dragon | **y < 50** |
| tortoise | **y < 125** |

These live in `SeaDragon.checkSpawnRules` and `Tortoise.checkSpawnRules`, not
in the biome modifiers, and that is not a style choice: **a spawner entry
carries no height range.** Biomes are three-dimensional but their spawn lists
are not, so the predicate - which is handed the actual block position - is the
only place a depth can be tested at all.

Measured by calling both predicates down a real water column:

```
   y   water  dragon  tortoise
  49  water   YES    YES
  50  water    no    YES
 124  water    no    YES
 125  water    no     no
```

Exact on both boundaries.

> **Testing this needs a deep column.** The first attempt tested at the spawn
> chunk, which sits on the shallow shelf - everything under y=250 there is
> rock, so there is no water at depth to test in and every answer was "no" for
> the wrong reason. The probe hunts for a column with a floor below y=-20
> first.

## Not verified

No one has watched a mob spawn. The predicates answer correctly at every depth
and all nineteen modifiers point at the right tag, but whether the weights
produce a sea that feels populated - or one that is wall-to-wall skeleton fish,
which at weight 30 everywhere is a real possibility - is a question for play.

# Biome flavour blocks - DONE (creative only)

Sixteen decorative blocks, one or two per biome, in the mod's creative tab.
**None of them generate.** They are `blockdefs` and nothing more: a blockdef
writes a block, its item, models, loot table and name, and touches no
worldgen. The blocks that actually appear in the world are placed by the
surface rules in `noise_settings/deep_sea.json`, and none of these are named
there. Checked, not assumed - a grep for each of the sixteen across the whole
`worldgen/` tree finds nothing.

| biome | blocks |
|---|---|
| abyss | Abyssal Slate, Anglerlight Calcite |
| deep ocean | Pressure Shale |
| graveyard | Ossuary Chalk, Grave Silt |
| hydrothermal vents | Cinder Crust, Blacksmoker Glass |
| poison vents | Brimstone Crust |
| normal ocean | Driftstone |
| coral reef | Bleached Reefrock, Sunlit Sandstone |
| mangrove jungle | Tanglepeat, Brackish Clay |
| island chain | Castaway Granite |
| volcanic shallows | Pumice, Ashfall Tuff |

Each is a vanilla template recoloured, and the template is chosen for its
*grain* rather than its colour - prismarine's cells for dead coral, rooted
dirt's roots for a mangrove floor, diorite's speckle for pumice's froth,
tuff's banding for rock that has been squeezed. Each definition carries a
`_why` saying which and why.

## Measured

Every one registers (21 terrain blocks now, up from 5), the server boots with
zero registry errors, and a client loads the whole mod with **0 missing
textures or models**.

Mean luminance runs from 37 (Blacksmoker Glass) to 186 (Sunlit Sandstone) with
nothing near-black - the check that matters after the abyssal aquamarine
leggings, where a palette whose shadow and base were both effectively black
turned 58 of 104 pixels into the same colour.

## Not verified

Nobody has put two of them side by side. They are legible and distinct by the
numbers, but whether Pressure Shale and Ashfall Tuff read as different rocks
in a wall, or Abyssal Slate reads as anything at all in a biome with a render
distance of four chunks, is a question for a creative world.

# The spawn island - DONE

A grass island about a hundred blocks across at the world origin, and a key
that always arrives there.

| r | floor | |
|---|---|---|
| 0 | y=340 | twenty blocks of grass above the water |
| 100 | y=326 | the waterline, just past a hundred |
| 140 | y=287 | shelving |
| 185 | y=250 | merged into the shelf |
| 400+ | | ordinary sea again |

Measured over 112,896 generated columns: **31% above sea level**, against
pi*100^2 = 31,400 for a hundred-block radius. Surfaced in grass over dirt with
sand and sandstone below the waterline, plains trees, tall grass and flowers
on top.

## The one custom density function in the mod

`SpawnDistance` - **vanilla exposes no x or z**. The whole type list is
`abs add beardifier blend_* cache_* clamp constant cube end_islands flat_cache
half_negative interpolated max min mul noise old_blended_noise
quarter_negative range_choice shift* shifted_noise spline square squeeze
y_clamped_gradient`; `y_clamped_gradient` reads the height and nothing reads
the other two. (`shift_x` and `shift_z` sound like they would - they sample a
noise for coordinate warping and never expose the coordinate.)

So it returns the raw distance from the origin and lets splines do the
shaping, wrapped in `cache_2d` so it is one `sqrt` per column.

## Three things it drives, and why each is a max or a min

**`spawn_island` -> `max` against `floor_height`.** Not an addition. The zone
at the origin is whatever the noise says, and on one seed measured here the
floor at x=0 was **y=-49, the abyss**. Adding eighty blocks to that is still
three hundred under water and the island would have been a needle rising out
of the dark. A `max` is the same island whatever is underneath it.

**`spawn_shelf` -> `max` against `zone`.** Forcing the zone shallow near the
origin is not decoration: the island is a max against the floor, so without it
the ground a hundred and fifty blocks out could be the abyss and the island
would stand at the lip of a three-hundred-block cliff. A max rather than an
addition because the zone spans about -1 to 1 and an addition big enough to
guarantee the shallow band from the worst case would swamp the field.

**`spawn_erosion` -> `min` against `erosion`.** This picks the *biome*. Left
alone the island took whatever the origin rolled - measured once as
`mangrove_jungle`, mud and mangroves, and `volcanic_shallows` was equally
available, which would have put a volcano at spawn. Forced low it is always
`island_chain`, which is the one shelf biome that paints grass above the
waterline and grows plains trees, and is also the furthest from the volcanic
erosion band.

> **This woke up dead code.** `island_chain`'s surface rule has always had a
> `y_above 320` branch painting grass over dirt, and this file used to note
> that it "never fires" because nothing broke the surface. It fires now.

## The key

Always 0,0, both directions. It used to arrive at the coordinates you left
from, which made it a door wherever you stood; it is the End's model now,
because a spawn island you arrive at only when you happen to enter near the
overworld origin is not a spawn island.

**That removes a capability.** In at one place and out at another was a side
effect rather than a design, but it did work as fast travel, and it is gone.

The arrival heightmap also changed from `OCEAN_FLOOR` to
`MOTION_BLOCKING_NO_LEAVES`: the island grows trees and `OCEAN_FLOOR` counts a
canopy as the floor, which put the player on top of the leaves at y=356.

## A probe bug worth remembering

The island looked **96% dirt, 4% grass** and was not. `ChunkAccess.getHeight`
returns the top solid block; `WorldGenLevel.getHeight` returns the first free
space *above* it. The features subtract one from the latter and are right to;
the probe subtracted one from the former and read the dirt under the grass.

Two numbers reported earlier in this file are one block low for the same
reason - the shelf probe's "highest ground y=377" was 378. Nothing that ships
is affected; every feature uses the `WorldGenLevel` form through
`Window.floorAt`.

## Not verified

Nobody has stood on it. The terrain, the biome, the surface blocks and the
arrival block are all measured, but whether a hundred-block grass island reads
as a welcome or as an oddity in a dimension that is otherwise all water is a
question for a client.

# The three skeletons - DONE (rebuilt twice)

The skeleton fish, shark and whale now have a ribcage you can see through and
a long-snouted skull. They are still one model class and one texture painter
at three sizes; nothing about that changed.

## What was wrong

Two things, and neither was really a texture problem.

**The ribs were solid.** Each rib was a single box the full width and height
of the body - `addBox(-half, -half, -bone/2, g, g, bone)` - so the "cage" was
a stack of filled discs. The code comment called it "one flat hoop"; it had
never been a hoop. Opaque from every angle, and nothing about it read as
bones.

**The skull was a box.** A plain `g x g x 0.85g` cuboid with a thin slab for a
jaw: no snout, no sockets, no crown.

The texture was a uniform groove grid painted across the whole sheet with no
reference to where any cube actually lands on it, so there was no face
anywhere either. That part was a texture problem, but painting a face would
not have fixed it - see below.

## What it is now

**A rib is four thin bars**, closed all the way round: two uprights, a crown
and a belly. Two decisions inside that are worth keeping:

- The bars are `rail = bone * 0.55` thick, not `bone`. At full thickness the
  ribs were about half the pitch, and a 50% picket fence is opaque from
  anywhere except dead abeam - the first render of the rebuilt cage still
  looked like a solid wedge. At just over a quarter of the pitch there is
  more gap than bone from every angle.
- The ring closes at the top with its own bar rather than leaving the top to
  the spine. The spine is `bone` wide and the cage is `g`, so the ring stayed
  open either side of it and the ribs read as a comb.

**The skull** is a braincase, a muzzle, two swept-back horns, a hinged jaw and
a pair of eye sockets, which is roughly the dragon-skull arrangement the
request asked for.

**The sockets are geometry, not paint.** This is the interesting one. A hole
in a skull wants to be painted on the braincase's side face, but where that
face lands on the sheet is a function of `girth`, and girth is the whole
difference between the fish, the shark and the whale - a socket drawn for the
whale lands on the shark's jaw. So the model insets a small cube into each
side of the skull and points it at a patch of the sheet that is solid dark
(`BONE_SOCKET_PATCH`, (50,41)-(64,55) in `emit.py`, `UV_DARK` in the model).
A uniformly dark patch is dark at every size. The cube stands about a quarter
of a unit proud of the skull's face so there is nothing coplanar to z-fight.

## Measured

- The UV table is checked arithmetically against the whale, which is the size
  that has to fit: every box's unwrap (`2*d + 2*w` by `d + h`) lands inside
  64x64, no two overlap, nothing but the sockets strays into the dark patch,
  and the socket lands inside it at all three girths. This caught two real
  faults - a first layout where the whale's braincase ran to y=38.1 under a
  jaw placed at y=38, and a later one where the enlarged snout ended 0.04
  pixels short of the rib bars.
- Generated sheets: the patch is uniform at all three sizes, summed RGB 52-71
  against a bone minimum of 267. The sockets will read as holes.
- A dev client loads the whole mod with 0 missing textures or models and no
  exception from baking the three layer definitions. (A dedicated server
  cannot check this: it loads no client assets. That is how two broken
  textures shipped earlier.)
- Model extents against the hitboxes: fish 1.4 blocks long against 0.9,
  shark 2.25 against 1.6, whale 3.2 against 3.0. The two small ones overhang
  their boxes, which is ordinary for a Minecraft mob.

## Not verified

**Nobody has looked at one in the game.** The shape was checked by rebuilding
the same arithmetic in a Python rasteriser and drawing it
(`images/bones_threequarter.png`, `images/bones_side.png`; the rasteriser is
`images/bone_preview.py`), which is what caught the comb and the picket fence. That proves the boxes are where the arithmetic puts
them; it does not prove Minecraft agrees, and it says nothing about how the
groove texture sits on bars this thin, or whether a cage this open reads at
the render distance of the deep.

Two things were deliberately left alone: the fluke is still a single flat
slab, and the swim animation is unchanged apart from the jaw, which used to
rest at 0.35 radians - a permanent gape - and now rests at 0.20.

# Slabs off the spawn island - DONE

The slanted slabs no longer generate within 190 blocks of the origin. Nothing
else changed: they are as common as they ever were everywhere else, and the
overhangs and the spikes are untouched.

## Why it was the slabs

Three mod features run on the island - `overhang`, `slanted_slab` and `spike`.
The slabs are the ones that paved it, and the reason is in their own design:
`SlantedSlabFeature` exists *because* `OverhangFeature` only fires where the
ground falls away, so it is the flat-ground answer, and an ellipse tipped
thirty to seventy degrees off horizontal and one to three blocks thick is
exactly a sheet. The island's deck is the flattest ground in the dimension, so
it got the most of them. The overhangs need a wall to grow out of and the deck
has none.

Terracing was ruled out first, because a terraced dome would also read as flat
sheets: the four fixed levels come from the `zone` spline, and `spawn_island`
is a `max` applied *outside* it, so the island's own profile is smooth.

## How

A new placement modifier, `hillysillymod:away_from_spawn`, which drops any
position within a radius of 0,0. Vanilla has nothing that reads a position's
distance from the origin - the same gap that made `SpawnDistance` necessary on
the density function side.

A placement modifier rather than a check inside the feature for two reasons:
"where may this be placed" is what the placement chain is for, and it makes the
exclusion one line of JSON. If the spikes want the same treatment later they
want this same modifier, not a second copy of a private constant.

It sits **after `minecraft:in_square`**, which is what scatters the position
within its chunk; before that the position is still the chunk corner and the
test would be up to sixteen blocks out.

The radius is a JSON field, not a constant, because the island's size lives in
`density_function/deep_sea/spawn_island.json` and the two have to agree. That
spline raises the floor out to a radius of 185 and contributes nothing past it,
so 190 covers the whole raised footprint: the above-water deck, which runs to
about 106 blocks, and the flank that drops from it to the shelf. Changing it is
a datapack edit, not a rebuild.

## Measured

A probe generated 1976 chunks in a disc of radius 400 around the origin and
recorded every slab placement.

| r | placements |
|---|---|
| 0-50 | 0 |
| 50-100 | 0 |
| 100-150 | 0 |
| 150-200 | 28 (all of them past 190) |
| 200-250 | 141 |
| 250-300 | 161 |
| 300-350 | 198 |
| 350-400 | 214 |

Nearest placement to the origin: **190.1 blocks**, against an exclusion of
190.0. Landing one tenth of a block outside the line is what says the filter is
doing the cutting rather than a gap that happened to be there.

Density outside the exclusion is flat - 1.82, 1.86, 1.94 and 2.00 placements
per thousand square blocks across the four outer annuli, pooling to 1.894 - so
nothing beyond the radius was thinned. At that density the 113,411 square
blocks inside the exclusion would have carried about **215 slabs**, which is
what is no longer standing on the island.

## Not verified

Nobody has stood on the island and looked. The count is right and the boundary
is right; whether a 190-block circle with no slabs in it reads as a clean
island or as a conspicuously bare ring is a question for a client.

The spikes still generate on the deck - they were not what was asked about, and
a spike is not a sheet. If they want to go too it is one line in
`placed_feature/spike.json`, the same line that is now in `slanted_slab.json`.

# Skeletons resized, ribs curved - DONE

The shark and the whale are now 4.00 x 1.50 x 1.52 and 7.00 x 3.00 x 3.04
blocks. The ribs curve, and the cage hangs open along the bottom instead of
closing into a rectangle. The fish is untouched in size.

## The ribs

Each side of a rib is four short bars walking an ellipse - out from the spine,
round the widest point at mid-height, then back inward as it drops - each bar
rotated to lie along its chord. That is the ordinary way to draw a curve out of
boxes, and four segments is enough to read as one.

They stop at 160 degrees rather than meeting underneath. The tips finish about
a third of the width apart - 16 units on the whale, almost exactly a block -
which is open without looking snapped off.

The crown bar from the previous pass is gone and not replaced: both sides of
the arc start at x = 0, on the spine itself, so the ring closes at the top for
free. The bar had only ever existed because the old straight uprights started
at the full half-width and left a gap either side of the spine.

## The sizes

Three things had to change together, and each one was forced by the last.

**`head` became its own field.** The skull used to be a girth-sized cube. That
was fine when the whale was six units thick; at forty-eight it would have been
a five-block skull on a seven-block animal. Head is now 0.45 of girth, set per
mob.

**Bone thickness stopped being girth/4.** At girth 48 that is a bone twelve
units thick - three quarters of a block - and the ribs would have been thicker
than the gaps between them. It is 0.09 of girth now, with rib bars at 0.42 of
that, which holds the bars near a third of the pitch at every size.

**The sheet went from 64x64 to 256x256.** Not a preference: UV texels equal
model units one for one, so a cube unwraps to `2*depth + 2*width` by
`depth + height` in *model units*. The spine of the whale alone needs 99 by 49
of them. There is no way to make a seven-block animal and keep a 64x64 sheet
without stretching the texture over it.

The hitboxes moved with the models - shark `sized(1.5, 1.5)`, whale
`sized(3.0, 3.0)`.

## Measured

- Solved arithmetically rather than eyeballed: length is
  `1.85*head + 1.6*spine` and height is `0.97*girth + bone/2`, so the shapes
  were derived from the sizes asked for rather than tuned toward them. They
  come out at 4.00 x 1.50 x 1.52 and 7.00 x 3.00 x 3.04 blocks.
- The UV table is checked against the whale: every box unwrap inside 256x256,
  no two overlapping, nothing but the sockets in the dark patch, and the
  socket inside it at all three girths. This caught a collision after the
  skull shrank - the longer spine grew to 99 texels wide and ran into where
  the snout had been sitting.
- Generated sheets: 256x256, patch uniform, summed RGB 52-71 against a bone
  minimum of 266.
- Rib bar against pitch: 30% on the fish, 27% on the shark, 34% on the whale.

## Not verified

Still nobody has seen one in the game. The renders
(`images/bones_threequarter.png`, `images/bones_side.png`) are what caught the
two faults this pass - a skull that read as a solid box bolted to an open cage,
and a fluke 36 units tall on a 48-unit-tall animal - but they are a preview of
the arithmetic, not of Minecraft.

One thing knowingly left: a hitbox is square in plan, so a seven-block whale in
a 3x3 box has most of its length hanging outside anything you can hit. Widening
the box to cover the length would make it 7x7 in plan, which is worse - it
would collide with terrain constantly. Worth revisiting only if the whale turns
out to be hard to fight.

# Plan for the deep sea - Instructions for claude
Implement this plan one step at a time, one layer at a time. After each section is done, mark it as done and add a section detailing what is the same and waht is different from the description. Do not implement features marked FUTURE, this will be future work
# Shallow Ocean - DONE
## Biomes
### Coral Reef - DONE
- Coral Reefs, take these from vanilla, but add larger pieces of coral (most likey tunable paramter from minecraft)
- Modify terrain gen to create coves in this area

#### Mobs
- This will have high densities of fish, all vanilla fish can spawn here as well as new fish
- Modded fish like jellyfish and crabs can spawn in this biome aswell
- New mobs to add: starfish and clams, these will be blocks but turn into enteties when the player appraoches
    - The clam will drop pears

#### Structures
- vanilla structures like the ocean ruins and shipwrecks can spawn in this biome


#### TODO:
N/A

#### FUTURE
This section is for future plans
new structures

### Volcanic  areas - DONE
These areas will have mountainous hills filled with magma blocks. Volcanoes will be able to protrude out of the ocean to form islands
Whichever method is better choose it
- Make voltancoes like mountains which happen during terrain generation
- make volcanoes structues which spawn

#### Mobs
Nether mobs like magma cubes and blazes can spawn in this area


#### Structures
N/A


#### TODO:
N/A

#### FUTURE
N/A

### Vanilla generation - DONE
This will be identical to vanilla generation, i.e. vanilla kelp and sea grass spawns
#### Mobs
#### structures
#### Future

### Mangrove jungle - DONE
In this biome, mangrove trees from vanilla minecraft will be able to spawn, but will be fully submerged. Give a green fog in this biome

#### Mobs
Pufferfish and jellyfish will spawn here, aswell as barracutas

#### Structures
Vanilla strutures like shipwrecks and 


#### TODO:
N/A

#### FUTURE

### Island chains - DONE
Chains of islands will spawn, each with radius < 50 blocks. Make these vanilla plains biomes and let them spawn trees and animals

#### Sturcutres
If neccisary, make the islands spawn like structures
Add burried treasure to this biome
#### Mobs
Only peaceful mobs in this area


#### TODO:
N/A

#### FUTURE
Make villages spawn in this area
---

# Shallow Ocean - what was built

Written after the fact, as the plan asks: what matches the description above,
and what had to be done differently and why.

## The shape of it

The shallow ocean is not a Y band. It is the part of the shelf where
`continentalness > 0.15`, and the five biomes divide that shelf up between
them. The biome source moved from `minecraft:fixed` to `minecraft:multi_noise`
to make that possible, and the noise router went from three live slots to
seven - `temperature`, `vegetation`, `continents`, `erosion`, `depth` and
`ridges` all feed real density functions now.

Erosion does most of the work:

| erosion | biome | floor |
|---|---|---|
| < -0.48 | island chains | 205, with crests to 285 |
| -0.48 … -0.12 | volcanic | up to 280 |
| > -0.12 | reef / mangrove / vanilla ocean, by temperature and humidity | ~205 |

**Sea level dropped from 320 to 256.** This is the one change that was not
asked for and could not be avoided: islands and volcanoes that "protrude out
of the ocean" need somewhere to protrude *to*, and the dimension was water
from the bedrock to the build height. There are now 63 blocks of sky. The Deep
Sea Key was changed to match - it drops you six blocks under the surface, or
standing on the island if one happens to be at your coordinates.

## Coral Reef

**Same:** vanilla coral, taken from `minecraft:warm_ocean_vegetation`. Coves
in the terrain. High fish density - all four vanilla fish plus modded
jellyfish, crabs and hermit crabs. Ocean ruins and shipwrecks.

**Different:**

- *"larger pieces of coral (most likely tunable parameter from minecraft)"* -
  there is no such parameter. `coral_tree`, `coral_claw` and `coral_mushroom`
  all take an empty config; size is hardcoded in the feature. Two custom
  features stand in: `coral_large` stacks four vanilla coral features on one
  spot with `minecraft:sequence`, and `coral_pillar` grows a 4-9 block column
  of coral block capped with a fan, which is taller than anything vanilla
  produces.
- The coves come from the density field, not a feature, for the reason in
  `chat.md`: geometry that does not exist by the Surface stage never gets
  skinned. They are gated by the same temperature and erosion noises that
  select the reef biome, because a density function cannot read a biome - so
  the two coincide rather than the coves being told where the reef is.
- The reef floor is sand rather than sea stone, from a biome-conditioned
  surface rule.

## Volcanic areas

**Same:** mountainous hills of magma, cones that break the surface as islands.
Magma cubes and blazes.

**Different:**

- The plan offered terrain generation or structures and asked for whichever is
  better. **Terrain**, for the reason overhangs went that way: a feature writes
  from a chunk origin with limited reach, and a mountain crosses chunks.
- Magma is a surface rule conditioned on the biome - magma block on top,
  basalt underneath - rather than blocks placed by a feature.
- The biome is hot and dry (`temperature: 2.0`, no precipitation) with a dark
  red fog, so it reads as volcanic from inside as well as outside.

## Vanilla generation

**Same:** identical to vanilla. It carries vanilla `ocean`'s own feature list
(`seagrass_normal`, `kelp_cold`) and vanilla `ocean`'s own spawner table,
copied rather than retyped. Ocean ruins and shipwrecks, as vanilla has.

**Different:** nothing.

## Mangrove jungle

**Same:** vanilla mangrove trees, submerged - `minecraft:trees_mangrove` on a
floor the surface rule paints with mud, which is what the trees want. Green
fog. Pufferfish, jellyfish and barracuda. Shipwrecks.

**Different:**

- 26.2 moved most biome colour out of `effects` and into a namespaced
  `attributes` map, so the green comes from `minecraft:visual/fog_color` and
  `minecraft:visual/water_fog_color`; only `water_color` is still in `effects`.
- The trees are fully submerged because the floor is ~50 blocks under sea
  level. Nothing makes them submerged - they simply generate where the ground
  is, and the ground is underwater.

## Island chains

**Same:** chains of small islands, well under 50 blocks of radius. Plains
vegetation and plains animals - grass, flowers, `trees_plains`, sheep, pigs,
cows, chickens, horses, donkeys. Peaceful only. Buried treasure, plus beached
shipwrecks.

**Different:**

- *"Make these vanilla plains biomes"* - it is `hillysillymod:island_chain`, a
  copy of plains rather than plains itself. Using the vanilla biome would have
  made "only peaceful mobs" impossible without deleting monsters from the
  overworld's plains too, since biome modifiers and biome tags are global and
  have no way to name a dimension. The copy also keeps villages out, which the
  plan lists as FUTURE - `minecraft:plains` is in the village tags.
- Island size is set by noise frequency, not a radius: `island_shape` samples
  `minecraft:ridge` at `xz_scale 1.0`, about a 64-block wavelength, and only
  the part of a crest clearing sea level becomes land. That lands at roughly
  10-20 blocks of radius.
- Islands are terrain, not structures. The plan allowed either.

## Starfish and clams

**Same:** blocks that turn into entities when the player approaches. The clam
drops pearls.

**Different / worth knowing:**

- Implemented in a new `reef` package: `DormantBlock` (a flat, always-
  underwater block), `DormantBlockEntity` (checks once a second for a player
  within 5 blocks, then swaps itself for the animal), and `ReefCreature` with
  `Starfish` and `Clam` on top of it.
- **The trip is round.** The plan only asks for block to entity; an animal
  that is unwatched for 200 ticks folds back into a block, provided it is
  still on solid ground and in water. Without that a reef empties out
  permanently the first time anyone swims through it.
- They generate as blocks, from a `reef_life` feature scattered on the reef
  floor, rather than through the mob spawner. They are scenery until they are
  not.
- `pearl` is a new item, recoloured from the ender pearl. A clam drops 1-2,
  affected by looting; a starfish drops itself.

## Not touched

- The fog bands in `seabands.json` are still Y-based and know nothing about
  these biomes. A player in the shallows sees the shallow band's fog whichever
  biome they are in. 26.2 can do per-biome water fog through
  `minecraft:visual/water_fog_start_distance` and friends, which would fold the
  band system into the biomes - worth doing, but it is not in this section.
- Carvers are on in `hillysillymod:deep_sea` (inherited from the deep ocean
  copy) and off in all five new biomes. With `aquifers_enabled: false` a carver
  cuts a cave and the ocean floods it.
- Nothing here has been looked at in game. The dedicated server loads the
  dimension and every registry entry parses, which is as far as validation
  goes without playing it.


# Normal Ocean (skip for now)
I need more ideas before implmenting anything

# Deep ocean
The deep ocean is a hostile biome. Once the player reaches this level, they will be able to obtain abyssal aquamarine

## Biomes 

### Graveyard
This biome will have an errie (olivine green) tint. Bones similar to the soulsand valley will spawn on the ground here, but make them MUCH bigger

#### Structures
N/A for now

#### Mobs
add skeleton fish (small), skeleton sharks (medium), skelton whales (large)
These are all hostile and do a lot of damage
Add lost souls, these are lost sailors, make them similar to drowned but they have drowned mitrhil armor and weapons (randomly)

These mobs all drop bones, the skeleton animals drop soul fragments and the lost souls drop souls
4 soul fragments --> 1 soul

#### Future
pirate ship structure


### Hydrothermal Vents
This area should have lots of new, hydorthermal vent themed blocks such as 
scoria - guilded blackstone but gold --> red
Blackstone should be the default ground
Schoching magma -> magmablocks but purple tined, do more damage when you walk over them
There will be vents that spawn around, an overall red tint will be added

#### Strutures

#### Mobs
Small plankton vent feeders -> small, similar to the crab which are hostile 
Rock golems -> Make them similar stats as iron golems, but hunched over more
Lava golems -> Like rock golems, but bigger and the texture shows magma comingo ut


#### Future
Cool mob drops
Some osrt of structures



### Vanilla
Self explanitory

### Poison vents
There are no enemies in this area. In the ground, there are poision vents (multiblock structures) made of bassalt and sulfur.
Add the sulfur caves tint here

Posion vents each have a poison core, which every 20-30 seconds will shoot a plooms of poisonous gas that give poison 4 to the player.

Populate the ground with skulls and bone blocks

#### Future
add strutures



## Deep ocean structures

## Mobs everywhere
Sea dragons, typhoon spirits, and custom curtles spawn everywhere in the deep ocean

### Future
Jinguban structures
OIl drilling plant
ancient city - ruins of atlantis


# Abyss
This will be implemented last, it will be the main setting for the chuthulu boss fight



# TOOD OVERALL
Fix skeleton mob textures
Lava golem make it more bigger