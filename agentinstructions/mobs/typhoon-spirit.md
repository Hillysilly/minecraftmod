# Typhoon spirit: every dial, and where it lives

[agentinstructions](../README.md) / [mobs](README.md) / typhoon-spirit

A worked example of where one mob's tuning is spread across the project.

Kept as a worked example of how a mob's tuning is spread across this project.
Nothing here is data-driven: a mob is behaviour first, so these are constants in
Java, except the last block, which is the generator's.

**`entity/TyphoonSpirit.java` — how it fights**

| constant | value | what it does |
| --- | --- | --- |
| `ORBIT_RADIUS` | `7.0` | how far out it circles. Outside a sword, inside a bow |
| `GALE_RANGE` | `4.5` | how far the push-away reaches |
| `GALE_FORCE` | `0.06` | how hard the gale shoves, per tick, falling off with distance |
| `CircleAndShootGoal.COOLDOWN` | `45` | ticks between shots |
| angle step | `0.045F` | how fast it walks round its target |
| reverse chance | `nextInt(120)` | how often it changes direction, per tick |
| station height | `1.8 + sin(angle * 1.7) * 0.8` | how it bobs while circling |
| lead | `getDeltaMovement().scale(3.0)` | how far ahead of a moving target it aims |
| `ball.shoot(..., 1.1F, 2.0F)` | | launch speed, then inaccuracy |
| fire multiplier | `amount *= 2.0F` | its one weakness |
| `FlyingMoveControl(this, 20, true)` | | max turn, and hovers in place |
| splash chance | `nextInt(6)` | how often the vortex throws a gout clear |
| vortex spin | `tickCount * 0.35F` | particle helix rate; 2 arms, 3 steps each |

Attributes: health `30.0`, movement `0.5`, flying `0.7`, follow range `28.0`,
xp `12`.

**`entity/WaterBall.java` — what it throws**

| constant | value | what it does |
| --- | --- | --- |
| `PUSH` | `0.55` | the shove along the ball's heading. **Was `1.15`, which launched people** |
| `LIFT` | `0.18` | how much of the shove is upward. Was `0.45` |
| `DAMAGE` | `3.0F` | almost incidental; the point is the shove |
| `getDefaultGravity()` | `0.01` | nearly none - it is thrown, not lobbed |
| `launchSpeed` | set on `shoot` | restored each tick underwater, so water drag cannot stall it |

The two knockback numbers are the ones to reach for if it still feels wrong.
Note the **gale is separate** from the ball: if being pushed around near the
spirit is the complaint rather than being hit, that is `GALE_FORCE`.

**`entity/EntityContent.java` — the entity type**

`sized(1.2F, 2.4F)`, `eyeHeight(1.6F)`, `clientTrackingRange(10)`, category
`MONSTER`, placement `NO_RESTRICTIONS` (it flies, so nothing about the floor
applies).

**`entity/TyphoonSpiritModel.java` — how it looks turning**

| constant | value | what it does |
| --- | --- | --- |
| `BAND_SPEED` | `{0.22, -0.15, 0.09}` | spin rate per band. Signs alternate so they churn rather than drill |
| band widths | `10 / 16 / 22` | narrow at the bottom, wide at the top |
| band heights | `6 / -1 / -8` | how they stack |
| core | `8 x 8 x 8` at `texOffs(0, 0)` | the cube the face is painted into |

**`python_scripts/orekit/emit.py`, the `TYPHOON` dict — how it is drawn**

`colors` (the three the swirl is painted from), `texture_size` `(128, 128)`,
`head_uv` and `head_size` (must match the core cube above - the face is painted
into the faces it claims), `face: "menacing"`, `egg_template`, `drop`
(`minecraft:prismarine_crystals`), `biome`, `weight` `10`, `impaling: True`.

Change a colour there and the whole thing - vortex, spawn egg, face - is
repainted on the next run.
