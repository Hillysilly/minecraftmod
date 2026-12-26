# Mobs

[agentinstructions](../README.md) / mobs

The Deep Sea's creatures: one mechanic each, models written by hand, everything else generated.

## Design

- **Each mob is built round something no other has:** a hazard to swim round, a hunter that waits,
  one that is dangerous only in numbers. Not variations on "swims at you and bites".
- **Behaviour and models are Java.** Each mob has its entity, model, render state and renderer in
  `entity/`, and is registered in `EntityContent`.
- **The rest is generated.** Textures, spawn egg, loot table, trophy, meat and biome modifier come
  from the mob's dict in `python_scripts/orekit/emit.py`.
- **Where they spawn** is one switch, with two depth limits in Java:
  [mob spawning](../deep-sea/biomes/mob-spawning.md).
- **Further out they are tougher:** [mob health by ring](../rings/mob-health.md).

There are more mobs than [the first twelve](roster.md): the deep ocean added the
[skeletons](skeletons.md), [golems](golems.md), lost souls and vent feeders, and the reef
has starfish and clams that are blocks until you come near ([shallow ocean](../deep-sea/biomes/shallow-ocean.md)).

## Rules

- A model may not read AI state: sync it ([why](../engineering/client-and-server.md)).
- A box unwraps to `2 x (depth + width)` by `depth + height` texels. Check that it fits the sheet.
- Melee reach grows out of the mob's own hitbox, so a wide animal reaches far in every direction
  unless it is given a smaller box to bite with.
- `state.yRot` is already relative to the body. Do not subtract the body's rotation again.
- The spawn category matters: each has its own cap, so harmless drifters must not be `MONSTER`.

## Pages

| Page | What is in it |
| --- | --- |
| [roster.md](roster.md) | What makes each of the first twelve sea mobs itself, their spawn categories, and why the giant squid went. |
| [trophies.md](trophies.md) | One item per mob that nothing else drops, and how the sprites are painted. |
| [meat.md](meat.md) | Seventeen cuts, raw and cooked: the numbers, which mobs have none, and drawing food at 16 pixels. |
| [anglerfish-light.md](anglerfish-light.md) | A mob that places real light blocks, and the three rules that keep that safe. |
| [typhoon-spirit.md](typhoon-spirit.md) | A worked example of where one mob's tuning is spread across the project. |
| [golems.md](golems.md) | The rock and lava golems' shape, hitboxes and skin after their rebuild. |
| [skeletons.md](skeletons.md) | One bone model at three sizes: ribs you can see through, a real skull, and the sums behind the sizes. |
| [sea-floor-creatures-plan.md](sea-floor-creatures-plan.md) | Why decoration should be blocks and not mobs, and the order to build it in. |
| [bugs-fixed.md](bugs-fixed.md) | Models, hitboxes, animation and sounds: how each fault showed and what caused it. |
