# Mob health

[agentinstructions](../README.md) / [rings](README.md) / mob-health

Hostile mobs have (ring + 1) squared times the health, stamped once when they first appear.

Added 2026-11-01 (`ring/Rings`, `ring/RingHealth`), the first piece of the
exploration progression in [the ring progression](progression.md). Every hostile mob's max health is multiplied by
`(ring + 1)^2` for the ring it first appears in, in every dimension,
including the Deep Sea. `Rings` holds the ring maths (width 2500, last ring
10) and nothing else, so the ore filter, structure placement and spawn lists
in [bending vanilla](bending-vanilla.md) can all read the same answer.

**Stamped once.** The multiplier is a permanent `ADD_MULTIPLIED_TOTAL`
attribute modifier (`hillysillymod:ring_health`), added on
`EntityJoinLevelEvent` if the mob does not already have it. Because it is
saved with the mob, a mob keeps the ring it was born in: one that wanders
from ring 2 into ring 3 keeps ring-2 health, and reloading never scales it
twice. Ring 0 gets a modifier of zero for the same reason: without the stamp,
a ring-0 mob that walked out and was reloaded would be scaled where it
stood. A fresh mob starts at full health. A mob saved before this existed is
scaled where it stands on its first load, keeping its health fraction. The
join event covers every way a mob arrives (natural spawns, spawners, eggs,
commands, structures), and a mob that changes dimension carries its
modifier with it.

**Stacking.** `ADD_MULTIPLIED_TOTAL` modifiers multiply each other, so a
transformed mob (see [transformations](../transformations/README.md)) in ring 3 has 16 times its transformed health, and
the sea dragon's size, which sets the base value, multiplies too.

**Only hostile mobs**, meaning anything implementing vanilla's `Enemy`. Every
hostile mob in this mod extends `Monster`, so they all qualify. Passive and
neutral mobs (cows, wolves, iron golems, bees, merfolk), pets and combat
drones keep vanilla health (user, 2026-11-01). The first version scaled
every mob for a few minutes. Any non-hostile mob still carrying the stamp
from then has it removed when it next loads, keeping its health fraction.

**The health cap.** Vanilla clamps max health at 1024, and a ring-10 zombie
needs 2,420 (a ring-10 warden 60,500). `AttributeCaps` now lifts it as well,
from a new config value `maxHealthCap` (default 1,000,000).

**The Nether uses its own coordinates, on purpose** (user, 2026-11-01). Its
ring 1 starts 2,500 Nether blocks out, and a portal far out in the Overworld
leads to a lower Nether coordinate, so a lower Nether ring. There is no x8.

**Verified headless** (`runServer`, summoning NoAI mobs into forceloaded
chunks): zombies at r = 100, 2,600, 12,600 and 30,000 had 20 / 80 / 720 /
2,420 max health and the same current health; a zombified piglin at Nether
x 2,600 had 80; a shark at Deep Sea x 5,100 had 360 (40 x 9). After the
change to hostile mobs only, a cow and a zombie side by side in ring 1 had
10 and 80. The log shows `Set 'max_health' cap from 1024.0 to
1000000.0`. **Not verified in play:** how it feels, and whether a mob with
2,000 health is fun or just a sponge. Damage and armour are not scaled yet.
If health alone makes outer rings tedious rather than dangerous, damage is
the next dial, and it goes through the same hook. **Speed is never scaled**
(user, 2026-11-01): mobs further out are tougher, not faster.
