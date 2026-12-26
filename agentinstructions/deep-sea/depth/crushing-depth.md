# Crushing depth

[agentinstructions](../../README.md) / [deep-sea](../README.md) / depth / crushing-depth

How deep each armour lets you go, the damage below that, and why each tier reaches the next one's ore.

## The request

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

## What was built

### Same

The linear law, exactly as written: below the depth your armour is rated for,
the sea deals `(safe_y - y) / 5` damage a second, once a second. The four
ratings are the four given - sunken silver 175, drowned mithril 80, turtle
mithril 30, abyssal aquamarine -30 - and bare skin is 250, which is the shallow
shelf, so the dimension is hostile from the moment you leave the top of it.

The three finalized ore bands, also as written: aquamarine below y=75, drowned
mithril below y=200, sunken silver everywhere.

Numbers live in `seabands.json` under `crush`, validated by `orekit/bands.py`
and read by `sea/CrushTable.java`. The behaviour is `sea/CrushingDepth.java`.

### Different, and why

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

### The ladder, checked against itself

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

### Not verified

Nothing has been stood in. The table loads, the damage type and its tag
resolve, and the arithmetic is the plan's - but no one has actually swum down
and been crushed.
