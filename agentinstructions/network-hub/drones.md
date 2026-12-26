# Combat drones

[agentinstructions](../README.md) / [network-hub](README.md) / drones

Targeting, modes, storage in the network, and recalling every drone at once.

## The drone

**The drone** (`CombatDrone`, a no-gravity flying `PathfinderMob`, 30 health,
6 armour):

- Every half second it picks the nearest valid target in sight within 20
  blocks. It never picks a network member, a member's pet (`OwnableEntity`),
  a drone of its own network, an armour stand, or a creative or spectator
  player.
- Modes: `ENTITIES` is any `Enemy` plus any mob targeting a member; `PLAYERS`
  is non-member players; `ALL` is everything living that is not on the
  network.
- It holds six blocks off and two above its target, and once a second, with
  a clear line, fires a hit-scan pulse of 5 damage. Each pulse clears the
  target's `invulnerableTime` first, as the unibeam does. Without that,
  vanilla drops any hit within half a second of the last, and the user's 60
  drones were landing about two shots a second between them. Its damage type
  is in `minecraft:no_knockback`, added in `emit.py` and by hand while the
  generator is blocked, or that many hits would knock targets out of range. The damage uses its own
  type, `hillysillymod:combat_drone`, with the owner as the cause, so a kill
  reads "shot down by Albert's combat drone".
- The beam is only drawn. A synced shot counter tells the renderer to lay a
  thin cyan beacon beam from the lens to the target for six ticks, the
  unibeam's drawing method without a beam entity.
- With no target it circles above its owner, each drone at its own point on
  the circle.
- It takes damage from anyone, its own network included, like any mob, with
  an iron golem's hurt and death sounds pitched up. It first shipped immune
  to members' hits, and the user found that made drones feel invincible.
  Its own shots still never aim at the network.
- A member right-clicking it cycles its mode; shift-right-click packs it into
  its item.
- Shot down, it drops its item, still linked. A drone missing from its
  network's list (forgotten at the hub, or its network gone) packs itself
  into an item on its next tick.

Each drone floats its mode over its head like a name tag: green "Target
entities", gold "Target players", red "Target all", grey "Offline" while its
network has no hub. A name-tag name goes first. The mode is synced as
`SHOWN_MODE`, because the network that holds it exists only on the server.

## Storage

A network keeps a count of stored drones (`stored_drones`, an
optional codec field). The hub screen has three buttons:

- Deposit: every drone item in the presser's inventory goes in, whether
  unlinked or linked to this network. Drones linked elsewhere stay.
- Deploy: one stored drone takes off above the presser, in "target entities".
- Take: one stored drone comes back as a linked item.

A flying drone whose chunk unloads goes back into storage by itself
(`onRemoval` with `UNLOADED_TO_CHUNK`), so drones are never left standing in
chunks nobody is in. It is also marked recalled, so the saved copy in that
chunk vanishes if it ever loads. `ServerStoppingEvent` stows every loaded
drone before the final save, so quitting a world puts the drones away, and
they are deployed again from the hub. This is the user's "when drones are
unloaded they go back in the network block".

## Recall all

**Recall all** (hub screen, any member): every drone on the network comes
back at once as linked drone items, into the presser's inventory or at their
feet when it is full. Nothing flies back. Loaded drones are discarded on the
spot. An unloaded drone cannot be, so its UUID goes into the network's
`recalled` set (an optional codec field, so older saves still load). When it
next loads it vanishes without dropping anything. Without that set it would
find itself off the list and pack itself into a second item.
