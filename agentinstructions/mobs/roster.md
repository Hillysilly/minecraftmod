# The first twelve

[agentinstructions](../README.md) / [mobs](README.md) / roster

What makes each of the first twelve sea mobs itself, their spawn categories, and why the giant squid went.

Twelve, all in the Deep Sea, which not long ago was water and nothing else.
This is the hand-built half of the project: behaviour is code, and each has a
model written by hand because no vanilla mob is the right shape.

They are deliberately not twelve variations on "swims at you and bites". Each
one is built around a mechanic nothing else in the mod has, and several of them
exist to fill a *category* that was missing rather than a gap in the difficulty
curve - a hazard you route around, a predator that waits, an enemy that takes
control instead of health, a threat that only exists in groups, a fight against
a timer, and finally something that is not a threat at all.

| mob | health | what makes it itself |
| --- | --- | --- |
| **Sea Dragon** | 70–210 | Sizes 1×–3× rolled on spawn, health scaling with size. Serpent: one sine wave travelling a chain of nested segments. Fast enough to run you down. |
| **Merfolk** | 24 | **Neutral like piglins** — ignores you until hit, then it and every merfolk that saw it remembers for 20–40s. Shoals of 2–4. |
| **Deepshell Tortoise** | 200 | **Only hurt from underneath** - an angle off the plastron, so anywhere under the shell counts. Bites with its head rather than its whole body. |
| **Typhoon Spirit** | 30 | **Circles** at 7 blocks instead of holding station, **pushes you away** with a constant gale, and throws water balls that **move you rather than burn you**. A blaze fight inverted. Double damage from fire. |
| **Electric Eel** | 18 | A bite **arcs through the water** to everything else nearby at half strength. Nothing conducts through air. Standing apart is the counter. |
| **Shark** | 40 | **Hunts the wounded.** Targets whoever is already bleeding, and below half their health comes 35% faster and bites 60% harder. |
| **Crab** | 14 | **Walks sideways**, pinches for Slowness, spawns in groups of 2-4, and scuttles off below a quarter health. |
| **Jellyfish** | 8 | A **hazard, not an enemy.** No target, no path, no goals whatsoever - it drifts on a sine wave and poisons whatever touches it. Also by far the cheapest thing in the mod; see [the sea-floor creatures plan](sea-floor-creatures-plan.md). |
| **Anglerfish** | 22 | **Waits.** Holds station in the dark with a lit lure, follow range of only 10 so it never notices anything far off, then closes the gap in one 12-tick burst. The mod's first ambush predator. |
| **Barracuda** | 12 | **Dangerous only in numbers.** Checks for 3 of its own within 8 blocks before it will attack anything; caught alone mid-fight it breaks off and runs. Spawns in shoals of 3-5. |
| **Hermit Crab** | 16 | **A fight against a clock.** One hit and it withdraws into its shell, where it is flatly invulnerable for 70 ticks. Hitting harder shortens the fight; hitting faster does not. |
| **Coelacanth** | 10 | **Harmless.** No attack attribute, no target goals, no combat code at all. It exists so that not every silhouette in the dark is a monster. |

Supporting: `WaterBall` (a `ThrowableItemProjectile` wearing a painted orb, so
vanilla's thrown-item renderer draws it — no second renderer needed), and the
mod's **first client-side code** in `client/HillysillyClient.java`, dist-guarded,
registering layers and renderers.

**Spawn categories are load-bearing.** Most of these are `MONSTER`, but the
jellyfish is `WATER_AMBIENT` and the coelacanth `WATER_CREATURE`, and that is
not cosmetic: each category has its own spawn cap, so a sea full of harmless
drifting things cannot crowd out the monsters that make the dimension worth
being careful in.

All mob textures are generated: scale fields, two-band sheets (skin above,
scales below), painted swirls, lightning forks struck over dark hide, and faces
painted into the exact coordinates the head cube claims.

**The giant squid was removed**, which is why the count is twelve and not
thirteen. It was neither giant nor meaningfully different from vanilla's squid,
a bad combination for a mob whose whole justification was filling a category
nothing else filled - "takes control rather than health" is a category still
open, and the squid is not what fills it. Removing it took four Java files and
its entries in `EntityContent`, `HillysillyClient` and the mod class; the
generator's manifest pruned its eighteen generated files by itself, which is
exactly what that mechanism exists for. Its trophy (`kraken_beak`), its meat
(`calamari`) and the two `shapes.py` shapes that existed only for those went
with it.
