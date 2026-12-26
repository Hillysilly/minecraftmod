# The ring progression

[agentinstructions](../README.md) / [rings](README.md) / progression

The idea the whole mod is balanced around: eleven rings around 0,0, and what is gated by each so far.

**Progression is tied to exploration.** (The direction since 2026-11-01, and
the thing to balance everything else against.) The world is divided into
rings around the origin. Ring `i` is every column with
`2500 i <= r < 2500 (i + 1)`, where `r` is the horizontal distance from 0,0.
Ring 0 is the spawn disc, rings 1 to 10 are the ten rings a player works out
through, and ring 10 runs on to the world border. Further out means better
structures and stronger mobs, so each ring should need what the one before
it gave you: its ores, its loot, its gear. A new ore, mob or structure should
be placed in a ring on purpose, not added everywhere.

| ring | distance from 0,0 | hostile mob health |
| --- | --- | --- |
| 0 | 0 - 2,500 | x1 |
| 1 | 2,500 - 5,000 | x4 |
| 2 | 5,000 - 7,500 | x9 |
| 5 | 12,500 - 15,000 | x36 |
| 9 | 22,500 - 25,000 | x100 |
| 10 | 25,000 and beyond | x121 |

Every dimension counts its rings from its own 0,0, the Nether included (no
x8): entering the Nether far out in the Overworld lands you at a lower Nether
coordinate, so in a lower Nether ring, and that is intended.

What exists so far: hostile mob health (see [mob health](mob-health.md)), ores gated by ring (see [ore rings](ores.md)),
and vanilla structures moved outward (see [structure rings](structures.md)):

| from ring | r >= | structures |
| --- | --- | --- |
| 1 | 2,500 | every Nether structure: fortress, bastion remnant, nether fossil, Nether ruined portal |
| 2 | 5,000 | ancient city, trial chambers |
| 3 | 7,500 | stronghold (on vanilla's circles, inner ones dropped), ocean monument, woodland mansion |

Nights also get longer further out (see [longer nights](longer-nights.md)): in ring `i` the time looks like
`t^(i+1) / (t^(i+1) + (1-t)^(i+1))`, with `t` measured from midnight.
[Bending vanilla](bending-vanilla.md) says how easily vanilla's ores, structures and spawns can be bent to the
rings.
