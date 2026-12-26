# Volcanoes, craters and volcanic stone

[agentinstructions](../../README.md) / [deep-sea](../README.md) / terrain / volcanoes

Cones that break the surface with lava at the top, and the one feature that removes terrain.

Built together with the [biome ratios](../biomes/biome-ratios.md) of the shallow shelf.

The rest of that request: the shallow shelf's biome ratios, a rock to replace
magma in the volcano, and volcanoes that stand out of the sea with lava in
them.

## Volcanic stone

`hillysillymod:volcanic_stone` - plain stone recoloured to a dusty red,
lighter than scoria and without its speckles. Scoria is gilded blackstone with
the gold turned red and the speckles are its whole character; this is the rock
the cone is *built* of rather than the showpiece in it, so it wants an even
grain. It replaces `magma_block` as the volcanic surface, which is what
the request asked for, and it is the surface both above and below the waterline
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
one block of lava on top - the request's shape exactly.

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
