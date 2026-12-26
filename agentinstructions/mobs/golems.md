# The deep-ocean golems

[agentinstructions](../README.md) / [mobs](README.md) / golems

The rock and lava golems' shape, hitboxes and skin after their rebuild.

The rock golem and the lava golem share `StoneGolemModel`; the lava golem is
the same mesh drawn 1.5 times bigger with a deeper hunch. Until 2026-10-02 the
mesh was close to vanilla's iron golem in parts, and the user said it read as
"a bent over iron golem". It is now shaped after Minecraft Dungeons' redstone
golem, with the mass all up top:

- a chest (20 × 12 × 14 px) far wider and deeper than the waist under it;
- pauldrons riding higher than the head;
- a small head sunk into the top front of the chest;
- thick arms with fists bigger than the head, hanging to just above the floor;
- short, stubby legs.

The torso still leans from the hips, but the arms are counter-rotated by the
hunch so they hang straight down, and the attack lifts both arms together
(now to -2.0 rad) and drops them.

| | Health | Hitbox | Shadow |
|---|---|---|---|
| Rock golem | 200 (was 100) | 2.0 × 2.0 (was 1.4 × 1.9) | 1.0 |
| Lava golem | 300 (was 160) | 2.8 × 2.9 (was 2.0 × 2.8) | 1.5 |

The hitboxes widened to the 34 px shoulder span, so players don't stand
inside the pauldrons.

The skin is the generator's rock noise (`_rock_sheet`, with lava veins on the
lava golem). It has no layout, so the new boxes only needed a bigger sheet:
`texture_size` went from 64×48 to 128×64 in `DEEP_MOBS`, and the UVs are laid
out not to overlap.

A first pass put the head out in front of the lean, where it read as a
separate floating block. An offline front-and-side silhouette render of the
posed mesh caught that before play, and the head moved back onto the chest.
**Not verified in play:** the look in game, and whether the bigger hitboxes
fit through the vents they spawn in.
