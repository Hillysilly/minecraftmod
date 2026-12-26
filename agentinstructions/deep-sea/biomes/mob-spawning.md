# Mob spawning

[agentinstructions](../../README.md) / [deep-sea](../README.md) / biomes / mob-spawning

Every mob spawns everywhere for now, from one switch, with two depth limits.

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
