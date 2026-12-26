# Structure rings

[agentinstructions](../README.md) / [rings](README.md) / structures

Vanilla's structures moved outward with two placement types, and `/locate` still works.

Added 2026-11-01 (`worldgen/RingSpreadPlacement`,
`worldgen/RingConcentricPlacement`, and overrides in
`data/minecraft/worldgen/structure_set/`). Which structure starts in which
ring is the table in [the ring progression](progression.md): Nether structures from ring 1, ancient cities and
trial chambers from ring 2, strongholds, monuments and mansions from ring 3.
Strongholds, monuments and mansions came first; the rest followed the same
day, and their own verification is at the end of this page.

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
