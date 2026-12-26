# Flight, unibeam, repulsors, missiles, blade

[agentinstructions](../../README.md) / [armour](../README.md) / [nanotech](README.md) / weapons

Everything the deployed suit can do, with the numbers.

The keys named here were each ability's own at the time. They have since moved to
[the ability bar](../../transformations/ability-bar.md).

## Flight and the unibeam (2026-10-01)

While the suit is deployed the wearer
has creative-style flight. A server player tick sets `mayfly`, and a
persistent-data flag records that the suit gave it, so stowing or removing the
suit takes flight away only from survival and adventure players. Holding
**R** fires the unibeam, which is vanilla's beacon beam tinted yellow
(`0xFFD21F`, radius 0.06 core and 0.11 glow). It runs from the arc reactor (0.45
below the eyes, 0.3 in front) to wherever the crosshair lands, at the first
block or 48 blocks out. Every living thing the beam touches, within 0.25 of its
line, takes 5 damage per tick of the `hillysillymod:nanotech_laser` type,
which is 100 per second. It started at 1 per tick (20 per second), and the user
asked for five times that. Two details make that number real:

- **Invulnerability frames.** The target's `invulnerableTime` is cleared before
  each hit. Otherwise vanilla discards any hit within ten ticks of the last one
  unless it is bigger, which cuts a steady beam to 10 per second.
- **Knockback.** The damage type is added to `minecraft:no_knockback`, so twenty
  hits a second don't push the target out of the beam.

Armour and Protection still reduce the damage as for any other type, so 100
per second is what an unarmoured target takes.

The beam is a small entity, `nanotech_laser`, which is not saved and cannot be
summoned. This Forge has no hook for drawing into the world, and the wearer's
own body isn't drawn in first person, but an entity is drawn by every client,
including the wearer's. The entity carries only its owner's id. Server and
clients each work the beam's path out from the owner: the server once a tick to
deal damage, and each client every frame to draw it, so it follows the
wearer's aim with no lag. The client sends the key's state only when it
changes (`Laser(boolean)` on the `nanotech` channel, now protocol version 2).
The beam stops when the key comes up, a screen opens, or the suit is stowed or
removed. Sparks and small flames mark where it lands. The damage type, the tag
and the death messages are written by the generator (`emit_nanotech`).

## Repulsors (2026-10-02)

Each hand has its own beam, held on its own key:
**G** for the right hand and **Z** for the left (both unbound in vanilla). Each
does a quarter of the unibeam's damage: 1.25 per tick, 25 per second. The hand
beams are thinner (0.035 core and 0.07 glow) and touch within 0.2 of the line.

- **One entity, three emitters.** `NanotechLaser.Emitter` (`CHEST`,
  `RIGHT_HAND`, `LEFT_HAND`) is a synced field on the same beam entity. The
  server keeps one beam per player per emitter, and the `Laser` message
  carries the emitter, so the channel is now protocol version 3.
- **Where a hand beam starts.** At the palm of an arm pointed at the
  crosshair: the shoulder pivot (5 px to the side, turned with the body, 4 px
  below the eyes), then 0.7 blocks along the line of sight. Like the unibeam,
  it ends where the crosshair lands.
- **The raised arm.** The arm comes up through a Forge custom arm pose,
  `HILLYSILLYMOD_REPULSOR`, which is vanilla's drawn-bow aim done one-handed.
  `RenderAvatarEvent.Pre` sets it on the render state's `rightArmPose` or
  `leftArmPose` before the model is posed. Every client can tell which hand is
  firing, because the hand's beam is an entity owned by the wearer and kept at
  the palm, so the event looks for those within 3 blocks.
- **Empty hand only.** A hand beam fires only while that hand holds nothing
  (`NanotechSuit.canFire`). It goes by the physical hand, so a left-handed
  player's right hand is their off hand. The server checks when the key goes
  down and on every tick, so picking something up mid-beam stops it, and the
  client checks too so it doesn't ask.
- **Not done:** first person. The first-person arm isn't raised, so the beam
  comes from low on that side of the screen.

## Shoulder missiles (2026-10-02)

Pressing **J** (unbound in vanilla)
fires a micro-missile (`NanotechMissile`) at the crosshair, from the right
shoulder and the left in turn. It needs the suit deployed and has a cooldown
of 10 ticks, which the server keeps.

- **Flight.** It is built on vanilla's fireball base
  (`AbstractHurtingProjectile`): it flies straight, starting at 1.2 blocks per
  tick and accelerating by 0.15, and hits on contact. It doesn't set anything
  on fire and draws its own flame-and-smoke trail.
- **Blast.** An end crystal's, at the user's request: power 6 with
  `ExplosionInteraction.BLOCK`, which breaks blocks whatever the TNT or
  mob-griefing gamerules say. It is credited to the wearer. If it hits nothing
  it goes off after 10 seconds.
- **Self-damage.** A blast that size close by badly hurts the wearer, suit or
  not.
- **Look.** Drawn as boxes in the suit's colours (`NanotechMissileRenderer`,
  reusing `NanotechBlade.box`): a silver body with a red band, nose and fins,
  and a lit exhaust. It is turned the way vanilla turns an arrow.
- **Channel.** Now protocol version 5.

## Arm blade (2026-10-02)

Pressing **H** (unbound in vanilla) forms a
nanotech blade on the main-hand arm, or retracts it. It isn't an item: it is
drawn as part of the arm (`client/NanotechBlade`), so it follows every swing.

- **Look.** A dark red mount round the wrist with a silver band. Out of it
  runs a blade 1 px thick and 3 px wide, red down the middle with silver
  edges, extending 20 px past the root inside the fist (about 1.25 blocks)
  and narrowing over its last 6 px to a stepped silver point. It grows out
  over 10 ticks, with the leading 2 px in the hot nanite colour at full
  light, and retracts the same way.
- **Stats.** While out, scaled by how far it has grown and applied like the
  suit's own bonuses (`BLADE_BONUSES`): +16 attack damage on top of the
  suit's +4 (it was +8; the user asked for +16), attack speed -2.4 (a fist's 4 down to a sword's 1.6), and +1 reach.
- **Rules.** It forms only with the suit deployed and the main hand empty, and
  retracts on the next tick if either stops being true. A suit that leaves the
  chest slot drops it.
- **State.** A second component, `nanotech_blade`, uses the same `State` shape
  as the suit, timed by `BLADE_TICKS`. `State.turned` is the shared
  "go back the other way from wherever it had got to" logic. The channel is
  now protocol version 4.
- **First person.** The main arm is the one vanilla draws with an empty hand,
  so `RenderArmEvent` adds the blade to it. There the blade is drawn 1.5×
  longer, wider and thicker (`NanotechBlade.FIRST_PERSON`), because the
  true-size blade read as small at the edge of the screen; the wrist mount
  stays true size so it still fits the arm. It replaces vanilla's arm only
  where the suit covers it; a blade on its own is drawn on top.
