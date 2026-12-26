# Bending vanilla to the rings

[agentinstructions](../README.md) / [rings](README.md) / bending-vanilla

What else in vanilla could be gated by ring, how, and how hard each would be.

**Ore rings** are built (see [ore rings](ores.md)). What is left is assigning rings to the ores.

**How easily vanilla bends to the rings.** Vanilla has no notion of distance
from the origin anywhere in worldgen (`SpawnDistance` exists for that reason),
so every ring hook below is a small piece of Java. Each one is short, though,
and all of them read `Rings.of`.

| what | vanilla's mechanism | how to gate it by ring | effort |
| --- | --- | --- | --- |
| scattered vanilla ores (diamond, gold, lapis, ...) | `data/minecraft/worldgen/placed_feature/ore_*.json` | override each file with `in_rings` added after `in_square`. About 20 files, one per variant (`ore_diamond`, `_large`, `_buried`, `_medium`) | easy: JSON only, since the filter exists |
| large ore veins (the copper and iron ribbons) | `ore_veins_enabled` and the noise router's `vein_*` functions in `noise_settings/overworld` | multiply `vein_toggle` by a `SpawnDistance` spline in an override of the overworld noise settings | medium. The override replaces the whole overworld noise settings file, which is brittle across updates and clashes with other worldgen mods |
| where structures appear | `structure_set` placement (`random_spread`, `concentric_rings`), which never sees position | built (see [structure rings](structures.md)): `hillysillymod:ring_spread` and `ring_concentric` with `min_ring`. Any other vanilla set is one copied JSON with the type swapped | easy now: JSON only |
| better structures further out | jigsaw pools and templates never see position | loot: a `hillysillymod:in_ring` loot condition plus global loot modifiers (the mod already has `AddItemModifier`), so a ring-6 chest gets ring-6 extras. Layout: a separate structure per tier, each with its own ring-gated set | loot easy. New layouts are content work, not plumbing |
| which mobs spawn | biome `spawners` and `forge:add_spawns`, per biome only | Forge's `LevelEvent.PotentialSpawns` gives the position and the editable weighted list, so mobs can be added or removed by ring. `MobSpawnEvent.PositionCheck` can veto | easy. Covers natural spawns. Spawners and structure-fixed spawns would need the join event |
| mob strength | none | done for hostile mobs' health (see [mob health](mob-health.md)). Damage and armour use the same hook. Speed is never scaled, and passive mobs are left alone | trivial |
| biomes by distance | `multi_noise` climate parameters are density functions | feed `SpawnDistance` into a climate parameter so outer rings lean toward harsher biomes | hard, and it changes how the whole world looks. Only if wanted |

Caveats that apply to all of it:

- **Only new chunks.** Anything already generated keeps its ores and
  structures. Mob health is not affected, since it is applied at spawn.
- **Fixed placements.** Strongholds use `concentric_rings` (the first ring is
  1,280 - 2,816 blocks out), and the End's outer islands start about 1,000
  out. Both sit in rings 0 - 1 whatever is done, so the End only uses the
  rings if a player travels far across it.
- **The Nether counts from its own 0,0** (settled, [the ring progression](progression.md)), so a Nether ring is
  2,500 Nether blocks wide, not 2,500 Overworld blocks.
- **Other mods' worldgen** is not gated unless it is overridden the same way.
