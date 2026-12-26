# Magma islands and jagged divides (20 Sep 2026)

[agentinstructions](../../README.md) / [deep-sea](../README.md) / investigations / jagged-divides

Two terrain reports from before the floors were terraced, with what was measured.

> This is history. [The depth zones](../terrain/depth-zones.md) replaced the spline
> described here, and warns against making the plateaus jagged.

## Magma islands above the waterline

A volcano that breaks the surface was skinned with magma block all the way up,
so the island it makes is a griddle. The surface rule now checks `y_above 256`:
above the waterline the lava has met air and cooled, so it is basalt over
smooth basalt, and magma stays below the water where the heat belongs.

## The jagged divides between depths

The drop from the shelf into the basin lives in the `floor_height` spline - 185
down to 60 across a quarter of the continentalness range - and it was a clean
ramp. What used to break it up was the density-field cave carve, which went
when the cheese caves and sheets went: it was one mechanism doing both jobs.

Jaggedness is back on the floor rather than in the rock. New
`density_function/deep_sea/floor_jag.json`, added inside `floor_height`'s
existing `flat_cache` - the same place vanilla keeps its own jaggedness term -
and made of vanilla's `jagged` noise, which is what the mountain peaks are cut
with:

* A spline over `shelf_shape` decides **where**: zero on the flat shelf, zero
  on the flat basin, full in the middle where the floor is falling away.
* Two noise scales decide **how much**: `xz_scale 1500` at amplitude 34 cuts
  the divide into spurs and bays about forty blocks across, and `xz_scale 4200`
  at amplitude 22 breaks the faces of those into ledges. One scale alone reads
  as rolling hills - the first attempt used only the coarse one and measured
  barely rougher than flat ground.
* `half_negative` keeps the spikes pointing up: positives pass through,
  negatives are halved, so the divide gains towers more than it gains holes.

Measured, as mean height change between samples four blocks apart:

| | before | after |
|---|---|---|
| flat shelf (y>190) | 1.0 blocks | 1.2 |
| **the divide (120-190)** | **2.2** | **3.4, worst 18** |
| basin (y<120) | 1.6 | 2.2 |

A sample run across one divide: `121 131 135 122 123 134 125 131 139 130 122
127 135 139 140 139 123 121 137 139 153` - ten to sixteen block steps with
reversals, which is spurs and gullies rather than a hillside.

`preliminary_surface_level`'s upper bound went from `floor_height + 16` to
`+ 24` along the way. The jaggedness is inside `floor_height` so it did not
need raising for that, but the reef cove noise doubles `relief` inside a reef
and 16 was already marginal there.
