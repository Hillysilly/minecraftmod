# Shallow ocean: what was built

[agentinstructions](../../README.md) / [deep-sea](../README.md) / biomes / shallow-ocean

The five shelf biomes against the plan: what is the same, what is different and why.

> Written before the floors were terraced. The heights and the sea level of 256 here are the
> old ones; [the depth zones](../terrain/depth-zones.md) has the current ones.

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
  the request: geometry that does not exist by the Surface stage never gets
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
