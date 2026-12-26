# The spawn island

[agentinstructions](../../README.md) / [deep-sea](../README.md) / terrain / spawn-island

The grass island at 0,0, the density function it needed, and the key that always arrives there.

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
> `y_above 320` branch painting grass over dirt, and these docs used to note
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

Two numbers reported elsewhere in these docs are one block low for the same
reason - the shelf probe's "highest ground y=377" was 378. Nothing that ships
is affected; every feature uses the `WorldGenLevel` form through
`Window.floorAt`.

## Not verified

Nobody has stood on it. The terrain, the biome, the surface blocks and the
arrival block are all measured, but whether a hundred-block grass island reads
as a welcome or as an oddity in a dimension that is otherwise all water is a
question for a client.
